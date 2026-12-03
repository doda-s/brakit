package com.brakit.ranking.dto.response;

import com.brakit.ranking.model.RankingEntry;

public class RankingEntryResponseMapper {
	public static RankingEntryResponse toResponse(RankingEntry model) {
		return new RankingEntryResponse(
			model.position(),
			model.teamId(),
			model.teamName(),
			model.played(),
			model.wins(),
			model.losses(),
			model.pointsFor(),
			model.pointsAgainst(),
			model.scoreDiff(),
			model.points(),
			model.status()
		);
	}
}
