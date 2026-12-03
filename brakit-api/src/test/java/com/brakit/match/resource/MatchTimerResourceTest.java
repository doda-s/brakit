package com.brakit.match.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import org.junit.jupiter.api.Test;

import com.brakit.support.TestUsers;
import com.brakit.support.TestUsers.TestUser;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;

@QuarkusTest
class MatchTimerResourceTest {

	private static final String MATCH = "/api/tournaments/{id}/matches/{matchId}";

	private static TestUser owner;

	// One owner per test class; its token is reused for every owner request
	private static RequestSpecification asOwner() {
		if (owner == null) {
			owner = TestUsers.newUser();
		}
		return given().auth().oauth2(owner.token());
	}

	// A tournament with a generated bracket; extraSettings is merged into the creation body
	private static long tournamentWithBracket(int teamCount, String extraSettings) {
		long tournamentId = asOwner()
			.contentType(ContentType.JSON)
			.body("""
				{"name": "Copa", "description": "d", "visibility": "PUBLIC", "teamCountLimit": %d%s}
				""".formatted(teamCount, extraSettings.isEmpty() ? "" : ", " + extraSettings))
			.post("/api/tournaments").then().statusCode(201).extract().jsonPath().getLong("id");
		for (int i = 0; i < teamCount; i++) {
			asOwner().contentType(ContentType.JSON).body("{\"name\": \"Time %d\"}".formatted(i))
				.post("/api/tournaments/{id}/teams", tournamentId).then().statusCode(201);
		}
		asOwner().post("/api/tournaments/{id}/bracket", tournamentId).then().statusCode(201);
		return tournamentId;
	}

	private static long firstMatchId(long tournamentId, int position) {
		return given().get("/api/tournaments/{id}/matches", tournamentId)
			.then().extract().jsonPath().getLong("find { it.round == 1 && it.position == %d }.id".formatted(position));
	}

	private static ValidatableResponse action(long tournamentId, long matchId, String action) {
		return asOwner().post(MATCH + "/" + action, tournamentId, matchId).then();
	}

	private static JsonPath get(long tournamentId, long matchId) {
		return given().get(MATCH, tournamentId, matchId).then().statusCode(200).extract().jsonPath();
	}

	@Test
	void startCopiesTheTournamentDurationAndRunsTheTimer() {
		long tournamentId = tournamentWithBracket(2, "\"matchDurationSeconds\": 120");
		long matchId = firstMatchId(tournamentId, 0);

		action(tournamentId, matchId, "start")
			.statusCode(200)
			.body("durationSeconds", equalTo(120))
			.body("timerElapsedMs", equalTo(0))
			.body("timerRunningSince", notNullValue())
			.body("serverTime", notNullValue());
	}

	@Test
	void durationChangeOnlyAffectsMatchesNotStarted() {
		long tournamentId = tournamentWithBracket(4, "");
		long started = firstMatchId(tournamentId, 0);
		long notStarted = firstMatchId(tournamentId, 1);
		action(tournamentId, started, "start").statusCode(200);

		// Still editable with the bracket in place (RN05)
		asOwner().contentType(ContentType.JSON).body("{\"matchDurationSeconds\": 600}")
			.put("/api/tournaments/{id}", tournamentId).then().statusCode(200);

		assertThat(get(tournamentId, started).getInt("durationSeconds"), equalTo(300));
		action(tournamentId, notStarted, "start").statusCode(200).body("durationSeconds", equalTo(600));
	}

	@Test
	void pauseAndResumeAccumulateTheElapsedTime() throws InterruptedException {
		long tournamentId = tournamentWithBracket(2, "");
		long matchId = firstMatchId(tournamentId, 0);
		action(tournamentId, matchId, "start").statusCode(200);

		Thread.sleep(150);
		long firstRun = action(tournamentId, matchId, "timer/pause")
			.statusCode(200)
			.body("status", equalTo("IN_PROGRESS"))
			.body("timerRunningSince", nullValue())
			.extract().jsonPath().getLong("timerElapsedMs");
		assertThat(firstRun, greaterThanOrEqualTo(150L));

		// Paused time doesn't count
		Thread.sleep(150);
		assertThat(get(tournamentId, matchId).getLong("timerElapsedMs"), equalTo(firstRun));

		action(tournamentId, matchId, "timer/resume")
			.statusCode(200)
			.body("timerRunningSince", notNullValue())
			.body("timerElapsedMs", equalTo((int) firstRun));

		Thread.sleep(150);
		long total = action(tournamentId, matchId, "timer/pause").statusCode(200)
			.extract().jsonPath().getLong("timerElapsedMs");
		assertThat(total, greaterThanOrEqualTo(firstRun + 150));
	}

	@Test
	void rejectsInvalidTimerTransitions() {
		long tournamentId = tournamentWithBracket(2, "");
		long matchId = firstMatchId(tournamentId, 0);

		action(tournamentId, matchId, "timer/pause").statusCode(409)
			.body("message", equalTo("Match %d is not in progress.".formatted(matchId)));
		action(tournamentId, matchId, "timer/resume").statusCode(409);

		action(tournamentId, matchId, "start").statusCode(200);
		action(tournamentId, matchId, "timer/resume").statusCode(409)
			.body("message", equalTo("The timer of match %d is already running.".formatted(matchId)));

		action(tournamentId, matchId, "timer/pause").statusCode(200);
		action(tournamentId, matchId, "timer/pause").statusCode(409)
			.body("message", equalTo("The timer of match %d is already paused.".formatted(matchId)));

		action(tournamentId, matchId, "timer/resume").statusCode(200);
		long teamId = get(tournamentId, matchId).getLong("team1Id");
		asOwner().contentType(ContentType.JSON).body("{\"teamId\": %d}".formatted(teamId))
			.post(MATCH + "/winner", tournamentId, matchId).then().statusCode(200);
		action(tournamentId, matchId, "timer/resume").statusCode(409);
		action(tournamentId, matchId, "timer/pause").statusCode(409);
	}

	@Test
	void finishFreezesTheTimer() throws InterruptedException {
		long tournamentId = tournamentWithBracket(2, "");
		long matchId = firstMatchId(tournamentId, 0);
		action(tournamentId, matchId, "start").statusCode(200);
		asOwner().contentType(ContentType.JSON).body("{\"team1Score\": 1, \"team2Score\": 0}")
			.patch(MATCH + "/score", tournamentId, matchId).then().statusCode(200);

		Thread.sleep(100);
		long elapsed = action(tournamentId, matchId, "finish")
			.statusCode(200)
			.body("status", equalTo("FINISHED"))
			.body("timerRunningSince", nullValue())
			.extract().jsonPath().getLong("timerElapsedMs");
		assertThat(elapsed, greaterThanOrEqualTo(100L));

		Thread.sleep(100);
		assertThat(get(tournamentId, matchId).getLong("timerElapsedMs"), equalTo(elapsed));
	}

	@Test
	void finishWhilePausedKeepsTheElapsedTime() throws InterruptedException {
		long tournamentId = tournamentWithBracket(2, "");
		long matchId = firstMatchId(tournamentId, 0);
		action(tournamentId, matchId, "start").statusCode(200);
		Thread.sleep(50);
		long paused = action(tournamentId, matchId, "timer/pause").statusCode(200)
			.extract().jsonPath().getLong("timerElapsedMs");

		Thread.sleep(100);
		long teamId = get(tournamentId, matchId).getLong("team2Id");
		asOwner().contentType(ContentType.JSON).body("{\"teamId\": %d}".formatted(teamId))
			.post(MATCH + "/disqualify", tournamentId, matchId)
			.then()
			.statusCode(200)
			.body("timerRunningSince", nullValue())
			.body("timerElapsedMs", equalTo((int) paused));
	}

	@Test
	void timerKeepsRunningInOvertime() {
		long tournamentId = tournamentWithBracket(2, "");
		long matchId = firstMatchId(tournamentId, 0);
		var runningSince = action(tournamentId, matchId, "start").statusCode(200)
			.extract().jsonPath().getString("timerRunningSince");

		action(tournamentId, matchId, "finish")
			.statusCode(200)
			.body("overtime", equalTo(true))
			.body("timerRunningSince", equalTo(runningSince));
	}

	@Test
	void timerKeepsRunningPastTheDuration() throws InterruptedException {
		long tournamentId = tournamentWithBracket(2, "\"matchDurationSeconds\": 1");
		long matchId = firstMatchId(tournamentId, 0);
		action(tournamentId, matchId, "start").statusCode(200);

		Thread.sleep(1100);
		var match = get(tournamentId, matchId);
		assertThat(match.getString("status"), equalTo("IN_PROGRESS"));
		assertThat(match.getString("timerRunningSince"), notNullValue());

		long elapsed = action(tournamentId, matchId, "timer/pause").statusCode(200)
			.extract().jsonPath().getLong("timerElapsedMs");
		assertThat(elapsed, greaterThan(1000L));
	}

	@Test
	void onlyOwnersControlTheTimer() {
		long tournamentId = tournamentWithBracket(2, "");
		long matchId = firstMatchId(tournamentId, 0);
		action(tournamentId, matchId, "start").statusCode(200);

		given().post(MATCH + "/timer/pause", tournamentId, matchId).then().statusCode(401);
		given().auth().oauth2(TestUsers.newToken())
			.post(MATCH + "/timer/pause", tournamentId, matchId).then().statusCode(403);

		assertThat(get(tournamentId, matchId).getString("timerRunningSince"), notNullValue());
	}
}
