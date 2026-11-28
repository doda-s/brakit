package com.brakit.match.service.exception;

public class IncoherentResult extends RuntimeException {
	public IncoherentResult() {
		super("The winner must have more points than the opponent.");
	}
}
