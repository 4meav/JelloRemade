package com.mentalfrostbyte.jello.waypoint.impl;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Helpers around the world key ({@code "local/<world>"} or {@code "server/<ip>"}, from
 * {@code WaypointsManager.getWorldKey()}).
 */
public final class WorldKeys {
    private WorldKeys() {
    }

    /** A file-system-safe name: anything but letters, digits, '.', '-' and '_' becomes '_'. */
    public static String fileName(String worldKey) {
        StringBuilder out = new StringBuilder(worldKey.length());
        for (int i = 0; i < worldKey.length(); i++) {
            char c = worldKey.charAt(i);
            out.append(Character.isLetterOrDigit(c) || c == '.' || c == '-' || c == '_' ? c : '_');
        }
        return out.toString();
    }

    /** "server - play.example.net" / "local - My World", the Maps subtitle. */
    public static String contextName(String worldKey) {
        int slash = worldKey.indexOf('/');
        return slash < 0 ? worldKey : worldKey.substring(0, slash) + " - " + worldKey.substring(slash + 1);
    }

    /**
     * Where the old client may have written this world's {@code waypoints.json}, relative to {@code jello/maps}: the key
     * as-is (old {@code method29999}) and, because a {@code host:port} key is not a valid Windows directory, the key
     * with ':' replaced by '_'.
     */
    public static List<String> legacyDirectories(String worldKey) {
        Set<String> variants = new LinkedHashSet<>();
        variants.add(worldKey);
        variants.add(worldKey.replace(':', '_'));
        return List.copyOf(variants);
    }
}
