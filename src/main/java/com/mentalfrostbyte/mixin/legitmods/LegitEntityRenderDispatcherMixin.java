package com.mentalfrostbyte.mixin.legitmods;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.module.impl.render.legit.DespawnFlash;
import com.mentalfrostbyte.jello.module.impl.render.legit.EntityToggles;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Entity Toggles and Despawn Flash: {@code EntityRenderDispatcher.shouldRender} is the check the level renderer makes
 * before it extracts an entity, so an entity this turns down is neither drawn nor labelled. Drawing only: the entity
 * stays in the world, keeps its hitbox and can still be hit, picked up or used.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class LegitEntityRenderDispatcherMixin {
    @ModifyReturnValue(method = "shouldRender", at = @At("RETURN"))
    private boolean sigmaLegit$hide(boolean render, Entity entity, Frustum culler, double camX, double camY, double camZ, float partialTicks) {
        if (!render) {
            return false;
        }
        EntityToggles toggles = EntityToggles.active;
        if (toggles != null && toggles.isEnabled() && toggles.hides(entity, camX, camY, camZ)) {
            return false;
        }
        DespawnFlash flash = DespawnFlash.active;
        return flash == null || !flash.isEnabled() || !flash.blinkedOut(entity, partialTicks);
    }
}
