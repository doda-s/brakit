package com.brakit.tournament.model;

// How a match tied when finished by score is resolved (RN10)
public enum TiebreakMode {
	// Sudden-death overtime: the first score change that breaks the tie ends the match
	AUTOMATIC,
	// Finishing is refused; the owners adjust the score or declare the winner
	MANUAL
}
