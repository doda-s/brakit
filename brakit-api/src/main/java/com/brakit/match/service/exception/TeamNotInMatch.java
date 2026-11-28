package com.brakit.match.service.exception;

public class TeamNotInMatch extends RuntimeException {
	public TeamNotInMatch(Long teamId, Long matchId) {
		super("Team %s is not playing match %s.".formatted(teamId, matchId));
	}
}
