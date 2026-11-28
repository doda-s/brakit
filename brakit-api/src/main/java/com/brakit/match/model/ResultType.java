package com.brakit.match.model;

// How a finished match was decided
public enum ResultType {
	SCORE,
	// Declared by the owners regardless of the score
	MANUAL,
	// Forfeit: the loser was disqualified or withdrew
	DISQUALIFICATION,
	// The winner had no opponent
	BYE
}
