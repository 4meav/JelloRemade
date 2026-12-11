package com.mentalfrostbyte.jello.event.impl.game.render;

import com.mentalfrostbyte.jello.event.CancellableEvent;

/**
 * Misnamed: a per-frame hook fired <b>before</b> the world renders (visual-Y smoothing, Freecam, NoHurtCam).
 */
public class EventRender2D extends CancellableEvent {
    public final float partialTicks;
    public final long nanoTime;

    public EventRender2D() {
        this.nanoTime = 0L;
        this.partialTicks = 0.0F;
    }

    public EventRender2D(float partialTicks, long nanoTime) {
        this.nanoTime = nanoTime;
        this.partialTicks = partialTicks;
    }
}
