package com.brakit.match.model;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DecisionScoreTest {

	private static final DecisionScore FORFEIT = new DecisionScore(3, 0);

	@ParameterizedTest(name = "{0}: {1} x {2} -> {3} x {4}")
	@CsvSource({
		// Winner ahead: score kept
		"MANUAL,           4, 2, 4, 2",
		"DISQUALIFICATION, 4, 2, 4, 2",
		// Tied: a declared winner gets one more point, a forfeit uses the forfeit score
		"MANUAL,           0, 0, 1, 0",
		"MANUAL,           2, 2, 3, 2",
		"DISQUALIFICATION, 0, 0, 3, 0",
		"DISQUALIFICATION, 2, 2, 3, 0",
		// Winner behind: forfeit score
		"MANUAL,           1, 5, 3, 0",
		"DISQUALIFICATION, 1, 5, 3, 0"
	})
	void appliesRn11(ResultType type, int winner, int loser, int expectedWinner, int expectedLoser) {
		assertThat(DecisionScore.of(winner, loser, type, FORFEIT), equalTo(new DecisionScore(expectedWinner, expectedLoser)));
	}
}
