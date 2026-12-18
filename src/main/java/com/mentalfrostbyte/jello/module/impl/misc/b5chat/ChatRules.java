package com.mentalfrostbyte.jello.module.impl.misc.b5chat;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a chat line is, from its text alone (beta 5, board 05): who sent it, whether it is party or private chat, and where
 * coordinates are in it. Servers format chat in many ways, so these are patterns for the common ones: vanilla
 * ({@code <name> text}, whispers), rank-prefixed chat ({@code [MVP+] name: text}), {@code Party > ...},
 * {@code From name: ...}, {@code [name -> me]}, with or without a timestamp in front ({@code [21:02] ...}).
 */
public final class ChatRules {
    private static final String NAME = "[A-Za-z0-9_]{1,16}";
    /** Leading bracketed tags such as a timestamp or a rank. */
    private static final String TAGS = "(?:\\[[^\\]]{0,24}\\]\\s*)*";
    private static final Pattern ANGLE = Pattern.compile("^" + TAGS + "<(?:\\[[^\\]]{0,24}\\]\\s*)?(" + NAME + ")>");
    private static final Pattern NAME_TOKEN = Pattern.compile(NAME);
    private static final Pattern PARTY = Pattern.compile("^" + TAGS + "(?:party|p)\\s*(?:>|»|:)|^" + TAGS + "\\((?:party)\\)|\\[party\\]",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PRIVATE = Pattern.compile("^" + TAGS + "(?:from|to)\\s+" + TAGS + NAME + "\\s*:"
            + "|^" + TAGS + NAME + " whispers to you:|^" + TAGS + "you whisper to " + NAME + ":"
            + "|\\[(?:" + NAME + "|me) -> (?:" + NAME + "|me)\\]", Pattern.CASE_INSENSITIVE);
    /** x y z, separated by spaces or commas; y between -64 and 320. */
    private static final Pattern TRIPLE = Pattern.compile("(?<![\\w.-])(-?\\d{1,8})(?:\\s*,\\s*|\\s+)(-?\\d{1,3})(?:\\s*,\\s*|\\s+)(-?\\d{1,8})(?![\\w.])");
    private static final Pattern PAIR = Pattern.compile("(?<![\\w.-])(-?\\d{2,8})(?:\\s*,\\s*|\\s+)(-?\\d{2,8})(?![\\w.])");
    private static final Pattern EXACT = Pattern.compile("-?\\d{1,8} -?\\d{1,3} -?\\d{1,8}");

    private ChatRules() {
    }

    /** Coordinates in a line: where they are in the text and the numbers. */
    public record Coords(int start, int end, int x, int y, int z) {
        public String text() {
            return this.x + " " + this.y + " " + this.z;
        }
    }

    /** The sender of a chat line, or null for a line that does not look like someone talking. */
    public static @Nullable String sender(String text) {
        Matcher angle = ANGLE.matcher(text);
        if (angle.find()) {
            return angle.group(1);
        }
        int colon = text.indexOf(": ");
        if (colon <= 0) {
            return null;
        }
        String head = text.substring(0, colon);
        if (head.length() > 64) {
            return null;
        }
        String last = null;
        Matcher token = NAME_TOKEN.matcher(head.replaceAll("\\[[^\\]]*\\]", " "));
        while (token.find()) {
            last = token.group();
        }
        // "Party > name", "From name", "Guild > name": the name is the last word before the colon
        return last;
    }

    /**
     * Where the speaker part of a line ends: just after "&lt;name&gt;", or at the ": " after the speaker. -1 for a line that
     * does not look like someone talking ("RiverKite joined the game").
     */
    public static int speakerEnd(String text) {
        Matcher angle = ANGLE.matcher(text);
        if (angle.find()) {
            return angle.end();
        }
        return sender(text) == null ? -1 : text.indexOf(": ");
    }

    /**
     * The one name in {@code names} that is {@code name}, case ignored; null when none is, or when more than one is (an
     * offline server can have both "kite" and "Kite"): no answer rather than a guess.
     */
    public static @Nullable String uniqueName(@Nullable String name, Iterable<String> names) {
        if (name == null) {
            return null;
        }
        String found = null;
        for (String candidate : names) {
            if (candidate.equalsIgnoreCase(name)) {
                if (found != null) {
                    return null;
                }
                found = candidate;
            }
        }
        return found;
    }

    public static boolean party(String text) {
        return PARTY.matcher(text).find();
    }

    public static boolean privateMessage(String text) {
        return PRIVATE.matcher(text).find();
    }

    /** True when the line contains one of {@code words} as a whole word, case ignored. */
    public static boolean anyWord(String text, List<String> words) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String word : words) {
            String w = word.toLowerCase(Locale.ROOT).trim();
            if (w.isEmpty()) {
                continue;
            }
            int at = lower.indexOf(w);
            while (at >= 0) {
                boolean before = at == 0 || !Character.isLetterOrDigit(lower.charAt(at - 1));
                int end = at + w.length();
                boolean after = end >= lower.length() || !Character.isLetterOrDigit(lower.charAt(end));
                if (before && after) {
                    return true;
                }
                at = lower.indexOf(w, at + 1);
            }
        }
        return false;
    }

    /** Every x y z in the text. */
    public static List<Coords> coords(String text) {
        List<Coords> found = new ArrayList<>();
        Matcher m = TRIPLE.matcher(text);
        while (m.find()) {
            int y = Integer.parseInt(m.group(2));
            if (y >= -64 && y <= 320) {
                found.add(new Coords(m.start(), m.end(), Integer.parseInt(m.group(1)), y, Integer.parseInt(m.group(3))));
            }
        }
        return found;
    }

    /** "812 64 -1204" exactly, as a coordinate link carries it. */
    public static boolean isCoords(String value) {
        return EXACT.matcher(value).matches();
    }

    /**
     * True when the message names a place within {@code radius} blocks (x and z) of one of {@code places} ({x, z} pairs):
     * an x y z, or an x z pair of two-digit-or-longer numbers.
     */
    public static boolean namesPlace(String message, List<int[]> places, int radius) {
        for (Coords c : coords(message)) {
            if (near(c.x(), c.z(), places, radius)) {
                return true;
            }
        }
        Matcher pair = PAIR.matcher(message);
        while (pair.find()) {
            if (near(Integer.parseInt(pair.group(1)), Integer.parseInt(pair.group(2)), places, radius)) {
                return true;
            }
        }
        return false;
    }

    private static boolean near(int x, int z, List<int[]> places, int radius) {
        for (int[] place : places) {
            if (Math.abs(x - place[0]) <= radius && Math.abs(z - place[1]) <= radius) {
                return true;
            }
        }
        return false;
    }

    /** Chat that goes to everyone: not a command. */
    public static boolean isPublic(String message) {
        return !message.isBlank() && !message.startsWith("/");
    }

    /** The coordinates replaced with dots, for streaming. */
    public static String hidden(Coords c) {
        return "••• •• •••";
    }
}
