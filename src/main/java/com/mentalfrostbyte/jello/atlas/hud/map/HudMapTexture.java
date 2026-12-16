package com.mentalfrostbyte.jello.atlas.hud.map;

import com.mentalfrostbyte.Client;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * The minimap's map: {@link #CHUNKS} chunks around the player as one texture (u east, v south, one texel a block),
 * patched cell by cell as chunks arrive. The colours are the Atlas map's own chunk images; dimensions with a ceiling,
 * which the Atlas map does not sample, are sampled here below the roof.
 */
public final class HudMapTexture {
    public static final int CHUNKS = 18;
    public static final int BLOCKS = CHUNKS * 16;
    /** Where the map has not been seen: the board's map background. */
    public static final int EMPTY = 0xFF20324A;

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int NETHER_PER_FRAME = 3;
    private static final long NETHER_STALE_MS = 6000L;

    private final ByteBuffer pixels = MemoryUtil.memAlloc(BLOCKS * BLOCKS * 4);
    private final byte[][] shown = new byte[CHUNKS * CHUNKS][];
    private final boolean[] dirty = new boolean[CHUNKS * CHUNKS];
    private final Map<Long, Below> below = new HashMap<>();
    private final BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();

    private @Nullable GpuTexture texture;
    private @Nullable GpuTextureView view;
    private @Nullable ClientLevel level;
    private int centreX;
    private int centreZ;
    private boolean whole = true;
    private boolean failed;

    private record Below(byte[] rgb, int slice, long at) {
    }

    /** World X of the texture's left edge. */
    public int originX() {
        return (this.centreX - CHUNKS / 2) * 16;
    }

    /** World Z of the texture's top edge. */
    public int originZ() {
        return (this.centreZ - CHUNKS / 2) * 16;
    }

    public @Nullable GpuTextureView view() {
        return this.view;
    }

    /** Brings the window around the player up to date. Client thread, outside a render pass. */
    public void update(ClientLevel current, double px, double py, double pz) {
        if (this.failed) {
            return;
        }
        int cx = (int) Math.floor(px / 16.0);
        int cz = (int) Math.floor(pz / 16.0);
        if (current != this.level) {
            this.level = current;
            this.below.clear();
            this.invalidate(cx, cz);
        } else if (cx != this.centreX || cz != this.centreZ) {
            this.invalidate(cx, cz);
        }
        boolean roofed = current.dimensionType().hasCeiling();
        int slice = Math.max(40, Math.min(120, ((int) Math.floor(py) + 8) / 8 * 8));
        long now = System.currentTimeMillis();
        int budget = NETHER_PER_FRAME;

        for (int ox = 0; ox < CHUNKS; ox++) {
            for (int oz = 0; oz < CHUNKS; oz++) {
                int chunkX = this.centreX - CHUNKS / 2 + ox;
                int chunkZ = this.centreZ - CHUNKS / 2 + oz;
                long key = ChunkPos.pack(chunkX, chunkZ);
                byte[] rgb;
                if (roofed) {
                    Below cached = this.below.get(key);
                    if (budget > 0 && (cached == null || cached.slice != slice || now - cached.at > NETHER_STALE_MS)) {
                        byte[] sampled = this.sampleBelow(current, chunkX, chunkZ, slice);
                        if (sampled != null) {
                            budget--;
                            cached = new Below(sampled, slice, now);
                            this.below.put(key, cached);
                        }
                    }
                    rgb = cached == null ? null : cached.rgb;
                } else {
                    rgb = Client.getInstance().waypointsManager.getMapChunk(key);
                }
                int cell = ox * CHUNKS + oz;
                if (rgb != this.shown[cell]) {
                    this.shown[cell] = rgb;
                    this.paint(ox, oz, rgb);
                    this.dirty[cell] = true;
                }
            }
        }
        if (this.below.size() > CHUNKS * CHUNKS * 3) {
            this.below.clear();
        }
        this.upload();
    }

    private void invalidate(int cx, int cz) {
        this.centreX = cx;
        this.centreZ = cz;
        this.whole = true;
        for (int i = 0; i < this.shown.length; i++) {
            this.shown[i] = null;
        }
        for (int i = 0; i < BLOCKS * BLOCKS; i++) {
            this.put(i, EMPTY);
        }
    }

    private void put(int index, int argb) {
        int o = index * 4;
        this.pixels.put(o, (byte) (argb >> 16)).put(o + 1, (byte) (argb >> 8)).put(o + 2, (byte) argb).put(o + 3, (byte) 0xFF);
    }

    /** A chunk image is 16x16 RGB at {@code (localX * 16 + localZ) * 3}; the texture's x is world X, its y world Z. */
    private void paint(int ox, int oz, byte @Nullable [] rgb) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int index = (oz * 16 + z) * BLOCKS + ox * 16 + x;
                int color = EMPTY;
                if (rgb != null) {
                    int i = (x * 16 + z) * 3;
                    color = (rgb[i] & 255) << 16 | (rgb[i + 1] & 255) << 8 | rgb[i + 2] & 255;
                    // the old maps' "never seen" colour: show the background instead
                    if (color == (com.mentalfrostbyte.jello.waypoint.impl.MapTiles.UNSAMPLED & 0xFFFFFF)) {
                        color = EMPTY;
                    }
                }
                this.put(index, color);
            }
        }
    }

    private void upload() {
        try {
            if (this.texture == null) {
                this.texture = RenderSystem.getDevice().createTexture(() -> "Jello Atlas minimap",
                        GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM,
                        BLOCKS, BLOCKS, 1, 1);
                this.view = RenderSystem.getDevice().createTextureView(this.texture);
                this.whole = true;
            }
            int changed = 0;
            for (boolean d : this.dirty) {
                changed += d ? 1 : 0;
            }
            if (!this.whole && changed == 0) {
                return;
            }
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            if (this.whole || changed > 24) {
                encoder.writeToTexture(this.texture, this.pixels, 0, 0, 0, 0, BLOCKS, BLOCKS);
            } else {
                ByteBuffer cell = MemoryUtil.memAlloc(16 * 16 * 4);
                try {
                    for (int ox = 0; ox < CHUNKS; ox++) {
                        for (int oz = 0; oz < CHUNKS; oz++) {
                            if (!this.dirty[ox * CHUNKS + oz]) {
                                continue;
                            }
                            for (int row = 0; row < 16; row++) {
                                int from = ((oz * 16 + row) * BLOCKS + ox * 16) * 4;
                                MemoryUtil.memCopy(MemoryUtil.memAddress(this.pixels) + from,
                                        MemoryUtil.memAddress(cell) + row * 64L, 64L);
                            }
                            encoder.writeToTexture(this.texture, cell, 0, 0, ox * 16, oz * 16, 16, 16);
                        }
                    }
                } finally {
                    MemoryUtil.memFree(cell);
                }
            }
            this.whole = false;
            java.util.Arrays.fill(this.dirty, false);
        } catch (RuntimeException e) {
            LOGGER.error("Atlas minimap texture upload failed", e);
            this.failed = true;
            this.view = null;
        }
    }

    /** The floor of the open space at or under {@code slice}, column by column; null while the chunk is not loaded. */
    private byte @Nullable [] sampleBelow(ClientLevel current, int chunkX, int chunkZ, int slice) {
        LevelChunk chunk = current.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        if (chunk == null || chunk instanceof EmptyLevelChunk) {
            return null;
        }
        byte[] rgb = new byte[16 * 16 * 3];
        int bottom = current.getMinY();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int bx = chunkX * 16 + x;
                int bz = chunkZ * 16 + z;
                int y = slice;
                while (y > bottom && !chunk.getBlockState(this.scratch.set(bx, y, bz)).isAir()) {
                    y--;
                }
                int color = 0x2A1214; // solid rock all the way down
                if (y > bottom) {
                    while (y > bottom && chunk.getBlockState(this.scratch.set(bx, y, bz)).isAir()) {
                        y--;
                    }
                    BlockState floor = chunk.getBlockState(this.scratch.set(bx, y, bz));
                    color = floor.is(Blocks.LAVA) ? 0xD8601C : floor.getMapColor(current, this.scratch).col;
                    float light = 1.0F - Math.min(0.55F, Math.max(0, slice - y) / 90.0F);
                    color = (int) ((color >> 16 & 255) * light) << 16 | (int) ((color >> 8 & 255) * light) << 8
                            | (int) ((color & 255) * light);
                }
                int i = (x * 16 + z) * 3;
                rgb[i] = (byte) (color >> 16);
                rgb[i + 1] = (byte) (color >> 8);
                rgb[i + 2] = (byte) color;
            }
        }
        return rgb;
    }
}
