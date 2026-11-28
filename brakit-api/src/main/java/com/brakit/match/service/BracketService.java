package com.brakit.match.service;

import java.util.List;

import com.brakit.event.TournamentEvents;
import com.brakit.match.dto.response.MatchResponse;
import com.brakit.match.format.BracketFormats;
import com.brakit.match.repository.MatchRepository;
import com.brakit.match.service.exception.BracketAlreadyGenerated;
import com.brakit.match.service.exception.BracketNotGenerated;
import com.brakit.match.service.exception.NotEnoughTeams;
import com.brakit.team.model.Team;
import com.brakit.team.repository.TeamRepository;
import com.brakit.tournament.repository.TournamentRepository;
import com.brakit.tournament.service.TournamentService;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class BracketService {

	@Inject MatchRepository matchRepository;
	@Inject TeamRepository teamRepository;
	@Inject TournamentRepository tournamentRepository;
	@Inject TournamentService tournamentService;
	@Inject MatchService matchService;
	@Inject BracketFormats bracketFormats;
	@Inject TournamentEvents events;

	@Transactional
	public List<MatchResponse> generateBracket(Long tournamentId, Long userId) {
		// Locked so the teams can't change, and no second bracket can be generated, while this one is built
		var tournament = tournamentService.getManagedForUpdate(tournamentId, userId);
		if (matchRepository.existsInTournament(tournamentId)) {
			throw new BracketAlreadyGenerated(tournamentId);
		}
		var teamIds = teamRepository.getAllInTournament(tournamentId).stream().map(Team::getId).toList();
		if (teamIds.size() < 2) {
			throw new NotEnoughTeams(teamIds.size());
		}
		var matches = bracketFormats.of(tournament.getSettings().format()).generate(tournamentId, teamIds);
		var saved = matchRepository.saveAll(matches);
		events.bracketChanged(tournamentId);
		return matchService.toResponses(tournamentId, saved);
	}

	// Deletes every match and result, which also clears the disqualifications (RF04.3)
	@Transactional
	public void resetBracket(Long tournamentId, Long userId) {
		var tournament = tournamentService.getManagedForUpdate(tournamentId, userId);
		if (matchRepository.deleteAllInTournament(tournamentId) == 0) {
			throw new BracketNotGenerated(tournamentId);
		}
		var statusBefore = tournament.getStatus();
		tournamentRepository.save(tournament.resetToScheduled());
		events.bracketChanged(tournamentId);
		if (tournament.getStatus() != statusBefore) {
			events.tournamentUpdated(tournament);
		}
	}
}
