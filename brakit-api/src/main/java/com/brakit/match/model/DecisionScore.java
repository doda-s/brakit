package com.brakit.match.model;

// The score recorded when the owners decide a match (RN11), from the winner's and loser's points
public record DecisionScore(int winner, int loser) {

	// type is MANUAL (declared winner) or DISQUALIFICATION (forfeit); forfeit is the tournament's forfeit score
	public static DecisionScore of(int winnerScore, int loserScore, ResultType type, DecisionScore forfeit) {
		if (winnerScore > loserScore) {
			return new DecisionScore(winnerScore, loserScore);
		}
		// A declared winner breaks a tie by one point, e.g. a coin toss after a draw
		if (type == ResultType.MANUAL && winnerScore == loserScore) {
			return new DecisionScore(winnerScore + 1, loserScore);
		}
		return forfeit;
	}
}
