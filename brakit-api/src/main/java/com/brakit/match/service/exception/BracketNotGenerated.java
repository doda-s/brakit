package com.brakit.match.service.exception;

public class BracketNotGenerated extends RuntimeException {
	public BracketNotGenerated(Long tournamentId) {
		super("Tournament %s has no bracket.".formatted(tournamentId));
	}
}
