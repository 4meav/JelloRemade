package com.mentalfrostbyte.jello.features;

/**
 * The big features that stay inside the client but that a player can turn off (beta 5): Jello Studio, Jello Orbit
 * and Spotify. Turning one off takes away everything it adds (keys, HUD, menu buttons, Spotlight entries, background
 * work); its saved data stays.
 *
 * <p>This is the shared stub every beta 5 lane builds against. The settings lane (b5-settings) owns this file: it
 * adds the saved state, the switches in Jello Settings and the launcher's profile value, and change listeners,
 * without changing {@link #isEnabled()}. Each feature's own lane makes its feature obey {@link #isEnabled()}.
 */
public enum BuiltInFeature {
    STUDIO,
    ORBIT,
    SPOTIFY;

    /** Whether the player has this feature on. The stub says on for all three. */
    public boolean isEnabled() {
        return true;
    }
}
