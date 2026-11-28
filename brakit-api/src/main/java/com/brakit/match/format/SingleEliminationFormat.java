package com.brakit.match.format;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

import com.brakit.match.model.Match;
import com.brakit.match.model.Slot;
import com.brakit.tournament.model.TournamentFormat;

import jakarta.enterprise.context.ApplicationScoped;

// Knockout bracket (RN04): teams are drawn at random into seeds, the bracket is padded with byes up
// to the next power of 2, and each winner moves on until the final
@ApplicationScoped
public class SingleEliminationFormat implements BracketFormat {

	private final RandomGenerator random = RandomGenerator.getDefault();

	@Override
	public TournamentFormat format() {
		return TournamentFormat.SINGLE_ELIMINATION;
	}

	@Override
	public List<Match> generate(Long tournamentId, List<Long> teamIds) {
		var seeded = new ArrayList<>(teamIds);
		Collections.shuffle(seeded, random);
		int size = Integer.highestOneBit(seeded.size() - 1) << 1;
		int roundCount = Integer.numberOfTrailingZeros(size);

		var matches = new ArrayList<Match>();
		var order = seedOrder(size);
		for (int position = 0; position < size / 2; position++) {
			var team1 = teamAtSeed(seeded, order.get(2 * position));
			var team2 = teamAtSeed(seeded, order.get(2 * position + 1));
			matches.add(team1 == null || team2 == null
					? Match.bye(tournamentId, 1, position, team1, team2)
					: Match.scheduled(tournamentId, 1, position, team1, team2));
		}
		for (int round = 2; round <= roundCount; round++) {
			for (int position = 0; position < size >> round; position++) {
				matches.add(Match.scheduled(tournamentId, round, position, null, null));
			}
		}

		// Byes only happen in the first round, and their winners only fill the second
		for (var bye : matches.stream().filter(m -> m.getRound() == 1 && m.getWinnerId() != null).toList()) {
			nextSlot(bye, roundCount).ifPresent(slot -> matches.stream()
					.filter(m -> m.isAt(slot.round(), slot.position()))
					.findFirst()
					.orElseThrow()
					.placeTeam(slot.side(), bye.getWinnerId()));
		}
		return matches;
	}

	// Match (r, p) feeds match (r + 1, p / 2): side 1 from an even position, side 2 from an odd one
	@Override
	public Optional<Slot> nextSlot(Match match, int roundCount) {
		if (match.getRound() >= roundCount) {
			return Optional.empty();
		}
		return Optional.of(new Slot(match.getRound() + 1, match.getPosition() / 2, match.getPosition() % 2 + 1));
	}

	// Seeds past the number of teams are byes
	private static Long teamAtSeed(List<Long> seeded, int seed) {
		return seed <= seeded.size() ? seeded.get(seed - 1) : null;
	}

	// First-round slots in standard seeding order, e.g. [1, 8, 4, 5, 2, 7, 3, 6] for 8: each pair adds up
	// to size + 1, so every bye (a seed above the team count) faces a real team and no match has two byes
	static List<Integer> seedOrder(int size) {
		var order = List.of(1);
		for (int slots = 2; slots <= size; slots *= 2) {
			var next = new ArrayList<Integer>();
			for (int seed : order) {
				next.add(seed);
				next.add(slots + 1 - seed);
			}
			order = next;
		}
		return order;
	}
}
