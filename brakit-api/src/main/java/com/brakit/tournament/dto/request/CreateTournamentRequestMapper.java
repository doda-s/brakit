package com.brakit.tournament.dto.request;

import java.util.Objects;

import com.brakit.tournament.model.Tournament;
import com.brakit.tournament.model.TournamentSettings;

public class CreateTournamentRequestMapper {
	public static Tournament toModel(CreateTournamentRequest request, Long ownerId) {
		var defaults = TournamentSettings.DEFAULT;
		var settings = new TournamentSettings(
			Objects.requireNonNullElse(request.format(), defaults.format()),
			Objects.requireNonNullElse(request.pointsPerWin(), defaults.pointsPerWin()),
			Objects.requireNonNullElse(request.forfeitWinnerScore(), defaults.forfeitWinnerScore()),
			Objects.requireNonNullElse(request.forfeitLoserScore(), defaults.forfeitLoserScore()),
			Objects.requireNonNullElse(request.tiebreakMode(), defaults.tiebreakMode()),
			Objects.requireNonNullElse(request.matchDurationSeconds(), defaults.matchDurationSeconds()));
		return Tournament.create(
			request.name(),
			request.description(),
			request.visibility(),
			request.teamCountLimit(),
			settings,
			ownerId);
	}
}
