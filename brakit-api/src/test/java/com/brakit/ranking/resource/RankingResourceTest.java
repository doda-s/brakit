package com.brakit.ranking.resource;

import static io.restassured.RestAssured.given;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.brakit.support.TestUsers;
import com.brakit.support.TestUsers.TestUser;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.specification.RequestSpecification;

@QuarkusTest
class RankingResourceTest {

	private static final String RANKING = "/api/tournaments/{id}/ranking";
	private static final String MATCH = "/api/tournaments/{id}/matches/{matchId}";

	private static TestUser owner;

	// One owner per test class; its token is reused for every owner request
	private static RequestSpecification asOwner() {
		if (owner == null) {
			owner = TestUsers.newUser();
		}
		return given().auth().oauth2(owner.token());
	}

	private long createTournament(String visibility, String extraSettings, List<String> teams) {
		long tournamentId = asOwner()
			.contentType(ContentType.JSON)
			.body("""
				{"name": "Copa", "description": "d", "visibility": "%s", "teamCountLimit": %d%s}
				""".formatted(visibility, Math.max(teams.size(), 2), extraSettings.isEmpty() ? "" : ", " + extraSettings))
			.post("/api/tournaments").then().statusCode(201).extract().jsonPath().getLong("id");
		for (var name : teams) {
			asOwner().contentType(ContentType.JSON).body("{\"name\": \"%s\"}".formatted(name))
				.post("/api/tournaments/{id}/teams", tournamentId).then().statusCode(201);
		}
		return tournamentId;
	}

	@Test
	void ranksEveryTeamBeforeTheBracket() {
		long tournamentId = createTournament("PUBLIC", "", List.of("Gama", "Alfa", "Beta"));

		given()
		.when()
			.get(RANKING, tournamentId)
		.then()
			.statusCode(200)
			.body("teamName", contains("Alfa", "Beta", "Gama"))
			.body("position", contains(1, 2, 3))
			.body("played", everyItem(equalTo(0)))
			.body("points", everyItem(equalTo(0)))
			.body("scoreDiff", everyItem(equalTo(0)))
			.body("status", everyItem(equalTo("ACTIVE")));
	}

	@Test
	void followsTheBracketToTheChampion() {
		long tournamentId = createTournament("PUBLIC", "\"pointsPerWin\": 2", List.of("Alfa", "Beta", "Gama", "Delta"));
		var bracket = asOwner().post("/api/tournaments/{id}/bracket", tournamentId)
			.then().statusCode(201).extract().jsonPath();
		long semi1 = bracket.getLong("find { it.position == 0 && it.round == 1 }.id");
		long semi2 = bracket.getLong("find { it.position == 1 && it.round == 1 }.id");
		long finalId = bracket.getLong("find { it.round == 2 }.id");
		long semi1Team1 = bracket.getLong("find { it.id == %d }.team1Id".formatted(semi1));
		long semi1Team2 = bracket.getLong("find { it.id == %d }.team2Id".formatted(semi1));
		long semi2Team1 = bracket.getLong("find { it.id == %d }.team1Id".formatted(semi2));
		long semi2Team2 = bracket.getLong("find { it.id == %d }.team2Id".formatted(semi2));

		// Semi 1 on the score, 4 x 1; semi 2 by forfeit, 3 x 0 by default
		asOwner().post(MATCH + "/start", tournamentId, semi1).then().statusCode(200);
		asOwner().contentType(ContentType.JSON).body("{\"team1Score\": 4, \"team2Score\": 1}")
			.patch(MATCH + "/score", tournamentId, semi1).then().statusCode(200);
		asOwner().post(MATCH + "/finish", tournamentId, semi1).then().statusCode(200);
		asOwner().contentType(ContentType.JSON).body("{\"teamId\": %d}".formatted(semi2Team2))
			.post(MATCH + "/disqualify", tournamentId, semi2).then().statusCode(200);

		var midway = ranking(tournamentId);
		assertEntry(midway, semi1Team1, 1, 1, 0, 4, 1, 2, "ACTIVE");
		assertEntry(midway, semi2Team1, 1, 1, 0, 3, 0, 2, "ACTIVE");
		assertEntry(midway, semi1Team2, 1, 0, 1, 1, 4, 0, "ELIMINATED");
		assertEntry(midway, semi2Team2, 1, 0, 1, 0, 3, 0, "DISQUALIFIED");

		// The forfeit winner takes the final by the owners' decision: 0 x 0 becomes 1 x 0 (RN11)
		asOwner().contentType(ContentType.JSON).body("{\"teamId\": %d}".formatted(semi2Team1))
			.post(MATCH + "/winner", tournamentId, finalId).then().statusCode(200);

		var ranking = ranking(tournamentId);
		assertEntry(ranking, semi2Team1, 2, 2, 0, 4, 0, 4, "CHAMPION");
		assertEntry(ranking, semi1Team1, 2, 1, 1, 4, 2, 2, "ELIMINATED");
		// Both losers have 0 points and a -3 difference; the one who scored more comes first
		assertThat(ranking.getList("teamId", Long.class), contains(semi2Team1, semi1Team1, semi1Team2, semi2Team2));
		assertThat(ranking.getList("position", Integer.class), contains(1, 2, 3, 4));
	}

	private static JsonPath ranking(long tournamentId) {
		return given().get(RANKING, tournamentId).then().statusCode(200).extract().jsonPath();
	}

	private static void assertEntry(JsonPath ranking, long teamId, int played, int wins, int losses,
			int pointsFor, int pointsAgainst, int points, String status) {
		var entry = "find { it.teamId == %d }.".formatted(teamId);
		assertThat(List.of(
				ranking.getInt(entry + "played"), ranking.getInt(entry + "wins"), ranking.getInt(entry + "losses"),
				ranking.getInt(entry + "pointsFor"), ranking.getInt(entry + "pointsAgainst"),
				ranking.getInt(entry + "scoreDiff"), ranking.getInt(entry + "points")),
			contains(played, wins, losses, pointsFor, pointsAgainst, pointsFor - pointsAgainst, points));
		assertThat(ranking.getString(entry + "status"), equalTo(status));
	}

	@Test
	void rankingOfPrivateTournamentIsHiddenFromStrangers() {
		long tournamentId = createTournament("PRIVATE", "", List.of("Alfa", "Beta"));

		asOwner().get(RANKING, tournamentId).then().statusCode(200);
		given().get(RANKING, tournamentId).then().statusCode(404);
		given().auth().oauth2(TestUsers.newToken()).get(RANKING, tournamentId).then().statusCode(404);
		given().get(RANKING, 999999).then().statusCode(404);
	}
}
