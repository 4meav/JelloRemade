package com.mentalfrostbyte.mixin.b5extra;

import com.mentalfrostbyte.jello.module.impl.render.EntityCulling;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * EntityCulling "Cull block entities": a block entity in a drawn chunk section that walls hide is not extracted this
 * frame. Never for globally drawn ones (beacon beams) or one being broken.
 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherCullingMixin {
    @Inject(method = "tryExtractRenderState", at = @At("HEAD"), cancellable = true)
    private void sigmaB5extra$cull(BlockEntity blockEntity, float partialTicks, @Nullable CrumblingOverlay breakProgress,
                                   boolean isGloballyRendered, CallbackInfoReturnable<BlockEntityRenderState> cir) {
        if (!isGloballyRendered && breakProgress == null && EntityCulling.hidesBlockEntity(blockEntity)) {
            cir.setReturnValue(null);
        }
    }
}
