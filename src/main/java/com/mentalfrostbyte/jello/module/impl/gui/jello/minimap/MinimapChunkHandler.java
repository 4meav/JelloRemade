package com.mentalfrostbyte.jello.module.impl.gui.jello.minimap;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.gui.jello.MiniMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.lwjgl.BufferUtils;

import java.nio.Buffer;
import java.nio.ByteBuffer;

/**
 * Port of upstream {@code module/impl/gui/jello/minimap/MinimapChunkHandler} (f07acc6b), verbatim except:
 * <ul>
 *   <li>{@code Chunk} → {@code LevelChunk}. 1.16's {@code getHeightmap(WORLD_SURFACE).getHeight(x, z) - 1} is
 *       {@code getHeight(Heightmap.Types.WORLD_SURFACE, x, z)}: 26.3's chunk height already subtracts one.</li>
 *   <li>{@code chunk.loaded} (the client returned an empty chunk for missing ones) → {@code hasChunk}.</li>
 * </ul>
 */
public class MinimapChunkHandler {
    public LevelChunk chunk;
    public ByteBuffer chunkBuffer;
    public boolean isBufferUpdated;

    public MinimapChunkHandler(LevelChunk var1) {
        this.chunk = var1;
        this.chunkBuffer = BufferUtils.createByteBuffer(768);
        this.updateChunkBuffer();
    }

    public void updateChunkBuffer() {
        this.chunkBuffer = BufferUtils.createByteBuffer(768);
        int chunkPosX = this.chunk.getPos().x() * 16;
        int chunkPosZ = this.chunk.getPos().z() * 16;

        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                BlockPos blockPos = new BlockPos(chunkPosX + x, 64, chunkPosZ + z);
                int waypoint = Client.getInstance().waypointsManager
                        .getWaypointHeight(
                                new BlockPos(blockPos.getX(),
                                        this.chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z),
                                        blockPos.getZ()),
                                true);
                this.chunkBuffer.put((byte) (waypoint >> 16 & 0xFF));
                this.chunkBuffer.put((byte) (waypoint >> 8 & 0xFF));
                this.chunkBuffer.put((byte) (waypoint & 0xFF));
            }
        }

        ((Buffer) this.chunkBuffer).flip();
        this.isBufferUpdated = this.areNeighboringChunksLoaded();
    }

    public void checkAndUpdateBuffer() {
        if (!this.isBufferUpdated && this.areNeighboringChunksLoaded()) {
            this.updateChunkBuffer();
        }
    }

    private boolean areNeighboringChunksLoaded() {
        int x = this.chunk.getPos().x();
        int z = this.chunk.getPos().z();
        return MiniMap.mc.level.getChunkSource().hasChunk(x, z + 1) && MiniMap.mc.level.getChunkSource().hasChunk(x, z - 1);
    }

    public boolean matchesChunk(LevelChunk otherChunk) {
        return otherChunk.getPos().x() == this.chunk.getPos().x() && otherChunk.getPos().z() == this.chunk.getPos().z();
    }
}
