package com.mentalfrostbyte.jello.ai.tell;

import org.jspecify.annotations.Nullable;

/** Text clean-up for what is sent and what the model says back. */
public final class TellText {
    private TellText() {
    }

    /**
     * One line of plain text at most {@code max} characters: line breaks and tabs become spaces, control characters
     * and Minecraft formatting codes (§x) are dropped, runs of spaces become one, and a cut ends in "…".
     */
    public static String oneLine(@Nullable String text, int max) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(Math.min(text.length(), 256));
        boolean space = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '§') {
                i++;
                continue;
            }
            if (Character.isWhitespace(c) || Character.isISOControl(c)) {
                if (Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t') {
                    continue;
                }
                space = out.length() > 0;
                continue;
            }
            if (space) {
                out.append(' ');
                space = false;
            }
            out.append(c);
        }
        if (out.length() > max) {
            int cut = Math.max(0, max - 1);
            if (cut > 0 && Character.isHighSurrogate(out.charAt(cut - 1))) {
                cut--;
            }
            return out.substring(0, cut).stripTrailing() + "…";
        }
        return out.toString();
    }

    /** {@link #oneLine} cut without the "…" (place names: the cut name is still the name sent). */
    public static String cut(@Nullable String text, int max) {
        String line = oneLine(text, Integer.MAX_VALUE);
        if (line.length() <= max) {
            return line;
        }
        int cut = max;
        if (Character.isHighSurrogate(line.charAt(cut - 1))) {
            cut--;
        }
        return line.substring(0, cut).stripTrailing();
    }
}
