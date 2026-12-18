package com.mentalfrostbyte.jello.i18n;

/**
 * Jello's own text lookup, so the client can be translated (beta 5).
 *
 * <p>Every new piece of text a player sees goes through here: {@code JelloText.t("studio.library.title", "Library")}.
 * The key names the place; the English text is the fallback and the source the English language file is built from.
 * Arguments are written {@code {0}}, {@code {1}} in the text, so a translation can move them:
 * {@code JelloText.t("ai.mine.count", "{0} of {1}", found, wanted)}.
 *
 * <p>This is the shared stub every beta 5 lane builds against. The language lane (b5-settings) owns this file and
 * replaces the body with the real lookup (language files, the Jello Settings language choice, fallback to English)
 * without changing these signatures. Module names stay English and are never passed through here.
 */
public final class JelloText {
    private JelloText() {
    }

    /** The text for {@code key} in the player's language, or {@code english} when there is no translation. */
    public static String t(String key, String english) {
        return english;
    }

    /** As {@link #t(String, String)}, with {@code {0}}, {@code {1}}, ... replaced by {@code args} in order. */
    public static String t(String key, String english, Object... args) {
        return format(t(key, english), args);
    }

    /** Replaces {@code {n}} with {@code args[n]}; anything else, apostrophes included, stays as written. */
    public static String format(String text, Object... args) {
        if (args == null || args.length == 0 || text.indexOf('{') < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length() + 16);
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            int close = c == '{' ? text.indexOf('}', i) : -1;
            if (close > i + 1) {
                String inside = text.substring(i + 1, close);
                if (inside.chars().allMatch(Character::isDigit)) {
                    int n = Integer.parseInt(inside);
                    if (n < args.length) {
                        out.append(args[n]);
                        i = close + 1;
                        continue;
                    }
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }
}
