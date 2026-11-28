package com.brakit.match.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.brakit.support.TestUsers;
import com.brakit.support.TestUsers.TestUser;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;

@QuarkusTest
class MatchControlResourceTest {

	private static final String MATCHES = "/api/tournaments/{id}/matches";
	private static final String MATCH = MATCHES + "/{matchId}";

	private static TestUser owner;

	// One owner per test class; its token is reused for every owner request
	private static RequestSpecification asOwner() {
		if (owner == null) {
			owner = TestUsers.newUser();
		}
		return given().auth().oauth2(owner.token());
	}

	// A tournament whose bracket is generated; extraSettings is merged into the creation body
	private static Bracket bracket(int teamCount, String extraSettings) {
		long tournamentId = asOwner()
			.contentType(ContentType.JSON)
			.body("""
				{"name": "Copa", "description": "d", "visibility": "PUBLIC", "teamCountLimit": %d%s}
				""".formatted(Math.max(teamCount, 2), extraSettings.isEmpty() ? "" : ", " + extraSettings))
		.when()
			.post("/api/tournaments")
		.then()
			.statusCode(201)
			.extract().jsonPath().getLong("id");
		for (int i = 0; i < teamCount; i++) {
			asOwner().contentType(ContentType.JSON).body("{\"name\": \"Time %d\"}".formatted(i))
				.post("/api/tournaments/{id}/teams", tournamentId).then().statusCode(201);
		}
		asOwner().post("/api/tournaments/{id}/bracket", tournamentId).then().statusCode(201);
		return new Bracket(tournamentId);
	}

	private static Bracket bracket(int teamCount) {
		return bracket(teamCount, "");
	}

	private record Bracket(long tournamentId) {

		Map<String, Object> match(int round, int position) {
			List<Map<String, Object>> matches = given().get(MATCHES, tournamentId).then().extract().jsonPath().getList("$");
			return matches.stream()
				.filter(m -> ((Number) m.get("round")).intValue() == round && ((Number) m.get("position")).intValue() == position)
				.findFirst().orElseThrow();
		}

		long matchId(int round, int position) {
			return id(match(round, position), "id");
		}

		ValidatableResponse get(long matchId) {
			return given().get(MATCH, tournamentId, matchId).then().statusCode(200);
		}

		ValidatableResponse tournament() {
			return given().get("/api/tournaments/{id}", tournamentId).then().statusCode(200);
		}

		ValidatableResponse post(long matchId, String action) {
			return asOwner().post(MATCH + "/" + action, tournamentId, matchId).then();
		}

		ValidatableResponse post(long matchId, String action, String body) {
			return asOwner().contentType(ContentType.JSON).body(body)
				.post(MATCH + "/" + action, tournamentId, matchId).then();
		}

		ValidatableResponse setScore(long matchId, int team1, int team2) {
			return asOwner().contentType(ContentType.JSON)
				.body("{\"team1Score\": %d, \"team2Score\": %d}".formatted(team1, team2))
				.patch(MATCH + "/score", tournamentId, matchId).then();
		}

		ValidatableResponse increment(long matchId, long teamId, int delta) {
			return post(matchId, "score/increment", "{\"teamId\": %d, \"delta\": %d}".formatted(teamId, delta));
		}

		ValidatableResponse declareWinner(long matchId, long teamId) {
			return post(matchId, "winner", "{\"teamId\": %d}".formatted(teamId));
		}

		ValidatableResponse disqualify(long matchId, long teamId) {
			return post(matchId, "disqualify", "{\"teamId\": %d}".formatted(teamId));
		}

		ValidatableResponse correct(long matchId, long winnerId, int team1, int team2) {
			return asOwner().contentType(ContentType.JSON)
				.body("{\"winnerId\": %d, \"team1Score\": %d, \"team2Score\": %d}".formatted(winnerId, team1, team2))
				.put(MATCH + "/result", tournamentId, matchId).then();
		}

		// Starts the match, sets the score and finishes it, so team 1 or 2 wins by score
		void play(long matchId, int team1, int team2) {
			post(matchId, "start").statusCode(200);
			setScore(matchId, team1, team2).statusCode(200);
			post(matchId, "finish").statusCode(200).body("status", equalTo("FINISHED"));
		}
	}

	private static Long id(Map<String, Object> match, String field) {
		var value = match.get(field);
		return value == null ? null : ((Number) value).longValue();
	}

	@Test
	void startsMatchAndTournament() {
		var b = bracket(4);
		long matchId = b.matchId(1, 0);
		b.tournament().body("status", equalTo("SCHEDULED"));

		b.post(matchId, "start")
			.statusCode(200)
			.body("status", equalTo("IN_PROGRESS"))
			.body("durationSeconds", equalTo(300))
			.body("timerRunningSince", notNullValue());
		b.tournament().body("status", equalTo("IN_PROGRESS"));

		b.post(matchId, "start")
			.statusCode(409)
			.body("message", equalTo("Match %d has already started.".formatted(matchId)));

		// Several matches may be in progress at once
		b.post(b.matchId(1, 1), "start").statusCode(200);
	}

	@Test
	void startRequiresBothTeams() {
		var b = bracket(4);
		long finalId = b.matchId(2, 0);

		b.post(finalId, "start")
			.statusCode(409)
			.body("message", equalTo("Match %d doesn't have both teams defined yet.".formatted(finalId)));

		// A bye is already finished
		var withBye = bracket(3);
		var bye = List.of(withBye.match(1, 0), withBye.match(1, 1)).stream()
			.filter(m -> "BYE".equals(m.get("resultType"))).findFirst().orElseThrow();
		withBye.post(id(bye, "id"), "start").statusCode(409);
	}

	@Test
	void setsAbsoluteScore() {
		var b = bracket(2);
		long matchId = b.matchId(1, 0);

		b.setScore(matchId, 1, 0).statusCode(409)
			.body("message", equalTo("Match %d is not in progress.".formatted(matchId)));

		b.post(matchId, "start").statusCode(200);
		b.setScore(matchId, 3, 2).statusCode(200)
			.body("team1Score", equalTo(3))
			.body("team2Score", equalTo(2))
			.body("status", equalTo("IN_PROGRESS"));

		b.setScore(matchId, -1, 0).statusCode(400);
		asOwner().contentType(ContentType.JSON).body("{\"team1Score\": 1}")
			.patch(MATCH + "/score", b.tournamentId(), matchId)
			.then().statusCode(400);
	}

	@Test
	void incrementsScore() {
		var b = bracket(2);
		var match = b.match(1, 0);
		long matchId = id(match, "id");
		long team1 = id(match, "team1Id");
		long team2 = id(match, "team2Id");

		b.increment(matchId, team1, 1).statusCode(409);

		b.post(matchId, "start").statusCode(200);
		b.increment(matchId, team1, 2).statusCode(200).body("team1Score", equalTo(2));
		b.increment(matchId, team1, -1).statusCode(200).body("team1Score", equalTo(1));
		b.increment(matchId, team2, 1).statusCode(200).body("team2Score", equalTo(1));

		b.increment(matchId, team2, -2)
			.statusCode(409)
			.body("message", equalTo("The score of match %d can't go below zero.".formatted(matchId)));

		b.increment(matchId, 999999, 1)
			.statusCode(400)
			.body("message", equalTo("Team 999999 is not playing match %d.".formatted(matchId)));
	}

	@Test
	void concurrentIncrementsAreAllApplied() {
		var b = bracket(2);
		var match = b.match(1, 0);
		long matchId = id(match, "id");
		long team1 = id(match, "team1Id");
		b.post(matchId, "start").statusCode(200);

		var statuses = IntStream.range(0, 10)
			.mapToObj(i -> CompletableFuture.supplyAsync(() -> b.increment(matchId, team1, 1).extract().statusCode()))
			.toList().stream().map(CompletableFuture::join).toList();

		assertThat(statuses, everyItem(equalTo(200)));
		b.get(matchId).body("team1Score", equalTo(10));
	}

	@Test
	void finishByScoreAdvancesTheWinner() {
		var b = bracket(4);
		var semi = b.match(1, 1);
		long semiId = id(semi, "id");
		long team2 = id(semi, "team2Id");

		b.post(semiId, "finish").statusCode(409);

		b.post(semiId, "start").statusCode(200);
		b.setScore(semiId, 1, 4).statusCode(200);
		b.post(semiId, "finish")
			.statusCode(200)
			.body("status", equalTo("FINISHED"))
			.body("winnerId", equalTo((int) team2))
			.body("resultType", equalTo("SCORE"))
			.body("timerRunningSince", nullValue());

		// Position 1 feeds side 2 of the final
		b.get(b.matchId(2, 0))
			.body("team1Id", nullValue())
			.body("team2Id", equalTo((int) team2));

		b.setScore(semiId, 5, 4).statusCode(409);
		b.post(semiId, "finish").statusCode(409);
	}

	@Test
	void finalFinishesTheTournament() {
		var b = bracket(2);
		long finalId = b.matchId(1, 0);
		long team1 = id(b.match(1, 0), "team1Id");

		b.play(finalId, 2, 0);

		b.get(finalId).body("winnerId", equalTo((int) team1));
		b.tournament().body("status", equalTo("FINISHED"));
	}

	@Test
	void tieGoesToSuddenDeathInAutomaticMode() {
		var b = bracket(2);
		var match = b.match(1, 0);
		long matchId = id(match, "id");
		long team2 = id(match, "team2Id");
		b.post(matchId, "start").statusCode(200);
		b.setScore(matchId, 2, 2).statusCode(200);

		b.post(matchId, "finish")
			.statusCode(200)
			.body("status", equalTo("IN_PROGRESS"))
			.body("overtime", equalTo(true))
			.body("winnerId", nullValue());

		// The first change that breaks the tie ends the match
		b.increment(matchId, team2, 1)
			.statusCode(200)
			.body("status", equalTo("FINISHED"))
			.body("winnerId", equalTo((int) team2))
			.body("resultType", equalTo("SCORE"))
			.body("team2Score", equalTo(3))
			.body("overtime", equalTo(true));
		b.tournament().body("status", equalTo("FINISHED"));
	}

	@Test
	void absoluteScoreAlsoEndsSuddenDeath() {
		var b = bracket(2);
		var match = b.match(1, 0);
		long matchId = id(match, "id");
		long team1 = id(match, "team1Id");
		b.post(matchId, "start").statusCode(200);
		b.post(matchId, "finish").statusCode(200).body("overtime", equalTo(true));

		// A change that keeps the tie doesn't end it
		b.setScore(matchId, 1, 1).statusCode(200).body("status", equalTo("IN_PROGRESS"));
		b.setScore(matchId, 2, 1).statusCode(200)
			.body("status", equalTo("FINISHED"))
			.body("winnerId", equalTo((int) team1));
	}

	@Test
	void tieIsRefusedInManualMode() {
		var b = bracket(2, "\"tiebreakMode\": \"MANUAL\"");
		long matchId = b.matchId(1, 0);
		b.post(matchId, "start").statusCode(200);

		b.post(matchId, "finish")
			.statusCode(409)
			.body("message", equalTo(
				"Match %d is tied and the tournament breaks ties manually; adjust the score or declare the winner.".formatted(matchId)));
		b.get(matchId).body("status", equalTo("IN_PROGRESS")).body("overtime", equalTo(false));
	}

	@Test
	void declaredWinnerScoreFollowsRn11() {
		// Winner ahead: score kept
		var ahead = bracket(2);
		var match = ahead.match(1, 0);
		long matchId = id(match, "id");
		long team1 = id(match, "team1Id");
		ahead.post(matchId, "start").statusCode(200);
		ahead.setScore(matchId, 4, 2).statusCode(200);
		ahead.declareWinner(matchId, team1).statusCode(200)
			.body("status", equalTo("FINISHED"))
			.body("resultType", equalTo("MANUAL"))
			.body("winnerId", equalTo((int) team1))
			.body("team1Score", equalTo(4)).body("team2Score", equalTo(2));

		// Tied, even on a match that never started: the winner gets one more point
		var tied = bracket(2);
		match = tied.match(1, 0);
		long team2 = id(match, "team2Id");
		tied.declareWinner(id(match, "id"), team2).statusCode(200)
			.body("winnerId", equalTo((int) team2))
			.body("team1Score", equalTo(0)).body("team2Score", equalTo(1));
		tied.tournament().body("status", equalTo("FINISHED"));

		// Winner behind: the tournament's forfeit score
		var behind = bracket(2, "\"forfeitWinnerScore\": 5, \"forfeitLoserScore\": 1");
		match = behind.match(1, 0);
		matchId = id(match, "id");
		team2 = id(match, "team2Id");
		behind.post(matchId, "start").statusCode(200);
		behind.setScore(matchId, 3, 0).statusCode(200);
		behind.declareWinner(matchId, team2).statusCode(200)
			.body("team1Score", equalTo(1)).body("team2Score", equalTo(5));
	}

	@Test
	void disqualificationScoreFollowsRn11() {
		// The opponent of the disqualified team wins; when ahead, the score is kept
		var ahead = bracket(2);
		var match = ahead.match(1, 0);
		long matchId = id(match, "id");
		long team1 = id(match, "team1Id");
		long team2 = id(match, "team2Id");
		ahead.post(matchId, "start").statusCode(200);
		ahead.setScore(matchId, 0, 2).statusCode(200);
		ahead.disqualify(matchId, team1).statusCode(200)
			.body("status", equalTo("FINISHED"))
			.body("resultType", equalTo("DISQUALIFICATION"))
			.body("winnerId", equalTo((int) team2))
			.body("team1Score", equalTo(0)).body("team2Score", equalTo(2));

		// Tied, on a match that never started (no-show): forfeit score
		var noShow = bracket(2);
		match = noShow.match(1, 0);
		team1 = id(match, "team1Id");
		noShow.disqualify(id(match, "id"), id(match, "team2Id")).statusCode(200)
			.body("winnerId", equalTo((int) team1))
			.body("team1Score", equalTo(3)).body("team2Score", equalTo(0));

		// Behind: forfeit score
		var behind = bracket(2);
		match = behind.match(1, 0);
		matchId = id(match, "id");
		behind.post(matchId, "start").statusCode(200);
		behind.setScore(matchId, 4, 1).statusCode(200);
		behind.disqualify(matchId, id(match, "team1Id")).statusCode(200)
			.body("team1Score", equalTo(0)).body("team2Score", equalTo(3));
	}

	@Test
	void ownerDecisionsRequireAnUndecidedMatchWithBothTeams() {
		var b = bracket(4);
		var semi = b.match(1, 0);
		long semiId = id(semi, "id");
		long team1 = id(semi, "team1Id");
		long finalId = b.matchId(2, 0);

		b.declareWinner(finalId, team1).statusCode(409);
		b.disqualify(finalId, team1).statusCode(409);

		b.declareWinner(semiId, 999999).statusCode(400);
		b.disqualify(semiId, id(b.match(1, 1), "team1Id")).statusCode(400);

		b.declareWinner(semiId, team1).statusCode(200);
		b.declareWinner(semiId, team1).statusCode(409)
			.body("message", equalTo("Match %d is already finished.".formatted(semiId)));
		b.disqualify(semiId, team1).statusCode(409);

		asOwner().contentType(ContentType.JSON).body("{}")
			.post(MATCH + "/winner", b.tournamentId(), semiId)
			.then().statusCode(400);
	}

	@Test
	void advancesThroughTheBracketToTheChampion() {
		var b = bracket(4);
		var semi1 = b.match(1, 0);
		var semi2 = b.match(1, 1);
		long winner1 = id(semi1, "team2Id");
		long winner2 = id(semi2, "team1Id");

		b.play(id(semi1, "id"), 0, 1);
		b.disqualify(id(semi2, "id"), id(semi2, "team2Id")).statusCode(200);
		b.tournament().body("status", equalTo("IN_PROGRESS"));

		var finalMatch = b.match(2, 0);
		assertThat(id(finalMatch, "team1Id"), equalTo(winner1));
		assertThat(id(finalMatch, "team2Id"), equalTo(winner2));

		b.play(id(finalMatch, "id"), 0, 2);
		b.get(id(finalMatch, "id")).body("winnerId", equalTo((int) winner2));
		b.tournament().body("status", equalTo("FINISHED"));
	}

	@Test
	void byeWinnerAdvancesToPlayableMatch() {
		var b = bracket(3);
		var playing = List.of(b.match(1, 0), b.match(1, 1)).stream()
			.filter(m -> m.get("resultType") == null).findFirst().orElseThrow();

		b.play(id(playing, "id"), 1, 0);

		var finalMatch = b.match(2, 0);
		assertThat(id(finalMatch, "team1Id") != null && id(finalMatch, "team2Id") != null, equalTo(true));
		b.post(id(finalMatch, "id"), "start").statusCode(200);
	}

	@Test
	void correctsResultAndReplacesTheWinnerInTheNextMatch() {
		var b = bracket(4);
		var semi = b.match(1, 0);
		long semiId = id(semi, "id");
		long team1 = id(semi, "team1Id");
		long team2 = id(semi, "team2Id");
		b.disqualify(semiId, team2).statusCode(200);
		b.get(b.matchId(2, 0)).body("team1Id", equalTo((int) team1));

		b.correct(semiId, team2, 1, 2)
			.statusCode(200)
			.body("winnerId", equalTo((int) team2))
			.body("resultType", equalTo("MANUAL"))
			.body("team1Score", equalTo(1)).body("team2Score", equalTo(2));
		b.get(b.matchId(2, 0)).body("team1Id", equalTo((int) team2));

		// Only the score may change too
		b.correct(semiId, team2, 0, 5).statusCode(200).body("team2Score", equalTo(5));
	}

	@Test
	void rejectsInvalidCorrections() {
		var b = bracket(4);
		var semi = b.match(1, 0);
		long semiId = id(semi, "id");
		long team1 = id(semi, "team1Id");
		long team2 = id(semi, "team2Id");

		b.correct(semiId, team1, 1, 0).statusCode(409)
			.body("message", equalTo("Match %d is not finished.".formatted(semiId)));

		b.play(semiId, 2, 1);

		b.correct(semiId, team1, 1, 1).statusCode(400)
			.body("message", equalTo("The winner must have more points than the opponent."));
		b.correct(semiId, team2, 3, 1).statusCode(400);
		b.correct(semiId, 999999, 3, 1).statusCode(400);
		asOwner().contentType(ContentType.JSON).body("{\"winnerId\": %d, \"team1Score\": -1, \"team2Score\": 0}".formatted(team1))
			.put(MATCH + "/result", b.tournamentId(), semiId)
			.then().statusCode(400);

		// Nothing changed
		b.get(semiId).body("winnerId", equalTo((int) team1)).body("team1Score", equalTo(2)).body("resultType", equalTo("SCORE"));

		// Locked once the next match starts
		b.play(b.matchId(1, 1), 0, 1);
		b.post(b.matchId(2, 0), "start").statusCode(200);
		b.correct(semiId, team2, 1, 2).statusCode(409)
			.body("message", equalTo(
				"The result of match %d can't be corrected because the next match has already started.".formatted(semiId)));
	}

	@Test
	void byeCannotBeCorrected() {
		var b = bracket(3);
		var bye = List.of(b.match(1, 0), b.match(1, 1)).stream()
			.filter(m -> "BYE".equals(m.get("resultType"))).findFirst().orElseThrow();

		b.correct(id(bye, "id"), id(bye, "winnerId"), 1, 0).statusCode(409)
			.body("message", equalTo("Match %d is a bye and its result can't be corrected.".formatted(id(bye, "id"))));
	}

	@Test
	void correctingTheFinalUpdatesTheChampion() {
		var b = bracket(2);
		var match = b.match(1, 0);
		long matchId = id(match, "id");
		long team2 = id(match, "team2Id");
		b.play(matchId, 3, 1);

		b.correct(matchId, team2, 1, 3).statusCode(200).body("winnerId", equalTo((int) team2));
		b.tournament().body("status", equalTo("FINISHED"));
	}

	@Test
	void teamPlayingCannotBeEditedUntilTheMatchEnds() {
		var b = bracket(2);
		var match = b.match(1, 0);
		long matchId = id(match, "id");
		long team1 = id(match, "team1Id");
		var team = "/api/tournaments/{id}/teams/{teamId}";
		b.post(matchId, "start").statusCode(200);

		asOwner().contentType(ContentType.JSON).body("{\"name\": \"Novo\"}")
			.put(team, b.tournamentId(), team1).then().statusCode(409);

		b.declareWinner(matchId, team1).statusCode(200);
		asOwner().contentType(ContentType.JSON).body("{\"name\": \"Novo\"}")
			.put(team, b.tournamentId(), team1).then().statusCode(200);
	}

	@Test
	void coOwnerControlsMatches() {
		var b = bracket(2);
		long matchId = b.matchId(1, 0);
		var coOwner = TestUsers.newUser();
		asOwner().contentType(ContentType.JSON).body("{\"email\": \"%s\"}".formatted(coOwner.email()))
			.post("/api/tournaments/{id}/co-owners", b.tournamentId()).then().statusCode(201);

		given().auth().oauth2(coOwner.token())
			.post(MATCH + "/start", b.tournamentId(), matchId)
			.then().statusCode(200);
	}

	@Test
	void onlyOwnersControlMatches() {
		var b = bracket(2);
		var match = b.match(1, 0);
		long matchId = id(match, "id");
		var stranger = TestUsers.newToken();

		given().post(MATCH + "/start", b.tournamentId(), matchId).then().statusCode(401);
		given().auth().oauth2(stranger).post(MATCH + "/start", b.tournamentId(), matchId).then().statusCode(403);

		b.post(matchId, "start").statusCode(200);
		given().auth().oauth2(stranger).contentType(ContentType.JSON).body("{\"team1Score\": 1, \"team2Score\": 0}")
			.patch(MATCH + "/score", b.tournamentId(), matchId).then().statusCode(403);
		given().auth().oauth2(stranger).contentType(ContentType.JSON).body("{\"teamId\": %d}".formatted(id(match, "team1Id")))
			.post(MATCH + "/winner", b.tournamentId(), matchId).then().statusCode(403);
		given().auth().oauth2(stranger)
			.post(MATCH + "/finish", b.tournamentId(), matchId).then().statusCode(403);

		b.get(matchId).body("status", equalTo("IN_PROGRESS")).body("team1Score", equalTo(0));
	}

	@Test
	void matchOfPrivateTournamentIsHiddenFromStrangers() {
		long tournamentId = asOwner().contentType(ContentType.JSON)
			.body("{\"name\": \"Copa\", \"description\": \"d\", \"visibility\": \"PRIVATE\", \"teamCountLimit\": 2}")
			.post("/api/tournaments").then().statusCode(201).extract().jsonPath().getLong("id");
		for (var name : List.of("Alfa", "Beta")) {
			asOwner().contentType(ContentType.JSON).body("{\"name\": \"%s\"}".formatted(name))
				.post("/api/tournaments/{id}/teams", tournamentId).then().statusCode(201);
		}
		long matchId = asOwner().post("/api/tournaments/{id}/bracket", tournamentId)
			.then().statusCode(201).extract().jsonPath().getLong("[0].id");

		given().auth().oauth2(TestUsers.newToken())
			.post(MATCH + "/start", tournamentId, matchId).then().statusCode(404);
	}

	@Test
	void matchFromAnotherTournamentIsNotFound() {
		var b = bracket(2);
		var other = bracket(2);

		b.post(other.matchId(1, 0), "start").statusCode(404);
		other.get(other.matchId(1, 0)).body("status", equalTo("SCHEDULED"));
	}
}
