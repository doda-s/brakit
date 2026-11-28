package com.brakit.match.service.exception;

// RN05: once the bracket exists, its structure and the rules that affect results are frozen
public class BracketLocked extends RuntimeException {
	public BracketLocked(String change) {
		super("Can't %s after the bracket is generated; reset the bracket first.".formatted(change));
	}

	public static BracketLocked teams() {
		return new BracketLocked("add or remove teams");
	}

	public static BracketLocked settings() {
		return new BracketLocked("change the team count limit, format, points per win, forfeit score or tiebreak mode");
	}
}
