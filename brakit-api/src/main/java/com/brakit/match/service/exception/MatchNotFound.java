package com.brakit.match.service.exception;

public class MatchNotFound extends RuntimeException {
	public MatchNotFound(Long id) {
		super("No match with id %s was found.".formatted(id));
	}
}
