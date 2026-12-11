package com.mentalfrostbyte.jello.event.impl.game.render;

import com.mentalfrostbyte.jello.event.CancellableEvent;

/**
 * Sigma's main HUD layer, drawn over the vanilla HUD after the watermark. {@code yOffset} stacks elements under the
 * 99-px watermark.
 */
public class EventRender2DOffset extends CancellableEvent {
    private int yOffset = 99;

    public int getYOffset() {
        return this.yOffset;
    }

    public void setYOffset(int yOffset) {
        this.yOffset = yOffset;
    }

    public void addOffset(int yOffset) {
        this.yOffset += yOffset;
    }
}
