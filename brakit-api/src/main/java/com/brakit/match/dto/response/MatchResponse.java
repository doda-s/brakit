package com.brakit.match.dto.response;

import java.time.Instant;

import com.brakit.match.model.MatchStatus;
import com.brakit.match.model.ResultType;

public record MatchResponse(
	Long id,
	Long tournamentId,
	int round,
	int position,
	// Null while the slot awaits a winner, or for a bye's empty side
	Long team1Id,
	Long team2Id,
	String team1Name,
	String team2Name,
	int team1Score,
	int team2Score,
	MatchStatus status,
	boolean overtime,
	Long winnerId,
	// Null until the match is finished
	ResultType resultType,
	// Copied from the tournament when the match starts
	Integer durationSeconds,
	long timerElapsedMs,
	// Null while the timer is paused or stopped
	Instant timerRunningSince,
	// Lets clients offset their clock when computing the running time
	Instant serverTime
) {}
