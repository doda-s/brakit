package com.brakit.event.resource;

import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirementsSet;

import com.brakit.auth.CurrentUser;
import com.brakit.auth.OpenApiSecurity;
import com.brakit.event.TournamentEventBroadcaster;
import com.brakit.tournament.service.TournamentService;

import io.smallrye.common.annotation.Blocking;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.sse.Sse;
import jakarta.ws.rs.sse.SseEventSink;

// Replaces polling: match-updated, bracket-changed and tournament-updated events, plus keep-alive comments
@Path("/api/tournaments/{tournamentId}/events")
public class TournamentEventResource {

	@Inject TournamentService tournamentService;
	@Inject TournamentEventBroadcaster broadcaster;
	@Inject CurrentUser currentUser;

	@GET()
	@Produces(MediaType.SERVER_SENT_EVENTS)
	// The visibility check reads the database, so it can't run on the event loop
	@Blocking
	// Auth is optional here: Swagger UI only sends the token to operations that declare a security requirement
	@SecurityRequirementsSet(@SecurityRequirement(name = OpenApiSecurity.SCHEME))
	@SecurityRequirementsSet()
	public void events(@PathParam("tournamentId") Long tournamentId, @Context SseEventSink sink, @Context Sse sse) {
		var viewerId = currentUser.id();
		// Same rule as reading the tournament: a private one is not found for anyone but its owners
		tournamentService.getVisible(tournamentId, viewerId);
		broadcaster.subscribe(tournamentId, viewerId, sink, sse);
	}
}
