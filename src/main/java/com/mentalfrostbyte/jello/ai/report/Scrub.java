package com.mentalfrostbyte.jello.ai.report;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Takes coordinates, server addresses and player names out of a line before it leaves the computer. Rather too much than
 * too little: "5 x 5" goes with the coordinates.
 *
 * @param coordinates leave coordinates in
 * @param server      leave the server in
 * @param names       leave player names in
 * @param servers     the server's address and its name in the list
 * @param players     every player name seen, the player's own too
 */
record Scrub(boolean coordinates, boolean server, boolean names, Collection<String> servers, Collection<String> players) {
    private static final String GONE = "…";
    private static final String NUMBER = "[-−+~]?\\d+(?:\\.\\d+)?";
    /** "x 100", "Y: −58", "z=3". */
    private static final Pattern AXIS = Pattern.compile("(?i)(?<![a-z])[xyz]\\s*[:=]?\\s*" + NUMBER);
    /** Two or more numbers with only separators between them. */
    private static final Pattern RUN = Pattern.compile("(?i)" + NUMBER + "(?:(?:[\\s,;:/|()×~]|(?<![a-z])[xyz](?![a-z])|\\band\\b|\\bby\\b)+" + NUMBER + ")+");
    private static final Pattern ADDRESS = Pattern.compile("(?i)(?<![\\w.-])(?:\\d{1,3}(?:\\.\\d{1,3}){3}|(?:[\\w-]+\\.)+[a-z]{2,24})(?::\\d{1,5})?(?![\\w-])"
            + "|\\[?(?:[0-9a-f]{0,4}:){3,7}[0-9a-f]{0,4}]?(?::\\d{1,5})?");

    /** Every switch on: nothing is taken out. */
    boolean all() {
        return this.coordinates && this.server && this.names;
    }

    String clean(String text) {
        String out = text;
        if (!this.server) {
            for (String s : longestFirst(this.servers)) {
                out = replace(out, s, "(?::\\d{1,5})?");
            }
            out = ADDRESS.matcher(out).replaceAll(GONE);
        }
        if (!this.names) {
            for (String name : longestFirst(this.players)) {
                out = replace(out, name, "");
            }
        }
        if (!this.coordinates) {
            out = RUN.matcher(out).replaceAll(GONE);
            out = AXIS.matcher(out).replaceAll(GONE);
        }
        return out;
    }

    private static List<String> longestFirst(Collection<String> words) {
        return words.stream().filter(w -> w != null && !w.isBlank()).distinct().sorted(Comparator.comparingInt(String::length).reversed()).toList();
    }

    /** Whole words only, any case, with {@code tail} (a pattern) when it follows. */
    private static String replace(String text, String word, String tail) {
        return Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(word.strip()) + tail + "(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                .matcher(text).replaceAll(Matcher.quoteReplacement(GONE));
    }
}
