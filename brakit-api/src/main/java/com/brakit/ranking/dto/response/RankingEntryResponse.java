package com.brakit.ranking.dto.response;

import com.brakit.ranking.model.RankingStatus;

public record RankingEntryResponse(
	int position,
	Long teamId,
	String teamName,
	int played,
	int wins,
	int losses,
	int pointsFor,
	int pointsAgainst,
	int scoreDiff,
	int points,
	RankingStatus status
) {}
