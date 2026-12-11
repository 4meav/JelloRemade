package com.mentalfrostbyte.jello.event.impl.game.action;

import com.mentalfrostbyte.jello.event.CancellableEvent;

/**
 * Mouse wheel scroll with no Sigma screen open. Cancel skips vanilla scroll handling.
 */
public class EventMouse extends CancellableEvent {
    private final double scroll;

    public EventMouse(double scroll) {
        this.scroll = scroll;
    }

    /**
     * The vertical scroll delta.
     */
    public double getScroll() {
        return this.scroll;
    }
}
