package com.brakit.match.model;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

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

	public boolean hasBothTeams() {
		return team1Id != null && team2Id != null;
	}

	public boolean hasTeam(Long teamId) {
		return teamId != null && (teamId.equals(team1Id) || teamId.equals(team2Id));
	}

	// The other team of the match; teamId must be one of its teams
	public Long opponentOf(Long teamId) {
		return teamId.equals(team1Id) ? team2Id : team1Id;
	}

	public int scoreOf(Long teamId) {
		return teamId.equals(team1Id) ? team1Score : team2Score;
	}

	public boolean isTied() {
		return team1Score == team2Score;
	}

	// The team ahead on the score, empty while tied
	public Optional<Long> leaderId() {
		if (isTied()) {
			return Optional.empty();
		}
		return Optional.of(team1Score > team2Score ? team1Id : team2Id);
	}

	public boolean isBye() {
		return resultType == ResultType.BYE;
	}

	// Starts the timer, with the tournament's match duration at this moment as its reference (RN12)
	public void start(Instant now, int durationSeconds) {
		this.status = MatchStatus.IN_PROGRESS;
		this.durationSeconds = durationSeconds;
		this.timerElapsedMs = 0;
		this.timerRunningSince = toTimerPrecision(now);
	}

	public void setScore(int team1Score, int team2Score) {
		this.team1Score = team1Score;
		this.team2Score = team2Score;
	}

	// Sets the score from the winner's and loser's points
	public void setScore(Long winnerId, DecisionScore score) {
		if (winnerId.equals(team1Id)) {
			setScore(score.winner(), score.loser());
		} else {
			setScore(score.loser(), score.winner());
		}
	}

	public void enterOvertime() {
		this.overtime = true;
	}

	// Records the result and freezes the timer; overtime stays set, recording that the match went to it
	public void finish(Long winnerId, ResultType resultType, Instant now) {
		this.status = MatchStatus.FINISHED;
		this.winnerId = winnerId;
		this.resultType = resultType;
		if (isTimerRunning()) {
			pauseTimer(now);
		}
	}

	public boolean isTimerRunning() {
		return timerRunningSince != null;
	}

	// Banks the time run since the last start or resume; the running time is always
	// timerElapsedMs + (now - timerRunningSince), so clients compute it without a server tick
	public void pauseTimer(Instant now) {
		this.timerElapsedMs += Duration.between(timerRunningSince, now).toMillis();
		this.timerRunningSince = null;
	}

	public void resumeTimer(Instant now) {
		this.timerRunningSince = toTimerPrecision(now);
	}

	// The timer counts milliseconds; truncating also keeps the instant identical before and after the
	// database round trip, which would otherwise drop the nanoseconds past the microsecond
	private static Instant toTimerPrecision(Instant instant) {
		return instant.truncatedTo(ChronoUnit.MILLIS);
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
