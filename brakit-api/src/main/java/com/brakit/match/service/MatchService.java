package com.brakit.match.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import com.brakit.match.dto.response.MatchResponse;
import com.brakit.match.dto.response.MatchResponseMapper;
import com.brakit.match.model.Match;
import com.brakit.match.repository.MatchRepository;
import com.brakit.match.service.exception.MatchNotFound;
import com.brakit.team.model.Team;
import com.brakit.team.repository.TeamRepository;
import com.brakit.tournament.service.TournamentService;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class MatchService {

	@Inject MatchRepository matchRepository;
	@Inject TeamRepository teamRepository;
	@Inject TournamentService tournamentService;

	// Empty while the tournament has no bracket
	public List<MatchResponse> listMatches(Long tournamentId, Optional<Long> viewerId) {
		tournamentService.getVisible(tournamentId, viewerId);
		return toResponses(tournamentId, matchRepository.getAllInTournament(tournamentId));
	}

	public MatchResponse getMatch(Long tournamentId, Long matchId, Optional<Long> viewerId) {
		tournamentService.getVisible(tournamentId, viewerId);
		var match = getInTournament(tournamentId, matchId);
		return toResponses(tournamentId, List.of(match)).getFirst();
	}

	// A match id from another tournament is reported as not found
	public Match getInTournament(Long tournamentId, Long matchId) {
		return matchRepository.getByIdInTournament(matchId, tournamentId)
				.orElseThrow(() -> new MatchNotFound(matchId));
	}

	List<MatchResponse> toResponses(Long tournamentId, List<Match> matches) {
		var teamNames = teamRepository.getAllInTournament(tournamentId).stream()
				.collect(Collectors.toMap(Team::getId, Team::getName));
		var now = Instant.now();
		return matches.stream()
				.map(m -> MatchResponseMapper.toResponse(m, teamNames, now))
				.toList();
	}
}
