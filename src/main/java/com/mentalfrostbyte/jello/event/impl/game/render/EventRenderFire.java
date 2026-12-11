package com.mentalfrostbyte.jello.event.impl.game.render;

import com.mentalfrostbyte.jello.event.CancellableEvent;

/**
 * Two sites: before the screen overlays in the hand pass (cancel skips the in-wall/fire/water overlays and the
 * hurt-camera effect), and inside the fire overlay, where {@code fireHeight} is used as the quad alpha.
 */
public class EventRenderFire extends CancellableEvent {
    private float fireHeight;

    public EventRenderFire() {
        this.fireHeight = 1.0F;
    }

    public EventRenderFire(float fireHeight) {
        this.fireHeight = fireHeight;
    }

    public void setFireHeight(float fireHeight) {
        this.fireHeight = fireHeight;
    }

    public float getFireHeight() {
        return this.fireHeight;
    }
}
