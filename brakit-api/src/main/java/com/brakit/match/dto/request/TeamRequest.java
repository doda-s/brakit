package com.brakit.match.dto.request;

import jakarta.validation.constraints.NotNull;

// The declared winner, or the disqualified team
public record TeamRequest(
	@NotNull Long teamId
) {}
