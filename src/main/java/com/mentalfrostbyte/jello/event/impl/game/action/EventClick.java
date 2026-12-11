package com.mentalfrostbyte.jello.event.impl.game.action;

import com.mentalfrostbyte.jello.event.CancellableEvent;

/**
 * Fired at the head of the vanilla attack, use and pick-block click handlers. Cancel aborts the click.
 */
public class EventClick extends CancellableEvent {
    private final Button button;

    public EventClick(Button button) {
        this.button = button;
    }

    public Button getButton() {
        return this.button;
    }

    public enum Button {
        LEFT,
        RIGHT,
        MID
    }
}
