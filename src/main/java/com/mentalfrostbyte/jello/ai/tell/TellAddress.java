package com.mentalfrostbyte.jello.ai.tell;

import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * Addresses the player types for OpenAI-compatible services and Ollama. HTTPS anywhere; plain HTTP only to this
 * computer (127.0.0.1, ::1, localhost), so a key never crosses a network in the clear.
 */
public final class TellAddress {
    private TellAddress() {
    }

    /** The base URL without a trailing slash, or null when it isn't an allowed address. */
    public static @Nullable String clean(@Nullable String typed) {
        if (typed == null) {
            return null;
        }
        String text = typed.strip();
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        URI uri = parse(text);
        if (uri == null || uri.getHost() == null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || uri.getRawUserInfo() != null) {
            return null;
        }
        return allowed(uri) ? text : null;
    }

    /** {@code base} + {@code path} as a URI, or null when the result isn't allowed. */
    public static @Nullable URI resolve(@Nullable String base, String path) {
        String clean = clean(base);
        return clean == null ? null : parse(clean + path);
    }

    /** HTTPS anywhere, HTTP to this computer only. */
    public static boolean allowed(URI uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        return "https".equals(scheme) || ("http".equals(scheme) && loopback(uri.getHost()));
    }

    /** 127.x.x.x, ::1 or localhost: no name lookup. */
    public static boolean loopback(@Nullable String host) {
        if (host == null) {
            return false;
        }
        String h = host.toLowerCase(Locale.ROOT);
        if (h.startsWith("[") && h.endsWith("]")) {
            h = h.substring(1, h.length() - 1);
        }
        if (h.equals("localhost") || h.equals("::1") || h.equals("0:0:0:0:0:0:0:1")) {
            return true;
        }
        String[] parts = h.split("\\.");
        if (parts.length != 4 || !parts[0].equals("127")) {
            return false;
        }
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3 || !part.chars().allMatch(Character::isDigit) || Integer.parseInt(part) > 255) {
                return false;
            }
        }
        return true;
    }

    /** "openrouter.ai", "127.0.0.1:11434": how errors name a service. */
    public static String shown(@Nullable String base) {
        URI uri = base == null ? null : parse(base.strip());
        if (uri == null || uri.getHost() == null) {
            return base == null ? "" : TellText.oneLine(base, 40);
        }
        return uri.getPort() > 0 ? uri.getHost() + ":" + uri.getPort() : uri.getHost();
    }

    private static @Nullable URI parse(String text) {
        try {
            return new URI(text);
        } catch (URISyntaxException e) {
            return null;
        }
    }
}
