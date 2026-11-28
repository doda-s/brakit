package com.brakit.tournament.model;

import java.util.Optional;

// A partial update: empty fields keep their current value
public record TournamentUpdate(
	Optional<String> name,
	Optional<String> description,
	Optional<TournamentVisibility> visibility,
	Optional<Integer> teamCountLimit,
	Optional<TournamentFormat> format,
	Optional<Integer> pointsPerWin,
	Optional<Integer> forfeitWinnerScore,
	Optional<Integer> forfeitLoserScore,
	Optional<TiebreakMode> tiebreakMode,
	Optional<Integer> matchDurationSeconds
) {}
