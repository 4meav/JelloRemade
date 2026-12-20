package com.mentalfrostbyte.jello.plugin.api;

/** What became of a world seed a plugin offered ({@link PluginContext#offerWorldSeed}). */
public enum SeedOffer {
    /** Saved for this server, as if the player had typed {@code .seed}; the seed map and the seed modules use it. */
    SAVED,
    /** It is the seed Jello already had. */
    SAME,
    /** Jello has another seed for this world, which stays. */
    KEPT,
    /** Jello Legit takes no seeds from plugins. */
    LEGIT,
    /** The player is not on a server. */
    NO_SERVER
}
