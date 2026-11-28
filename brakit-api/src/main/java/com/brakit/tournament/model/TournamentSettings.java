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

	public TournamentSettings {
		if (forfeitWinnerScore <= forfeitLoserScore) {
			throw new InvalidForfeitScore(forfeitWinnerScore, forfeitLoserScore);
		}
	}
}
