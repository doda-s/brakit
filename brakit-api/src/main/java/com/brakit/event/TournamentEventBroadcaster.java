package com.brakit.event;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import com.brakit.match.dto.response.MatchResponse;
import com.brakit.tournament.dto.response.TournamentResponse;
import com.brakit.tournament.dto.response.TournamentResponseMapper;

import io.vertx.core.Vertx;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.sse.OutboundSseEvent;
import jakarta.ws.rs.sse.Sse;
import jakarta.ws.rs.sse.SseEventSink;

// Pushes committed changes to the screens following each tournament. Subscribers live in this instance's
// memory, so it only serves a single API instance; several instances would need a shared channel such as
// Postgres LISTEN/NOTIFY. Events missed while disconnected are not replayed: clients reload on reconnect
@ApplicationScoped
public class TournamentEventBroadcaster {

	private static final Logger LOG = Logger.getLogger(TournamentEventBroadcaster.class);

	private record Subscriber(Optional<Long> viewerId, SseEventSink sink) {}

	@Inject Vertx vertx;

	// Comments sent this often keep proxies from dropping idle connections and reveal dead ones
	@ConfigProperty(name = "brakit.events.keep-alive-interval", defaultValue = "15s")
	Duration keepAliveInterval;

	private final Map<Long, Set<Subscriber>> subscribers = new ConcurrentHashMap<>();

	// The runtime's single Sse instance, handed over by the first subscription; null until then
	private volatile Sse sse;

	@PostConstruct
	void startKeepAlive() {
		vertx.setPeriodic(keepAliveInterval.toMillis(), timerId -> keepAlive());
	}

	// The caller has already checked that the viewer can see the tournament
	public void subscribe(Long tournamentId, Optional<Long> viewerId, SseEventSink sink, Sse sse) {
		this.sse = sse;
		var subscriber = new Subscriber(viewerId, sink);
		subscribers.computeIfAbsent(tournamentId, id -> ConcurrentHashMap.newKeySet()).add(subscriber);
		// Sends the response headers right away, so the client sees the stream open
		send(tournamentId, subscriber, sse.newEventBuilder().comment("connected").build());
	}

	// Committed changes, in the order they happened
	public void publish(List<TournamentChange> changes) {
		changes.forEach(this::publish);
	}

	private void publish(TournamentChange change) {
		var current = subscribers.get(change.tournamentId());
		if (current == null || sse == null) {
			return;
		}
		if (change instanceof TournamentChange.TournamentDeleted) {
			current.forEach(subscriber -> unsubscribe(change.tournamentId(), subscriber));
			return;
		}
		for (var subscriber : current) {
			try {
				eventFor(change, subscriber).ifPresent(event -> send(change.tournamentId(), subscriber, event));
			} catch (RuntimeException e) {
				LOG.warnf(e, "Could not push %s to a subscriber of tournament %s", change.eventName(), change.tournamentId());
			}
		}
	}

	// Empty when the subscriber lost access to the tournament, whose stream is then closed
	private Optional<OutboundSseEvent> eventFor(TournamentChange change, Subscriber subscriber) {
		var builder = sse.newEventBuilder().name(change.eventName()).mediaType(MediaType.APPLICATION_JSON_TYPE);
		return switch (change) {
			case TournamentChange.TournamentDeleted d -> Optional.empty();
			case TournamentChange.MatchUpdated m -> Optional.of(builder.data(MatchResponse.class, m.match()).build());
			case TournamentChange.BracketChanged b ->
				Optional.of(builder.data(Map.class, Map.of("tournamentId", b.tournamentId())).build());
			case TournamentChange.TournamentUpdated t -> {
				if (!t.tournament().isVisibleTo(subscriber.viewerId())) {
					unsubscribe(change.tournamentId(), subscriber);
					yield Optional.empty();
				}
				var response = TournamentResponseMapper.toResponse(t.tournament(), subscriber.viewerId());
				yield Optional.of(builder.data(TournamentResponse.class, response).build());
			}
		};
	}

	private void keepAlive() {
		if (sse == null) {
			return;
		}
		var comment = sse.newEventBuilder().comment("keep-alive").build();
		subscribers.forEach((tournamentId, current) -> current.forEach(s -> send(tournamentId, s, comment)));
	}

	private void send(Long tournamentId, Subscriber subscriber, OutboundSseEvent event) {
		if (subscriber.sink().isClosed()) {
			unsubscribe(tournamentId, subscriber);
			return;
		}
		subscriber.sink().send(event).whenComplete((result, error) -> {
			if (error != null) {
				// Usually a client that went away; dropped so later events skip it
				LOG.debugf(error, "Dropping a subscriber of tournament %s after a failed send", tournamentId);
				unsubscribe(tournamentId, subscriber);
			}
		});
	}

	private void unsubscribe(Long tournamentId, Subscriber subscriber) {
		subscribers.computeIfPresent(tournamentId, (id, current) -> {
			current.remove(subscriber);
			return current.isEmpty() ? null : current;
		});
		if (!subscriber.sink().isClosed()) {
			subscriber.sink().close();
		}
	}
}
