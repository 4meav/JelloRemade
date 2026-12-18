package com.mentalfrostbyte.jello.ai.api;

/** Answers to a safety stop or a stuck job ({@link JelloAi#choose}; boards 04, 05, 22, 23). */
public enum AiChoice {
    /** Carry on as planned (a passing danger is gone). */
    RESUME,
    /** Lava or water ahead: cover it with a throwaway block and carry on. */
    SEAL_AND_GO,
    /** Leave this spot: a new branch to the side, or a path around. */
    DIG_AROUND,
    /** End the job and walk to Home (with what was mined). */
    GO_HOME,
    /** End the job. */
    STOP,
    /** Stuck on a walk-only trip: allow breaking and placing for this trip and retry. */
    ALLOW_BREAKING,
    /** Stuck: switch to the guide line and let the player walk. */
    GUIDE_ME,
    /** Stuck: try the whole ladder again. */
    RETRY
}
