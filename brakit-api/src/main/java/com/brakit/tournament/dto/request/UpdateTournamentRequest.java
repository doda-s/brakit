package com.brakit.tournament.dto.request;

import java.util.Optional;

import com.brakit.tournament.model.TiebreakMode;
import com.brakit.tournament.model.TournamentFormat;
import com.brakit.tournament.model.TournamentVisibility;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

// Every field is optional; the ones left out keep their current value
public record UpdateTournamentRequest(
	Optional<@Pattern(regexp = NOT_BLANK, message = "must not be blank") String> name,
	Optional<@Pattern(regexp = NOT_BLANK, message = "must not be blank") String> description,
	Optional<TournamentVisibility> visibility,
	Optional<@Min(2) Integer> teamCountLimit,
	Optional<TournamentFormat> format,
	Optional<@Positive Integer> pointsPerWin,
	Optional<@PositiveOrZero Integer> forfeitWinnerScore,
	Optional<@PositiveOrZero Integer> forfeitLoserScore,
	Optional<TiebreakMode> tiebreakMode,
	Optional<@Positive Integer> matchDurationSeconds
) {
	// Unlike @NotBlank, @Pattern accepts null, so an absent field is still valid
	private static final String NOT_BLANK = "(?s).*\\S.*";

	// Jackson leaves absent fields null instead of empty
	public UpdateTournamentRequest {
		name = orEmpty(name);
		description = orEmpty(description);
		visibility = orEmpty(visibility);
		teamCountLimit = orEmpty(teamCountLimit);
		format = orEmpty(format);
		pointsPerWin = orEmpty(pointsPerWin);
		forfeitWinnerScore = orEmpty(forfeitWinnerScore);
		forfeitLoserScore = orEmpty(forfeitLoserScore);
		tiebreakMode = orEmpty(tiebreakMode);
		matchDurationSeconds = orEmpty(matchDurationSeconds);
	}

	private static <T> Optional<T> orEmpty(Optional<T> value) {
		return value != null ? value : Optional.empty();
	}
}
