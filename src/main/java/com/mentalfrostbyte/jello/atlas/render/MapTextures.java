package com.mentalfrostbyte.jello.atlas.render;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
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
 * level 1 512 blocks at half resolution and level 2 2048 blocks at an eighth. A tile keeps its old picture while a new
 * one renders. All methods are for the render thread.
 */
public final class MapTextures implements TerrainStore.Listener {
    public static final int LEVELS = 3;
    private static final int[] SPAN = {128, 512, 2048};
    private static final int[] DOWN = {1, 2, 8};
    private static final int MAX_TILES = 360;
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
    }

    private record Done(Key key, int scale, @Nullable BufferedImage image) {
    }

    private final TerrainStore store;
    private final Map<Key, Tile> tiles = new HashMap<>();
    private final ConcurrentLinkedQueue<Done> done = new ConcurrentLinkedQueue<>();
    private long frame;
    private volatile boolean closed;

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
            if (tile.texture != null) {
                tile.texture.release();
                tile.texture = null;
            }
            tile.empty = result.image() == null;
            if (result.image() != null) {
                tile.texture = Ui6Texture.of("atlas tile", result.image());
            }
        }
        if (this.tiles.size() > MAX_TILES) {
            List<Map.Entry<Key, Tile>> old = new ArrayList<>(this.tiles.entrySet());
            old.sort(Comparator.comparingLong(e -> e.getValue().usedAt));
            for (int i = 0; i < old.size() - MAX_TILES; i++) {
                if (old.get(i).getValue().usedAt >= this.frame - 1) {
                    break;
                }
                release(old.get(i).getValue());
                this.tiles.remove(old.get(i).getKey());
            }
        }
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

    /** One tile's picture, or null when it has no explored chunk. */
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
        if (down == 1) {
            int[] pixels = AtlasRaster.blocks(store, request, x0, z0, span, span);
            return AtlasRaster.image(AtlasRaster.upscale(pixels, span, span, scale), span * scale, span * scale);
        }
        // coarse levels: render in blocks of 128 and average down
        int size = span / down;
        int[] out = new int[size * size];
        int step = 128;
        for (int bx = 0; bx < span; bx += step) {
            for (int bz = 0; bz < span; bz += step) {
                int[] pixels = AtlasRaster.blocks(store, request, x0 + bx, z0 + bz, step, step);
                int cell = step / down;
                for (int x = 0; x < cell; x++) {
                    for (int z = 0; z < cell; z++) {
                        out[bx / down + x + (bz / down + z) * size] = average(pixels, step, x * down, z * down, down);
                    }
                }
            }
        }
        return AtlasRaster.image(out, size, size);
    }

    private static int average(int[] pixels, int stride, int x0, int z0, int n) {
        int r = 0;
        int g = 0;
        int b = 0;
        int count = 0;
        for (int x = x0; x < x0 + n; x++) {
            for (int z = z0; z < z0 + n; z++) {
                int p = pixels[x + z * stride];
                if (p >>> 24 != 0) {
                    r += p >> 16 & 0xFF;
                    g += p >> 8 & 0xFF;
                    b += p & 0xFF;
                    count++;
                }
            }
        }
        return count * 2 < n * n ? 0 : 0xFF000000 | r / count << 16 | g / count << 8 | b / count;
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

    private static void release(Tile tile) {
        if (tile.texture != null) {
            tile.texture.release();
            tile.texture = null;
        }
    }

    public void close() {
        this.closed = true;
        this.store.removeListener(this);
        this.tiles.values().forEach(MapTextures::release);
        this.tiles.clear();
        this.done.clear();
    }
}
