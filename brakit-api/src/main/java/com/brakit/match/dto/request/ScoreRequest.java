package com.brakit.match.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

// Absolute score of both teams
public record ScoreRequest(
	@NotNull @PositiveOrZero Integer team1Score,
	@NotNull @PositiveOrZero Integer team2Score
) {}
