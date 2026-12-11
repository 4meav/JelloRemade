package com.mentalfrostbyte.jello.event.impl.player.movement;

import com.mentalfrostbyte.jello.event.CancellableEvent;

/**
 * {@code Player#maybeBackOffFromEdge}. {@link Situation#SAFE} forces the edge back-off.
 */
public class EventSafeWalk extends CancellableEvent {
    public boolean onEdge;
    public Situation situation;

    public EventSafeWalk(boolean onEdge) {
        this.onEdge = onEdge;
        this.situation = Situation.DEFAULT;
    }

    public Situation getSituation() {
        return this.situation;
    }

    public void setSafe(boolean safe) {
        this.situation = safe ? Situation.SAFE : Situation.PLAYER;
    }

    /**
     * True for the pre event, false for the post event. Not an edge test.
     */
    public boolean isOnEdge() {
        return this.onEdge;
    }

    public enum Situation {
        DEFAULT,
        PLAYER,
        SAFE
    }
}
