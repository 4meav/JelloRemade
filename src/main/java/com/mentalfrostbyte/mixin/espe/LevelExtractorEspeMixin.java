package com.mentalfrostbyte.mixin.espe;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.module.impl.render.entityesp.EspeRender;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Chams / SkeletonESP through walls: entities in sections the occlusion graph hides are normally not extracted at
 * all, so nothing could be drawn for them. Flagged entities skip that section check (the frustum check stays).
 */
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorEspeMixin {
    @WrapOperation(
            method = "isEntityVisible",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;isSectionCompiledAndVisible(Lnet/minecraft/core/BlockPos;J)Z")
    )
    private boolean sigma$espeThroughOcclusion(LevelRenderer levelRenderer, BlockPos pos, long chunkFadeDuration,
                                               Operation<Boolean> original, Entity entity, Frustum frustum, double camX,
                                               double camY, double camZ, float partialTicks, long fadeDuration) {
        return original.call(levelRenderer, pos, chunkFadeDuration) || EspeRender.forceVisible(entity);
    }
}
