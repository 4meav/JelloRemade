package com.mentalfrostbyte.mixin.visuals;

/** ItemPhysics: whether a dropped item was on the ground, carried from extraction to submit. */
public interface ItemPhysicsState {
    boolean sigma$isOnGround();

    void sigma$setOnGround(boolean onGround);
}
