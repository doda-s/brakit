package com.brakit.match.resource;

import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement;
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirementsSet;

import com.brakit.auth.CurrentUser;
import com.brakit.auth.OpenApiSecurity;
import com.brakit.match.dto.request.ResultRequest;
import com.brakit.match.dto.request.ScoreIncrementRequest;
import com.brakit.match.dto.request.ScoreRequest;
import com.brakit.match.dto.request.TeamRequest;
import com.brakit.match.service.MatchControlService;
import com.brakit.match.service.MatchService;

import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;

@Path("/api/tournaments/{tournamentId}/matches")
public class MatchResource {

	@Inject MatchService matchService;
	@Inject MatchControlService matchControlService;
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

	// Actions that finish a match also change the next match of the bracket and, after the final, the
	// tournament; clients should reload the bracket rather than update only the returned match

	@POST()
	@Authenticated
	@Path("/{matchId}/start")
	public Response start(@PathParam("tournamentId") Long tournamentId, @PathParam("matchId") Long matchId) {
		var response = matchControlService.start(tournamentId, matchId, currentUser.requireId());
		return Response.status(Response.Status.OK).entity(response).build();
	}

	@PATCH()
	@Authenticated
	@Path("/{matchId}/score")
	public Response setScore(
		@PathParam("tournamentId") Long tournamentId,
		@PathParam("matchId") Long matchId,
		@Valid @NotNull ScoreRequest request
	) {
		var response = matchControlService.setScore(tournamentId, matchId, request, currentUser.requireId());
		return Response.status(Response.Status.OK).entity(response).build();
	}

	@POST()
	@Authenticated
	@Path("/{matchId}/score/increment")
	public Response incrementScore(
		@PathParam("tournamentId") Long tournamentId,
		@PathParam("matchId") Long matchId,
		@Valid @NotNull ScoreIncrementRequest request
	) {
		var response = matchControlService.incrementScore(tournamentId, matchId, request, currentUser.requireId());
		return Response.status(Response.Status.OK).entity(response).build();
	}

	@POST()
	@Authenticated
	@Path("/{matchId}/finish")
	public Response finish(@PathParam("tournamentId") Long tournamentId, @PathParam("matchId") Long matchId) {
		var response = matchControlService.finishByScore(tournamentId, matchId, currentUser.requireId());
		return Response.status(Response.Status.OK).entity(response).build();
	}

	@POST()
	@Authenticated
	@Path("/{matchId}/winner")
	public Response declareWinner(
		@PathParam("tournamentId") Long tournamentId,
		@PathParam("matchId") Long matchId,
		@Valid @NotNull TeamRequest request
	) {
		var response = matchControlService.declareWinner(tournamentId, matchId, request.teamId(), currentUser.requireId());
		return Response.status(Response.Status.OK).entity(response).build();
	}

	@POST()
	@Authenticated
	@Path("/{matchId}/disqualify")
	public Response disqualify(
		@PathParam("tournamentId") Long tournamentId,
		@PathParam("matchId") Long matchId,
		@Valid @NotNull TeamRequest request
	) {
		var response = matchControlService.disqualify(tournamentId, matchId, request.teamId(), currentUser.requireId());
		return Response.status(Response.Status.OK).entity(response).build();
	}

	@PUT()
	@Authenticated
	@Path("/{matchId}/result")
	public Response correctResult(
		@PathParam("tournamentId") Long tournamentId,
		@PathParam("matchId") Long matchId,
		@Valid @NotNull ResultRequest request
	) {
		var response = matchControlService.correctResult(tournamentId, matchId, request, currentUser.requireId());
		return Response.status(Response.Status.OK).entity(response).build();
	}

	@POST()
	@Authenticated
	@Path("/{matchId}/timer/pause")
	public Response pauseTimer(@PathParam("tournamentId") Long tournamentId, @PathParam("matchId") Long matchId) {
		var response = matchControlService.pauseTimer(tournamentId, matchId, currentUser.requireId());
		return Response.status(Response.Status.OK).entity(response).build();
	}

	@POST()
	@Authenticated
	@Path("/{matchId}/timer/resume")
	public Response resumeTimer(@PathParam("tournamentId") Long tournamentId, @PathParam("matchId") Long matchId) {
		var response = matchControlService.resumeTimer(tournamentId, matchId, currentUser.requireId());
		return Response.status(Response.Status.OK).entity(response).build();
	}
}
