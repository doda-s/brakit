package com.brakit.ranking.model;

// A team's standing in the tournament (RN09)
public enum RankingStatus {
	// Won the final
	CHAMPION,
	// Lost by forfeit, whether disqualified or withdrawn
	DISQUALIFIED,
	// Lost a match on the score or by the owners' decision
	ELIMINATED,
	// Still in the tournament
	ACTIVE
}
