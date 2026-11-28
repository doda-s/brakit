package com.brakit.team.service;

import java.util.List;
import java.util.Optional;

import com.brakit.event.TournamentEvents;
import com.brakit.match.model.MatchStatus;
import com.brakit.match.repository.MatchRepository;
import com.brakit.match.service.exception.BracketLocked;
import com.brakit.match.service.exception.TeamInMatchInProgress;
import com.brakit.member.dto.request.MemberRequestMapper;
import com.brakit.member.dto.response.MemberResponseMapper;
import com.brakit.member.repository.TeamMemberRepository;
import com.brakit.team.dto.request.CreateTeamRequest;
import com.brakit.team.dto.request.CreateTeamRequestMapper;
import com.brakit.team.dto.request.UpdateTeamRequest;
import com.brakit.team.dto.response.TeamResponse;
import com.brakit.team.dto.response.TeamResponseMapper;
import com.brakit.team.dto.response.TeamWithMembersResponse;
import com.brakit.team.model.Team;
import com.brakit.team.repository.TeamRepository;
import com.brakit.team.service.exception.TeamNameAlreadyTaken;
import com.brakit.team.service.exception.TeamNotFound;
import com.brakit.team.service.exception.TournamentFull;
import com.brakit.tournament.service.TournamentService;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class TeamService {

	@Inject TeamRepository teamRepository;
	@Inject TeamMemberRepository memberRepository;
	@Inject MatchRepository matchRepository;
	@Inject TournamentService tournamentService;
	@Inject TournamentEvents events;

	public List<TeamResponse> listTeams(Long tournamentId, Optional<Long> viewerId) {
		tournamentService.getVisible(tournamentId, viewerId);
		return teamRepository.getAllInTournament(tournamentId).stream()
				.map(TeamResponseMapper::toResponse)
				.toList();
	}

	public TeamResponse getTeam(Long tournamentId, Long teamId, Optional<Long> viewerId) {
		tournamentService.getVisible(tournamentId, viewerId);
		return TeamResponseMapper.toResponse(getInTournament(tournamentId, teamId));
	}

	@Transactional
	public TeamWithMembersResponse createTeam(Long tournamentId, CreateTeamRequest request, Long userId) {
		// Locking the tournament serializes concurrent creations, so the count check below can't be raced past
		var tournament = tournamentService.getManagedForUpdate(tournamentId, userId);
		requireNoBracket(tournamentId);
		if (teamRepository.countInTournament(tournamentId) >= tournament.getTeamCountLimit()) {
			throw new TournamentFull(tournament.getTeamCountLimit());
		}
		var team = CreateTeamRequestMapper.toModel(request, tournamentId);
		requireUniqueName(team, tournamentId);
		var savedTeam = teamRepository.save(team);
		var members = request.members().stream()
				.map(m -> memberRepository.save(MemberRequestMapper.toModel(m, savedTeam.getId())))
				.map(MemberResponseMapper::toResponse)
				.toList();
		events.bracketChanged(tournamentId);
		return TeamResponseMapper.toResponse(savedTeam, members);
	}

	@Transactional
	public TeamResponse updateTeam(Long tournamentId, Long teamId, UpdateTeamRequest request, Long userId) {
		// Locked so the team can't enter a match in progress while it's renamed
		tournamentService.getManagedForUpdate(tournamentId, userId);
		var team = getInTournament(tournamentId, teamId);
		requireNotInMatchInProgress(team.getId());
		team.rename(request.name());
		requireUniqueName(team, tournamentId);
		var saved = teamRepository.save(team);
		events.bracketChanged(tournamentId);
		return TeamResponseMapper.toResponse(saved);
	}

	@Transactional
	public void deleteTeam(Long tournamentId, Long teamId, Long userId) {
		// Locked so a bracket generated concurrently can't include the deleted team
		tournamentService.getManagedForUpdate(tournamentId, userId);
		requireNoBracket(tournamentId);
		if (!teamRepository.deleteByIdInTournament(teamId, tournamentId)) {
			throw new TeamNotFound(teamId);
		}
		events.bracketChanged(tournamentId);
	}

	// Team changes reach the screens as bracket-changed, which makes them reload the matches (which carry
	// the team names) and the ranking (which lists every team, even before the bracket exists)

	// A team id from another tournament is reported as not found
	public Team getInTournament(Long tournamentId, Long teamId) {
		return teamRepository.getByIdInTournament(teamId, tournamentId)
				.orElseThrow(() -> new TeamNotFound(teamId));
	}

	// RN05: edits to a team (name and members) wait until its match in progress ends;
	// callers hold the tournament lock, which match starts also take
	public void requireNotInMatchInProgress(Long teamId) {
		if (matchRepository.isTeamInMatchWithStatus(teamId, MatchStatus.IN_PROGRESS)) {
			throw new TeamInMatchInProgress(teamId);
		}
	}

	// RN05: the teams are frozen once the bracket exists
	private void requireNoBracket(Long tournamentId) {
		if (matchRepository.existsInTournament(tournamentId)) {
			throw BracketLocked.teams();
		}
	}

	private void requireUniqueName(Team team, Long tournamentId) {
		if (teamRepository.existsByNameInTournament(team.getName(), tournamentId, team.getId())) {
			throw new TeamNameAlreadyTaken(team.getName());
		}
	}
}
