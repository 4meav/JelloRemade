package com.mentalfrostbyte.jello.event.impl.player;

import com.mentalfrostbyte.jello.event.CancellableEvent;

/**
 * The player's FOV modifier; the value is replaced by {@link #fovModifier}.
 */
public class EventGetFovModifier extends CancellableEvent {
    public float fovModifier;

    public EventGetFovModifier(float fovModifier) {
        this.fovModifier = fovModifier;
    }
}
