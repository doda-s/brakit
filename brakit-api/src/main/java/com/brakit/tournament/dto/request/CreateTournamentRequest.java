package com.brakit.tournament.dto.request;

import com.brakit.tournament.model.TiebreakMode;
import com.brakit.tournament.model.TournamentFormat;
import com.brakit.tournament.model.TournamentVisibility;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

// The match rules are optional and fall back to TournamentSettings.DEFAULT
public record CreateTournamentRequest(
	@NotBlank String name,
	@NotBlank String description,
	@NotNull  TournamentVisibility visibility,
	@NotNull @Min(2) Integer teamCountLimit,
	TournamentFormat format,
	@Positive Integer pointsPerWin,
	@PositiveOrZero Integer forfeitWinnerScore,
	@PositiveOrZero Integer forfeitLoserScore,
	TiebreakMode tiebreakMode,
	@Positive Integer matchDurationSeconds
) {}
