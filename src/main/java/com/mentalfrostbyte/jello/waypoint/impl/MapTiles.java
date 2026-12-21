package com.mentalfrostbyte.jello.waypoint.impl;

import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.Chunk;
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
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.jspecify.annotations.Nullable;
import org.lwjgl.BufferUtils;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * The Jello map's chunk images (upstream {@code WaypointsManager} {@code onTick}, {@code method30003..30005} and
 * {@code getWaypointHeight}), kept in memory per dimension instead of the old {@code .jmap} files.
 * <p>Each loaded chunk is sampled once on the client thread (at most 7 a tick, nearest first) into 16×16 RGB from
 * {@link BlockState#getMapColor}, shaded by its north/south neighbours; a chunk whose north or south neighbour was not
 * loaded yet is sampled again when both are. Dimensions with a ceiling are not sampled (the old map was Overworld
 * only; the Nether roof would draw as bedrock).
 * <p>Lane W2 (frame times): {@link #revision()} only moves when an image really changed: a chunk sampled again with the
 * same pixels (every {@link #refresh()}, which the map calls each frame while it is pressed) keeps it, so the map does
 * not fetch a new image for nothing. The changed chunks are logged ({@link #changesSince}) so the map can patch just
 * those into its texture, and {@link #collect} / {@link #assemble} let it build a whole image off the client thread.
 * Sampling allocates nothing per block.
 */
public final class MapTiles {
    /** Upstream placeholder colour for chunks never seen (and for pure black samples). */
    public static final int UNSAMPLED = -7687425;
    /** Chunks kept per dimension (768 bytes each, ~24 MB at the cap); least recently used go first. */
    static final int MAX_TILES = 32768;
    private static final int PER_TICK = 7;
    private static final ByteBuffer PLACEHOLDER = placeholder();

    /** Changed chunks remembered for {@link #changesSince}; older changes mean "fetch a whole image". */
    private static final int LOG_SIZE = 8192;

    /**
     * Per dimension, least recently used first. A fastutil map: {@code Long.hashCode} of a packed chunk position is
     * {@code x ^ z}, which put nearby chunks in the same bins of a {@code LinkedHashMap} (b5-perf-ai-atlas).
     */
    private final Map<ResourceKey<Level>, Long2ObjectLinkedOpenHashMap<byte[]>> tiles = new HashMap<>();
    private final LongOpenHashSet sampled = new LongOpenHashSet();
    private final LongOpenHashSet partial = new LongOpenHashSet();
    private final BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
    private int revision;
    /** The revision of the last {@link #reset}: changes from before it are not in the log. */
    private int resetRevision;
    private final long[] logKeys = new long[LOG_SIZE];
    private int logCount;

    /** World joined, left or dimension changed: forget which chunks were sampled. {@code newWorld} also drops the images. */
    public void reset(boolean newWorld) {
        this.sampled.clear();
        this.partial.clear();
        if (newWorld) {
            this.tiles.clear();
        }
        this.revision++;
        this.resetRevision = this.revision;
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

    /**
     * Chunks whose image changed after {@code since} (a {@link #revision()} value) are written to {@code out} (each
     * once or more, oldest first). Returns how many, or -1 when they cannot all be told (more than {@code out} holds,
     * older than the log, or the world changed since): fetch a whole image then. Client thread.
     */
    public int changesSince(int since, long[] out) {
        if (since == this.revision) {
            return 0;
        }
        if (since < this.resetRevision || since > this.revision) {
            return -1;
        }
        // after a reset every revision is one logged change: the last (revision - since) entries
        int count = this.revision - since;
        if (count > LOG_SIZE || count > this.logCount || count > out.length) {
            return -1;
        }
        int first = this.logCount - count;
        for (int i = 0; i < count; i++) {
            out[i] = this.logKeys[(first + i) % LOG_SIZE];
        }
        return count;
    }

    /** The image of one chunk (see {@link #sampleChunk} for the layout), or null if never sampled. Client thread. */
    public byte @Nullable [] tile(ResourceKey<Level> dimension, long chunkKey) {
        Long2ObjectLinkedOpenHashMap<byte[]> dimensionTiles = this.tiles.get(dimension);
        return dimensionTiles == null ? null : dimensionTiles.getAndMoveToLast(chunkKey);
    }

    /**
     * The chunk images of a {@link #image} window into {@code out} ({@code size * size} entries, row-major by chunk
     * offset along X, then Z; null for unseen chunks). The arrays are never changed after they are stored, so they may
     * be read on another thread ({@link #assemble}). Client thread.
     */
    public void collect(ResourceKey<Level> dimension, ChunkPos centre, int size, byte[][] out) {
        Long2ObjectLinkedOpenHashMap<byte[]> dimensionTiles = this.tiles.get(dimension);
        int half = size / 2;
        int i = 0;
        for (int cx = -half; cx < half; cx++) {
            for (int cz = -half; cz < half; cz++) {
                out[i++] = dimensionTiles == null ? null : dimensionTiles.getAndMoveToLast(ChunkPos.pack(centre.x() + cx, centre.z() + cz));
            }
        }
    }

    /** Upstream {@code onTick} sampling pass. Client thread. */
    public void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || level.dimensionType().hasCeiling()) {
            return;
        }
        Long2ObjectLinkedOpenHashMap<byte[]> dimensionTiles = this.tilesFor(level.dimension());
        ChunkPos centre = mc.player.chunkPosition();
        int radius = mc.options.getEffectiveRenderDistance() + 1;
        int done = 0;
        // ring by ring, each ring in the old order (dx, then dz), visiting only its border
        for (int ring = 0; ring <= radius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                boolean edgeRow = dx == -ring || dx == ring;
                int step = edgeRow || ring == 0 ? 1 : 2 * ring;
                for (int dz = -ring; dz <= ring; dz += step) {
                    if (this.sampleIfDue(level, centre.x() + dx, centre.z() + dz, dimensionTiles) && ++done >= PER_TICK) {
                        return;
                    }
                }
            }
        }
    }

    private boolean sampleIfDue(ClientLevel level, int x, int z, Long2ObjectLinkedOpenHashMap<byte[]> dimensionTiles) {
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
        byte[] rgb = sampleChunk(level, chunk, neighbours, this.scratch);
        if (!Arrays.equals(rgb, dimensionTiles.getAndMoveToLast(key))) {
            store(dimensionTiles, key, rgb);
            this.revision++;
            this.logKeys[this.logCount % LOG_SIZE] = key;
            this.logCount++;
        }
        return true;
    }

    private static @Nullable LevelChunk loadedChunk(ClientLevel level, int x, int z) {
        LevelChunk chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
        return chunk == null || chunk instanceof EmptyLevelChunk ? null : chunk;
    }

    /** Upstream {@code method30005}: 16×16 RGB, index {@code (localX * 16 + localZ) * 3}. */
    static byte[] sampleChunk(Level level, LevelChunk chunk, boolean neighbours, BlockPos.MutableBlockPos scratch) {
        byte[] rgb = new byte[16 * 16 * 3];
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        int i = 0;
        for (int localX = 0; localX < 16; localX++) {
            for (int localZ = 0; localZ < 16; localZ++) {
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, localX, localZ);
                int color = sampleColor(level, scratch, baseX + localX, top, baseZ + localZ, neighbours);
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
        return sampleColor(level, new BlockPos.MutableBlockPos(), pos.getX(), pos.getY(), pos.getZ(), neighbours);
    }

    /** {@link #sampleColor(Level, BlockPos, boolean)} through a reused position, without allocating. */
    private static int sampleColor(Level level, BlockPos.MutableBlockPos pos, int x, int y, int z, boolean neighbours) {
        pos.set(x, y, z);
        if (level.getBlockState(pos).is(Blocks.AIR)) {
            y--;
            pos.set(x, y, z);
        }
        BlockState state = level.getBlockState(pos);
        int color = state.getMapColor(level, pos).col;
        BlockState above = level.getBlockState(pos.set(x, y + 1, z));
        if (above.is(Blocks.SNOW)) {
            color = -1;
        } else if (above.is(Blocks.LAVA)) {
            color = MapColor.FIRE.col;
        }
        if (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)) {
            color = MapColor.WATER.col;
        }
        color = 0xFF000000 | color & 0xFFFFFF; // new Color(r, g, b).getRGB()
        boolean inside = Math.abs(z % 16) != 15 && Math.abs(z % 16) != 0;
        if (z < 0) {
            inside = Math.abs(z % 16) != 16 && Math.abs(z % 16) != 0;
        }
        if (neighbours || inside) {
            BlockState north = level.getBlockState(pos.set(x, y, z - 1));
            BlockState south = level.getBlockState(pos.set(x, y, z + 1));
            if (north.isAir() || north.is(Blocks.SNOW)) {
                color = blend(color, 0, 0.6F);
            } else if (south.isAir() || south.is(Blocks.SNOW)) {
                color = blend(color, 255, 0.6F);
            }
        }
        return color != -16777216 ? color : UNSAMPLED;
    }

    /**
     * {@code RenderUtil2.blendColor(new Color(rgb, true), grey, factor).getRGB()} for a grey {@code (g, g, g)}, with
     * the same float arithmetic and rounding ({@code new Color(float, float, float)}), without the Color objects.
     */
    private static int blend(int rgb, int grey, float factor) {
        float other = 1.0F - factor;
        int r = (int) ((((rgb >> 16 & 0xFF) * factor + grey * other) / 255.0F) * 255 + 0.5);
        int g = (int) ((((rgb >> 8 & 0xFF) * factor + grey * other) / 255.0F) * 255 + 0.5);
        int b = (int) ((((rgb & 0xFF) * factor + grey * other) / 255.0F) * 255 + 0.5);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /**
     * Upstream {@code method30003}: a {@code 16*size}-pixel square RGB image of the chunks around {@code centre} in
     * {@code dimension}. Layout as before: image rows run along world X, columns along world Z, chunk offsets
     * {@code -size/2 .. size/2 - 1} (so {@code size} should be even). Unseen chunks use {@link #UNSAMPLED}.
     */
    public Chunk image(ResourceKey<Level> dimension, ChunkPos centre, int size) {
        int pixels = 16 * size;
        ByteBuffer out = BufferUtils.createByteBuffer(pixels * pixels * 3);
        byte[][] window = new byte[size * size][];
        this.collect(dimension, centre, size, window);
        assemble(window, size, out);
        return new Chunk(out, pixels, pixels);
    }

    /**
     * Writes the {@link #image} of a {@link #collect}ed window into {@code out} (at least {@code (16 * size)^2 * 3}
     * bytes), position 0 and limit the image size on return. Any thread.
     */
    public static void assemble(byte[][] window, int size, ByteBuffer out) {
        out.clear();
        int pixels = 16 * size;
        int i = 0;
        for (int cx = 0; cx < size; cx++) {
            for (int cz = 0; cz < size; cz++) {
                byte[] tile = window[i++];
                int row0 = cx * 16;
                int col0 = cz * 16;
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
    }

    /** Tests: stores a sampled chunk image. */
    void putTile(ResourceKey<Level> dimension, int chunkX, int chunkZ, byte[] rgb) {
        store(this.tilesFor(dimension), ChunkPos.pack(chunkX, chunkZ), rgb);
    }

    /** Unsampled pixels (the {@link #UNSAMPLED} colour), 16 RGB pixels: one chunk row of an unseen chunk. */
    public static ByteBuffer placeholderRow() {
        return PLACEHOLDER.duplicate();
    }

    private Long2ObjectLinkedOpenHashMap<byte[]> tilesFor(ResourceKey<Level> dimension) {
        return this.tiles.computeIfAbsent(dimension, key -> new Long2ObjectLinkedOpenHashMap<>(256, 0.75F));
    }

    /** As an access-ordered {@code LinkedHashMap} with a size cap: the newest last, the least recently used dropped. */
    private static void store(Long2ObjectLinkedOpenHashMap<byte[]> tiles, long key, byte[] rgb) {
        tiles.putAndMoveToLast(key, rgb);
        if (tiles.size() > MAX_TILES) {
            tiles.removeFirst();
        }
    }

    private static ByteBuffer placeholder() {
        ByteBuffer row = ByteBuffer.allocate(48);
        for (int i = 0; i < 16; i++) {
            row.put((byte) (UNSAMPLED >> 16 & 0xFF)).put((byte) (UNSAMPLED >> 8 & 0xFF)).put((byte) (UNSAMPLED & 0xFF));
        }
        return row.flip();
    }
}
