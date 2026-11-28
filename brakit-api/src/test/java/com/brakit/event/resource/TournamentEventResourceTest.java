package com.brakit.event.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.brakit.event.TournamentEvents;
import com.brakit.support.EventStream;
import com.brakit.support.TestUsers;
import com.brakit.support.TestUsers.TestUser;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.narayana.jta.QuarkusTransactionException;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;

@QuarkusTest
class TournamentEventResourceTest {

	private static final String MATCH = "/api/tournaments/{id}/matches/{matchId}";
	private static final Duration QUIET = Duration.ofMillis(700);

	@Inject TournamentEvents events;

	private static TestUser owner;

	// One owner per test class; its token is reused for every owner request
	private static RequestSpecification asOwner() {
		if (owner == null) {
			owner = TestUsers.newUser();
		}
		return given().auth().oauth2(owner.token());
	}

	private static long createTournament(String visibility, List<String> teams) {
		long tournamentId = asOwner()
			.contentType(ContentType.JSON)
			.body("""
				{"name": "Copa", "description": "d", "visibility": "%s", "teamCountLimit": %d}
				""".formatted(visibility, Math.max(teams.size(), 2)))
			.post("/api/tournaments").then().statusCode(201).extract().jsonPath().getLong("id");
		for (var name : teams) {
			asOwner().contentType(ContentType.JSON).body("{\"name\": \"%s\"}".formatted(name))
				.post("/api/tournaments/{id}/teams", tournamentId).then().statusCode(201);
		}
		return tournamentId;
	}

	private static long generateBracket(long tournamentId) {
		return asOwner().post("/api/tournaments/{id}/bracket", tournamentId)
			.then().statusCode(201).extract().jsonPath().getLong("find { it.round == 1 && it.position == 0 }.id");
	}

	@Test
	void streamsMatchUpdatesAndTournamentStatus() throws Exception {
		long tournamentId = createTournament("PUBLIC", List.of("Alfa", "Beta"));
		long matchId = generateBracket(tournamentId);

		try (var stream = EventStream.open(tournamentId, null)) {
			assertThat(stream.statusCode(), equalTo(200));

			asOwner().post(MATCH + "/start", tournamentId, matchId).then().statusCode(200);

			var tournament = stream.next();
			assertThat(tournament.name(), equalTo("tournament-updated"));
			assertThat(tournament.json().getString("status"), equalTo("IN_PROGRESS"));
			var match = stream.next().json();
			assertThat(match.getLong("id"), equalTo(matchId));
			assertThat(match.getString("status"), equalTo("IN_PROGRESS"));
			// The same payload as the match endpoints, team names included
			assertThat(match.getString("team1Name"), notNullValue());

			asOwner().contentType(ContentType.JSON).body("{\"team1Score\": 2, \"team2Score\": 0}")
				.patch(MATCH + "/score", tournamentId, matchId).then().statusCode(200);
			assertThat(stream.next().json().getInt("team1Score"), equalTo(2));

			asOwner().post(MATCH + "/timer/pause", tournamentId, matchId).then().statusCode(200);
			assertThat(stream.next().json().getString("timerRunningSince"), nullValue());
		}
	}

	@Test
	void finishingAnnouncesTheNextMatchToo() throws Exception {
		long tournamentId = createTournament("PUBLIC", List.of("Alfa", "Beta", "Gama", "Delta"));
		long semiId = generateBracket(tournamentId);
		long winner = given().get(MATCH, tournamentId, semiId).then().extract().jsonPath().getLong("team1Id");

		try (var stream = EventStream.open(tournamentId, null)) {
			asOwner().contentType(ContentType.JSON).body("{\"teamId\": %d}".formatted(winner))
				.post(MATCH + "/winner", tournamentId, semiId).then().statusCode(200);

			// In the order they happened: the final receives the winner, the tournament leaves SCHEDULED
			// and the semifinal is finished
			var finalMatch = stream.next();
			assertThat(finalMatch.name(), equalTo("match-updated"));
			assertThat(finalMatch.json().getInt("round"), equalTo(2));
			assertThat(finalMatch.json().getLong("team1Id"), equalTo(winner));
			var tournament = stream.next();
			assertThat(tournament.name(), equalTo("tournament-updated"));
			assertThat(tournament.json().getString("status"), equalTo("IN_PROGRESS"));
			var semi = stream.next().json();
			assertThat(semi.getLong("id"), equalTo(semiId));
			assertThat(semi.getString("status"), equalTo("FINISHED"));
		}
	}

	@Test
	void bracketAndTeamChangesAnnounceBracketChanged() throws Exception {
		long tournamentId = createTournament("PUBLIC", List.of("Alfa", "Beta"));

		try (var stream = EventStream.open(tournamentId, null)) {
			long teamId = asOwner().get("/api/tournaments/{id}/teams", tournamentId)
				.then().extract().jsonPath().getLong("[0].id");
			asOwner().contentType(ContentType.JSON).body("{\"name\": \"Alfa Renomeado\"}")
				.put("/api/tournaments/{id}/teams/{teamId}", tournamentId, teamId).then().statusCode(200);
			assertThat(stream.next().name(), equalTo("bracket-changed"));

			generateBracket(tournamentId);
			var generated = stream.next();
			assertThat(generated.name(), equalTo("bracket-changed"));
			assertThat(generated.json().getLong("tournamentId"), equalTo(tournamentId));

			asOwner().delete("/api/tournaments/{id}/bracket", tournamentId).then().statusCode(204);
			assertThat(stream.next().name(), equalTo("bracket-changed"));
			// The tournament was still SCHEDULED, so its status didn't change
			stream.assertNoEvent(QUIET);
		}
	}

	@Test
	void tournamentUpdateCarriesEachViewersRole() throws Exception {
		long tournamentId = createTournament("PUBLIC", List.of());

		try (var ownerStream = EventStream.open(tournamentId, owner.token());
			 var anonymousStream = EventStream.open(tournamentId, null)) {
			asOwner().contentType(ContentType.JSON).body("{\"name\": \"Copa Renomeada\"}")
				.put("/api/tournaments/{id}", tournamentId).then().statusCode(200);

			var forOwner = ownerStream.next("tournament-updated").json();
			assertThat(forOwner.getString("name"), equalTo("Copa Renomeada"));
			assertThat(forOwner.getString("viewerRole"), equalTo("CREATOR"));
			var forAnonymous = anonymousStream.next("tournament-updated").json();
			assertThat(forAnonymous.getString("name"), equalTo("Copa Renomeada"));
			assertThat(forAnonymous.getString("viewerRole"), nullValue());
		}
	}

	@Test
	void eventsAreSentOnlyAfterCommit() throws Exception {
		long tournamentId = createTournament("PUBLIC", List.of());

		try (var stream = EventStream.open(tournamentId, null)) {
			// Committing a transaction marked for rollback reports the rollback
			assertThrows(QuarkusTransactionException.class, () -> QuarkusTransaction.requiringNew().run(() -> {
				events.bracketChanged(tournamentId);
				QuarkusTransaction.setRollbackOnly();
			}));
			stream.assertNoEvent(QUIET);

			QuarkusTransaction.requiringNew().run(() -> events.bracketChanged(tournamentId));
			assertThat(stream.next().name(), equalTo("bracket-changed"));
		}
	}

	@Test
	void failedActionSendsNothing() throws Exception {
		long tournamentId = createTournament("PUBLIC", List.of("Alfa", "Beta"));
		long matchId = generateBracket(tournamentId);

		try (var stream = EventStream.open(tournamentId, null)) {
			// The match isn't in progress: refused, nothing changed, nothing announced
			asOwner().contentType(ContentType.JSON).body("{\"team1Score\": 1, \"team2Score\": 0}")
				.patch(MATCH + "/score", tournamentId, matchId).then().statusCode(409);
			stream.assertNoEvent(QUIET);
		}
	}

	@Test
	void privateTournamentStreamRequiresAnOwner() throws Exception {
		long tournamentId = createTournament("PRIVATE", List.of());

		try (var anonymous = EventStream.open(tournamentId, null);
			 var stranger = EventStream.open(tournamentId, TestUsers.newToken());
			 var ownerStream = EventStream.open(tournamentId, owner.token())) {
			assertThat(anonymous.statusCode(), equalTo(404));
			assertThat(stranger.statusCode(), equalTo(404));
			assertThat(ownerStream.statusCode(), equalTo(200));
		}

		try (var unknown = EventStream.open(999999, null)) {
			assertThat(unknown.statusCode(), equalTo(404));
		}
	}

	@Test
	void streamClosesForViewersWhoLoseAccess() throws Exception {
		long tournamentId = createTournament("PUBLIC", List.of());

		try (var anonymous = EventStream.open(tournamentId, null);
			 var ownerStream = EventStream.open(tournamentId, owner.token())) {
			asOwner().contentType(ContentType.JSON).body("{\"visibility\": \"PRIVATE\"}")
				.put("/api/tournaments/{id}", tournamentId).then().statusCode(200);

			assertThat(anonymous.awaitEnd(Duration.ofSeconds(5)), equalTo(true));
			assertThat(ownerStream.next("tournament-updated").json().getString("visibility"), equalTo("PRIVATE"));
		}
	}

	@Test
	void removedCoOwnerLosesThePrivateStream() throws Exception {
		long tournamentId = createTournament("PRIVATE", List.of());
		var coOwner = TestUsers.newUser();
		asOwner().contentType(ContentType.JSON).body("{\"email\": \"%s\"}".formatted(coOwner.email()))
			.post("/api/tournaments/{id}/co-owners", tournamentId).then().statusCode(201);
		long coOwnerId = given().auth().oauth2(coOwner.token()).get("/api/auth/me").then().extract().jsonPath().getLong("id");

		try (var stream = EventStream.open(tournamentId, coOwner.token())) {
			assertThat(stream.statusCode(), equalTo(200));

			asOwner().delete("/api/tournaments/{id}/co-owners/{userId}", tournamentId, coOwnerId).then().statusCode(204);

			assertThat(stream.awaitEnd(Duration.ofSeconds(5)), equalTo(true));
		}
	}

	@Test
	void deletingTheTournamentClosesItsStreams() throws Exception {
		long tournamentId = createTournament("PUBLIC", List.of());

		try (var stream = EventStream.open(tournamentId, null)) {
			asOwner().delete("/api/tournaments/{id}", tournamentId).then().statusCode(204);

			assertThat(stream.awaitEnd(Duration.ofSeconds(5)), equalTo(true));
		}
	}

	@Test
	void sendsKeepAliveComments() throws Exception {
		long tournamentId = createTournament("PUBLIC", List.of());

		try (var stream = EventStream.open(tournamentId, null)) {
			// The test profile sends a keep-alive every second, after the initial "connected" comment
			Thread.sleep(2500);
			assertThat(stream.comments(), greaterThanOrEqualTo(3));
		}
	}
}
