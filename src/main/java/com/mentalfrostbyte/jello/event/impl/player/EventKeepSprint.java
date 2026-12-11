package com.mentalfrostbyte.jello.event.impl.player;

import com.mentalfrostbyte.jello.event.CancellableEvent;

/**
 * After a successful attack. {@code greater = false} skips the knockback block (target knockback, own slowdown, sprint
 * stop).
 */
public class EventKeepSprint extends CancellableEvent {
    public boolean greater;

    public EventKeepSprint(boolean greater) {
        this.greater = greater;
    }
}
