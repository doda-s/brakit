package com.brakit.match.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.brakit.match.model.MatchStatus;
import com.brakit.match.repository.MatchRepository;
import com.brakit.support.TestUsers;
import com.brakit.support.TestUsers.TestUser;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;

@QuarkusTest
class BracketResourceTest {

	private static final String BRACKET = "/api/tournaments/{id}/bracket";
	private static final String MATCHES = "/api/tournaments/{id}/matches";
	private static final String MATCH = MATCHES + "/{matchId}";
	private static final String TEAMS = "/api/tournaments/{id}/teams";
	private static final String TEAM = TEAMS + "/{teamId}";

	@Inject MatchRepository matchRepository;

	private static TestUser owner;

	// One owner per test class; its token is reused for every owner request
	private static RequestSpecification asOwner() {
		if (owner == null) {
			owner = TestUsers.newUser();
		}
		return given().auth().oauth2(owner.token());
	}

	private long createTournament(String visibility, int teamCountLimit) {
		return asOwner()
			.contentType(ContentType.JSON)
			.body("""
				{"name": "Copa", "description": "d", "visibility": "%s", "teamCountLimit": %d}
				""".formatted(visibility, teamCountLimit))
		.when()
			.post("/api/tournaments")
		.then()
			.statusCode(201)
			.extract().jsonPath().getLong("id");
	}

	private long createTeam(long tournamentId, String name) {
		return asOwner()
			.contentType(ContentType.JSON)
			.body("{\"name\": \"%s\"}".formatted(name))
		.when()
			.post(TEAMS, tournamentId)
		.then()
			.statusCode(201)
			.extract().jsonPath().getLong("id");
	}

	// A tournament with the given number of teams, named "Time 0", "Time 1"...
	private long createTournamentWithTeams(String visibility, int teamCount) {
		long tournamentId = createTournament(visibility, Math.max(teamCount, 2));
		for (int i = 0; i < teamCount; i++) {
			createTeam(tournamentId, "Time " + i);
		}
		return tournamentId;
	}

	private List<Map<String, Object>> generateBracket(long tournamentId) {
		return asOwner()
		.when()
			.post(BRACKET, tournamentId)
		.then()
			.statusCode(201)
			.extract().jsonPath().getList("$");
	}

	private List<Map<String, Object>> listMatches(long tournamentId) {
		return asOwner()
		.when()
			.get(MATCHES, tournamentId)
		.then()
			.statusCode(200)
			.extract().jsonPath().getList("$");
	}

	private static Long id(Map<String, Object> match, String field) {
		var value = match.get(field);
		return value == null ? null : ((Number) value).longValue();
	}

	private static int number(Map<String, Object> match, String field) {
		return ((Number) match.get(field)).intValue();
	}

	// Simulates a match start, which only exists from phase 4 on
	private void markInProgress(long matchId) {
		QuarkusTransaction.requiringNew().run(() ->
			matchRepository.update("status = ?1 where id = ?2", MatchStatus.IN_PROGRESS, matchId));
	}

	@ParameterizedTest
	@ValueSource(ints = {2, 3, 5, 8})
	void generatesSingleEliminationBracket(int teamCount) {
		long tournamentId = createTournamentWithTeams("PUBLIC", teamCount);
		var teamIds = given().get(TEAMS, tournamentId).then().extract().jsonPath().getList("id", Long.class);
		int size = Integer.highestOneBit(teamCount - 1) << 1;
		int roundCount = Integer.numberOfTrailingZeros(size);

		var generated = generateBracket(tournamentId);
		var matches = listMatches(tournamentId);
		// The generation response is the bracket as later listed
		assertThat(withoutServerTime(generated), equalTo(withoutServerTime(matches)));
		assertThat(matches, hasSize(size - 1));

		var byPlace = new HashMap<String, Map<String, Object>>();
		for (var m : matches) {
			assertThat(id(m, "tournamentId"), equalTo(tournamentId));
			byPlace.put(number(m, "round") + ":" + number(m, "position"), m);
		}
		for (int round = 1; round <= roundCount; round++) {
			for (int position = 0; position < size >> round; position++) {
				assertThat("match " + round + ":" + position, byPlace.get(round + ":" + position), notNullValue());
			}
		}

		// Every team plays the first round exactly once, and each bye faces a real team
		var firstRound = matches.stream().filter(m -> number(m, "round") == 1).toList();
		var firstRoundTeams = new ArrayList<Long>();
		var byeWinners = new ArrayList<Map<String, Object>>();
		for (var m : firstRound) {
			var team1 = id(m, "team1Id");
			var team2 = id(m, "team2Id");
			assertThat("a match with two empty slots", team1 != null || team2 != null, equalTo(true));
			if (team1 != null) firstRoundTeams.add(team1);
			if (team2 != null) firstRoundTeams.add(team2);
			if (team1 == null || team2 == null) {
				var winner = team1 != null ? team1 : team2;
				assertThat(m.get("status"), equalTo("FINISHED"));
				assertThat(m.get("resultType"), equalTo("BYE"));
				assertThat(id(m, "winnerId"), equalTo(winner));
				byeWinners.add(m);
			} else {
				assertThat(m.get("status"), equalTo("SCHEDULED"));
				assertThat(m.get("winnerId"), nullValue());
				assertThat(m.get("team1Name"), notNullValue());
				assertThat(m.get("team2Name"), notNullValue());
			}
		}
		assertThat(firstRoundTeams, containsInAnyOrder(teamIds.toArray()));
		assertThat(byeWinners, hasSize(size - teamCount));

		// Later rounds hold only the teams advanced by byes, in the slot fed by their match
		var expected = new HashMap<String, Long>();
		for (var bye : byeWinners) {
			int position = number(bye, "position");
			var side = position % 2 == 0 ? "team1Id" : "team2Id";
			expected.put("2:" + position / 2 + ":" + side, id(bye, "winnerId"));
		}
		for (var m : matches.stream().filter(m -> number(m, "round") > 1).toList()) {
			var place = number(m, "round") + ":" + number(m, "position");
			assertThat(m.get("status"), equalTo("SCHEDULED"));
			assertThat(id(m, "team1Id"), equalTo(expected.get(place + ":team1Id")));
			assertThat(id(m, "team2Id"), equalTo(expected.get(place + ":team2Id")));
		}

		given()
			.when().get("/api/tournaments/{id}", tournamentId)
			.then().statusCode(200).body("status", equalTo("SCHEDULED"));
	}

	private static List<Map<String, Object>> withoutServerTime(List<Map<String, Object>> matches) {
		return matches.stream().map(m -> {
			var copy = new HashMap<>(m);
			copy.remove("serverTime");
			return (Map<String, Object>) copy;
		}).toList();
	}

	@Test
	void matchHasTheContractFields() {
		long tournamentId = createTournamentWithTeams("PUBLIC", 2);
		long matchId = id(generateBracket(tournamentId).getFirst(), "id");

		given()
		.when()
			.get(MATCH, tournamentId, matchId)
		.then()
			.statusCode(200)
			.body("id", equalTo((int) matchId))
			.body("round", equalTo(1))
			.body("position", equalTo(0))
			.body("team1Name", notNullValue())
			.body("team2Name", notNullValue())
			.body("team1Score", equalTo(0))
			.body("team2Score", equalTo(0))
			.body("status", equalTo("SCHEDULED"))
			.body("overtime", equalTo(false))
			.body("winnerId", nullValue())
			.body("resultType", nullValue())
			.body("durationSeconds", nullValue())
			.body("timerElapsedMs", equalTo(0))
			.body("timerRunningSince", nullValue())
			.body("serverTime", notNullValue());
	}

	@Test
	void listIsEmptyWithoutBracket() {
		long tournamentId = createTournamentWithTeams("PUBLIC", 3);

		given()
			.when().get(MATCHES, tournamentId)
			.then().statusCode(200).body("$", empty());
	}

	@Test
	void rejectsBracketWithFewerThanTwoTeams() {
		long empty = createTournament("PUBLIC", 4);
		asOwner()
			.when().post(BRACKET, empty)
			.then()
			.statusCode(409)
			.body("message", equalTo("A bracket needs at least 2 teams, but the tournament has 0."));

		long single = createTournamentWithTeams("PUBLIC", 1);
		asOwner()
			.when().post(BRACKET, single)
			.then()
			.statusCode(409)
			.body("message", equalTo("A bracket needs at least 2 teams, but the tournament has 1."));
	}

	@Test
	void rejectsSecondBracket() {
		long tournamentId = createTournamentWithTeams("PUBLIC", 4);
		generateBracket(tournamentId);

		asOwner()
			.when().post(BRACKET, tournamentId)
			.then()
			.statusCode(409)
			.body("message", equalTo("Tournament %d already has a bracket; reset it to generate a new one.".formatted(tournamentId)));

		assertThat(listMatches(tournamentId), hasSize(3));
	}

	@Test
	void resetDeletesMatchesAndAllowsChanges() {
		long tournamentId = createTournament("PUBLIC", 4);
		for (var name : List.of("Alfa", "Beta", "Gama")) {
			createTeam(tournamentId, name);
		}
		generateBracket(tournamentId);

		asOwner()
			.when().delete(BRACKET, tournamentId)
			.then().statusCode(204);

		assertThat(listMatches(tournamentId), empty());
		given()
			.when().get("/api/tournaments/{id}", tournamentId)
			.then().body("status", equalTo("SCHEDULED"));

		// Teams and locked settings can change again, and a new bracket can be generated
		createTeam(tournamentId, "Novo");
		asOwner()
			.contentType(ContentType.JSON)
			.body("{\"pointsPerWin\": 2}")
		.when()
			.put("/api/tournaments/{id}", tournamentId)
		.then()
			.statusCode(200);
		assertThat(generateBracket(tournamentId), hasSize(3));
	}

	@Test
	void resetWithoutBracketIsRejected() {
		long tournamentId = createTournamentWithTeams("PUBLIC", 2);

		asOwner()
			.when().delete(BRACKET, tournamentId)
			.then()
			.statusCode(409)
			.body("message", equalTo("Tournament %d has no bracket.".formatted(tournamentId)));
	}

	@Test
	void bracketFreezesTheTeams() {
		long tournamentId = createTournamentWithTeams("PUBLIC", 3);
		long teamId = given().get(TEAMS, tournamentId).then().extract().jsonPath().getLong("[0].id");
		generateBracket(tournamentId);

		asOwner()
			.contentType(ContentType.JSON)
			.body("{\"name\": \"Atrasado\"}")
		.when()
			.post(TEAMS, tournamentId)
		.then()
			.statusCode(409)
			.body("message", equalTo("Can't add or remove teams after the bracket is generated; reset the bracket first."));

		asOwner()
			.when().delete(TEAM, tournamentId, teamId)
			.then().statusCode(409);

		given()
			.when().get(TEAMS, tournamentId)
			.then().body("size()", equalTo(3));
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"{\"teamCountLimit\": 16}",
		"{\"pointsPerWin\": 2}",
		"{\"forfeitWinnerScore\": 5}",
		"{\"forfeitLoserScore\": 1}",
		"{\"tiebreakMode\": \"MANUAL\"}"
	})
	void bracketFreezesSettingsThatAffectResults(String body) {
		long tournamentId = createTournamentWithTeams("PUBLIC", 2);
		generateBracket(tournamentId);

		asOwner()
			.contentType(ContentType.JSON)
			.body(body)
		.when()
			.put("/api/tournaments/{id}", tournamentId)
		.then()
			.statusCode(409)
			.body("message", equalTo("Can't change the team count limit, format, points per win, forfeit score or tiebreak mode after the bracket is generated; reset the bracket first."));
	}

	@Test
	void bracketKeepsOtherSettingsEditable() {
		long tournamentId = createTournamentWithTeams("PUBLIC", 2);
		generateBracket(tournamentId);

		// Locked fields resent with their current value, as a form would, are accepted
		asOwner()
			.contentType(ContentType.JSON)
			.body("""
				{"name": "Final", "description": "Nova", "visibility": "PRIVATE", "matchDurationSeconds": 600,
				 "teamCountLimit": 2, "format": "SINGLE_ELIMINATION", "pointsPerWin": 3,
				 "forfeitWinnerScore": 3, "forfeitLoserScore": 0, "tiebreakMode": "AUTOMATIC"}
				""")
		.when()
			.put("/api/tournaments/{id}", tournamentId)
		.then()
			.statusCode(200)
			.body("name", equalTo("Final"))
			.body("visibility", equalTo("PRIVATE"))
			.body("matchDurationSeconds", equalTo(600));
	}

	@Test
	void teamInMatchInProgressCannotBeEdited() {
		long tournamentId = createTournamentWithTeams("PUBLIC", 3);
		var matches = generateBracket(tournamentId);
		var playing = matches.stream()
			.filter(m -> number(m, "round") == 1 && "SCHEDULED".equals(m.get("status")))
			.findFirst().orElseThrow();
		var bye = matches.stream().filter(m -> "BYE".equals(m.get("resultType"))).findFirst().orElseThrow();
		long playingTeam = id(playing, "team1Id");
		long idleTeam = id(bye, "winnerId");
		markInProgress(id(playing, "id"));

		asOwner()
			.contentType(ContentType.JSON)
			.body("{\"name\": \"Renomeado\"}")
		.when()
			.put(TEAM, tournamentId, playingTeam)
		.then()
			.statusCode(409)
			.body("message", equalTo("Team %d is playing a match in progress and can't be edited until it ends.".formatted(playingTeam)));

		asOwner()
			.contentType(ContentType.JSON)
			.body("{\"name\": \"Fulano\"}")
		.when()
			.post(TEAM + "/members", tournamentId, playingTeam)
		.then()
			.statusCode(409);

		// Teams not in a match in progress stay editable, even with the bracket in place
		asOwner()
			.contentType(ContentType.JSON)
			.body("{\"name\": \"Renomeado\"}")
		.when()
			.put(TEAM, tournamentId, idleTeam)
		.then()
			.statusCode(200);

		asOwner()
			.contentType(ContentType.JSON)
			.body("{\"name\": \"Fulano\"}")
		.when()
			.post(TEAM + "/members", tournamentId, idleTeam)
		.then()
			.statusCode(201);

		// The new name shows in the bracket
		given()
			.when().get(MATCH, tournamentId, id(bye, "id"))
			.then().body("winnerId", equalTo((int) idleTeam))
			.body(Objects.equals(id(bye, "team1Id"), idleTeam) ? "team1Name" : "team2Name", equalTo("Renomeado"));
	}

	@Test
	void coOwnerManagesTheBracket() {
		long tournamentId = createTournamentWithTeams("PUBLIC", 2);
		var coOwner = TestUsers.newUser();
		asOwner()
			.contentType(ContentType.JSON)
			.body("{\"email\": \"%s\"}".formatted(coOwner.email()))
		.when()
			.post("/api/tournaments/{id}/co-owners", tournamentId)
		.then()
			.statusCode(201);

		given().auth().oauth2(coOwner.token())
			.when().post(BRACKET, tournamentId)
			.then().statusCode(201);

		given().auth().oauth2(coOwner.token())
			.when().delete(BRACKET, tournamentId)
			.then().statusCode(204);
	}

	@Test
	void onlyOwnersManageTheBracket() {
		long tournamentId = createTournamentWithTeams("PUBLIC", 2);
		var stranger = TestUsers.newToken();

		given()
			.when().post(BRACKET, tournamentId)
			.then().statusCode(401);

		given().auth().oauth2(stranger)
			.when().post(BRACKET, tournamentId)
			.then().statusCode(403);

		generateBracket(tournamentId);

		given().auth().oauth2(stranger)
			.when().delete(BRACKET, tournamentId)
			.then().statusCode(403);

		given()
			.when().delete(BRACKET, tournamentId)
			.then().statusCode(401);

		// Reads stay public
		given()
			.when().get(MATCHES, tournamentId)
			.then().statusCode(200).body("$", hasSize(1));
	}

	@Test
	void matchesOfPrivateTournamentAreHiddenFromEveryoneButOwners() {
		long tournamentId = createTournamentWithTeams("PRIVATE", 2);
		long matchId = id(generateBracket(tournamentId).getFirst(), "id");
		var stranger = TestUsers.newToken();

		asOwner()
			.when().get(MATCH, tournamentId, matchId)
			.then().statusCode(200);

		given()
			.when().get(MATCHES, tournamentId)
			.then().statusCode(404);

		given().auth().oauth2(stranger)
			.when().get(MATCH, tournamentId, matchId)
			.then().statusCode(404);

		given().auth().oauth2(stranger)
			.when().post(BRACKET, tournamentId)
			.then().statusCode(404);
	}

	@Test
	void matchFromAnotherTournamentIsNotFound() {
		long tournamentId = createTournamentWithTeams("PUBLIC", 2);
		long otherId = createTournamentWithTeams("PUBLIC", 2);
		long otherMatch = id(generateBracket(otherId).getFirst(), "id");

		given()
			.when().get(MATCH, tournamentId, otherMatch)
			.then()
			.statusCode(404)
			.body("message", equalTo("No match with id %d was found.".formatted(otherMatch)));

		given()
			.when().get(MATCH, tournamentId, 999999)
			.then().statusCode(404);

		given()
			.when().get(MATCHES, 999999)
			.then().statusCode(404);
	}

	@Test
	void deletingTournamentDeletesItsBracket() {
		long tournamentId = createTournamentWithTeams("PUBLIC", 5);
		var matchIds = generateBracket(tournamentId).stream().map(m -> id(m, "id")).toList();

		asOwner()
			.when().delete("/api/tournaments/{id}", tournamentId)
			.then().statusCode(204);

		assertThat(matchIds.stream()
			.map(id -> QuarkusTransaction.requiringNew().call(() -> matchRepository.findById(id)))
			.toList(), everyItem(nullValue()));
	}
}
