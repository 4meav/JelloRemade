package com.mentalfrostbyte.mixin.core;

import com.mentalfrostbyte.jello.event.impl.game.render.EventRenderBlocks;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import team.sdhq.eventBus.EventBus;

/**
 * E43 {@link EventRenderBlocks} for each face of a model block with a cull face (the old OptiFine
 * {@code shouldSideBeRendered} hook). {@code setShouldRenderSide(true)} draws the face, cancel hides it, otherwise
 * vanilla culling decides. Toggling a listener needs a chunk rebuild ({@code levelExtractor.allChanged()}).
 * <p>
 * The static {@code Block.shouldRenderFace} is the one check both chunk builders reach: vanilla's
 * {@code ModelBlockRenderer} and Fabric API's Indigo ({@code AltModelBlockRendererImpl}), which never calls
 * {@code ModelBlockRenderer.shouldRenderFace} (CR-M4-1). Sodium has its own culling: see
 * {@code mixin.compat.sodium.SodiumBlockRenderContextMixin}. The End gateway's beam check calls it too.
 * <p>
 * Fires on the <b>chunk-build worker threads</b>, so listeners must be thread-safe.
 */
@Mixin(Block.class)
public abstract class BlockMixin {

    @Inject(method = "shouldRenderFace", at = @At("HEAD"), cancellable = true)
    private static void sigma$renderBlockFace(BlockState state, BlockState neighborState, Direction direction, CallbackInfoReturnable<Boolean> cir) {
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
