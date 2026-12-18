package com.mentalfrostbyte.jello.atlas.render;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.data.ChunkSource;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.data.store.OverviewCodec;
import com.mentalfrostbyte.jello.atlas.data.store.RegionCodec;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Map tiles as textures, rasterised off the render thread. Level 0 tiles cover 128 blocks (sharpened 1..3 times),
 * level 1 512 blocks at half resolution and level 2 2048 blocks at an eighth, put together from the store's per-region
 * far-zoom pictures. A tile keeps its old picture while a new one renders. Textures are held to 96 MB. All methods are
 * for the render thread.
 */
public final class MapTextures implements TerrainStore.Listener {
    public static final int LEVELS = 3;
    private static final int[] SPAN = {128, 512, 2048};
    private static final int[] DOWN = {1, 2, 8};
    /** What the textures may take, in bytes (4 a texel). */
    private static final long MAX_BYTES = 96L << 20;
    private static final int UPLOADS_PER_FRAME = 4;

    private static final ExecutorService POOL = Executors.newFixedThreadPool(2, r -> {
        Thread thread = new Thread(r, "atlas-raster");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });

    private record Key(AtlasRaster.Request request, int level, int tx, int tz) {
    }

    private static final class Tile {
        Ui6Texture texture;
        int scale;
        boolean pending;
        boolean stale;
        boolean empty;
        long renderedAt;
        long usedAt;
        long bytes;
    }

    private record Done(Key key, int scale, @Nullable BufferedImage image) {
    }

    private final TerrainStore store;
    private final Map<Key, Tile> tiles = new HashMap<>();
    private final ConcurrentLinkedQueue<Done> done = new ConcurrentLinkedQueue<>();
    private long frame;
    private long bytes;
    private volatile boolean closed;
    /** Set when the store finished reading its file list: what rendered as unexplored may not be. */
    private volatile boolean reload;

    public MapTextures(TerrainStore store) {
        this.store = store;
        store.addListener(this);
    }

    public static int span(int level) {
        return SPAN[level];
    }

    /** The level whose texels best match {@code pixelsPerBlock} screen pixels. */
    public static int levelFor(double pixelsPerBlock) {
        if (pixelsPerBlock >= 0.6) {
            return 0;
        }
        return pixelsPerBlock >= 0.18 ? 1 : 2;
    }

    public static int scaleFor(double pixelsPerBlock) {
        return pixelsPerBlock >= 3.2 ? 3 : pixelsPerBlock >= 1.6 ? 2 : 1;
    }

    /** Turns finished renders into textures; call once a frame before {@link #get}. */
    public void beginFrame() {
        this.frame++;
        if (this.reload) {
            this.reload = false;
            this.tiles.values().forEach(t -> t.stale = true);
        }
        for (int i = 0; i < UPLOADS_PER_FRAME; i++) {
            Done result = this.done.poll();
            if (result == null) {
                break;
            }
            Tile tile = this.tiles.get(result.key());
            if (tile == null) {
                continue;
            }
            tile.pending = false;
            tile.scale = result.scale();
            tile.renderedAt = System.currentTimeMillis();
            this.release(tile);
            tile.empty = result.image() == null;
            if (result.image() != null) {
                tile.texture = Ui6Texture.of("atlas tile", result.image());
                tile.bytes = (long) result.image().getWidth() * result.image().getHeight() * 4;
                this.bytes += tile.bytes;
            }
        }
        if (this.bytes > MAX_BYTES) {
            List<Map.Entry<Key, Tile>> old = new ArrayList<>(this.tiles.entrySet());
            old.sort(Comparator.comparingLong(e -> e.getValue().usedAt));
            for (int i = 0; i < old.size() && this.bytes > MAX_BYTES * 9 / 10; i++) {
                if (old.get(i).getValue().usedAt >= this.frame - 1) {
                    break;
                }
                this.release(old.get(i).getValue());
                this.tiles.remove(old.get(i).getKey());
            }
        }
    }

    /** Bytes of the textures held now. */
    public long bytes() {
        return this.bytes;
    }

    /**
     * The texture of the tile at tile coordinates ({@code tx}, {@code tz}) of {@code level}, or null while it renders or
     * when nothing there is explored. Asks for a render when needed.
     */
    public @Nullable Ui6Texture get(AtlasRaster.Request request, int level, int scale, int tx, int tz) {
        Key key = new Key(request, level, tx, tz);
        Tile tile = this.tiles.computeIfAbsent(key, k -> {
            Tile t = new Tile();
            t.stale = true;
            return t;
        });
        tile.usedAt = this.frame;
        int wanted = level == 0 ? scale : 1;
        boolean rescale = !tile.empty && tile.renderedAt != 0 && tile.scale < wanted;
        if (!tile.pending && (rescale || tile.stale && System.currentTimeMillis() - tile.renderedAt > 700)) {
            tile.pending = true;
            tile.stale = false;
            POOL.execute(() -> this.render(key, wanted));
        }
        return tile.texture;
    }

    /** True while any requested tile has not arrived yet. */
    public boolean busy() {
        for (Tile tile : this.tiles.values()) {
            if (tile.usedAt >= this.frame - 1 && (tile.pending || tile.stale)) {
                return true;
            }
        }
        return false;
    }

    private void render(Key key, int scale) {
        BufferedImage image = null;
        try {
            if (!this.closed) {
                image = picture(this.store, key.request(), key.level(), scale, key.tx(), key.tz());
            }
        } catch (RuntimeException e) {
            Client.logger.warn("Atlas: a map tile failed", e);
        }
        this.done.add(new Done(key, scale, image));
    }

    /** One tile's picture, or null when it has no explored chunk. Worker threads (it may wait for the store). */
    public static @Nullable BufferedImage picture(TerrainStore store, AtlasRaster.Request request, int level, int scale, int tx, int tz) {
        int span = SPAN[level];
        int x0 = tx * span;
        int z0 = tz * span;
        boolean any = false;
        for (int cx = x0 >> 4; cx < x0 + span >> 4 && !any; cx++) {
            for (int cz = z0 >> 4; cz < z0 + span >> 4; cz++) {
                if (store.has(request.dimension(), cx, cz)) {
                    any = true;
                    break;
                }
            }
        }
        if (!any) {
            return null;
        }
        int down = DOWN[level];
        ChunkSource source = request.mode() == AtlasRaster.Mode.SLICE ? store.withSlices() : store;
        if (down == 1) {
            int[] pixels = AtlasRaster.blocks(source, request, x0, z0, span, span);
            return AtlasRaster.image(AtlasRaster.upscale(pixels, span, span, scale), span * scale, span * scale);
        }
        if (down == OverviewCodec.SCALE && request.mode() == AtlasRaster.Mode.SURFACE) {
            return overviews(store, request.dimension(), x0, z0, span);
        }
        // coarse levels: render in blocks of 128 and average down
        int size = span / down;
        int[] out = new int[size * size];
        int step = 128;
        for (int bx = 0; bx < span; bx += step) {
            for (int bz = 0; bz < span; bz += step) {
                int[] pixels = AtlasRaster.blocks(source, request, x0 + bx, z0 + bz, step, step);
                int cell = step / down;
                for (int x = 0; x < cell; x++) {
                    for (int z = 0; z < cell; z++) {
                        out[bx / down + x + (bz / down + z) * size] = AtlasRaster.average(pixels, step, x * down, z * down, down);
                    }
                }
            }
        }
        return AtlasRaster.image(out, size, size);
    }

    /** A level-2 tile put together from the far-zoom pictures of its 4×4 regions: no chunk is drawn. */
    private static @Nullable BufferedImage overviews(TerrainStore store, String dimension, int x0, int z0, int span) {
        int size = span / OverviewCodec.SCALE;
        int[] out = new int[size * size];
        int regionBlocks = RegionCodec.TILE_BLOCKS * RegionCodec.TILES_ACROSS;
        int across = span / regionBlocks;
        boolean any = false;
        for (int rz = 0; rz < across; rz++) {
            for (int rx = 0; rx < across; rx++) {
                OverviewCodec.Overview overview = store.overview(dimension, Math.floorDiv(x0, regionBlocks) + rx,
                        Math.floorDiv(z0, regionBlocks) + rz);
                if (overview == null) {
                    continue;
                }
                any = true;
                for (int z = 0; z < OverviewCodec.SIZE; z++) {
                    System.arraycopy(overview.argb(), z * OverviewCodec.SIZE, out,
                            rx * OverviewCodec.SIZE + (rz * OverviewCodec.SIZE + z) * size, OverviewCodec.SIZE);
                }
            }
        }
        return any ? AtlasRaster.image(out, size, size) : null;
    }

    @Override
    public void onReady() {
        this.reload = true;
    }

    @Override
    public void onChunk(String dimension, int chunkX, int chunkZ) {
        for (int level = 0; level < LEVELS; level++) {
            int chunks = SPAN[level] >> 4;
            for (int dx = 0; dx <= 1; dx++) {
                for (int dz = 0; dz <= 1; dz++) {
                    int tx = Math.floorDiv(chunkX + dx, chunks);
                    int tz = Math.floorDiv(chunkZ + dz, chunks);
                    for (Map.Entry<Key, Tile> entry : this.tiles.entrySet()) {
                        Key key = entry.getKey();
                        if (key.level() == level && key.tx() == tx && key.tz() == tz && key.request().dimension().equals(dimension)) {
                            entry.getValue().stale = true;
                        }
                    }
                }
            }
        }
    }

    private void release(Tile tile) {
        if (tile.texture != null) {
            tile.texture.release();
            tile.texture = null;
        }
        this.bytes -= tile.bytes;
        tile.bytes = 0;
    }

    public void close() {
        this.closed = true;
        this.store.removeListener(this);
        this.tiles.values().forEach(this::release);
        this.tiles.clear();
        this.done.clear();
    }
}
