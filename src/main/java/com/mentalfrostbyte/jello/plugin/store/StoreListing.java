package com.mentalfrostbyte.jello.plugin.store;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * One plugin of the store's list: what it is, where its jar is and what it runs on. Every listing passed the checks of
 * {@link #problem()}.
 *
 * @param id        the plugin's Fabric mod id; the jar must have the same
 * @param summary   one line on what it adds
 * @param minecraft the Minecraft version it is for ({@code 26.4.1})
 * @param jelloMin  the oldest Jello release it runs on, or "" for any
 * @param pluginApi the plugin API it was built for
 * @param file      its file name in the mods folder
 * @param size      in bytes
 * @param page      its page on the web, for credits and the source
 * @param notes     what the player should know before getting it (what it reads or sends), or ""
 * @param legitSafe it only adds what Jello Legit allows
 * @param kind      what it is about: {@code world}, {@code hud}, {@code combat}, {@code music} or {@code ai}, or ""
 * @param icon      the picture on its tile, one of the store screen's words ({@code map}, {@code chat}, ...), or ""
 * @param featured  it may have the big place at the top of the store
 * @param about     what it does, in a few sentences, or "" (the summary is shown then)
 * @param changes   what changed in this version, as its maker wrote it, or ""
 * @param uses      what it can use, in the store screen's words ({@code atlas}, {@code screens}, {@code online}, ...)
 */
public record StoreListing(String id, String title, String summary, String author, String version, String minecraft, String jelloMin,
                           int pluginApi, String file, String url, String sha256, long size, String license, String page, String notes,
                           boolean legitSafe, String kind, String icon, boolean featured, String about, String changes, List<String> uses) {
    /** Bigger jars are never downloaded. */
    public static final long MAX_SIZE = 32L << 20;

    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_-]{1,63}");
    private static final Pattern VERSION = Pattern.compile("[0-9][0-9A-Za-z.+_-]{0,63}");
    private static final Pattern MINECRAFT = Pattern.compile("[0-9]{1,4}(\\.[0-9]{1,4}){1,2}");
    private static final Pattern JAR = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._+()-]{0,118}\\.jar");
    private static final Pattern DEVICE = Pattern.compile("(con|prn|aux|nul|com[0-9]|lpt[0-9])(\\..*)?");
    /** Digits that don't fit a number would break comparing versions. */
    private static final Pattern LONG_NUMBER = Pattern.compile("[0-9]{10}");
    private static final Pattern GITHUB_RELEASE = Pattern.compile("/[A-Za-z0-9-]+/[A-Za-z0-9._-]+/releases/download/[^/]+/[^/]+");

    /** Why this listing can't be used, for the log; null when it is fine. */
    @Nullable String problem() {
        if (!ID.matcher(this.id).matches()) {
            return "its id is not a mod id";
        }
        for (String text : List.of(this.title, this.summary, this.author, this.license)) {
            if (text.isBlank()) {
                return "a title, summary, author or licence is missing";
            }
        }
        if (!plain(this.title, 60) || !plain(this.summary, 300) || !plain(this.author, 200) || !plain(this.license, 80) || !plain(this.notes, 1000)
                || !plain(this.about, 2000) || !plain(this.changes, 2000)) {
            return "a text is too long or has characters that don't belong";
        }
        if (!versionOk(this.version) || !this.jelloMin.isEmpty() && !versionOk(this.jelloMin)) {
            return "a version is not a version number";
        }
        if (!MINECRAFT.matcher(this.minecraft).matches()) {
            return "its Minecraft version is not a version number";
        }
        if (this.pluginApi < 1) {
            return "it names no plugin API";
        }
        if (!safeJar(this.file)) {
            return "its file name can't be used";
        }
        if (!allowedUrl(this.url)) {
            return "its address is not one Jello downloads from";
        }
        if (!this.sha256.matches("[0-9a-f]{64}")) {
            return "it has no SHA-256";
        }
        if (this.size <= 0 || this.size > MAX_SIZE) {
            return "its size is missing or over " + (MAX_SIZE >> 20) + " MB";
        }
        if (https(this.page) == null) {
            return "its page is not an https address";
        }
        return null;
    }

    private static boolean plain(String text, int max) {
        return text.length() <= max && text.chars().noneMatch(c -> Character.isISOControl(c) || c == '\u00A7');
    }

    static boolean versionOk(String version) {
        return VERSION.matcher(version).matches() && !LONG_NUMBER.matcher(version).find();
    }

    /**
     * A jar name that stays in the mods folder and is nobody else's: one plain name (no folders, drive letters, dots at
     * the front or device names), not Jello's own jar and not one the launcher tidies away.
     */
    static boolean safeJar(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return JAR.matcher(name).matches() && !name.contains("..") && !DEVICE.matcher(lower).matches()
                && !lower.equals("jello.jar") && !lower.startsWith("fabric-api-");
    }

    /**
     * Where a plugin may come from: Modrinth's file host or a GitHub release, over https, with nothing in the address
     * that could lead elsewhere. The launcher's add-on list is held to the same hosts (and, on GitHub, to named projects).
     */
    static boolean allowedUrl(String url) {
        URI uri = https(url);
        if (uri == null || uri.getRawQuery() != null || uri.getRawFragment() != null || uri.getPort() != -1
                || url.contains("..") || url.toLowerCase(Locale.ROOT).contains("%2e") || url.toLowerCase(Locale.ROOT).contains("%2f")) {
            return false;
        }
        String path = uri.getRawPath();
        return switch (uri.getHost()) {
            case "cdn.modrinth.com" -> path.startsWith("/data/") && path.length() > 6;
            case "github.com" -> GITHUB_RELEASE.matcher(path).matches();
            default -> false;
        };
    }

    /** {@code url} as an https address with a host and no user name, or null. */
    private static @Nullable URI https(String url) {
        if (!url.startsWith("https://") || url.length() > 500) {
            return null;
        }
        try {
            URI uri = URI.create(url);
            return uri.getHost() == null || uri.getRawUserInfo() != null ? null : uri;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
