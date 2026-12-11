package com.mentalfrostbyte.jello.event.impl.game.render;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Block face culling (XRay). {@code setShouldRenderSide(true)} forces the face to render; cancel hides it.
 */
public class EventRenderBlocks extends CancellableEvent {
    private final BlockState blockState;
    private boolean shouldRenderSide = false;

    public EventRenderBlocks(BlockState blockState) {
        this.blockState = blockState;
    }

    public BlockState getBlockState() {
        return this.blockState;
    }

    public boolean shouldRenderSide() {
        return this.shouldRenderSide;
    }

    public void setShouldRenderSide(boolean shouldRenderSide) {
        this.shouldRenderSide = shouldRenderSide;
    }
}
