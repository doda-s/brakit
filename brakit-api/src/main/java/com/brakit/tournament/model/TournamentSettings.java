package com.brakit.tournament.model;

import com.brakit.tournament.service.exception.InvalidForfeitScore;

// Match rules configured per tournament (RF02.4)
public record TournamentSettings(
	TournamentFormat format,
	int pointsPerWin,
	// Score recorded for a forfeit, favoring the winner (RN11)
	int forfeitWinnerScore,
	int forfeitLoserScore,
	TiebreakMode tiebreakMode,
	// Reference only: the timer keeps running past it (RN12)
	int matchDurationSeconds
) {
	// Robot hockey rules
	public static final TournamentSettings DEFAULT = new TournamentSettings(
		TournamentFormat.SINGLE_ELIMINATION, 3, 3, 0, TiebreakMode.AUTOMATIC, 300);

	// False when a rule that affects the bracket or results differs; the match duration may change freely
	public boolean hasSameResultRulesAs(TournamentSettings other) {
		return format == other.format
				&& pointsPerWin == other.pointsPerWin
				&& forfeitWinnerScore == other.forfeitWinnerScore
				&& forfeitLoserScore == other.forfeitLoserScore
				&& tiebreakMode == other.tiebreakMode;
	}

	public TournamentSettings {
		if (forfeitWinnerScore <= forfeitLoserScore) {
			throw new InvalidForfeitScore(forfeitWinnerScore, forfeitLoserScore);
		}
	}
}
