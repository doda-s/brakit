package com.brakit.ranking.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

import com.brakit.match.model.Match;
import com.brakit.match.model.MatchStatus;
import com.brakit.match.model.ResultType;
import com.brakit.team.model.Team;

// Builds the ranking from the teams and the bracket (RN09); kept free of persistence so the rules are easy to test
public class RankingCalculator {

	private static final Comparator<Tally> ORDER = Comparator
			.comparing((Tally t) -> t.status != RankingStatus.CHAMPION)
			.thenComparing(Tally::points, Comparator.reverseOrder())
			.thenComparing(Tally::scoreDiff, Comparator.reverseOrder())
			.thenComparing((Tally t) -> t.pointsFor, Comparator.reverseOrder())
			.thenComparing((Tally t) -> t.team.getName(), String.CASE_INSENSITIVE_ORDER)
			.thenComparing((Tally t) -> t.team.getId());

	// Every team is ranked, even before the bracket exists
	public static List<RankingEntry> calculate(List<Team> teams, List<Match> matches, int pointsPerWin) {
		var tallies = new LinkedHashMap<Long, Tally>();
		teams.forEach(team -> tallies.put(team.getId(), new Tally(team, pointsPerWin)));

		int finalRound = matches.stream().mapToInt(Match::getRound).max().orElse(0);
		for (var match : matches) {
			// A bye counts neither as a match played nor as a win
			if (match.getStatus() != MatchStatus.FINISHED || match.isBye()) {
				continue;
			}
			var winner = tallies.get(match.getWinnerId());
			var loser = tallies.get(match.opponentOf(match.getWinnerId()));
			int winnerScore = match.scoreOf(winner.team.getId());
			int loserScore = match.scoreOf(loser.team.getId());
			winner.record(true, winnerScore, loserScore);
			loser.record(false, loserScore, winnerScore);
			// A forfeit counts as a match for both, with its recorded score, and marks the loser as disqualified
			loser.mark(match.getResultType() == ResultType.DISQUALIFICATION
					? RankingStatus.DISQUALIFIED : RankingStatus.ELIMINATED);
			if (match.getRound() == finalRound) {
				winner.mark(RankingStatus.CHAMPION);
			}
		}

		var sorted = new ArrayList<>(tallies.values());
		sorted.sort(ORDER);
		var ranking = new ArrayList<RankingEntry>();
		for (int i = 0; i < sorted.size(); i++) {
			ranking.add(sorted.get(i).toEntry(i + 1));
		}
		return ranking;
	}

	private static class Tally {
		private final Team team;
		private final int pointsPerWin;
		private int wins;
		private int losses;
		private int pointsFor;
		private int pointsAgainst;
		private RankingStatus status = RankingStatus.ACTIVE;

		Tally(Team team, int pointsPerWin) {
			this.team = team;
			this.pointsPerWin = pointsPerWin;
		}

		void record(boolean won, int scored, int conceded) {
			if (won) {
				wins++;
			} else {
				losses++;
			}
			pointsFor += scored;
			pointsAgainst += conceded;
		}

		// Keeps the strongest status: champion over disqualified over eliminated over active
		void mark(RankingStatus candidate) {
			if (candidate.ordinal() < status.ordinal()) {
				status = candidate;
			}
		}

		int points() {
			return wins * pointsPerWin;
		}

		int scoreDiff() {
			return pointsFor - pointsAgainst;
		}

		RankingEntry toEntry(int position) {
			return new RankingEntry(position, team.getId(), team.getName(), wins + losses, wins, losses,
					pointsFor, pointsAgainst, points(), status);
		}
	}
}
