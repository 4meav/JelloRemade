package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The pilot's view of the client's loaded chunks: the {@code MOTION_BLOCKING} heightmap (which counts leaves and
 * fluids, as a glide meets them) for the ground, and the top block for what it is. A chunk the client doesn't have is
 * {@link #UNKNOWN}; nothing is ever loaded or guessed.
 */
final class WorldTerrain implements TerrainView {
    private final ClientLevel level;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    WorldTerrain(ClientLevel level) {
        this.level = level;
    }

    @Override
    public int ground(int x, int z) {
        LevelChunk chunk = this.level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        if (chunk == null || chunk.isEmpty()) {
            return UNKNOWN;
        }
        // the top block's y; an empty column reads one below the world
        int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        return top < this.level.getMinY() ? VOID : top + 1;
    }

    @Override
    public Surface surface(int x, int z) {
        int ground = this.ground(x, z);
        if (!TerrainView.known(ground)) {
            return Surface.NONE;
        }
        BlockState top = this.level.getBlockState(this.pos.set(x, ground - 1, z));
        if (top.getFluidState().is(FluidTags.LAVA)) {
            return Surface.HAZARD;
        }
        if (top.getFluidState().is(FluidTags.WATER)) {
            return Surface.WATER;
        }
        if (top.is(BlockTags.LEAVES)) {
            return Surface.LEAVES;
        }
        // what stands at the feet doesn't block motion, so the heightmap looks through it: fire, berry bushes
        BlockState feet = this.level.getBlockState(this.pos.set(x, ground, z));
        return hurts(top) || hurts(feet) ? Surface.HAZARD : Surface.SOLID;
    }

    @Override
    public boolean slippery(int x, int z) {
        int ground = this.ground(x, z);
        return TerrainView.known(ground) && this.level.getBlockState(this.pos.set(x, ground - 1, z)).getBlock().getFriction() > 0.6F;
    }

    /** Blocks that hurt you to stand on or in. */
    private static boolean hurts(BlockState state) {
        return state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) || state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.POINTED_DRIPSTONE)
                || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.WITHER_ROSE) || state.getFluidState().is(FluidTags.LAVA);
    }
}
