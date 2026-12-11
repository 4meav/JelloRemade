package com.mentalfrostbyte.jello.event.impl.player.movement;

import com.mentalfrostbyte.jello.event.CancellableEvent;

/**
 * Item-use slowdown multiplier (0.2). Cancel skips the multiplier.
 */
public class EventSlowDown extends CancellableEvent {
    public float slowDown;

    public EventSlowDown(float slowDown) {
        this.slowDown = slowDown;
    }

    public float getSlowDown() {
        return this.slowDown;
    }

    public void setSlowDown(float slowDown) {
        this.slowDown = slowDown;
    }
}
