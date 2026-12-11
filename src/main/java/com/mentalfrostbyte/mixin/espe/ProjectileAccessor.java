package com.mentalfrostbyte.mixin.espe;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.projectile.Projectile;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** EntityOwner: the owner reference of a projectile; its UUID outlives the owner entity leaving the client level. */
@Mixin(Projectile.class)
public interface ProjectileAccessor {
    @Accessor("owner")
    @Nullable EntityReference<Entity> sigma$owner();
}
