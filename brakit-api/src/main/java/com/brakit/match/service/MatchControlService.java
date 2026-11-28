package com.brakit.match.service;

import java.time.Instant;
import java.util.List;

import com.brakit.event.TournamentEvents;
import com.brakit.match.dto.request.ResultRequest;
import com.brakit.match.dto.request.ScoreIncrementRequest;
import com.brakit.match.dto.request.ScoreRequest;
import com.brakit.match.dto.response.MatchResponse;
import com.brakit.match.format.BracketFormats;
import com.brakit.match.model.DecisionScore;
import com.brakit.match.model.Match;
import com.brakit.match.model.MatchStatus;
import com.brakit.match.model.ResultType;
import com.brakit.match.repository.MatchRepository;
import com.brakit.match.service.exception.IncoherentResult;
import com.brakit.match.service.exception.InvalidMatchState;
import com.brakit.match.service.exception.TeamNotInMatch;
import com.brakit.tournament.model.TiebreakMode;
import com.brakit.tournament.model.Tournament;
import com.brakit.tournament.model.TournamentStatus;
import com.brakit.tournament.repository.TournamentRepository;
import com.brakit.tournament.service.TournamentService;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

// Refereeing actions of the owners (RF05). Each one locks the tournament row first, which serializes
// actions from different owners on the same tournament
@ApplicationScoped
public class MatchControlService {

	@Inject MatchRepository matchRepository;
	@Inject TournamentRepository tournamentRepository;
	@Inject TournamentService tournamentService;
	@Inject MatchService matchService;
	@Inject BracketFormats bracketFormats;
	@Inject TournamentEvents events;

	@Transactional
	public MatchResponse start(Long tournamentId, Long matchId, Long userId) {
		var tournament = tournamentService.getManagedForUpdate(tournamentId, userId);
		var match = matchService.getInTournament(tournamentId, matchId);
		if (match.getStatus() != MatchStatus.SCHEDULED) {
			throw InvalidMatchState.notScheduled(matchId);
		}
		requireBothTeams(match);
		var statusBefore = tournament.getStatus();
		match.start(Instant.now(), tournament.getSettings().matchDurationSeconds());
		saveTournament(tournament.markInProgress(), statusBefore);
		return respond(match);
	}

	@Transactional
	public MatchResponse setScore(Long tournamentId, Long matchId, ScoreRequest request, Long userId) {
		var tournament = tournamentService.getManagedForUpdate(tournamentId, userId);
		var match = getInProgress(tournamentId, matchId);
		match.setScore(request.team1Score(), request.team2Score());
		return afterScoreChange(tournament, match);
	}

	@Transactional
	public MatchResponse incrementScore(Long tournamentId, Long matchId, ScoreIncrementRequest request, Long userId) {
		var tournament = tournamentService.getManagedForUpdate(tournamentId, userId);
		var match = getInProgress(tournamentId, matchId);
		requireTeamInMatch(match, request.teamId());
		var newScore = match.scoreOf(request.teamId()) + request.delta();
		if (newScore < 0) {
			throw InvalidMatchState.negativeScore(matchId);
		}
		if (request.teamId().equals(match.getTeam1Id())) {
			match.setScore(newScore, match.getTeam2Score());
		} else {
			match.setScore(match.getTeam1Score(), newScore);
		}
		return afterScoreChange(tournament, match);
	}

	// RN10: a tie goes to sudden-death overtime in automatic mode and is refused in manual mode
	@Transactional
	public MatchResponse finishByScore(Long tournamentId, Long matchId, Long userId) {
		var tournament = tournamentService.getManagedForUpdate(tournamentId, userId);
		var match = getInProgress(tournamentId, matchId);
		var leader = match.leaderId();
		if (leader.isPresent()) {
			return respond(finish(tournament, match, leader.get(), ResultType.SCORE));
		}
		if (tournament.getSettings().tiebreakMode() == TiebreakMode.MANUAL) {
			throw InvalidMatchState.tieInManualMode(matchId);
		}
		match.enterOvertime();
		return respond(match);
	}

	// RF05.4: overrides the score, which is adjusted to favor the winner (RN11)
	@Transactional
	public MatchResponse declareWinner(Long tournamentId, Long matchId, Long winnerId, Long userId) {
		var tournament = tournamentService.getManagedForUpdate(tournamentId, userId);
		var match = getUndecided(tournamentId, matchId);
		requireTeamInMatch(match, winnerId);
		return respond(decide(tournament, match, winnerId, ResultType.MANUAL));
	}

	// RF05.5: the opponent wins by forfeit and the disqualified team is out (RN11)
	@Transactional
	public MatchResponse disqualify(Long tournamentId, Long matchId, Long teamId, Long userId) {
		var tournament = tournamentService.getManagedForUpdate(tournamentId, userId);
		var match = getUndecided(tournamentId, matchId);
		requireTeamInMatch(match, teamId);
		return respond(decide(tournament, match, match.opponentOf(teamId), ResultType.DISQUALIFICATION));
	}

	// RN12: the timer only runs while the match is in progress, and ends frozen when it finishes
	@Transactional
	public MatchResponse pauseTimer(Long tournamentId, Long matchId, Long userId) {
		tournamentService.getManagedForUpdate(tournamentId, userId);
		var match = getInProgress(tournamentId, matchId);
		if (!match.isTimerRunning()) {
			throw InvalidMatchState.timerAlreadyPaused(matchId);
		}
		match.pauseTimer(Instant.now());
		return respond(match);
	}

	@Transactional
	public MatchResponse resumeTimer(Long tournamentId, Long matchId, Long userId) {
		tournamentService.getManagedForUpdate(tournamentId, userId);
		var match = getInProgress(tournamentId, matchId);
		if (match.isTimerRunning()) {
			throw InvalidMatchState.timerAlreadyRunning(matchId);
		}
		match.resumeTimer(Instant.now());
		return respond(match);
	}

	// RN08: allowed until the next match starts; the new winner takes the previous one's slot there
	@Transactional
	public MatchResponse correctResult(Long tournamentId, Long matchId, ResultRequest request, Long userId) {
		var tournament = tournamentService.getManagedForUpdate(tournamentId, userId);
		var match = matchService.getInTournament(tournamentId, matchId);
		if (match.getStatus() != MatchStatus.FINISHED) {
			throw InvalidMatchState.notFinished(matchId);
		}
		if (match.isBye()) {
			throw InvalidMatchState.bye(matchId);
		}
		requireTeamInMatch(match, request.winnerId());
		match.setScore(request.team1Score(), request.team2Score());
		if (!match.leaderId().map(request.winnerId()::equals).orElse(false)) {
			throw new IncoherentResult();
		}
		// Corrections are always recorded as manual, so a corrected forfeit no longer marks a disqualification
		match.finish(request.winnerId(), ResultType.MANUAL, Instant.now());
		var next = bracketFormats.of(tournament.getSettings().format())
				.nextSlot(match, matchRepository.roundCount(tournamentId));
		if (next.isPresent()) {
			var slot = next.get();
			var nextMatch = matchRepository.getAt(tournamentId, slot.round(), slot.position()).orElseThrow();
			if (nextMatch.getStatus() != MatchStatus.SCHEDULED) {
				throw InvalidMatchState.nextMatchStarted(matchId);
			}
			nextMatch.placeTeam(slot.side(), request.winnerId());
			respond(nextMatch);
		}
		// Correcting the final updates the champion; the tournament stays finished
		return respond(match);
	}

	// RN10: in overtime, the first score change that breaks the tie ends the match
	private MatchResponse afterScoreChange(Tournament tournament, Match match) {
		if (match.isOvertime() && match.leaderId().isPresent()) {
			return respond(finish(tournament, match, match.leaderId().get(), ResultType.SCORE));
		}
		return respond(match);
	}

	private Match decide(Tournament tournament, Match match, Long winnerId, ResultType type) {
		var settings = tournament.getSettings();
		var forfeit = new DecisionScore(settings.forfeitWinnerScore(), settings.forfeitLoserScore());
		var loserId = match.opponentOf(winnerId);
		match.setScore(winnerId, DecisionScore.of(match.scoreOf(winnerId), match.scoreOf(loserId), type, forfeit));
		return finish(tournament, match, winnerId, type);
	}

	// The single path every match end goes through: records the result, stops the timer, moves the
	// winner to the next match or, after the final, finishes the tournament
	private Match finish(Tournament tournament, Match match, Long winnerId, ResultType type) {
		var statusBefore = tournament.getStatus();
		match.finish(winnerId, type, Instant.now());
		tournament.markInProgress();
		bracketFormats.of(tournament.getSettings().format())
				.nextSlot(match, matchRepository.roundCount(tournament.getId()))
				.ifPresentOrElse(slot -> {
					var next = matchRepository.getAt(tournament.getId(), slot.round(), slot.position()).orElseThrow();
					next.placeTeam(slot.side(), winnerId);
					respond(next);
				}, tournament::finish);
		saveTournament(tournament, statusBefore);
		return match;
	}

	private Match getInProgress(Long tournamentId, Long matchId) {
		var match = matchService.getInTournament(tournamentId, matchId);
		if (match.getStatus() != MatchStatus.IN_PROGRESS) {
			throw InvalidMatchState.notInProgress(matchId);
		}
		return match;
	}

	// Scheduled or in progress, with both teams known: what a manual win or a forfeit needs
	private Match getUndecided(Long tournamentId, Long matchId) {
		var match = matchService.getInTournament(tournamentId, matchId);
		if (match.getStatus() == MatchStatus.FINISHED) {
			throw InvalidMatchState.finished(matchId);
		}
		requireBothTeams(match);
		return match;
	}

	private static void requireBothTeams(Match match) {
		if (!match.hasBothTeams()) {
			throw InvalidMatchState.teamsUndefined(match.getId());
		}
	}

	private static void requireTeamInMatch(Match match, Long teamId) {
		if (!match.hasTeam(teamId)) {
			throw new TeamNotInMatch(teamId, match.getId());
		}
	}

	// Saves the tournament and, when a match moved it to another status (RN03), announces it
	private void saveTournament(Tournament tournament, TournamentStatus statusBefore) {
		tournamentRepository.save(tournament);
		if (tournament.getStatus() != statusBefore) {
			events.tournamentUpdated(tournament);
		}
	}

	// Saves a changed match and announces it once the transaction commits
	private MatchResponse respond(Match match) {
		var saved = matchRepository.save(match);
		var response = matchService.toResponses(saved.getTournamentId(), List.of(saved)).getFirst();
		events.matchUpdated(response);
		return response;
	}
}
