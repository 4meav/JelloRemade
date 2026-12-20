package com.mentalfrostbyte.jello.plugin.api;

/**
 * How well a seed fits the land the player explored ({@link PluginSeeds#match}).
 *
 * @param matched chunks that look as the seed would make them
 * @param checked chunks compared so far
 * @param done    no more are compared
 */
public record SeedMatch(Verdict verdict, int matched, int checked, boolean done) {
    public enum Verdict {
        /** Nothing is known yet. */
        CHECKING,
        /** Too little land is explored to say. */
        TOO_LITTLE,
        FITS,
        /** Some of the land was made by another version, or was changed. */
        PART,
        WRONG
    }
}
