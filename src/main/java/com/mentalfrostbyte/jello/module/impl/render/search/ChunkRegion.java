package com.mentalfrostbyte.jello.module.impl.render.search;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

import java.util.List;

/** The matching blocks found in one chunk (unchanged from 1.16 apart from the record-style {@code ChunkPos}). */
public class ChunkRegion {
    public int chunkX;
    public int chunkZ;
    public List<BlockPos> blockPositions;

    public ChunkRegion(int chunkX, int chunkZ, List<BlockPos> blockPositions) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.blockPositions = blockPositions;
    }

    public boolean isSameChunk(ChunkPos pos) {
        return pos.x() == this.chunkX && pos.z() == this.chunkZ;
    }

    public int getDistanceFromChunk(ChunkPos pos) {
        return (int) Math.sqrt((pos.x() - this.chunkX) * (pos.x() - this.chunkX) + (pos.z() - this.chunkZ) * (pos.z() - this.chunkZ));
    }

    public ChunkPos getChunkPosition() {
        return new ChunkPos(this.chunkX, this.chunkZ);
    }
}
