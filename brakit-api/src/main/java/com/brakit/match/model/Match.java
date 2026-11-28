package com.brakit.match.model;

import java.time.Instant;

public class Match {
	private Long id;
	private Long tournamentId;
	private int round;
	private int position;
	private Long team1Id;
	private Long team2Id;
	private int team1Score;
	private int team2Score;
	private MatchStatus status;
	private Long winnerId;
	private ResultType resultType;
	private boolean overtime;
	private Integer durationSeconds;
	private long timerElapsedMs;
	private Instant timerRunningSince;

	public Match(
		Long id,
		Long tournamentId,
		int round,
		int position,
		Long team1Id,
		Long team2Id,
		int team1Score,
		int team2Score,
		MatchStatus status,
		Long winnerId,
		ResultType resultType,
		boolean overtime,
		Integer durationSeconds,
		long timerElapsedMs,
		Instant timerRunningSince
	) {
		this.id = id;
		this.tournamentId = tournamentId;
		this.round = round;
		this.position = position;
		this.team1Id = team1Id;
		this.team2Id = team2Id;
		this.team1Score = team1Score;
		this.team2Score = team2Score;
		this.status = status;
		this.winnerId = winnerId;
		this.resultType = resultType;
		this.overtime = overtime;
		this.durationSeconds = durationSeconds;
		this.timerElapsedMs = timerElapsedMs;
		this.timerRunningSince = timerRunningSince;
	}

	// A match waiting to be played; either team may still be unknown
	public static Match scheduled(Long tournamentId, int round, int position, Long team1Id, Long team2Id) {
		return new Match(null, tournamentId, round, position, team1Id, team2Id, 0, 0,
				MatchStatus.SCHEDULED, null, null, false, null, 0, null);
	}

	// A match with a single team, which wins without playing
	public static Match bye(Long tournamentId, int round, int position, Long team1Id, Long team2Id) {
		var winnerId = team1Id != null ? team1Id : team2Id;
		return new Match(null, tournamentId, round, position, team1Id, team2Id, 0, 0,
				MatchStatus.FINISHED, winnerId, ResultType.BYE, false, null, 0, null);
	}

	public void placeTeam(int side, Long teamId) {
		if (side == 1) {
			this.team1Id = teamId;
		} else {
			this.team2Id = teamId;
		}
	}

	public boolean isAt(int round, int position) {
		return this.round == round && this.position == position;
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public Long getTournamentId() {
		return tournamentId;
	}

	public void setTournamentId(Long tournamentId) {
		this.tournamentId = tournamentId;
	}

	public int getRound() {
		return round;
	}

	public void setRound(int round) {
		this.round = round;
	}

	public int getPosition() {
		return position;
	}

	public void setPosition(int position) {
		this.position = position;
	}

	public Long getTeam1Id() {
		return team1Id;
	}

	public void setTeam1Id(Long team1Id) {
		this.team1Id = team1Id;
	}

	public Long getTeam2Id() {
		return team2Id;
	}

	public void setTeam2Id(Long team2Id) {
		this.team2Id = team2Id;
	}

	public int getTeam1Score() {
		return team1Score;
	}

	public void setTeam1Score(int team1Score) {
		this.team1Score = team1Score;
	}

	public int getTeam2Score() {
		return team2Score;
	}

	public void setTeam2Score(int team2Score) {
		this.team2Score = team2Score;
	}

	public MatchStatus getStatus() {
		return status;
	}

	public void setStatus(MatchStatus status) {
		this.status = status;
	}

	public Long getWinnerId() {
		return winnerId;
	}

	public void setWinnerId(Long winnerId) {
		this.winnerId = winnerId;
	}

	public ResultType getResultType() {
		return resultType;
	}

	public void setResultType(ResultType resultType) {
		this.resultType = resultType;
	}

	public boolean isOvertime() {
		return overtime;
	}

	public void setOvertime(boolean overtime) {
		this.overtime = overtime;
	}

	public Integer getDurationSeconds() {
		return durationSeconds;
	}

	public void setDurationSeconds(Integer durationSeconds) {
		this.durationSeconds = durationSeconds;
	}

	public long getTimerElapsedMs() {
		return timerElapsedMs;
	}

	public void setTimerElapsedMs(long timerElapsedMs) {
		this.timerElapsedMs = timerElapsedMs;
	}

	public Instant getTimerRunningSince() {
		return timerRunningSince;
	}

	public void setTimerRunningSince(Instant timerRunningSince) {
		this.timerRunningSince = timerRunningSince;
	}
}
