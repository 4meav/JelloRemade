package com.mentalfrostbyte.jello.util.system.other;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

/**
 * {@code getXOrDefault} JSON helpers. Ported from upstream; pure Java.
 * <p>Fix vs upstream: Gson throws {@link ClassCastException}/{@link IllegalStateException}/
 * {@link UnsupportedOperationException} (not {@link JsonParseException}) on a type mismatch, so the
 * old code crashed on e.g. {@code "enabled": "false"}. These now fall back to the default.
 */
public class GsonUtil {
	public static boolean getBooleanOrDefault(JsonObject jsonObject, String key, boolean defaultValue) {
		JsonElement element = get(jsonObject, key);
		if (element == null) {
			return defaultValue;
		}
		try {
			if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
				return Boolean.parseBoolean(element.getAsString());
			}
			return element.getAsBoolean();
		} catch (RuntimeException e) {
			return defaultValue;
		}
	}

	public static int getIntOrDefault(JsonObject jsonObject, String key, int defaultValue) {
		JsonElement element = get(jsonObject, key);
		if (element == null) {
			return defaultValue;
		}
		try {
			return element.getAsInt();
		} catch (RuntimeException e) {
			return defaultValue;
		}
	}

	public static float getFloatOrDefault(JsonObject jsonObject, String key, float defaultValue) {
		JsonElement element = get(jsonObject, key);
		if (element == null) {
			return defaultValue;
		}
		try {
			return (float) element.getAsDouble();
		} catch (RuntimeException e) {
			return defaultValue;
		}
	}

	public static String getStringOrDefault(JsonObject jsonObject, String key, String defaultValue) {
		JsonElement element = get(jsonObject, key);
		if (element == null) {
			return defaultValue;
		}
		try {
			return element.getAsString();
		} catch (RuntimeException e) {
			return defaultValue;
		}
	}

	public static JsonObject getJSONObjectOrNull(JsonObject jsonObject, String key) {
		JsonElement element = get(jsonObject, key);
		return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
	}

	public static JsonArray getJSONArrayOrNull(JsonObject jsonObject, String key) {
		JsonElement element = get(jsonObject, key);
		return element != null && element.isJsonArray() ? element.getAsJsonArray() : null;
	}

	private static JsonElement get(JsonObject jsonObject, String key) {
		if (jsonObject == null) {
			return null;
		}
		JsonElement element = jsonObject.get(key);
		return element == null || element.isJsonNull() ? null : element;
	}
}
