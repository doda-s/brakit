package com.brakit.match.service.exception;

public class TeamInMatchInProgress extends RuntimeException {
	public TeamInMatchInProgress(Long teamId) {
		super("Team %s is playing a match in progress and can't be edited until it ends.".formatted(teamId));
	}
}
