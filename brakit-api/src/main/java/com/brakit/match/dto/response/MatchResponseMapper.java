package com.brakit.match.dto.response;

import java.time.Instant;
import java.util.Map;

import com.brakit.match.model.Match;

public class MatchResponseMapper {
	// teamNames maps the ids of the tournament's teams to their names
	public static MatchResponse toResponse(Match model, Map<Long, String> teamNames, Instant serverTime) {
		return new MatchResponse(
			model.getId(),
			model.getTournamentId(),
			model.getRound(),
			model.getPosition(),
			model.getTeam1Id(),
			model.getTeam2Id(),
			model.getTeam1Id() != null ? teamNames.get(model.getTeam1Id()) : null,
			model.getTeam2Id() != null ? teamNames.get(model.getTeam2Id()) : null,
			model.getTeam1Score(),
			model.getTeam2Score(),
			model.getStatus(),
			model.isOvertime(),
			model.getWinnerId(),
			model.getResultType(),
			model.getDurationSeconds(),
			model.getTimerElapsedMs(),
			model.getTimerRunningSince(),
			serverTime
		);
	}
}
