package com.brakit.ranking.service;

import java.util.List;
import java.util.Optional;

import com.brakit.match.repository.MatchRepository;
import com.brakit.ranking.dto.response.RankingEntryResponse;
import com.brakit.ranking.dto.response.RankingEntryResponseMapper;
import com.brakit.ranking.model.RankingCalculator;
import com.brakit.team.repository.TeamRepository;
import com.brakit.tournament.service.TournamentService;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

@ApplicationScoped
public class RankingService {

	@Inject TournamentService tournamentService;
	@Inject TeamRepository teamRepository;
	@Inject MatchRepository matchRepository;

	// Computed on every read from the teams and matches, so it never drifts from the bracket. The matches
	// come from a single query, and the teams can't be added or removed once the bracket exists
	public List<RankingEntryResponse> getRanking(Long tournamentId, Optional<Long> viewerId) {
		var tournament = tournamentService.getVisible(tournamentId, viewerId);
		var teams = teamRepository.getAllInTournament(tournamentId);
		var matches = matchRepository.getAllInTournament(tournamentId);
		return RankingCalculator.calculate(teams, matches, tournament.getSettings().pointsPerWin()).stream()
				.map(RankingEntryResponseMapper::toResponse)
				.toList();
	}
}
