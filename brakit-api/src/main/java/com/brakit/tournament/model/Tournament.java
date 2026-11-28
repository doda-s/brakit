package com.brakit.tournament.model;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

public class Tournament {
	private Long id;
	private String name;
	private String description;
	private TournamentVisibility visibility;
	private int teamCountLimit;
	private TournamentSettings settings;
	private TournamentStatus status;
	private Long ownerId;
	private Set<Long> coOwnerIds;

	public Tournament(
		Long id,
		String name,
		String description,
		TournamentVisibility visibility,
		int teamCountLimit,
		TournamentSettings settings,
		TournamentStatus status,
		Long ownerId,
		Set<Long> coOwnerIds
	) {
		this.id = id;
		this.name = name;
		this.description = description;
		this.visibility = visibility;
		this.teamCountLimit = teamCountLimit;
		this.settings = settings;
		this.status = status;
		this.ownerId = ownerId;
		this.coOwnerIds = new HashSet<>(coOwnerIds);
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public TournamentVisibility getVisibility() {
		return visibility;
	}

	public void setVisibility(TournamentVisibility visibility) {
		this.visibility = visibility;
	}

	public int getTeamCountLimit() {
		return teamCountLimit;
	}

	public void setTeamCountLimit(int teamCountLimit) {
		this.teamCountLimit = teamCountLimit;
	}

	public TournamentSettings getSettings() {
		return settings;
	}

	public void setSettings(TournamentSettings settings) {
		this.settings = settings;
	}

	public TournamentStatus getStatus() {
		return status;
	}

	public void setStatus(TournamentStatus status) {
		this.status = status;
	}

	public Long getOwnerId() {
		return ownerId;
	}

	public void setOwnerId(Long ownerId) {
		this.ownerId = ownerId;
	}

	public Set<Long> getCoOwnerIds() {
		return Set.copyOf(coOwnerIds);
	}

	public static Tournament create(
		String name,
		String description,
		TournamentVisibility visibility,
		int teamCountLimit,
		TournamentSettings settings,
		Long ownerId
	) {
		return new Tournament(null, name, description, visibility, teamCountLimit, settings,
				TournamentStatus.SCHEDULED, ownerId, Set.of());
	}

	public boolean isCreatedBy(Long userId) {
		return ownerId.equals(userId);
	}

	// True for the creator and the co-owners
	public boolean isManagedBy(Long userId) {
		return roleOf(userId).isPresent();
	}

	public Optional<TournamentRole> roleOf(Long userId) {
		if (isCreatedBy(userId)) {
			return Optional.of(TournamentRole.CREATOR);
		}
		if (coOwnerIds.contains(userId)) {
			return Optional.of(TournamentRole.CO_OWNER);
		}
		return Optional.empty();
	}

	public boolean isVisibleTo(Optional<Long> viewerId) {
		return visibility == TournamentVisibility.PUBLIC || viewerId.filter(this::isManagedBy).isPresent();
	}

	// False when the user already manages the tournament, as creator or co-owner
	public boolean addCoOwner(Long userId) {
		return !isCreatedBy(userId) && coOwnerIds.add(userId);
	}

	// False when the user isn't a co-owner
	public boolean removeCoOwner(Long userId) {
		return coOwnerIds.remove(userId);
	}

	public Tournament copy() {
		return new Tournament(id, name, description, visibility, teamCountLimit, settings, status, ownerId, coOwnerIds);
	}

	// Whether this update keeps everything that is frozen once the bracket exists (RN05)
	public boolean keepsBracketRules(TournamentUpdate update) {
		var after = copy().apply(update);
		return after.teamCountLimit == teamCountLimit && after.settings.hasSameResultRulesAs(settings);
	}

	// RN03: the tournament is under way once a match starts or is decided by the owners
	public Tournament markInProgress() {
		if (status == TournamentStatus.SCHEDULED) {
			this.status = TournamentStatus.IN_PROGRESS;
		}
		return this;
	}

	// RN03: the final is over
	public Tournament finish() {
		this.status = TournamentStatus.FINISHED;
		return this;
	}

	public Tournament resetToScheduled() {
		this.status = TournamentStatus.SCHEDULED;
		return this;
	}

	public Tournament apply(TournamentUpdate update) {
		this.name = update.name().orElse(name);
		this.description = update.description().orElse(description);
		this.visibility = update.visibility().orElse(visibility);
		this.teamCountLimit = update.teamCountLimit().orElse(teamCountLimit);
		// Rebuilt as a whole so the forfeit score is checked against the fields that weren't sent
		this.settings = new TournamentSettings(
			update.format().orElse(settings.format()),
			update.pointsPerWin().orElse(settings.pointsPerWin()),
			update.forfeitWinnerScore().orElse(settings.forfeitWinnerScore()),
			update.forfeitLoserScore().orElse(settings.forfeitLoserScore()),
			update.tiebreakMode().orElse(settings.tiebreakMode()),
			update.matchDurationSeconds().orElse(settings.matchDurationSeconds()));
		return this;
	}
}
