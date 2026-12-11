package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import java.util.Locale;

/**
 * Small fuzzy matcher for the Spotlight: a contiguous match wins (earlier and at a word start is better), otherwise
 * an in-order subsequence scored by consecutive runs and word starts. Returns the matched char indices for
 * highlighting.
 */
public final class Fuzzy {
    /** A match: higher score is better; {@code indices} are positions in the text. */
    public record Match(int score, int[] indices) {
    }

    private Fuzzy() {
    }

    public static Match match(String query, String text) {
        if (query.isEmpty()) {
            return new Match(0, new int[0]);
        }
        String q = query.toLowerCase(Locale.ROOT).trim();
        String t = text.toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return new Match(0, new int[0]);
        }
        int idx = t.indexOf(q);
        if (idx >= 0) {
            int score = 1000 - idx * 4 - (t.length() - q.length());
            if (idx == 0) {
                score += 500;
            } else if (wordStart(text, idx)) {
                score += 250;
            }
            if (t.length() == q.length()) {
                score += 300;
            }
            int[] indices = new int[q.length()];
            for (int i = 0; i < indices.length; i++) {
                indices[i] = idx + i;
            }
            return new Match(score, indices);
        }

        // in-order subsequence; spaces in the query are ignored
        String compact = q.replace(" ", "");
        int[] indices = new int[compact.length()];
        int qi = 0;
        int score = 0;
        int last = -2;
        for (int ti = 0; ti < t.length() && qi < compact.length(); ti++) {
            if (t.charAt(ti) == compact.charAt(qi)) {
                score += 10;
                if (ti == last + 1) {
                    score += 15;
                }
                if (wordStart(text, ti)) {
                    score += 20;
                }
                if (ti == 0) {
                    score += 15;
                }
                if (last >= 0) {
                    score -= Math.min(10, ti - last - 1);
                }
                indices[qi++] = ti;
                last = ti;
            }
        }
        if (qi < compact.length()) {
            return null;
        }
        return new Match(score, indices);
    }

    /** True at the start of a word: after a separator, or an upper-case letter after a lower-case one (camelCase). */
    private static boolean wordStart(String text, int i) {
        if (i == 0) {
            return true;
        }
        char prev = text.charAt(i - 1);
        char c = text.charAt(i);
        return prev == ' ' || prev == '.' || prev == '_' || prev == '-' || prev == '/' || (Character.isLowerCase(prev) && Character.isUpperCase(c));
    }
}
