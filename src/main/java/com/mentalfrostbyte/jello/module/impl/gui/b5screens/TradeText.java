package com.mentalfrostbyte.jello.module.impl.gui.b5screens;

import com.mentalfrostbyte.jello.i18n.JelloText;

import java.util.Locale;

/** Trade Finder's words and matching (board 06), apart from the game so tests can check them. */
public final class TradeText {
    private TradeText() {
    }

    /** True when every word of the query is in the name ("mend" finds Mending, "prot 4" does not find Protection IV). */
    public static boolean matches(String query, String name) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return false;
        }
        String n = name.toLowerCase(Locale.ROOT);
        for (String word : q.split("\\s+")) {
            if (!n.contains(word)) {
                return false;
            }
        }
        return true;
    }

    /** "58 m", "140 m", "1.2 km". */
    public static String distance(double blocks) {
        if (blocks < 1000.0) {
            return JelloText.t("b5screens.trades.metres", "{0} m", Math.round(blocks));
        }
        return JelloText.t("b5screens.trades.kilometres", "{0} km", String.format(Locale.ROOT, "%.1f", blocks / 1000.0));
    }

    /** "9 emeralds", "1 emerald", "a book", "24 paper": one side of what a trade asks for. */
    public static String part(int count, String name, boolean emerald) {
        if (emerald) {
            return count == 1 ? JelloText.t("b5screens.trades.emerald", "1 emerald")
                    : JelloText.t("b5screens.trades.emeralds", "{0} emeralds", count);
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (count == 1) {
            boolean vowel = !lower.isEmpty() && "aeiou".indexOf(lower.charAt(0)) >= 0;
            return vowel ? JelloText.t("b5screens.trades.anItem", "an {0}", lower) : JelloText.t("b5screens.trades.aItem", "a {0}", lower);
        }
        return JelloText.t("b5screens.trades.items", "{0} {1}", count, lower);
    }

    /** "9 emeralds and a book", or one part alone. */
    public static String cost(String first, String second) {
        return second == null || second.isEmpty() ? first : JelloText.t("b5screens.trades.and", "{0} and {1}", first, second);
    }

    /** "seen 2 days ago" once a record is a day old (prices move with demand); null before that. */
    public static String age(long millis) {
        long days = millis / 86_400_000L;
        if (days < 1) {
            return null;
        }
        return days == 1 ? JelloText.t("b5screens.trades.dayAgo", "seen 1 day ago") : JelloText.t("b5screens.trades.daysAgo", "seen {0} days ago", days);
    }

    /** "Librarian · town hall · 140 m": any part may be missing. */
    public static String where(String profession, String place, String distance, String age) {
        StringBuilder line = new StringBuilder(profession);
        for (String part : new String[]{place, distance, age}) {
            if (part != null && !part.isEmpty()) {
                line.append(RecapText.DOT).append(part);
            }
        }
        return line.toString();
    }
}
