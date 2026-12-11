package com.mentalfrostbyte.jello.event.impl.game.action;

import com.mentalfrostbyte.jello.event.CancellableEvent;

/**
 * Misnamed: this is the key or mouse-button <b>release</b> event. Cancelling a mouse release skips vanilla release
 * handling.
 */
public class EventMouseHover extends CancellableEvent {
    private final int button;

    public EventMouseHover(int button) {
        this.button = button;
    }

    public int getMouseButton() {
        return this.button;
    }
}
