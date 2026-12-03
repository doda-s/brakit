package com.brakit.tournament.dto.request;

import com.brakit.tournament.model.TournamentUpdate;

public class UpdateTournamentRequestMapper {
	public static TournamentUpdate toModel(UpdateTournamentRequest request) {
		return new TournamentUpdate(
			request.name(),
			request.description(),
			request.visibility(),
			request.teamCountLimit(),
			request.format(),
			request.pointsPerWin(),
			request.forfeitWinnerScore(),
			request.forfeitLoserScore(),
			request.tiebreakMode(),
			request.matchDurationSeconds());
	}
}
