package com.mentalfrostbyte.jello.pathing.baritone;

import com.mentalfrostbyte.jello.pathing.impl.PathingBackend;
import com.mentalfrostbyte.jello.pathing.impl.PathingConfig;

/**
 * The only door into this package. {@code SigmaPathingService} calls it reflectively by name after
 * {@code BaritoneProbe.check()} passed, so no always-loaded class links against {@code baritone.*}.
 */
public final class BaritoneFactory {
    private BaritoneFactory() {
    }

    public static PathingBackend create(String version, PathingConfig config) {
        return new BaritonePathing(version, config);
    }

    /** Baritone's {@code prefixControl} and {@code chatControl} before Jello Legit switched them off; null while not locked. */
    private static boolean[] chatBeforeLock;

    /**
     * Jello Legit: turns Baritone's chat commands ({@code #goto}, and plain "goto" if the user enabled chatControl)
     * off in memory ({@code lock}), or puts the user's values back. Never saved to Baritone's settings file.
     */
    public static void lockChatCommands(boolean lock) {
        baritone.api.Settings settings = baritone.api.BaritoneAPI.getSettings();
        if (lock) {
            if (chatBeforeLock == null) {
                chatBeforeLock = new boolean[]{settings.prefixControl.value, settings.chatControl.value};
            }
            settings.prefixControl.value = false;
            settings.chatControl.value = false;
        } else if (chatBeforeLock != null) {
            settings.prefixControl.value = chatBeforeLock[0];
            settings.chatControl.value = chatBeforeLock[1];
            chatBeforeLock = null;
        }
    }
}
