package com.mentalfrostbyte.jello.atlas.seed;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.render.AtlasRaster;
import com.mentalfrostbyte.jello.atlas.render.MapTextures;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;

/**
 * Predicted land of one dimension as squares for the map: what is in view is worked out on worker threads, the biomes
 * first and then the land, nearest the middle first, and left again when it goes out of view. Chunks the player has
 * explored are cut out. Everything stays in memory, up to a limit. Methods are for the render thread.
 */
public final class SeedTiles {
    /** Blocks to a pixel. The first is drawn from whole chunks, the others from columns further apart. */
    private static final int[] STEPS = {1, 2, 4, 8, 16, 32, 64};
    /** A pixel of the picture may be this many of the screen's before a finer square is worked out. */
    private static final double COARSEST = 2.4;
    private static final int MOST_IN_VIEW = 140;
    /** Squares from whole chunks take longest. */
    private static final int MOST_NEAR = 70;
    private static final int ROUGH_AT_ONCE = 16;
    private static final int ROUGH_ENLARGED = 4;
    private static final int UPLOADS_PER_FRAME = 4;
    private static final long TEXTURE_BYTES = 48L << 20;
    private static final long LAND_BYTES = 24L << 20;
    /** What a dimension that isn't shown may keep. */
    static final long IDLE_BYTES = 8L << 20;
    private static final long LOOK_AGAIN_MS = 700;
    private static final float FADE_MS = 220;

    /** A picture to draw: its corner and side in blocks. */
    public record Picture(Ui6Texture texture, double x, double z, double blocks, float opacity) {
    }

    /** Predicted land in view, for the stripes: corners in blocks. */
    public record Striped(double x0, double z0, double x1, double z1, boolean rough) {
    }

    /** What is predicted at a block: {@code biome} is empty where there is only empty space; null fields while it is worked out. */
    public record Spot(@Nullable String biome, int y) {
        static final Spot WORKING = new Spot(null, 0);
    }

    private record Key(int step, int x, int z) {
    }

    private static final class Tile {
        final int step;
        final int x0;
        final int z0;
        final int blocks;
        @Nullable Land rough;
        @Nullable Ui6Texture roughTexture;
        @Nullable Land land;
        @Nullable Ui6Texture texture;
        int scale;
        /** The picture was made and has nothing on it. */
        boolean empty;
        boolean pending;
        boolean roughPending;
        boolean failed;
        /** The explored land this square was last compared with. */
        @Nullable ExploredLand seen;
        long signature;
        /** The signature its picture was cut with. */
        long cut;
        /** All of it is explored. */
        boolean covered;
        /** Its unexplored parts, {@code x0, z0, x1, z1} in blocks each. */
        int[] open = {};
        long shownAt;
        long bytes;
        /** The frame it was last in view. */
        volatile long usedAt;

        Tile(Key key) {
            this.step = key.step();
            this.blocks = Land.SIZE * this.step;
            this.x0 = key.x() * this.blocks;
            this.z0 = key.z() * this.blocks;
        }

        boolean done() {
            return this.covered || this.failed || this.land != null && (this.empty || this.texture != null);
        }

        long landBytes() {
            return (this.land == null ? 0 : this.land.bytes()) + (this.rough == null ? 0 : this.rough.bytes());
        }
    }

    private record Done(Tile tile, boolean rough, @Nullable Land land, @Nullable BufferedImage image, int scale, long cut, boolean failed) {
    }

    private final LandPredictor land;
    private final TerrainStore store;
    private final String dimension;
    private final Executor pool;
    private final Map<Key, Tile> tiles = new HashMap<>();
    private final ConcurrentLinkedQueue<Done> done = new ConcurrentLinkedQueue<>();
    private List<Tile> view = List.of();
    private List<Tile> under = List.of();
    private int jobs;
    private volatile long frame;
    private volatile boolean closed;

    private volatile @Nullable ExploredLand explored;
    private volatile boolean looking;
    private long lookedAt;
    private long lookedRevision = -1;
    private volatile boolean tracing;

    SeedTiles(LandPredictor land, TerrainStore store, String dimension, Executor pool) {
        this.land = land;
        this.store = store;
        this.dimension = dimension;
        this.pool = pool;
    }

    LandPredictor land() {
        return this.land;
    }

    // ------------------------------------------------------------------------------------------------ explored land

    /** What the player has explored, once it was looked up. */
    @Nullable ExploredLand explored() {
        return this.explored;
    }

    /** Looks again at what is explored when the store changed. */
    void look() {
        long now = System.currentTimeMillis();
        long revision = this.store.revision();
        if (this.looking || !this.store.ready() || revision == this.lookedRevision || now - this.lookedAt < LOOK_AGAIN_MS) {
            return;
        }
        this.looking = true;
        this.lookedAt = now;
        this.lookedRevision = revision;
        this.pool.execute(() -> {
            try {
                ExploredLand next = ExploredLand.of(this.store, this.dimension);
                ExploredLand last = this.explored;
                if (last == null || !next.same(last)) {
                    this.explored = next;
                }
            } finally {
                this.looking = false;
            }
        });
    }

    /** The line around explored land, {@code x0, z0, x1, z1} in chunks each, or null while it is worked out. */
    public int @Nullable [] outline(double pixelsPerBlock) {
        ExploredLand explored = this.explored;
        if (explored == null) {
            return null;
        }
        int level = ExploredLand.outlineLevel(pixelsPerBlock);
        int[] out = explored.outline(level);
        if (out == null && !this.tracing) {
            this.tracing = true;
            this.pool.execute(() -> {
                try {
                    explored.trace(level);
                } finally {
                    this.tracing = false;
                }
            });
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ every frame

    /**
     * Once a frame, before drawing: takes in what is finished and starts what is missing between two corners (in blocks).
     * {@code pixels} are the screen's to a block, {@code atOnce} the squares worked out at the same time.
     */
    public void update(double x0, double z0, double x1, double z1, double pixels, int atOnce) {
        this.frame++;
        this.look();
        this.takeIn();
        ExploredLand explored = this.explored;
        if (explored == null) {
            this.view = List.of();
            this.under = List.of();
            return;
        }
        int index = stepFor(x1 - x0, z1 - z0, pixels);
        this.collect(x0, z0, x1, z1, STEPS[index], explored);
        int scale = index == 0 ? MapTextures.scaleFor(pixels) : 1;
        while (this.jobs < atOnce && this.startNext(explored, scale)) {
            this.jobs++;
        }
        this.trim();
    }

    private static int stepFor(double width, double height, double pixels) {
        int index = 0;
        while (index < STEPS.length - 1) {
            double across = Land.SIZE * STEPS[index];
            boolean fine = pixels * STEPS[index] >= COARSEST || index > 0 && pixels * STEPS[index] >= COARSEST / 2
                    && pixels * STEPS[index + 1] > COARSEST * 1.5;
            if (fine && (width / across + 1) * (height / across + 1) <= (index == 0 ? MOST_NEAR : MOST_IN_VIEW)) {
                break;
            }
            index++;
        }
        return index;
    }

    private void collect(double x0, double z0, double x1, double z1, int step, ExploredLand explored) {
        double blocks = Land.SIZE * step;
        double cx = (x0 + x1) / 2;
        double cz = (z0 + z1) / 2;
        List<Tile> now = new ArrayList<>();
        for (int tx = (int) Math.floor(x0 / blocks); tx * blocks < x1; tx++) {
            for (int tz = (int) Math.floor(z0 / blocks); tz * blocks < z1; tz++) {
                Tile tile = this.tiles.computeIfAbsent(new Key(step, tx, tz), Tile::new);
                tile.usedAt = this.frame;
                this.compare(tile, explored);
                now.add(tile);
            }
        }
        now.sort(Comparator.comparingDouble(t -> {
            double dx = t.x0 + blocks / 2 - cx;
            double dz = t.z0 + blocks / 2 - cz;
            return dx * dx + dz * dz;
        }));
        this.view = now;
        // squares of another zoom level stay under the ones still missing
        List<Tile> under = new ArrayList<>();
        if (now.stream().anyMatch(t -> !ripe(t, System.currentTimeMillis()))) {
            for (Tile tile : this.tiles.values()) {
                if (tile.step != step && tile.texture != null && tile.x0 < x1 && tile.z0 < z1 && tile.x0 + tile.blocks > x0
                        && tile.z0 + tile.blocks > z0 && now.stream().anyMatch(t -> !ripe(t, System.currentTimeMillis()) && overlap(t, tile))) {
                    tile.usedAt = Math.max(tile.usedAt, this.frame - 2);
                    under.add(tile);
                }
            }
            under.sort(Comparator.comparingInt(t -> -t.step));
        }
        this.under = under;
    }

    /** Its land is there and has faded in. */
    private static boolean ripe(Tile tile, long now) {
        return tile.done() && now - tile.shownAt >= FADE_MS;
    }

    private static boolean overlap(Tile a, Tile b) {
        return a.x0 < b.x0 + b.blocks && b.x0 < a.x0 + a.blocks && a.z0 < b.z0 + b.blocks && b.z0 < a.z0 + a.blocks;
    }

    /** Looks at what is explored of a square when that changed. */
    private void compare(Tile tile, ExploredLand explored) {
        if (tile.seen == explored) {
            return;
        }
        long signature = explored.signature(tile.x0 >> 4, tile.z0 >> 4, tile.blocks >> 4);
        if (tile.seen == null || signature != tile.signature) {
            tile.signature = signature;
            tile.covered = signature != 0 && explored.covers(tile.x0 >> 4, tile.z0 >> 4, tile.blocks >> 4);
            tile.open = signature == 0 ? new int[] {tile.x0, tile.z0, tile.x0 + tile.blocks, tile.z0 + tile.blocks}
                    : explored.open(tile.x0 >> 4, tile.z0 >> 4, tile.blocks >> 4);
            if (tile.land != null && tile.land.lacks(explored, tile.x0, tile.z0)) {
                tile.land = null;
            }
        }
        tile.seen = explored;
    }

    // ------------------------------------------------------------------------------------------------ working out

    /** Starts the most useful job that isn't running yet; false when there is none. */
    private boolean startNext(ExploredLand explored, int scale) {
        if (!this.land.islands()) {
            List<Tile> rough = new ArrayList<>();
            for (Tile tile : this.view) {
                if (!tile.done() && tile.roughTexture == null && !tile.roughPending && rough.size() < ROUGH_AT_ONCE) {
                    rough.add(tile);
                }
            }
            if (!rough.isEmpty()) {
                rough.forEach(t -> t.roughPending = true);
                this.pool.execute(() -> rough.forEach(t -> this.run(t, true, explored, 1)));
                this.jobs += rough.size() - 1; // each of them reports back
                return true;
            }
        }
        for (Tile tile : this.view) {
            if (!tile.pending && !tile.covered && !tile.failed && tile.land != null && (tile.cut != tile.signature
                    || !tile.empty && (tile.texture == null || tile.scale < scale))) {
                return this.start(tile, explored, scale);
            }
        }
        for (Tile tile : this.view) {
            if (!tile.pending && !tile.covered && !tile.failed && tile.land == null) {
                return this.start(tile, explored, scale);
            }
        }
        return false;
    }

    private boolean start(Tile tile, ExploredLand explored, int scale) {
        tile.pending = true;
        this.pool.execute(() -> this.run(tile, false, explored, scale));
        return true;
    }

    /** Worker threads: one square's land and its picture. */
    private void run(Tile tile, boolean rough, ExploredLand explored, int scale) {
        Land land = null;
        BufferedImage image = null;
        boolean failed = false;
        try {
            if (this.wanted(tile)) {
                land = rough ? Land.rough(this.land, tile.x0, tile.z0, tile.blocks, Math.max(8, tile.step * 4)) : this.land(tile, explored);
                if (land != null) {
                    image = picture(land.picture(explored, tile.x0, tile.z0), land.size, rough ? -ROUGH_ENLARGED : scale);
                }
            }
        } catch (RuntimeException e) {
            failed = true;
            Client.logger.warn("Atlas: predicted land failed at {} {}", tile.x0, tile.z0, e);
        } finally {
            this.done.add(new Done(tile, rough, land, image, scale, explored.signature(tile.x0 >> 4, tile.z0 >> 4, tile.blocks >> 4), failed));
        }
    }

    private @Nullable Land land(Tile tile, ExploredLand explored) {
        Land have = tile.land;
        if (have != null) {
            return have;
        }
        return tile.step == 1 ? Land.near(this.land, tile.x0, tile.z0, explored, () -> this.wanted(tile))
                : Land.far(this.land, tile.x0, tile.z0, tile.step, () -> this.wanted(tile));
    }

    /** Whether a square is still in view. */
    private boolean wanted(Tile tile) {
        return !this.closed && this.frame - tile.usedAt <= 2;
    }

    /** The picture, or null when nothing is on it; a negative {@code scale} keeps its pixels square. */
    private static @Nullable BufferedImage picture(int[] argb, int size, int scale) {
        boolean any = false;
        for (int pixel : argb) {
            if (pixel != 0) {
                any = true;
                break;
            }
        }
        if (!any) {
            return null;
        }
        if (scale >= 0) {
            return AtlasRaster.image(AtlasRaster.upscale(argb, size, size, scale), size * scale, size * scale);
        }
        int n = size * -scale;
        int[] out = new int[n * n];
        for (int i = 0; i < out.length; i++) {
            out[i] = argb[i % n / -scale + i / n / -scale * size];
        }
        return AtlasRaster.image(out, n, n);
    }

    private void takeIn() {
        int uploads = 0;
        while (uploads < UPLOADS_PER_FRAME) {
            Done result = this.done.poll();
            if (result == null) {
                return;
            }
            this.jobs--;
            Tile tile = result.tile();
            if (result.rough()) {
                tile.roughPending = false;
                if (result.land() != null) {
                    tile.rough = result.land();
                    release(tile.roughTexture);
                    tile.roughTexture = result.image() == null ? null : Ui6Texture.of("atlas predicted biomes", result.image());
                }
                continue;
            }
            tile.pending = false;
            tile.failed |= result.failed();
            if (result.land() == null) {
                continue;
            }
            if (!tile.done() || tile.land == null) {
                tile.shownAt = System.currentTimeMillis();
            }
            tile.land = result.land();
            tile.cut = result.cut();
            tile.scale = result.scale();
            this.drop(tile);
            tile.empty = result.image() == null;
            if (result.image() != null) {
                tile.texture = Ui6Texture.of("atlas predicted land", result.image());
                tile.bytes = result.image().getWidth() * (long) result.image().getHeight() * 4;
                uploads++;
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ memory

    private static void release(@Nullable Ui6Texture texture) {
        if (texture != null) {
            texture.release();
        }
    }

    private void drop(Tile tile) {
        release(tile.texture);
        tile.texture = null;
        tile.bytes = 0;
    }

    private void trim() {
        long textures = 0;
        for (Tile tile : this.tiles.values()) {
            textures += tile.bytes;
        }
        if (textures > TEXTURE_BYTES) {
            for (Tile tile : this.oldest()) {
                if (textures <= TEXTURE_BYTES * 9 / 10 || tile.usedAt >= this.frame - 2) {
                    break;
                }
                textures -= tile.bytes;
                this.drop(tile);
            }
        }
        this.keep(LAND_BYTES);
    }

    private List<Tile> oldest() {
        List<Tile> out = new ArrayList<>(this.tiles.values());
        out.sort(Comparator.comparingLong(t -> t.usedAt));
        return out;
    }

    /** Forgets the squares seen longest ago until the rest takes no more than {@code most} bytes. */
    private void keep(long most) {
        long bytes = 0;
        for (Tile tile : this.tiles.values()) {
            bytes += tile.landBytes();
        }
        if (bytes <= most && this.tiles.size() <= 4000) {
            return;
        }
        int size = this.tiles.size();
        for (Tile tile : this.oldest()) {
            if (bytes <= most * 9 / 10 && size <= 3500 || tile.usedAt >= this.frame - 2 || tile.pending || tile.roughPending) {
                break;
            }
            bytes -= tile.landBytes();
            size--;
            this.drop(tile);
            release(tile.roughTexture);
            this.tiles.remove(new Key(tile.step, tile.x0 / tile.blocks, tile.z0 / tile.blocks));
        }
    }

    /** Memory for land, pictures not included. */
    public long landBytes() {
        long bytes = 0;
        for (Tile tile : this.tiles.values()) {
            bytes += tile.landBytes();
        }
        return bytes;
    }

    public long textureBytes() {
        long bytes = 0;
        for (Tile tile : this.tiles.values()) {
            bytes += tile.bytes;
        }
        return bytes;
    }

    /** The map is closed or shows another dimension: work stops, pictures go and {@code bytes} of land stay. */
    void rest(long bytes) {
        this.frame += 4;
        this.view = List.of();
        this.under = List.of();
        this.takeIn();
        for (Tile tile : this.tiles.values()) {
            this.drop(tile);
            release(tile.roughTexture);
            tile.roughTexture = null;
        }
        this.keep(bytes);
    }

    void close() {
        this.closed = true;
        this.rest(0);
        this.tiles.clear();
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /** The pictures in view, first the ones to draw first. */
    public List<Picture> pictures() {
        long now = System.currentTimeMillis();
        List<Picture> out = new ArrayList<>();
        for (Tile tile : this.view) {
            if (tile.roughTexture != null && !ripe(tile, now) && !this.hidden(tile)) {
                out.add(new Picture(tile.roughTexture, tile.x0, tile.z0, tile.blocks, 1));
            }
        }
        for (Tile tile : this.under) {
            out.add(new Picture(tile.texture, tile.x0, tile.z0, tile.blocks, 1));
        }
        for (Tile tile : this.view) {
            if (tile.texture != null) {
                out.add(new Picture(tile.texture, tile.x0, tile.z0, tile.blocks, Math.min(1, (now - tile.shownAt) / FADE_MS)));
            }
        }
        return out;
    }

    /** Whether one finished square of another zoom level lies over all of this one. */
    private boolean hidden(Tile tile) {
        for (Tile other : this.under) {
            if (other.x0 <= tile.x0 && other.z0 <= tile.z0 && other.x0 + other.blocks >= tile.x0 + tile.blocks
                    && other.z0 + other.blocks >= tile.z0 + tile.blocks) {
                return true;
            }
        }
        return false;
    }

    /** The unexplored parts in view that show something, for the stripes over them. */
    public List<Striped> striped() {
        List<Striped> out = new ArrayList<>();
        for (Tile tile : this.view) {
            boolean detailed = tile.done() || this.hidden(tile);
            if (tile.covered || tile.failed || !detailed && tile.roughTexture == null) {
                continue;
            }
            for (int i = 0; i < tile.open.length; i += 4) {
                out.add(new Striped(tile.open[i], tile.open[i + 1], tile.open[i + 2], tile.open[i + 3], !detailed));
            }
        }
        return out;
    }

    /** Squares in view that have something to work out. */
    public int total() {
        int n = 0;
        for (Tile tile : this.view) {
            n += tile.covered ? 0 : 1;
        }
        return n;
    }

    /** Of {@link #total}, the ones that are done. */
    public int finished() {
        int n = 0;
        for (Tile tile : this.view) {
            n += !tile.covered && tile.done() ? 1 : 0;
        }
        return n;
    }

    /** Whether what is explored is known and everything in view is worked out. */
    public boolean settled() {
        return this.explored != null && this.finished() == this.total() && this.jobs == 0;
    }

    /** Whether the player has explored the chunk of a block. */
    public boolean isExplored(int x, int z) {
        ExploredLand explored = this.explored;
        return explored != null && explored.has(x >> 4, z >> 4);
    }

    /** What is predicted at a block, or null where that isn't in view. */
    public @Nullable Spot spot(int x, int z) {
        for (Tile tile : this.view) {
            if (x >= tile.x0 && z >= tile.z0 && x < tile.x0 + tile.blocks && z < tile.z0 + tile.blocks) {
                Land land = tile.land;
                if (land == null) {
                    return Spot.WORKING;
                }
                int biome = land.biomeAt(x - tile.x0, z - tile.z0);
                return biome < 0 ? new Spot("", 0) : new Spot(this.land.biomeName(biome), land.heightAt(x - tile.x0, z - tile.z0));
            }
        }
        return null;
    }
}
