package com.mentalfrostbyte.jello.script;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Script values are Double, Boolean or String; this is how they read as text. */
final class ScriptValues {
    private ScriptValues() {
    }

    /** 6 → "6", 0.5 → "0.5", 1/3 → "0.33". */
    static String show(double d) {
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            return "0";
        }
        if (d == Math.rint(d) && Math.abs(d) < 1e15) {
            return Long.toString((long) d);
        }
        return BigDecimal.valueOf(d).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    static String text(Object value) {
        return switch (value) {
            case Double d -> show(d);
            case Boolean b -> b ? "true" : "false";
            default -> String.valueOf(value);
        };
    }

    static String capitalise(String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
    }

    /** "golden_apple" or "minecraft:golden_apple" → "golden apple". */
    static String itemName(String id) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        return path.replace('_', ' ').strip();
    }

    /** "golden apple" → "a golden apple", "ender pearl" → "an ender pearl". */
    static String withArticle(String name) {
        if (name.isEmpty()) {
            return name;
        }
        char c = Character.toLowerCase(name.charAt(0));
        return ("aeiou".indexOf(c) >= 0 ? "an " : "a ") + name;
    }

    /** Ids compare without "minecraft:" and case. */
    static String itemId(String id) {
        String s = id.strip().toLowerCase(Locale.ROOT);
        return s.startsWith("minecraft:") ? s.substring("minecraft:".length()) : s;
    }
}
