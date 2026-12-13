package com.mentalfrostbyte.jello.managers.util.profile;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Server rules of a profile ({@link Profile#servers}): which joins switch to it.
 * <ul>
 *   <li>{@code mc.hypixel.net}: that host, on any port. {@code play.example.net:25566}: that host on that port only.</li>
 *   <li>{@code *.hypixel.net}: any subdomain, and {@code hypixel.net} itself. {@code *} matches any run of characters
 *   anywhere in the host.</li>
 *   <li>{@code singleplayer}: a singleplayer world.</li>
 * </ul>
 * Hosts compare case-insensitively, without a trailing dot, and port 25565 is the same as no port. When several
 * profiles match, the most specific rule wins: an exact host before a wildcard, a longer pattern before a shorter one.
 */
public final class ProfileRules {
    public static final String SINGLEPLAYER = "singleplayer";
    private static final String DEFAULT_PORT = ":25565";

    private ProfileRules() {
    }

    /** The rule as stored (lower case, no default port), or null when it is blank or not a usable pattern. */
    public static @Nullable String normalizeRule(@Nullable String rule) {
        String normalized = normalizeAddress(rule);
        if (normalized == null || normalized.contains(" ") || normalized.contains("/")) {
            return null;
        }
        return normalized;
    }

    /** {@code Play.Example.NET.:25565} → {@code play.example.net}; null for blank. */
    public static @Nullable String normalizeAddress(@Nullable String address) {
        if (address == null) {
            return null;
        }
        String text = address.trim().toLowerCase(Locale.ROOT);
        if (text.endsWith(DEFAULT_PORT)) {
            text = text.substring(0, text.length() - DEFAULT_PORT.length());
        }
        int colon = text.lastIndexOf(':');
        String host = colon >= 0 && text.indexOf(':') == colon ? text.substring(0, colon) : text;
        String port = colon >= 0 && text.indexOf(':') == colon ? text.substring(colon) : "";
        while (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        text = host + port;
        return text.isEmpty() || host.isEmpty() ? null : text;
    }

    /**
     * Whether {@code rule} matches the joined {@code target}: a server address, or {@link #SINGLEPLAYER}. A rule
     * without a port matches the host on any port.
     */
    public static boolean matches(String rule, String target) {
        String pattern = normalizeRule(rule);
        String address = normalizeAddress(target);
        if (pattern == null || address == null) {
            return false;
        }
        if (pattern.equals(SINGLEPLAYER) || address.equals(SINGLEPLAYER)) {
            return pattern.equals(address);
        }
        String host = address;
        if (!hasPort(pattern) && hasPort(address)) {
            host = address.substring(0, address.lastIndexOf(':'));
        }
        if (glob(pattern, host)) {
            return true;
        }
        // "*.hypixel.net" also means hypixel.net itself.
        return pattern.startsWith("*.") && glob(pattern.substring(2), host);
    }

    /** Higher is more specific: exact rules rank above every wildcard rule, then longer patterns rank higher. */
    public static int specificity(String rule) {
        String pattern = normalizeRule(rule);
        if (pattern == null) {
            return -1;
        }
        return (pattern.contains("*") ? 0 : 1_000) + pattern.replace("*", "").length();
    }

    /** The most specific of {@code rules} that matches {@code target}, or null. */
    public static @Nullable String bestMatch(List<String> rules, String target) {
        String best = null;
        for (String rule : rules) {
            if (matches(rule, target) && (best == null || specificity(rule) > specificity(best))) {
                best = rule;
            }
        }
        return best;
    }

    private static boolean hasPort(String address) {
        int colon = address.lastIndexOf(':');
        return colon >= 0 && address.indexOf(':') == colon;
    }

    /** {@code *} matches any run of characters (also none). */
    private static boolean glob(String pattern, String text) {
        int p = 0;
        int t = 0;
        int star = -1;
        int mark = 0;
        while (t < text.length()) {
            if (p < pattern.length() && pattern.charAt(p) != '*' && pattern.charAt(p) == text.charAt(t)) {
                p++;
                t++;
            } else if (p < pattern.length() && pattern.charAt(p) == '*') {
                star = p++;
                mark = t;
            } else if (star >= 0) {
                p = star + 1;
                t = ++mark;
            } else {
                return false;
            }
        }
        while (p < pattern.length() && pattern.charAt(p) == '*') {
            p++;
        }
        return p == pattern.length();
    }
}
