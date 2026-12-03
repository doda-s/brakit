package com.brakit.tournament.dto.response;

import com.brakit.tournament.model.TiebreakMode;
import com.brakit.tournament.model.TournamentFormat;
import com.brakit.tournament.model.TournamentRole;
import com.brakit.tournament.model.TournamentStatus;
import com.brakit.tournament.model.TournamentVisibility;

public record TournamentResponse(
	Long id,
	String name,
	String description,
	TournamentVisibility visibility,
	int teamCountLimit,
	Long ownerId,
	TournamentFormat format,
	int pointsPerWin,
	int forfeitWinnerScore,
	int forfeitLoserScore,
	TiebreakMode tiebreakMode,
	int matchDurationSeconds,
	TournamentStatus status,
	// The requesting user's role, so clients know which actions to offer; null for anyone but the owners
	TournamentRole viewerRole
) {}
