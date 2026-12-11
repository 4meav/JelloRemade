package com.mentalfrostbyte.jello.event.impl.game.world;

import com.mentalfrostbyte.jello.event.CancellableEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Replaces a block's collision shape (Jesus, Phase, Spider, AntiCactus).
 */
public class EventBlockCollision extends CancellableEvent {
    private BlockPos blockPos;
    private VoxelShape voxelShape;

    public EventBlockCollision(BlockPos blockPos, VoxelShape voxelShape) {
        this.blockPos = blockPos;
        this.voxelShape = voxelShape;
    }

    public BlockPos getBlockPos() {
        return this.blockPos;
    }

    public VoxelShape getVoxelShape() {
        return this.voxelShape;
    }

    public void setBlockPos(BlockPos blockPos) {
        this.blockPos = blockPos;
    }

    /**
     * Replaces the block's collision shape; null means no collision.
     */
    public void setVoxelShape(VoxelShape voxelShape) {
        if (voxelShape == null) {
            voxelShape = Shapes.empty();
        }

        this.voxelShape = voxelShape;
    }
}
