package com.mentalfrostbyte.jello.module.impl.render.worldrender;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.ArrayList;
import java.util.List;

/**
 * Replaces 1.16 {@code World.loadedTileEntityList}, which 26.x no longer has. Reads the block entities of the client's
 * loaded chunks around the player on each call, so nothing depends on when a block entity was loaded.
 * <p>ChestESP calls this every frame: chunks without block entities are skipped and the others are copied entry by
 * entry ({@code addAll} copied each chunk's map into a temporary array first), into a list sized like the last one.
 */
public final class BlockEntityTracker {
    private static int lastSize = 16;

    private BlockEntityTracker() {
    }

    /** Block entities of the loaded chunks within render distance (+1). Call on the render or client thread. */
    public static List<BlockEntity> loaded() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return List.of();
        }
        List<BlockEntity> result = new ArrayList<>(lastSize);
        ChunkPos center = mc.player.chunkPosition();
        int radius = mc.options.getEffectiveRenderDistance() + 1;
        for (int x = center.x() - radius; x <= center.x() + radius; x++) {
            for (int z = center.z() - radius; z <= center.z() + radius; z++) {
                LevelChunk chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
                if (chunk != null) {
                    var entities = chunk.getBlockEntities();
                    if (!entities.isEmpty()) {
                        for (BlockEntity entity : entities.values()) {
                            result.add(entity);
                        }
                    }
                }
            }
        }
        lastSize = Math.max(16, result.size());
        return result;
    }
}
