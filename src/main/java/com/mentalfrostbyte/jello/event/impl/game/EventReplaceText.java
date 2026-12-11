package com.mentalfrostbyte.jello.event.impl.game;

import com.mentalfrostbyte.jello.event.CancellableEvent;

/**
 * Rewrites a string before it is drawn or measured (NameProtect, Streaming). Very hot path.
 */
public class EventReplaceText extends CancellableEvent {
    private String text;

    public EventReplaceText(String text) {
        this.text = text;
    }

    public String getText() {
        return this.text;
    }

    public void setText(String text) {
        this.text = text;
    }
}
