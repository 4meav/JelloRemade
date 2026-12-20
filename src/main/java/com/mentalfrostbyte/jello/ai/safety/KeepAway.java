package com.mentalfrostbyte.jello.ai.safety;

import com.mentalfrostbyte.jello.ai.api.AiStatus.SafetyStop.Reason;
import com.mentalfrostbyte.jello.ai.api.Permission;

/**
 * After a low-health stop (CR-B5-AI-KEEP-AWAY; the user: "Yes, keep away"): the job stays stopped and the player stands
 * still, but a dangerous mob that comes near is got away from, until the player takes over. Taking over is for good:
 * only the next low-health stop starts it again. Pure: the engine walks.
 */
public final class KeepAway {
    /** What the engine does this tick. */
    public enum Act {
        /** Nothing: the player stands, or has the controls. A walk under way ends. */
        STAND,
        /** Start getting away. */
        GO,
        /** Go on getting away. */
        WALK
    }

    /** Ticks to wait after there was no way out. */
    static final int RETRY = 40;

    private boolean on;
    private long nextTry;

    /** A safety stop for {@code reason} begins. */
    public void stopped(Reason reason) {
        this.on = reason == Reason.LOW_HEALTH;
        this.nextTry = 0;
    }

    /** The player took over (a movement key, N, Stop, another job), died, or left. */
    public void end() {
        this.on = false;
    }

    public boolean on() {
        return this.on;
    }

    /**
     * Whether Jello AI may walk by itself on this server once its job has stopped: not where the rules ban bots and auto
     * walking (G21), in either client mode and whatever the player answered for the job.
     */
    public static boolean mayWalk(Permission.Value walk) {
        return walk == Permission.Value.ALLOWED;
    }

    /**
     * One tick of the stop.
     *
     * @param over    a movement key is pressed, or the player died or changed dimension
     * @param mayWalk {@link #mayWalk}
     * @param near    a dangerous mob is near, or just hit the player
     * @param walking getting away now
     */
    public Act tick(long now, boolean over, boolean mayWalk, boolean near, boolean walking) {
        if (over) {
            this.end();
        }
        if (!this.on || !mayWalk) {
            return Act.STAND;
        }
        return walking ? Act.WALK : near && now >= this.nextTry ? Act.GO : Act.STAND;
    }

    /** The walk ended; {@code failed}: there was no way out, so the next try waits a moment. */
    public void ended(boolean failed, long now) {
        this.nextTry = failed ? now + RETRY : now;
    }
}
