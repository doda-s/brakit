package com.brakit.match.resource;

import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirementsSet;

import com.brakit.auth.CurrentUser;
import com.brakit.auth.OpenApiSecurity;
import com.brakit.match.service.MatchService;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

@Path("/api/tournaments/{tournamentId}/matches")
public class MatchResource {

	@Inject MatchService matchService;
	@Inject CurrentUser currentUser;

	@GET()
	// Auth is optional here: Swagger UI only sends the token to operations that declare a security requirement
	@SecurityRequirementsSet(@SecurityRequirement(name = OpenApiSecurity.SCHEME))
	@SecurityRequirementsSet()
	public Response listMatches(@PathParam("tournamentId") Long tournamentId) {
		var response = matchService.listMatches(tournamentId, currentUser.id());
		return Response.status(Response.Status.OK).entity(response).build();
	}

	@GET()
	// Auth is optional here: Swagger UI only sends the token to operations that declare a security requirement
	@SecurityRequirementsSet(@SecurityRequirement(name = OpenApiSecurity.SCHEME))
	@SecurityRequirementsSet()
	@Path("/{matchId}")
	public Response getMatch(@PathParam("tournamentId") Long tournamentId, @PathParam("matchId") Long matchId) {
		var response = matchService.getMatch(tournamentId, matchId, currentUser.id());
		return Response.status(Response.Status.OK).entity(response).build();
	}
}
