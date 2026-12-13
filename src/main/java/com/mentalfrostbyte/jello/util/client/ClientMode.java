package com.mentalfrostbyte.jello.util.client;

/**
 * The client flavour picked on the mode-select screen. {@link #INDETERMINATE} until the user picks one.
 * <p>{@link #LEGIT} ("Jello Legit") is the Jello client with only the PvP, HUD and quality-of-life modules a server
 * like Hypixel allows ({@code ModuleRegistry#createLegit}); Baritone is held in guide mode. It took Classic's place
 * on the mode-select screen. {@link #CLASSIC} is no longer offered there; its code stays for the dev harnesses.
 */
public enum ClientMode {
    INDETERMINATE,
    JELLO,
    CLASSIC,
    NOADDONS,
    LEGIT;

    /** True for both Jello flavours ({@link #JELLO} and {@link #LEGIT}): they share every Jello screen and HUD. */
    public boolean isJello() {
        return this == JELLO || this == LEGIT;
    }
}
