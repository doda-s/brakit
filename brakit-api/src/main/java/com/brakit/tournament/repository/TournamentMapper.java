package com.brakit.tournament.repository;

import com.brakit.tournament.entity.TournamentEntity;
import com.brakit.tournament.model.Tournament;
import com.brakit.tournament.model.TournamentSettings;

public class TournamentMapper {
	public static Tournament toModel(TournamentEntity entity) {
		return new Tournament(
			entity.getId(),
			entity.getName(),
			entity.getDescription(),
			entity.getVisibility(),
			entity.getTeamCountLimit(),
			new TournamentSettings(
				entity.getFormat(),
				entity.getPointsPerWin(),
				entity.getForfeitWinnerScore(),
				entity.getForfeitLoserScore(),
				entity.getTiebreakMode(),
				entity.getMatchDurationSeconds()
			),
			entity.getStatus(),
			entity.getOwnerId(),
			entity.getCoOwnerIds()
		);
	}

	public static TournamentEntity toEntity(Tournament model) {
		var settings = model.getSettings();
		return new TournamentEntity(
			model.getId(),
			model.getName(),
			model.getDescription(),
			model.getVisibility(),
			model.getTeamCountLimit(),
			settings.format(),
			settings.pointsPerWin(),
			settings.forfeitWinnerScore(),
			settings.forfeitLoserScore(),
			settings.tiebreakMode(),
			settings.matchDurationSeconds(),
			model.getStatus(),
			model.getOwnerId(),
			model.getCoOwnerIds()
		);
	}
}
