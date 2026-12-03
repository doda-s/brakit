package com.brakit.match.service.exception;

public class BracketAlreadyGenerated extends RuntimeException {
	public BracketAlreadyGenerated(Long tournamentId) {
		super("Tournament %s already has a bracket; reset it to generate a new one.".formatted(tournamentId));
	}
}
