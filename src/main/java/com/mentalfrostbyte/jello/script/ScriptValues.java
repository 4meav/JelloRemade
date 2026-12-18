package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.i18n.JelloLanguage;
import com.mentalfrostbyte.jello.i18n.JelloText;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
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

    /** A number as the player reads it, in Jello's language: 0.5 is "0,5" in German. Whole numbers have no decimals. */
    static String display(double d) {
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            return "0";
        }
        NumberFormat format = NumberFormat.getNumberInstance(Locale.forLanguageTag(JelloText.language().tag()));
        format.setGroupingUsed(false);
        format.setMaximumFractionDigits(2);
        format.setRoundingMode(RoundingMode.HALF_UP);
        return format.format(d);
    }

    /** A value as the player reads it: numbers in Jello's language ({@link #display(double)}), the rest as {@link #text}. */
    static String display(Object value) {
        return value instanceof Double d ? display(d.doubleValue()) : text(value);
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

    /**
     * An item as the player reads it: Minecraft's name in Jello's language ("golden apple", "Goldener Apfel"), or the id
     * as words when Minecraft has none. For the words shown only: the script and what it runs keep the id.
     */
    static String itemName(String id) {
        String name = ScriptItemNames.name(id);
        return name != null ? name : plainItemName(id);
    }

    /** The id as words, for an item Minecraft doesn't name: "modded_gem" as "modded gem". */
    static String plainItemName(String id) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        return path.replace('_', ' ').strip();
    }

    /**
     * Whether English says "an" before this item ("an ender pearl"). The article is English's: each language's sentence
     * has its own, so only English picks its "an" sentence.
     */
    static boolean an(String name) {
        return JelloText.language() == JelloLanguage.ENGLISH && !name.isEmpty()
                && "aeiou".indexOf(Character.toLowerCase(name.charAt(0))) >= 0;
    }

    /** Ids compare without "minecraft:" and case. */
    static String itemId(String id) {
        String s = id.strip().toLowerCase(Locale.ROOT);
        return s.startsWith("minecraft:") ? s.substring("minecraft:".length()) : s;
    }
}
