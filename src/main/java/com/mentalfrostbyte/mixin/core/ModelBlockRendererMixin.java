package com.mentalfrostbyte.mixin.core;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderBlocks;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import team.sdhq.eventBus.EventBus;

/**
 * E43 {@link EventRenderBlocks} for each face of a model block (the old OptiFine {@code shouldSideBeRendered} hook).
 * {@code setShouldRenderSide(true)} draws the face, cancel hides it, otherwise vanilla culling decides. Toggling a
 * listener needs a chunk rebuild ({@code levelRenderer.allChanged()}).
 * <p>
 * Fires on the <b>chunk-build worker threads</b>, so listeners must be thread-safe. Sodium has its own face culling
 * and needs the plugin-gated compat hook (not done yet).
 */
@Mixin(ModelBlockRenderer.class)
public abstract class ModelBlockRendererMixin {

    @Inject(method = "shouldRenderFace", at = @At("HEAD"), cancellable = true)
    private void sigma$renderBlockFace(BlockAndTintGetter level, BlockState state, Direction direction, BlockPos neighborPos, CallbackInfoReturnable<Boolean> cir) {
        if (!EventBus.hasListeners(EventRenderBlocks.class)) {
            return;
        }

        EventRenderBlocks event = new EventRenderBlocks(state);
        EventBus.call(event);
        if (event.shouldRenderSide()) {
            cir.setReturnValue(true);
        } else if (event.isCancelled()) {
            cir.setReturnValue(false);
        }
    }
}
