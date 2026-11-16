package com.brakit.tournament.service.exception;

public class InvalidForfeitScore extends RuntimeException {
	public InvalidForfeitScore(int winnerScore, int loserScore) {
		super("Forfeit score %d x %d must favor the winner.".formatted(winnerScore, loserScore));
	}
}
