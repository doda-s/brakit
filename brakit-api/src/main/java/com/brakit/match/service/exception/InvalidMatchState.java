package com.brakit.match.service.exception;

// The match isn't in a state that allows the requested action (409)
public class InvalidMatchState extends RuntimeException {
	private InvalidMatchState(String message) {
		super(message);
	}

	public static InvalidMatchState notScheduled(Long matchId) {
		return new InvalidMatchState("Match %s has already started.".formatted(matchId));
	}

	public static InvalidMatchState notInProgress(Long matchId) {
		return new InvalidMatchState("Match %s is not in progress.".formatted(matchId));
	}

	public static InvalidMatchState finished(Long matchId) {
		return new InvalidMatchState("Match %s is already finished.".formatted(matchId));
	}

	public static InvalidMatchState notFinished(Long matchId) {
		return new InvalidMatchState("Match %s is not finished.".formatted(matchId));
	}

	public static InvalidMatchState teamsUndefined(Long matchId) {
		return new InvalidMatchState("Match %s doesn't have both teams defined yet.".formatted(matchId));
	}

	public static InvalidMatchState bye(Long matchId) {
		return new InvalidMatchState("Match %s is a bye and its result can't be corrected.".formatted(matchId));
	}

	public static InvalidMatchState nextMatchStarted(Long matchId) {
		return new InvalidMatchState(
			"The result of match %s can't be corrected because the next match has already started.".formatted(matchId));
	}

	public static InvalidMatchState tieInManualMode(Long matchId) {
		return new InvalidMatchState(
			"Match %s is tied and the tournament breaks ties manually; adjust the score or declare the winner.".formatted(matchId));
	}

	public static InvalidMatchState timerAlreadyPaused(Long matchId) {
		return new InvalidMatchState("The timer of match %s is already paused.".formatted(matchId));
	}

	public static InvalidMatchState timerAlreadyRunning(Long matchId) {
		return new InvalidMatchState("The timer of match %s is already running.".formatted(matchId));
	}

	public static InvalidMatchState negativeScore(Long matchId) {
		return new InvalidMatchState("The score of match %s can't go below zero.".formatted(matchId));
	}
}
