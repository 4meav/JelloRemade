package com.mentalfrostbyte.jello.plugin.api;

import org.jspecify.annotations.Nullable;

/**
 * Where a plugin keeps sign-in tokens and keys: the system's own store (Windows Credential Manager), never a file. Do not
 * write such things to {@link PluginContext#dataDir()} or into settings, which players share.
 *
 * <p>Where Jello has no system store yet (macOS and Linux) secrets last until the game closes, and the player signs in
 * again next time; {@link #persistent()} says which it is. Names are yours alone: at most 64 of {@code a-z 0-9 . _ -}.
 */
public interface PluginSecrets {
    /** The secret saved under {@code name}, or null. */
    @Nullable String read(String name);

    /** Saves or replaces it; false when the store refused. */
    boolean save(String name, String secret);

    /** Removes it; true when nothing is left under {@code name}. */
    boolean delete(String name);

    /** True when secrets survive a restart. */
    boolean persistent();

    /** The store's name, for a line that tells the player ("Windows Credential Manager"). */
    String where();
}
