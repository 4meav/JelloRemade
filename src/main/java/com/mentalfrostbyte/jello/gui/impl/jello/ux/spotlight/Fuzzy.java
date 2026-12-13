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
        if (q.isEmpty()) {
            return new Match(0, new int[0]);
        }
        return matchLower(q, text, text.toLowerCase(Locale.ROOT));
    }

    /**
     * {@link #match} for a query already lower-cased and trimmed (non-empty) and a text with its lower-cased copy, so
     * a search over the whole index lower-cases nothing per keystroke.
     */
    public static Match matchLower(String q, String text, String t) {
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

    /**
     * Where {@code q} (lower-cased) first occurs in {@code t} (the lower-cased {@code text}) at the start of a word, or
     * -1. For long texts such as descriptions, where a loose subsequence would match almost anything.
     */
    public static int wordIndex(String q, String text, String t) {
        int from = 0;
        while (from <= t.length() - q.length()) {
            int idx = t.indexOf(q, from);
            if (idx < 0) {
                return -1;
            }
            if (wordStart(text, idx)) {
                return idx;
            }
            from = idx + 1;
        }
        return -1;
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
