package com.brakit.match.repository;

import com.brakit.match.entity.MatchEntity;
import com.brakit.match.model.Match;

public class MatchMapper {
	public static Match toModel(MatchEntity entity) {
		return new Match(
			entity.getId(),
			entity.getTournamentId(),
			entity.getRound(),
			entity.getPosition(),
			entity.getTeam1Id(),
			entity.getTeam2Id(),
			entity.getTeam1Score(),
			entity.getTeam2Score(),
			entity.getStatus(),
			entity.getWinnerId(),
			entity.getResultType(),
			entity.isOvertime(),
			entity.getDurationSeconds(),
			entity.getTimerElapsedMs(),
			entity.getTimerRunningSince()
		);
	}

	public static MatchEntity toEntity(Match model) {
		return new MatchEntity(
			model.getId(),
			model.getTournamentId(),
			model.getRound(),
			model.getPosition(),
			model.getTeam1Id(),
			model.getTeam2Id(),
			model.getTeam1Score(),
			model.getTeam2Score(),
			model.getStatus(),
			model.getWinnerId(),
			model.getResultType(),
			model.isOvertime(),
			model.getDurationSeconds(),
			model.getTimerElapsedMs(),
			model.getTimerRunningSince()
		);
	}
}
