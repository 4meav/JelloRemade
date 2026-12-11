package com.mentalfrostbyte.jello.event.impl.player.movement;

import team.sdhq.eventBus.Event;

/**
 * The movement input after the key-to-impulse calculation, before the sneak multiplier.
 */
public class EventMoveInput extends Event {
    public float forward, strafe;
    public boolean jumping, sneaking;
    public float sneakFactor;

    public EventMoveInput(float forward, float strafe, boolean jumping, boolean sneaking, float sneakFactor) {
        this.forward = forward;
        this.strafe = strafe;
        this.jumping = jumping;
        this.sneaking = sneaking;
        this.sneakFactor = sneakFactor;
    }
}
