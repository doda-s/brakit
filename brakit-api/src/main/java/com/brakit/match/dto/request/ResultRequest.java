package com.brakit.match.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

// Corrected result of a finished match (RN08)
public record ResultRequest(
	@NotNull Long winnerId,
	@NotNull @PositiveOrZero Integer team1Score,
	@NotNull @PositiveOrZero Integer team2Score
) {}
