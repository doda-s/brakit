package com.brakit.match.format;

import java.util.List;
import java.util.Optional;

import com.brakit.match.model.Match;
import com.brakit.match.model.Slot;
import com.brakit.tournament.model.TournamentFormat;

// How a tournament format lays out its bracket and moves winners through it
public interface BracketFormat {

	TournamentFormat format();

	// Every match of the bracket, with byes already finished and their teams advanced; at least 2 teams
	List<Match> generate(Long tournamentId, List<Long> teamIds);

	// The slot the match's winner moves to, or empty for the final
	Optional<Slot> nextSlot(Match match, int roundCount);
}
