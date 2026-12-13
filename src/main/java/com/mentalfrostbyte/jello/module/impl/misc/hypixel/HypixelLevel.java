package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Reads the network level out of a Hypixel API {@code /v2/player} response. */
public final class HypixelLevel {
	private HypixelLevel() {
	}

	/** Network level from {@code player.networkExp}; -1 when the body has no player or is not JSON. */
	public static int parse(String body) {
		try {
			JsonObject root = JsonParser.parseString(body).getAsJsonObject();
			JsonElement player = root.get("player");
			if (player == null || !player.isJsonObject()) {
				return -1;
			}
			JsonElement exp = player.getAsJsonObject().get("networkExp");
			double experience = exp == null || !exp.isJsonPrimitive() ? 0.0 : exp.getAsDouble();
			return fromExperience(experience);
		} catch (RuntimeException exception) {
			return -1;
		}
	}

	/** Hypixel's network level for {@code experience}, rounded down, at least 1. */
	public static int fromExperience(double experience) {
		double level = 1.0 + (-8750.0 + Math.sqrt(8750.0 * 8750.0 + 5000.0 * Math.max(0.0, experience))) / 2500.0;
		return Math.max(1, (int) Math.floor(level));
	}
}
