package com.mentalfrostbyte.jello.visuals;

/**
 * ItemPhysics: whether a dropped item was on the ground, carried from extraction to submit. Implemented on
 * {@code ItemEntityRenderState} by {@code mixin.visuals.ItemEntityRenderStateMixin}. It lives outside the mixin
 * package: game code that casts to it would otherwise load a class from a mixin package, which Mixin refuses
 * (IllegalClassLoadError during the resource reload, which also dropped the user's resource packs).
 */
public interface ItemPhysicsState {
    boolean sigma$isOnGround();

    void sigma$setOnGround(boolean onGround);
}
