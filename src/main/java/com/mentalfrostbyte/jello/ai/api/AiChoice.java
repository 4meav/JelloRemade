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
    RETRY,
    /** Farm, no seeds left ({@link AiStatus.SafetyStop.Reason#NO_SEEDS}): fetch that crop's seeds from the farm's chest. */
    TAKE_FROM_CHEST,
    /** Farm, no seeds left: leave that crop's spots bare for the rest of the job. */
    LEAVE_BARE,
    /** Farm, stuck: skip the crops it can't reach for the rest of this round. */
    SKIP_THEM,
    /** Go to that didn't get there, with jobs queued behind it: give it up and start the next one. */
    NEXT_JOB
}
