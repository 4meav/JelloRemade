package com.mentalfrostbyte.jello.pathing;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Baritone's settings (C5, from lane W2's proposal), wrapped by W1 inside jello.pathing.baritone so that W2's Settings screen
 * never loads a baritone.* class (plan D10). Implemented over BaritoneAPI.getSettings() + SettingsUtil.
 * <p>CR-1: these are Baritone's settings when it is installed, whichever engine runs the current job; Jello AI's own
 * settings are reached through {@code JelloAi.settings()}, not through these groups.
 */
public interface PathingSettings {

	/** Every setting except the @JavaOnly ones (logger, notifier, toaster), in Baritone's declaration order. */
	List<Entry> all();

	/** SettingsUtil.save: writes modified settings to baritone/settings.txt. Called when the screen closes. */
	void save();

	/** 07 section D.2 (6): Baritone defaults, then Sigma's safe defaults. */
	void resetToSigmaDefaults();

	enum Group {
		MOVEMENT("Movement"), PATHFINDING("Pathfinding"), RENDER("Render & colours"), BUILDER("Builder"),
		ELYTRA("Elytra"), CHAT("Chat & notifications"), MINING("Mining"), AUTOMATION("Explore, farm & follow"),
		CACHE("Cache & waypoints");

		public final String title;

		Group(String title) {
			this.title = title;
		}
	}

	/** How the screen edits the value. Anything Baritone types that has no widget is TEXT (SettingsUtil string form). */
	enum Kind { BOOLEAN, INT, LONG, FLOAT, DOUBLE, COLOR, BLOCK_LIST, ITEM_LIST, TEXT }

	interface Entry {
		String name();

		Group group();

		Kind kind();

		/** Generated from Baritone's javadoc at build time (LGPL, attributed); null when none. */
		@Nullable String description();

		boolean isModified();

		/** BOOLEAN → Boolean; INT/LONG/FLOAT/DOUBLE → Number; COLOR → Integer ARGB; BLOCK_LIST/ITEM_LIST → List<String> of ids; TEXT → String. */
		Object value();

		/** Same types as value(). */
		Object defaultValue();

		/** Writes setting.value; returns false (and changes nothing) when the value has the wrong type or is out of range. */
		boolean set(Object value);

		/** SettingsUtil.parseAndApply; false when it does not parse. */
		boolean setFromString(String text);

		/** SettingsUtil.settingValueToString. */
		String valueAsString();

		void reset();

		/** Curated slider range for numeric kinds, {min, max, step}; null means "use a text field". */
		double @Nullable [] range();
	}
}
