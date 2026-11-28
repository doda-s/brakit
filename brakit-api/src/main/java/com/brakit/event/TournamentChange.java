package com.brakit.event;

import com.brakit.match.dto.response.MatchResponse;
import com.brakit.tournament.model.Tournament;

// A committed change pushed to the tournament's event stream (RNF03); the name is the SSE event name
public sealed interface TournamentChange {

	Long tournamentId();

	String eventName();

	// The whole match, as returned by the match endpoints
	record MatchUpdated(Long tournamentId, MatchResponse match) implements TournamentChange {
		public String eventName() {
			return "match-updated";
		}
	}

	// The matches or the teams in them changed as a whole: clients reload the matches and the ranking
	record BracketChanged(Long tournamentId) implements TournamentChange {
		public String eventName() {
			return "bracket-changed";
		}
	}

	// Not sent: the tournament's streams are closed, and reconnecting finds it gone
	record TournamentDeleted(Long tournamentId) implements TournamentChange {
		public String eventName() {
			return "tournament-deleted";
		}
	}

	// Carries the model rather than a response because viewerRole differs for each subscriber
	record TournamentUpdated(Tournament tournament) implements TournamentChange {
		public Long tournamentId() {
			return tournament.getId();
		}

		public String eventName() {
			return "tournament-updated";
		}
	}
}
