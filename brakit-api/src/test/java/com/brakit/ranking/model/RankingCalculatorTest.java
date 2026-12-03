package com.brakit.ranking.model;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.brakit.match.model.Match;
import com.brakit.match.model.MatchStatus;
import com.brakit.match.model.ResultType;
import com.brakit.team.model.Team;

class RankingCalculatorTest {

	private static final Team ALFA = new Team(1L, 10L, "Alfa");
	private static final Team BETA = new Team(2L, 10L, "beta");
	private static final Team GAMA = new Team(3L, 10L, "Gama");
	private static final Team DELTA = new Team(4L, 10L, "Delta");

	private static Match finished(int round, int position, Team team1, Team team2, int score1, int score2,
			Team winner, ResultType type) {
		return new Match(null, 10L, round, position, team1.getId(), team2.getId(), score1, score2,
				MatchStatus.FINISHED, winner.getId(), type, false, 300, 0, null);
	}

	private static Match bye(int position, Team team) {
		return Match.bye(10L, 1, position, team.getId(), null);
	}

	private static RankingEntry entryOf(List<RankingEntry> ranking, Team team) {
		return ranking.stream().filter(e -> e.teamId().equals(team.getId())).findFirst().orElseThrow();
	}

	@Test
	void ranksEveryTeamBeforeTheBracketByName() {
		var ranking = RankingCalculator.calculate(List.of(GAMA, BETA, DELTA, ALFA), List.of(), 3);

		// Name order ignores case
		assertThat(ranking.stream().map(RankingEntry::teamName).toList(), contains("Alfa", "beta", "Delta", "Gama"));
		assertThat(ranking.stream().map(RankingEntry::position).toList(), contains(1, 2, 3, 4));
		for (var entry : ranking) {
			assertThat(entry.played(), equalTo(0));
			assertThat(entry.points(), equalTo(0));
			assertThat(entry.status(), equalTo(RankingStatus.ACTIVE));
		}
	}

	@Test
	void countsWinsLossesAndScoresWithThePointsPerWin() {
		var matches = List.of(
			finished(1, 0, ALFA, BETA, 4, 1, ALFA, ResultType.SCORE),
			finished(1, 1, GAMA, DELTA, 2, 3, DELTA, ResultType.MANUAL),
			Match.scheduled(10L, 2, 0, ALFA.getId(), DELTA.getId()));

		var ranking = RankingCalculator.calculate(List.of(ALFA, BETA, GAMA, DELTA), matches, 2);

		var alfa = entryOf(ranking, ALFA);
		assertThat(alfa.played(), equalTo(1));
		assertThat(alfa.wins(), equalTo(1));
		assertThat(alfa.losses(), equalTo(0));
		assertThat(alfa.pointsFor(), equalTo(4));
		assertThat(alfa.pointsAgainst(), equalTo(1));
		assertThat(alfa.scoreDiff(), equalTo(3));
		assertThat(alfa.points(), equalTo(2));
		assertThat(alfa.status(), equalTo(RankingStatus.ACTIVE));

		// A loss on the score or by the owners' decision eliminates
		assertThat(entryOf(ranking, BETA).status(), equalTo(RankingStatus.ELIMINATED));
		assertThat(entryOf(ranking, GAMA).status(), equalTo(RankingStatus.ELIMINATED));
		assertThat(entryOf(ranking, DELTA).points(), equalTo(2));
	}

	@Test
	void forfeitCountsForBothTeamsWithItsRecordedScore() {
		var matches = List.of(finished(1, 0, ALFA, BETA, 3, 0, ALFA, ResultType.DISQUALIFICATION));

		var ranking = RankingCalculator.calculate(List.of(ALFA, BETA), matches, 3);

		var alfa = entryOf(ranking, ALFA);
		var beta = entryOf(ranking, BETA);
		assertThat(alfa.played(), equalTo(1));
		assertThat(alfa.scoreDiff(), equalTo(3));
		assertThat(beta.played(), equalTo(1));
		assertThat(beta.losses(), equalTo(1));
		assertThat(beta.pointsAgainst(), equalTo(3));
		assertThat(beta.status(), equalTo(RankingStatus.DISQUALIFIED));
	}

	@Test
	void byeIsNeitherPlayedNorWon() {
		var ranking = RankingCalculator.calculate(List.of(ALFA, BETA, GAMA),
			List.of(bye(0, ALFA), Match.scheduled(10L, 1, 1, BETA.getId(), GAMA.getId())), 3);

		var alfa = entryOf(ranking, ALFA);
		assertThat(alfa.played(), equalTo(0));
		assertThat(alfa.wins(), equalTo(0));
		assertThat(alfa.points(), equalTo(0));
		assertThat(alfa.status(), equalTo(RankingStatus.ACTIVE));
	}

	@Test
	void championComesFirstEvenWithFewerPoints() {
		// Alfa got a bye and won the final narrowly; Beta won big before losing the final
		var matches = List.of(
			bye(0, ALFA),
			finished(1, 1, BETA, GAMA, 10, 0, BETA, ResultType.SCORE),
			finished(2, 0, ALFA, BETA, 1, 0, ALFA, ResultType.SCORE));

		var ranking = RankingCalculator.calculate(List.of(ALFA, BETA, GAMA), matches, 3);

		assertThat(ranking.stream().map(RankingEntry::teamName).toList(), contains("Alfa", "beta", "Gama"));
		assertThat(ranking.get(0).status(), equalTo(RankingStatus.CHAMPION));
		assertThat(ranking.get(0).points(), equalTo(3));
		assertThat(ranking.get(1).points(), equalTo(3));
		assertThat(ranking.get(1).scoreDiff(), equalTo(9));
		assertThat(ranking.get(1).status(), equalTo(RankingStatus.ELIMINATED));
	}

	@Test
	void breaksTiesByScoreDiffThenPointsForThenName() {
		var matches = List.of(
			// Equal points (one win each); Gama has the best diff
			finished(1, 0, ALFA, BETA, 2, 1, ALFA, ResultType.SCORE),
			finished(1, 1, GAMA, DELTA, 5, 1, GAMA, ResultType.SCORE));

		var ranking = RankingCalculator.calculate(List.of(ALFA, BETA, GAMA, DELTA), matches, 3);
		assertThat(ranking.stream().map(RankingEntry::teamName).toList(), contains("Gama", "Alfa", "beta", "Delta"));

		// Same diff (+1): more points scored first
		var sameDiff = List.of(
			finished(1, 0, ALFA, BETA, 1, 0, ALFA, ResultType.SCORE),
			finished(1, 1, GAMA, DELTA, 3, 2, GAMA, ResultType.SCORE));
		ranking = RankingCalculator.calculate(List.of(ALFA, BETA, GAMA, DELTA), sameDiff, 3);
		assertThat(ranking.stream().map(RankingEntry::teamName).toList(), contains("Gama", "Alfa", "Delta", "beta"));
	}

	@Test
	void ignoresMatchesInProgress() {
		var playing = Match.scheduled(10L, 1, 0, ALFA.getId(), BETA.getId());
		playing.start(Instant.now(), 300);
		playing.setScore(5, 0);

		var ranking = RankingCalculator.calculate(List.of(ALFA, BETA), List.of(playing), 3);

		assertThat(entryOf(ranking, ALFA).played(), equalTo(0));
		assertThat(entryOf(ranking, ALFA).pointsFor(), equalTo(0));
	}
}
