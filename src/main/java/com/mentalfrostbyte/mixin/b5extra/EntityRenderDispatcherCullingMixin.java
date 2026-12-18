package com.mentalfrostbyte.mixin.b5extra;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.module.impl.render.EntityCulling;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * EntityCulling: {@code EntityRenderDispatcher.shouldRender} is the check the level extractor makes before it extracts
 * an entity, so an entity this turns down is neither drawn nor labelled this frame. Asked only for entities the game
 * would draw (after its frustum test).
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherCullingMixin {
    @ModifyReturnValue(method = "shouldRender", at = @At("RETURN"))
    private boolean sigmaB5extra$cull(boolean render, Entity entity, Frustum culler, double camX, double camY, double camZ, float partialTicks) {
        return render && !EntityCulling.hides(entity);
    }
}
