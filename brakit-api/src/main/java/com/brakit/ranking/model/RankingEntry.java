package com.brakit.ranking.model;

public record RankingEntry(
	int position,
	Long teamId,
	String teamName,
	int played,
	int wins,
	int losses,
	int pointsFor,
	int pointsAgainst,
	int points,
	RankingStatus status
) {
	public int scoreDiff() {
		return pointsFor - pointsAgainst;
	}
}
