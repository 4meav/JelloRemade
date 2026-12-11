package com.mentalfrostbyte.mixin.core;

import net.minecraft.client.player.ClientInput;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets the {@code EventMoveInput} hook write the movement vector back (see {@link LocalPlayerMixin}). */
@Mixin(ClientInput.class)
public interface ClientInputAccessor {

    @Accessor("moveVector")
    void sigma$setMoveVector(Vec2 moveVector);
}
