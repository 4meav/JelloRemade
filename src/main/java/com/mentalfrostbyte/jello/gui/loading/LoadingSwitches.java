package com.mentalfrostbyte.jello.gui.loading;

/**
 * The three loading-screen behaviours the user has not decided yet (lane b5-splash, questions U5-2, U5-3 and U5-5).
 * Each is off, which is today's behaviour; both sides are built, so a yes is this one line (or the system property for a
 * test run).
 */
public final class LoadingSwitches {
    /**
     * U5-2: a server resource pack's reload shows "Applying the resource pack" in the joining screen's bar, under an
     * invisible reload overlay. Off: the reload goes through {@code GuiManager}'s start-up splash path, as today.
     */
    public static final boolean PACK_APPLY_IN_BAR = Boolean.getBoolean("jello.loading.packApplyInBar");
    /** U5-3: Esc on Connecting cancels, and the screen says so. Off: Esc does nothing there, as in vanilla. */
    public static final boolean ESC_CANCELS_CONNECTING = Boolean.getBoolean("jello.loading.escCancels");
    /** U5-5: a respawn after death gets the same layout, plain ("Respawning"). Off: vanilla draws it. */
    public static final boolean DEATH_RESPAWN_LOOK = Boolean.getBoolean("jello.loading.deathRespawn");

    private LoadingSwitches() {
    }
}
