package com.brakit.event;

import java.util.ArrayList;
import java.util.List;

import com.brakit.match.dto.response.MatchResponse;
import com.brakit.tournament.model.Tournament;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionSynchronizationRegistry;

// Services report their changes here. They reach the broadcaster only once the transaction commits, so
// no screen ever shows a change that was rolled back, and in the order they were reported. CDI
// transactional observers would also wait for the commit, but they run in reverse order of firing
@ApplicationScoped
public class TournamentEvents {

	// Key of the current transaction's pending changes in the registry
	private static final Object PENDING = new Object();

	@Inject TransactionSynchronizationRegistry transactions;
	@Inject TournamentEventBroadcaster broadcaster;

	public void matchUpdated(MatchResponse match) {
		report(new TournamentChange.MatchUpdated(match.tournamentId(), match));
	}

	public void bracketChanged(Long tournamentId) {
		report(new TournamentChange.BracketChanged(tournamentId));
	}

	public void tournamentDeleted(Long tournamentId) {
		report(new TournamentChange.TournamentDeleted(tournamentId));
	}

	// Snapshots the tournament, which the service may keep changing before the commit
	public void tournamentUpdated(Tournament tournament) {
		report(new TournamentChange.TournamentUpdated(tournament.copy()));
	}

	private void report(TournamentChange change) {
		switch (transactions.getTransactionStatus()) {
			case Status.STATUS_NO_TRANSACTION -> broadcaster.publish(List.of(change));
			case Status.STATUS_ACTIVE -> pendingChanges().add(change);
			// Marked for rollback: the change will never be committed
			default -> {}
		}
	}

	@SuppressWarnings("unchecked")
	private List<TournamentChange> pendingChanges() {
		var pending = (List<TournamentChange>) transactions.getResource(PENDING);
		if (pending == null) {
			var changes = new ArrayList<TournamentChange>();
			transactions.putResource(PENDING, changes);
			transactions.registerInterposedSynchronization(new Synchronization() {
				@Override
				public void beforeCompletion() {}

				@Override
				public void afterCompletion(int status) {
					if (status == Status.STATUS_COMMITTED) {
						broadcaster.publish(changes);
					}
				}
			});
			pending = changes;
		}
		return pending;
	}
}
