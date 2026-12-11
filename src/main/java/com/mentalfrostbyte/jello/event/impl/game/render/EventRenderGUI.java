package com.mentalfrostbyte.jello.event.impl.game.render;

import com.mentalfrostbyte.jello.event.CancellableEvent;

/**
 * Around the scoreboard sidebar. Cancelling the pre event skips the rest of the HUD.
 */
public class EventRenderGUI extends CancellableEvent {
    public boolean pre;

    public EventRenderGUI(boolean pre) {
        this.pre = pre;
    }
}
