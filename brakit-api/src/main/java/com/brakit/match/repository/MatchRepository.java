package com.brakit.match.repository;

import java.util.List;
import java.util.Optional;

import com.brakit.match.entity.MatchEntity;
import com.brakit.match.model.Match;
import com.brakit.match.model.MatchStatus;

import io.quarkus.hibernate.orm.panache.PanacheRepository;
import io.quarkus.panache.common.Sort;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class MatchRepository implements PanacheRepository<MatchEntity> {

	public Match save(Match model) {
		MatchEntity entity = MatchMapper.toEntity(model);
		var savedEntity = this.getEntityManager().merge(entity);
		return MatchMapper.toModel(savedEntity);
	}

	public List<Match> saveAll(List<Match> models) {
		return models.stream().map(this::save).toList();
	}

	public Optional<Match> getByIdInTournament(Long id, Long tournamentId) {
		var entity = this.find("id = ?1 and tournamentId = ?2", id, tournamentId).firstResultOptional();
		return entity.map(MatchMapper::toModel);
	}

	// Ordered by round, then position
	public List<Match> getAllInTournament(Long tournamentId) {
		return this.find("tournamentId", Sort.by("round").and("position"), tournamentId).list().stream()
				.map(MatchMapper::toModel)
				.toList();
	}

	// A tournament's bracket exists while it has matches
	public boolean existsInTournament(Long tournamentId) {
		return this.count("tournamentId", tournamentId) > 0;
	}

	public long deleteAllInTournament(Long tournamentId) {
		return this.delete("tournamentId", tournamentId);
	}

	public boolean isTeamInMatchWithStatus(Long teamId, MatchStatus status) {
		return this.count("(team1Id = ?1 or team2Id = ?1) and status = ?2", teamId, status) > 0;
	}
}
