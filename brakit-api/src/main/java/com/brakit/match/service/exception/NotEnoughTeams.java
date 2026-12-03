package com.brakit.match.service.exception;

public class NotEnoughTeams extends RuntimeException {
	public NotEnoughTeams(long teamCount) {
		super("A bracket needs at least 2 teams, but the tournament has %d.".formatted(teamCount));
	}
}
