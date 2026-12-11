package com.mentalfrostbyte.jello.waypoint.impl;

import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.Chunk;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;
import org.lwjgl.BufferUtils;

import java.awt.Color;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The Jello map's chunk images (upstream {@code WaypointsManager} {@code onTick}, {@code method30003..30005} and
 * {@code getWaypointHeight}), kept in memory per dimension instead of the old {@code .jmap} files.
 * <p>Each loaded chunk is sampled once on the client thread (at most 7 a tick, nearest first) into 16×16 RGB from
 * {@link BlockState#getMapColor}, shaded by its north/south neighbours; a chunk whose north or south neighbour was not
 * loaded yet is sampled again when both are. Dimensions with a ceiling are not sampled (the old map was Overworld
 * only; the Nether roof would draw as bedrock).
 */
public final class MapTiles {
    /** Upstream placeholder colour for chunks never seen (and for pure black samples). */
    public static final int UNSAMPLED = -7687425;
    /** Chunks kept per dimension (768 bytes each, ~24 MB at the cap); least recently used go first. */
    static final int MAX_TILES = 32768;
    private static final int PER_TICK = 7;
    private static final ByteBuffer PLACEHOLDER = placeholder();

    private final Map<ResourceKey<Level>, Map<Long, byte[]>> tiles = new HashMap<>();
    private final Set<Long> sampled = new HashSet<>();
    private final Set<Long> partial = new HashSet<>();
    private int revision;

    /** World joined, left or dimension changed: forget which chunks were sampled. {@code newWorld} also drops the images. */
    public void reset(boolean newWorld) {
        this.sampled.clear();
        this.partial.clear();
        if (newWorld) {
            this.tiles.clear();
        }
        this.revision++;
    }

    /** Changes whenever a chunk image is added or replaced, or the world changes: fetch a new image only then. */
    public int revision() {
        return this.revision;
    }

    /** Samples every loaded chunk again over the next ticks; images stay until replaced. */
    public void refresh() {
        this.sampled.clear();
        this.partial.clear();
    }

    /** Upstream {@code onTick} sampling pass. Client thread. */
    public void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || level.dimensionType().hasCeiling()) {
            return;
        }
        Map<Long, byte[]> dimensionTiles = this.tilesFor(level.dimension());
        ChunkPos centre = mc.player.chunkPosition();
        int radius = mc.options.getEffectiveRenderDistance() + 1;
        int done = 0;
        for (int ring = 0; ring <= radius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                        continue;
                    }
                    if (this.sampleIfDue(level, centre.x() + dx, centre.z() + dz, dimensionTiles) && ++done >= PER_TICK) {
                        return;
                    }
                }
            }
        }
    }

    private boolean sampleIfDue(ClientLevel level, int x, int z, Map<Long, byte[]> dimensionTiles) {
        long key = ChunkPos.pack(x, z);
        boolean seen = this.sampled.contains(key);
        boolean wasPartial = this.partial.contains(key);
        if (seen && !wasPartial) {
            return false;
        }
        LevelChunk chunk = loadedChunk(level, x, z);
        if (chunk == null) {
            return false;
        }
        boolean neighbours = loadedChunk(level, x, z + 1) != null && loadedChunk(level, x, z - 1) != null;
        if (!seen) {
            this.sampled.add(key);
        }
        if (!neighbours && !wasPartial) {
            this.partial.add(key);
        } else if (neighbours && wasPartial) {
            this.partial.remove(key);
        } else if (!neighbours) {
            return false; // still waiting for a neighbour
        }
        dimensionTiles.put(key, sampleChunk(level, chunk, neighbours));
        this.revision++;
        return true;
    }

    private static @Nullable LevelChunk loadedChunk(ClientLevel level, int x, int z) {
        LevelChunk chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
        return chunk == null || chunk instanceof EmptyLevelChunk ? null : chunk;
    }

    /** Upstream {@code method30005}: 16×16 RGB, index {@code (localX * 16 + localZ) * 3}. */
    static byte[] sampleChunk(Level level, LevelChunk chunk, boolean neighbours) {
        byte[] rgb = new byte[16 * 16 * 3];
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        int i = 0;
        for (int localX = 0; localX < 16; localX++) {
            for (int localZ = 0; localZ < 16; localZ++) {
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, localX, localZ);
                int color = sampleColor(level, new BlockPos(baseX + localX, top, baseZ + localZ), neighbours);
                rgb[i++] = (byte) (color >> 16 & 0xFF);
                rgb[i++] = (byte) (color >> 8 & 0xFF);
                rgb[i++] = (byte) (color & 0xFF);
            }
        }
        return rgb;
    }

    /**
     * Upstream {@code getWaypointHeight(BlockPos, boolean)}, which despite its name is the map colour of the surface
     * block at {@code pos} (ARGB, opaque). Materials map to 26.3 as: SNOW → the snow layer block, LAVA → lava (MapColor
     * FIRE, the old TNT colour), AIR → {@link BlockState#isAir()}. One deliberate change: "waterlogged" now means the
     * property is true, not merely present; in 26.3 leaves have the property, so the old check would paint forests
     * blue.
     */
    public static int sampleColor(Level level, BlockPos pos, boolean neighbours) {
        if (level.getBlockState(pos).is(Blocks.AIR)) {
            pos = pos.below();
        }
        BlockState state = level.getBlockState(pos);
        int color = state.getMapColor(level, pos).col;
        BlockState above = level.getBlockState(pos.above());
        if (above.is(Blocks.SNOW)) {
            color = -1;
        } else if (above.is(Blocks.LAVA)) {
            color = MapColor.FIRE.col;
        }
        if (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)) {
            color = MapColor.WATER.col;
        }
        color = new Color((color & 0xFF0000) >> 16, (color & 0xFF00) >> 8, color & 0xFF).getRGB();
        boolean inside = Math.abs(pos.getZ() % 16) != 15 && Math.abs(pos.getZ() % 16) != 0;
        if (pos.getZ() < 0) {
            inside = Math.abs(pos.getZ() % 16) != 16 && Math.abs(pos.getZ() % 16) != 0;
        }
        if (neighbours || inside) {
            BlockState north = level.getBlockState(pos.north());
            BlockState south = level.getBlockState(pos.south());
            if (north.isAir() || north.is(Blocks.SNOW)) {
                color = RenderUtil2.blendColor(new Color(color, true), Color.BLACK, 0.6F).getRGB();
            } else if (south.isAir() || south.is(Blocks.SNOW)) {
                color = RenderUtil2.blendColor(new Color(color, true), Color.WHITE, 0.6F).getRGB();
            }
        }
        return color != -16777216 ? color : UNSAMPLED;
    }

    /**
     * Upstream {@code method30003}: a {@code 16*size}-pixel square RGB image of the chunks around {@code centre} in
     * {@code dimension}. Layout as before: image rows run along world X, columns along world Z, chunk offsets
     * {@code -size/2 .. size/2 - 1} (so {@code size} should be even). Unseen chunks use {@link #UNSAMPLED}.
     */
    public Chunk image(ResourceKey<Level> dimension, ChunkPos centre, int size) {
        int pixels = 16 * size;
        ByteBuffer out = BufferUtils.createByteBuffer(pixels * pixels * 3);
        Map<Long, byte[]> dimensionTiles = this.tiles.get(dimension);
        int half = size / 2;
        for (int cx = -half; cx < half; cx++) {
            for (int cz = -half; cz < half; cz++) {
                byte[] tile = dimensionTiles == null ? null : dimensionTiles.get(ChunkPos.pack(centre.x() + cx, centre.z() + cz));
                int row0 = (cx + half) * 16;
                int col0 = (cz + half) * 16;
                for (int localX = 0; localX < 16; localX++) {
                    int at = ((row0 + localX) * pixels + col0) * 3;
                    if (tile != null) {
                        out.put(at, tile, localX * 48, 48);
                    } else {
                        out.put(at, PLACEHOLDER, 0, 48);
                    }
                }
            }
        }
        out.position(0).limit(pixels * pixels * 3);
        return new Chunk(out, pixels, pixels);
    }

    /** Tests: stores a sampled chunk image. */
    void putTile(ResourceKey<Level> dimension, int chunkX, int chunkZ, byte[] rgb) {
        this.tilesFor(dimension).put(ChunkPos.pack(chunkX, chunkZ), rgb);
    }

    private Map<Long, byte[]> tilesFor(ResourceKey<Level> dimension) {
        return this.tiles.computeIfAbsent(dimension, key -> new LinkedHashMap<>(256, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, byte[]> eldest) {
                return this.size() > MAX_TILES;
            }
        });
    }

    private static ByteBuffer placeholder() {
        ByteBuffer row = ByteBuffer.allocate(48);
        for (int i = 0; i < 16; i++) {
            row.put((byte) (UNSAMPLED >> 16 & 0xFF)).put((byte) (UNSAMPLED >> 8 & 0xFF)).put((byte) (UNSAMPLED & 0xFF));
        }
        return row.flip();
    }
}
