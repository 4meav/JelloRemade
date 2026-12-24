package com.mentalfrostbyte.jello.ai.tell;

import org.jspecify.annotations.Nullable;

import java.util.regex.Pattern;

/**
 * The player's Anthropic API key: where it is kept, the local format check and how it is shown. The key itself is
 * only ever read from the shared vault ({@link com.mentalfrostbyte.jello.util.vault.TokenVault}), put in the {@code x-api-key} header to {@code api.anthropic.com}, and
 * never written to a log, a config file, an exception or the screen.
 */
public final class TellKey {
    /** The credential store's entry (Windows Credential Manager "Jello/tell-jello/anthropic"). */
    public static final String TARGET = "Jello/tell-jello/anthropic";
    /** The OpenAI-compatible service's key. */
    public static final String TARGET_OPENAI = "Jello/tell-jello/openai";

    private static final String PREFIX = "sk-ant-";
    private static final int MIN_LENGTH = 40;
    private static final Pattern ANTHROPIC_KEY = Pattern.compile("sk-ant-[A-Za-z0-9_\\-]*");
    /** Other services' key shapes: sk-…, sk-or-…, gsk_…, Bearer tokens. */
    private static final Pattern OTHER_KEY = Pattern.compile("\\b(?:sk|gsk|pk|rk)[-_][A-Za-z0-9_\\-]{8,}|(?i:bearer)\\s+[A-Za-z0-9._\\-]{8,}");
    private static final int MIN_OTHER_LENGTH = 8;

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

    /** "sk-ant-…7e21" or "sk-…7e21": what Settings shows after a key is saved. */
    public static String mask(@Nullable String key) {
        if (key == null || key.isEmpty()) {
            return "";
        }
        String tail = key.length() > 12 ? key.substring(key.length() - 4) : "";
        if (key.startsWith(PREFIX)) {
            return PREFIX + "…" + tail;
        }
        String head = key.length() > 12 ? key.substring(0, 3) : "";
        return head + "…" + tail;
    }

    /** Removes anything that looks like a key from text that may be shown or logged (provider error messages). */
    public static String redact(@Nullable String text) {
        if (text == null) {
            return "";
        }
        String out = ANTHROPIC_KEY.matcher(text).replaceAll(PREFIX + "…");
        return OTHER_KEY.matcher(out).replaceAll("…");
    }

    /** {@link #redact(String)}, and every copy of {@code key} itself. */
    public static String redact(@Nullable String text, @Nullable String key) {
        String out = text == null ? "" : text;
        if (key != null && key.length() >= 4) {
            out = out.replace(key, "…");
        }
        return redact(out);
    }

    /** Where {@code provider}'s key is kept, or null when it takes none. */
    public static @Nullable String target(TellProvider provider) {
        return switch (provider) {
            case ANTHROPIC -> TARGET;
            case OPENAI -> TARGET_OPENAI;
            case OLLAMA, BUILT_IN -> null;
        };
    }

    /** The local check for {@code provider}: Anthropic's shape, or for other services 8+ characters and no spaces. */
    public static boolean looksRight(TellProvider provider, @Nullable String key) {
        if (provider == TellProvider.ANTHROPIC) {
            return looksRight(key);
        }
        if (key == null || key.length() < MIN_OTHER_LENGTH) {
            return false;
        }
        for (int i = 0; i < key.length(); i++) {
            if (Character.isWhitespace(key.charAt(i)) || Character.isISOControl(key.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
