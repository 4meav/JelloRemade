package com.mentalfrostbyte.mixin.commands;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Lane D: {@code Entity.collide} (upstream {@code getAllowedMovement}), for PlayerUtil.findCollisionDirection. */
@Mixin(Entity.class)
public interface EntityInvoker {
	@Invoker("collide")
	Vec3 sigmaD$collide(Vec3 movement);
}
