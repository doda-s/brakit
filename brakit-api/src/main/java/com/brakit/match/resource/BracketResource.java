package com.brakit.match.resource;

import com.brakit.auth.CurrentUser;
import com.brakit.match.service.BracketService;

import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

// The bracket is read through MatchResource; these endpoints generate and reset it
@Path("/api/tournaments/{tournamentId}/bracket")
@Authenticated
public class BracketResource {

	@Inject BracketService bracketService;
	@Inject CurrentUser currentUser;

	@POST()
	public Response generateBracket(@PathParam("tournamentId") Long tournamentId) {
		var response = bracketService.generateBracket(tournamentId, currentUser.requireId());
		return Response.status(Response.Status.CREATED).entity(response).build();
	}

	@DELETE()
	public Response resetBracket(@PathParam("tournamentId") Long tournamentId) {
		bracketService.resetBracket(tournamentId, currentUser.requireId());
		return Response.status(Response.Status.NO_CONTENT).build();
	}
}
