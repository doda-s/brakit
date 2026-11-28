package com.brakit.match.format;

import java.util.EnumMap;
import java.util.Map;

import com.brakit.tournament.model.TournamentFormat;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

// Looks up the BracketFormat bean of each tournament format
@ApplicationScoped
public class BracketFormats {

	private final Map<TournamentFormat, BracketFormat> byFormat = new EnumMap<>(TournamentFormat.class);

	@Inject
	BracketFormats(Instance<BracketFormat> formats) {
		formats.forEach(f -> byFormat.put(f.format(), f));
	}

	public BracketFormat of(TournamentFormat format) {
		var bracketFormat = byFormat.get(format);
		if (bracketFormat == null) {
			throw new IllegalStateException("No bracket format for " + format);
		}
		return bracketFormat;
	}
}
