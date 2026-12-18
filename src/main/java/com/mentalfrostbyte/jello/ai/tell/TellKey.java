package com.mentalfrostbyte.jello.ai.tell;

import org.jspecify.annotations.Nullable;

import java.util.regex.Pattern;

/**
 * The player's Anthropic API key: where it is kept, the local format check and how it is shown. The key itself is
 * only ever read from the {@link SecretStore}, put in the {@code x-api-key} header to {@code api.anthropic.com}, and
 * never written to a log, a config file, an exception or the screen.
 */
public final class TellKey {
    /** The credential store's entry (Windows Credential Manager "Jello/tell-jello/anthropic"). */
    public static final String TARGET = "Jello/tell-jello/anthropic";

    private static final String PREFIX = "sk-ant-";
    private static final int MIN_LENGTH = 40;
    private static final Pattern ANY_KEY = Pattern.compile("sk-ant-[A-Za-z0-9_\\-]*");

    private TellKey() {
    }

    /** Trims what was pasted (spaces, a line break at the end). */
    public static String clean(String pasted) {
        return pasted == null ? "" : pasted.strip();
    }

    /** The local check before anything is saved or sent: starts with sk-ant-, 40 characters or more, no spaces. */
    public static boolean looksRight(@Nullable String key) {
        if (key == null || key.length() < MIN_LENGTH || !key.startsWith(PREFIX)) {
            return false;
        }
        for (int i = 0; i < key.length(); i++) {
            if (Character.isWhitespace(key.charAt(i)) || Character.isISOControl(key.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** "sk-ant-…7e21": what Settings shows after the key is saved. */
    public static String mask(@Nullable String key) {
        if (key == null || key.isEmpty()) {
            return "";
        }
        String tail = key.length() > 12 ? key.substring(key.length() - 4) : "";
        return PREFIX + "…" + tail;
    }

    /** Removes anything that looks like a key from text that may be shown or logged (provider error messages). */
    public static String redact(@Nullable String text) {
        return text == null ? "" : ANY_KEY.matcher(text).replaceAll(PREFIX + "…");
    }
}
