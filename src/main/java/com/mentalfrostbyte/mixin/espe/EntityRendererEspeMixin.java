package com.mentalfrostbyte.mixin.espe;

import com.mentalfrostbyte.jello.module.impl.render.entityesp.EspeRender;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Chams / SkeletonESP: tag every extracted entity render state with its flags ({@link EspeRender#onExtract}). */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererEspeMixin<T extends Entity, S extends EntityRenderState> {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void sigma$espeExtract(T entity, S state, float partialTicks, CallbackInfo ci) {
        EspeRender.onExtract(entity, state);
    }
}
