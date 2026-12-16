package com.mentalfrostbyte.jello.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** Tolerant readers for the service's JSON: a missing or mistyped field reads as the fallback, never as an exception. */
public final class NetJson {
    private NetJson() {
    }

    public static @Nullable JsonObject obj(@Nullable JsonObject parent, String key) {
        if (parent == null) {
            return null;
        }

        JsonElement element = parent.get(key);
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    public static @Nullable String str(@Nullable JsonObject parent, String key) {
        if (parent == null) {
            return null;
        }

        JsonElement element = parent.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
    }

    public static String str(@Nullable JsonObject parent, String key, String fallback) {
        String value = str(parent, key);
        return value == null ? fallback : value;
    }

    public static boolean bool(@Nullable JsonObject parent, String key, boolean fallback) {
        if (parent == null) {
            return fallback;
        }

        JsonElement element = parent.get(key);
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean()
                ? element.getAsBoolean() : fallback;
    }

    public static long num(@Nullable JsonObject parent, String key, long fallback) {
        Double value = number(parent, key);
        return value == null ? fallback : value.longValue();
    }

    public static double real(@Nullable JsonObject parent, String key, double fallback) {
        Double value = number(parent, key);
        return value == null ? fallback : value;
    }

    private static @Nullable Double number(@Nullable JsonObject parent, String key) {
        if (parent == null) {
            return null;
        }

        JsonElement element = parent.get(key);
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()
                ? element.getAsDouble() : null;
    }

    /** A uuid with or without hyphens; null when it is neither. */
    public static @Nullable UUID uuid(@Nullable String text) {
        if (text == null) {
            return null;
        }

        String hex = text.replace("-", "");
        if (hex.length() != 32) {
            return null;
        }

        try {
            return new UUID(Long.parseUnsignedLong(hex.substring(0, 16), 16), Long.parseUnsignedLong(hex.substring(16), 16));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static @Nullable UUID uuid(@Nullable JsonObject parent, String key) {
        return uuid(str(parent, key));
    }

    /** The array's objects mapped through {@code read}, leaving out the ones it rejects. */
    public static <T> List<T> list(@Nullable JsonObject parent, String key, Function<JsonObject, @Nullable T> read) {
        List<T> out = new ArrayList<>();
        if (parent == null) {
            return out;
        }

        JsonElement element = parent.get(key);
        if (element == null || !element.isJsonArray()) {
            return out;
        }

        JsonArray array = element.getAsJsonArray();
        for (JsonElement item : array) {
            if (item.isJsonObject()) {
                T value = read.apply(item.getAsJsonObject());
                if (value != null) {
                    out.add(value);
                }
            }
        }

        return out;
    }

    public static JsonObject of(Object... pairs) {
        JsonObject out = new JsonObject();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            String key = (String) pairs[i];
            Object value = pairs[i + 1];
            if (value == null) {
                continue;
            }

            switch (value) {
                case String s -> out.addProperty(key, s);
                case Boolean b -> out.addProperty(key, b);
                case Number n -> out.addProperty(key, n);
                case JsonElement e -> out.add(key, e);
                default -> out.addProperty(key, value.toString());
            }
        }

        return out;
    }
}
