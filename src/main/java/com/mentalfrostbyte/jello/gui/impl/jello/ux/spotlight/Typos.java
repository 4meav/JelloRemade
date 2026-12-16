package com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * "Did you mean": the results whose name (or a word of it) is one typo from the query, or two for a query of six letters
 * or more. A typo is a wrong, missing or extra letter, or two letters swapped. Only runs when a search found nothing.
 */
final class Typos {
    private Typos() {
    }

    private record Near(PaletteItem item, int distance) {
    }

    static List<PaletteItem> closest(String query, List<PaletteItem> all, int limit) {
        String q = query.toLowerCase(Locale.ROOT).trim();
        List<PaletteItem> out = new ArrayList<>();
        if (q.length() < 3 || q.length() > 32) {
            return out;
        }

        int allowed = q.length() < 6 ? 1 : 2;
        List<Near> near = new ArrayList<>();
        for (PaletteItem item : all) {
            if (!item.isVisible()) {
                continue;
            }

            item.prepare();
            int best = distance(q, item.titleLower, allowed);
            for (String word : item.titleLower.split("[\\s_.\\-]+")) {
                best = Math.min(best, distance(q, word, allowed));
            }

            if (best <= allowed) {
                near.add(new Near(item, best));
            }
        }

        near.sort(Comparator.comparingInt(Near::distance).thenComparingInt(n -> n.item().kind.ordinal())
                .thenComparingInt(n -> n.item().title.length()).thenComparing(n -> n.item().key));
        for (Near n : near) {
            if (out.size() >= limit) {
                break;
            }

            out.add(n.item());
        }

        return out;
    }

    /** Damerau-Levenshtein distance (adjacent swaps count once), or {@code max + 1} when it is more than {@code max}. */
    static int distance(String a, String b, int max) {
        if (Math.abs(a.length() - b.length()) > max) {
            return max + 1;
        }

        int[] before = new int[b.length() + 1];
        int[] previous = new int[b.length() + 1];
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }

        for (int i = 1; i <= a.length(); i++) {
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                row[j] = Math.min(Math.min(row[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    row[j] = Math.min(row[j], before[j - 2] + 1);
                }
            }

            int[] free = before;
            before = previous;
            previous = row;
            row = free;
        }

        return Math.min(previous[b.length()], max + 1);
    }
}
