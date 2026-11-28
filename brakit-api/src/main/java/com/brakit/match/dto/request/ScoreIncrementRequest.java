package com.brakit.match.dto.request;

import jakarta.validation.constraints.NotNull;

// Adds delta (negative to subtract) to one team's score; applied to the stored value, so concurrent
// increments from different owners never overwrite each other
public record ScoreIncrementRequest(
	@NotNull Long teamId,
	@NotNull Integer delta
) {}
