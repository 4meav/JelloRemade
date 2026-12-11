package com.mentalfrostbyte.mixin.movement;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Lane M2 access to {@link LivingEntity} internals: the jump cooldown (upstream {@code jumpTicks}; Sprint NoJumpDelay,
 * Jesus, Phase NoClip) and the jump-key flag (upstream {@code isJumping}; Jetpack, ElytraFly, FastLadder, BoatFly).
 */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {
    @Accessor("noJumpDelay")
    int sigma$getNoJumpDelay();

    @Accessor("noJumpDelay")
    void sigma$setNoJumpDelay(int noJumpDelay);

    @Accessor("jumping")
    boolean sigma$isJumping();
}
