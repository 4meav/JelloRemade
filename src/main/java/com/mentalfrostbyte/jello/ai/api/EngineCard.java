package com.mentalfrostbyte.jello.ai.api;

import org.jspecify.annotations.Nullable;

/**
 * One engine for the Hub's engine card and Settings › Engine (boards 01, 12).
 *
 * @param engine      which engine
 * @param name        "Jello AI" or "Baritone"
 * @param version     "1.0", "1.20.0", or null when not installed
 * @param builtIn     true for Jello AI, false for the Baritone add-on
 * @param state       see {@link State}
 * @param memoryBytes Jello AI's path memory in bytes (0 for Baritone)
 * @param chunks      chunks in Jello AI's path memory
 * @param lastPlanMs  how long the last plan took, -1 when none yet
 * @param lastPlanBlocks length of that plan in blocks
 */
public record EngineCard(AiSettings.Engine engine, String name, @Nullable String version, boolean builtIn, State state,
                         long memoryBytes, int chunks, long lastPlanMs, int lastPlanBlocks) {

    public enum State {
        /** Running the current job. */
        IN_USE,
        /** Can take jobs. */
        READY,
        /** Installed, only used for what the other can't do (or not picked). */
        STANDBY,
        /** Add-on missing or switched off in the launcher. */
        NOT_INSTALLED,
        /** Never used in this mode (Baritone in Jello Legit). */
        OFF_HERE
    }

    /** Kinds of work, for the "Who does what in Auto" table. */
    public enum Capability {
        GOTO, MINE, AREA, FARM, BUILD, ELYTRA, CONSOLE
    }

    /** Who does something. */
    public enum Doer {
        JELLO_AI, BARITONE, GUIDE, PRINTER, NOBODY
    }

    /**
     * @param now             who does it with the current settings
     * @param withoutBaritone who does it when the Baritone add-on is missing
     */
    public record Assignment(Doer now, Doer withoutBaritone) {
    }
}
