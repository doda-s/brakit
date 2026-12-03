package com.brakit.ranking.resource;

import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirementsSet;

import com.brakit.auth.CurrentUser;
import com.brakit.auth.OpenApiSecurity;
import com.brakit.ranking.service.RankingService;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

@Path("/api/tournaments/{tournamentId}/ranking")
public class RankingResource {

	@Inject RankingService rankingService;
	@Inject CurrentUser currentUser;

	@GET()
	// Auth is optional here: Swagger UI only sends the token to operations that declare a security requirement
	@SecurityRequirementsSet(@SecurityRequirement(name = OpenApiSecurity.SCHEME))
	@SecurityRequirementsSet()
	public Response getRanking(@PathParam("tournamentId") Long tournamentId) {
		var response = rankingService.getRanking(tournamentId, currentUser.id());
		return Response.status(Response.Status.OK).entity(response).build();
	}
}
