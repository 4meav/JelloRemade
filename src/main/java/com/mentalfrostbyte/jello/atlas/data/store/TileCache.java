package com.mentalfrostbyte.jello.atlas.data.store;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * The map tiles in memory (8×8 chunks each), held to a byte budget. Each {@link Tile} is a small state machine guarded
 * by its own monitor, which is never held during disk work: no store-wide lock. Tiles with unsaved changes, puts waiting
 * for their load, a load or a save in flight are pinned and never dropped.
 */
public final class TileCache {
    /** What a chunk's surface costs in memory, about: 256 columns of height, colour, depth, light, flags, plus biomes and kinds. */
    public static final long CHUNK_BYTES = 2600;
    private static final int SIZE = RegionCodec.CHUNKS_PER_TILE;

    /** The default budget: 64 MB, or a 32nd of the heap up to 128 MB on big heaps. */
    public static long defaultBudget() {
        long share = Runtime.getRuntime().maxMemory() / 32;
        return Math.max(64L << 20, Math.min(128L << 20, share));
    }

    public static long weigh(@Nullable ChunkData chunk) {
        if (chunk == null) {
            return 0;
        }
        byte[] slices = chunk.sliceBlob();
        return CHUNK_BYTES + (slices == null ? 0 : slices.length + 16);
    }

    /** What {@link Tile#put} did. */
    public enum Put {
        /** Applied to the loaded tile. */
        CHANGED,
        /** Nothing new. */
        SAME,
        /** Held until the tile (with its caves) has loaded; it is compared then. */
        PENDING,
        /** The tile was dropped meanwhile: look it up again. */
        RETRY
    }

    /** What a load has to read. */
    public record LoadPlan(boolean surface, boolean slices) {
    }

    /** A dirty tile's chunks as of change {@code sequence}, for the writer. */
    public record Snapshot(Tile tile, long sequence, ChunkData[] chunks) {
    }

    public static final class Tile {
        public final String dimension;
        public final int tx;
        public final int tz;
        private final TileCache cache;
        /** The tile as on disk plus applied changes; with caves once {@link #slicesLoaded}. Null until loaded. */
        private volatile ChunkData @Nullable [] chunks;
        private volatile boolean slicesLoaded;
        /** Puts that arrived before the tile and its caves loaded. */
        private volatile ChunkData @Nullable [] overlay;
        private int overlayCount;
        private boolean wantSlices;
        private boolean loading;
        private int queued = Integer.MAX_VALUE;
        private long retryAt;
        private long changes;
        private long saved;
        private boolean saving;
        private boolean evicted;
        private boolean bad;
        private long bytes;
        private @Nullable CompletableFuture<Void> surfaceReady;
        private @Nullable CompletableFuture<Void> slicesReady;
        volatile long lastUse;

        Tile(TileCache cache, String dimension, int tx, int tz) {
            this.cache = cache;
            this.dimension = dimension;
            this.tx = tx;
            this.tz = tz;
        }

        /** The chunk at index {@code i} ({@code x + z * 8}) as known in memory, without waiting; null when not loaded. */
        public @Nullable ChunkData peek(int i) {
            this.lastUse = this.cache.clock.incrementAndGet();
            ChunkData[] pending = this.overlay;
            if (pending != null) {
                ChunkData p = pending[i];
                if (p != null) {
                    return p;
                }
            }
            ChunkData[] loaded = this.chunks;
            return loaded == null ? null : loaded[i];
        }

        /** As {@link #peek}, but only once the caves are in memory. */
        public @Nullable ChunkData peekWithSlices(int i) {
            return this.slicesLoaded ? this.peek(i) : null;
        }

        public boolean loaded() {
            return this.chunks != null;
        }

        public boolean slicesLoaded() {
            return this.slicesLoaded;
        }

        /** Stores a sampled chunk. Never waits on the disk. */
        public synchronized Put put(int i, ChunkData data) {
            if (this.evicted) {
                return Put.RETRY;
            }
            this.lastUse = this.cache.clock.incrementAndGet();
            ChunkData[] loaded = this.chunks;
            if (loaded != null && this.slicesLoaded) {
                ChunkData old = loaded[i];
                data = keepCaves(old, data);
                if (old != null && old.sameAs(data)) {
                    return Put.SAME;
                }
                loaded[i] = data;
                this.changes++;
                this.addBytes(weigh(data) - weigh(old));
                return Put.CHANGED;
            }
            ChunkData[] pending = this.overlay;
            if (pending == null) {
                pending = new ChunkData[SIZE];
                this.overlay = pending;
            }
            ChunkData old = pending[i];
            data = keepCaves(old, data);
            if (old != null && old.sameAs(data)) {
                return Put.SAME;
            }
            if (old == null) {
                this.overlayCount++;
            }
            pending[i] = data;
            this.wantSlices = true;
            this.addBytes(weigh(data) - weigh(old));
            return Put.PENDING;
        }

        /** A chunk sampled without caves (caves off, or out of range) keeps the caves already known. */
        private static ChunkData keepCaves(@Nullable ChunkData old, ChunkData data) {
            return old != null && !data.hasSlices() && old.hasSlices() ? data.withSlices(old.sliceBlob()) : data;
        }

        private void addBytes(long delta) {
            this.bytes += delta;
            this.cache.used.addAndGet(delta);
        }

        /**
         * Asks for the tile (and its caves when {@code slices}); returns the future that completes when that is in memory,
         * and whether a load must be queued at {@code priority}.
         */
        public synchronized Request request(boolean slices, int priority, long now) {
            if (this.evicted) {
                return new Request(CompletableFuture.completedFuture(null), false, true);
            }
            this.lastUse = this.cache.clock.incrementAndGet();
            if (slices) {
                this.wantSlices = true;
            }
            boolean done = slices ? this.slicesLoaded : this.chunks != null;
            if (done) {
                return new Request(CompletableFuture.completedFuture(null), false, false);
            }
            CompletableFuture<Void> future;
            if (slices) {
                if (this.slicesReady == null) {
                    this.slicesReady = new CompletableFuture<>();
                }
                future = this.slicesReady;
            } else {
                if (this.surfaceReady == null) {
                    this.surfaceReady = new CompletableFuture<>();
                }
                future = this.surfaceReady;
            }
            boolean queue = priority < this.queued;
            if (queue && now < this.retryAt && !this.loading) {
                // a read failed a moment ago: answer with what there is rather than wait
                queue = false;
                this.completeAll();
            }
            if (queue) {
                this.queued = priority;
            }
            return new Request(future, queue, false);
        }

        /** Called by the load job when it starts; null when there is nothing (left) to do. */
        public synchronized @Nullable LoadPlan beginLoad() {
            if (this.loading || this.evicted) {
                return null;
            }
            boolean surface = this.chunks == null;
            boolean slices = (this.wantSlices || this.overlayCount > 0) && !this.slicesLoaded;
            if (!surface && !slices) {
                this.queued = Integer.MAX_VALUE;
                this.completeFutures();
                return null;
            }
            this.loading = true;
            return new LoadPlan(surface, slices);
        }

        /**
         * Ends a load. {@code surface} is the tile as read (null for none, or when only caves were read); {@code masks} the
         * caves read (null entries where none) when {@code slicesKnown}; {@code failed} when the file could not be read
         * this time. Puts that were waiting are compared and applied; returns the bits of the chunks they changed.
         */
        public long finishLoad(@Nullable LoadPlan plan, ChunkData @Nullable [] surface, long @Nullable [][] masks,
                               boolean slicesKnown, boolean bad, boolean failed, long now) {
            long changed = 0;
            synchronized (this) {
                this.loading = false;
                this.queued = Integer.MAX_VALUE;
                if (failed) {
                    this.retryAt = now + 1000;
                    this.completeAll();
                    return 0;
                }
                long before = this.bytes;
                if (plan != null && plan.surface() && this.chunks == null) {
                    this.chunks = surface != null ? surface : new ChunkData[SIZE];
                    this.bad = bad;
                }
                ChunkData[] loaded = this.chunks;
                if (loaded != null && slicesKnown && !this.slicesLoaded) {
                    if (masks != null) {
                        for (int i = 0; i < SIZE; i++) {
                            if (masks[i] != null && loaded[i] != null && !loaded[i].hasSlices()) {
                                loaded[i] = loaded[i].withSlices(ChunkData.packSlices(masks[i]));
                            }
                        }
                    }
                    this.slicesLoaded = true;
                }
                ChunkData[] pending = this.overlay;
                if (loaded != null && this.slicesLoaded && pending != null) {
                    for (int i = 0; i < SIZE; i++) {
                        ChunkData data = pending[i];
                        if (data == null) {
                            continue;
                        }
                        ChunkData old = loaded[i];
                        data = keepCaves(old, data);
                        if (old == null || !old.sameAs(data)) {
                            loaded[i] = data;
                            changed |= 1L << i;
                        }
                    }
                    this.overlay = null;
                    this.overlayCount = 0;
                    if (changed != 0) {
                        this.changes++;
                    }
                }
                this.addBytes(this.weighAll() - before);
                this.completeFutures();
            }
            return changed;
        }

        /**
         * Puts a whole tile read from an old (format 1) map, caves included, where the tile has nothing yet; it counts as
         * changed so the next save writes it. Returns the chunks set, or -1 when the tile was dropped (look it up again).
         */
        public synchronized long fill(ChunkData[] tile) {
            if (this.evicted) {
                return -1;
            }
            long before = this.bytes;
            ChunkData[] loaded = this.chunks;
            if (loaded == null) {
                loaded = new ChunkData[SIZE];
            }
            long changed = 0;
            for (int i = 0; i < SIZE; i++) {
                if (tile[i] != null && loaded[i] == null) {
                    loaded[i] = tile[i];
                    changed |= 1L << i;
                }
            }
            this.chunks = loaded;
            this.slicesLoaded = true;
            ChunkData[] pending = this.overlay;
            if (pending != null) {
                for (int i = 0; i < SIZE; i++) {
                    if (pending[i] != null) {
                        loaded[i] = keepCaves(loaded[i], pending[i]);
                        changed |= 1L << i;
                    }
                }
                this.overlay = null;
                this.overlayCount = 0;
            }
            this.changes++;
            this.addBytes(this.weighAll() - before);
            this.completeFutures();
            return changed;
        }

        private long weighAll() {
            long n = 0;
            ChunkData[] loaded = this.chunks;
            if (loaded != null) {
                for (ChunkData c : loaded) {
                    n += weigh(c);
                }
            }
            ChunkData[] pending = this.overlay;
            if (pending != null) {
                for (ChunkData c : pending) {
                    n += weigh(c);
                }
            }
            return n;
        }

        /** Completes the waits whose need is met. */
        private void completeFutures() {
            if (this.surfaceReady != null && this.chunks != null) {
                this.surfaceReady.complete(null);
                this.surfaceReady = null;
            }
            if (this.slicesReady != null && this.slicesLoaded) {
                this.slicesReady.complete(null);
                this.slicesReady = null;
            }
        }

        /** Completes every wait: the tile went, or a read failed; waiters take what there is. */
        private void completeAll() {
            if (this.surfaceReady != null) {
                this.surfaceReady.complete(null);
                this.surfaceReady = null;
            }
            if (this.slicesReady != null) {
                this.slicesReady.complete(null);
                this.slicesReady = null;
            }
        }

        /** True when the caves were asked for (or puts wait for them) and aren't in memory yet. */
        public synchronized boolean needsSlices() {
            return (this.wantSlices || this.overlayCount > 0) && !this.slicesLoaded;
        }

        /** True when a load must run again: something was asked for while the last one ran. */
        public synchronized boolean wantsMore(long now) {
            return !this.evicted && !this.loading && now >= this.retryAt
                    && (this.chunks == null && this.surfaceReady != null
                    || (this.wantSlices || this.overlayCount > 0) && !this.slicesLoaded);
        }

        /** True when the tile has changes the disk hasn't got yet. */
        public synchronized boolean dirty() {
            return this.changes != this.saved || this.overlayCount > 0;
        }

        public synchronized boolean hasPending() {
            return this.overlayCount > 0;
        }

        /** Whether the surface record failed its check when read. */
        public synchronized boolean bad() {
            return this.bad;
        }

        /** Starts a save: the chunks as of now, or null when there is nothing to write. */
        public synchronized @Nullable Snapshot beginSave() {
            ChunkData[] loaded = this.chunks;
            if (this.evicted || this.saving || this.changes == this.saved || loaded == null || !this.slicesLoaded) {
                return null;
            }
            this.saving = true;
            return new Snapshot(this, this.changes, loaded.clone());
        }

        /** Ends a save; the changes up to {@code sequence} are on disk when {@code ok}. */
        public synchronized void endSave(long sequence, boolean ok) {
            this.saving = false;
            if (ok && sequence > this.saved) {
                this.saved = sequence;
            }
        }

        /** Drops the caves of every chunk in memory, for "Forget caves". */
        public synchronized void dropSlices() {
            long before = this.bytes;
            for (ChunkData[] array : new ChunkData[][]{this.chunks, this.overlay}) {
                if (array != null) {
                    for (int i = 0; i < SIZE; i++) {
                        if (array[i] != null && array[i].hasSlices()) {
                            array[i] = array[i].withSlices(null);
                        }
                    }
                }
            }
            this.addBytes(this.weighAll() - before);
        }

        synchronized boolean pinned() {
            return this.overlayCount > 0 || this.changes != this.saved || this.saving || this.loading;
        }

        synchronized long bytes() {
            return this.bytes;
        }

        /** Forgets a tile object that was asked for but holds nothing and has nothing queued. */
        synchronized boolean tryForgetEmpty() {
            if (this.loading || this.chunks != null || this.overlay != null || this.queued != Integer.MAX_VALUE
                    || this.surfaceReady != null || this.slicesReady != null || this.pinned()) {
                return false;
            }
            this.evicted = true;
            return true;
        }

        synchronized boolean tryEvict() {
            if (this.pinned() || this.chunks == null) {
                return false;
            }
            this.evicted = true;
            this.addBytes(-this.bytes);
            this.chunks = null;
            this.completeAll();
            return true;
        }

        /** Forgets everything without saving, for "Clear this map". */
        synchronized void discard() {
            this.evicted = true;
            this.addBytes(-this.bytes);
            this.chunks = null;
            this.overlay = null;
            this.overlayCount = 0;
            this.changes = this.saved;
            this.slicesLoaded = false;
            this.completeAll();
        }

        public boolean evicted() {
            synchronized (this) {
                return this.evicted;
            }
        }
    }

    /** The answer to {@link Tile#request}: wait on {@code ready}; queue a load when {@code queue}; look the tile up again when {@code retry}. */
    public record Request(CompletableFuture<Void> ready, boolean queue, boolean retry) {
    }

    private final Map<String, Map<Long, Tile>> tiles = new ConcurrentHashMap<>();
    private final AtomicLong used = new AtomicLong();
    private final AtomicLong clock = new AtomicLong();
    private final AtomicBoolean trimming = new AtomicBoolean();
    private final long budget;

    public TileCache(long budget) {
        this.budget = budget;
    }

    public long budget() {
        return this.budget;
    }

    /** Bytes of chunks in memory, about. */
    public long used() {
        return this.used.get();
    }

    public boolean overBudget() {
        return this.used.get() > this.budget;
    }

    private static long key(int tx, int tz) {
        return (long) tx << 32 | tz & 0xFFFFFFFFL;
    }

    /** The tile if it is in memory (loaded or not). */
    public @Nullable Tile get(String dimension, int tx, int tz) {
        Map<Long, Tile> map = this.tiles.get(dimension);
        return map == null ? null : map.get(key(tx, tz));
    }

    /** The tile, made (empty, not loaded) when missing. No disk work. */
    public Tile tile(String dimension, int tx, int tz) {
        return this.tiles.computeIfAbsent(dimension, k -> new ConcurrentHashMap<>())
                .computeIfAbsent(key(tx, tz), k -> new Tile(this, dimension, tx, tz));
    }

    public void forEach(Consumer<Tile> action) {
        for (Map<Long, Tile> map : this.tiles.values()) {
            map.values().forEach(action);
        }
    }

    /** The tiles of one region (32×32 chunks) in memory. */
    public List<Tile> region(String dimension, int rx, int rz) {
        List<Tile> out = new ArrayList<>();
        Map<Long, Tile> map = this.tiles.get(dimension);
        if (map == null) {
            return out;
        }
        for (int t = 0; t < RegionCodec.TILES; t++) {
            Tile tile = map.get(key(rx * RegionCodec.TILES_ACROSS + (t & 3), rz * RegionCodec.TILES_ACROSS + (t >> 2)));
            if (tile != null) {
                out.add(tile);
            }
        }
        return out;
    }

    /**
     * Drops the least recently used tiles that can go until the budget has 10 % room again. Returns the bytes still
     * pinned (unsaved) so the caller can save early.
     */
    public long trim() {
        if (!this.trimming.compareAndSet(false, true)) {
            return 0;
        }
        try {
            List<Tile> all = new ArrayList<>();
            long pinned = 0;
            for (Map<Long, Tile> map : this.tiles.values()) {
                for (Tile tile : map.values()) {
                    if (tile.pinned()) {
                        pinned += tile.bytes();
                    } else if (tile.loaded()) {
                        all.add(tile);
                    } else if (tile.tryForgetEmpty()) {
                        // asked for, but nothing was there to load
                        map.remove(key(tile.tx, tile.tz), tile);
                    }
                }
            }
            if (this.used.get() > this.budget) {
                all.sort(Comparator.comparingLong(t -> t.lastUse));
                long goal = this.budget * 9 / 10;
                for (Tile tile : all) {
                    if (this.used.get() <= goal) {
                        break;
                    }
                    if (tile.tryEvict()) {
                        Map<Long, Tile> map = this.tiles.get(tile.dimension);
                        if (map != null) {
                            map.remove(key(tile.tx, tile.tz), tile);
                        }
                    }
                }
            }
            return pinned;
        } finally {
            this.trimming.set(false);
        }
    }

    /** Forgets every tile of {@code dimension} (all when null) without saving. */
    public void discard(@Nullable String dimension) {
        for (Map.Entry<String, Map<Long, Tile>> entry : this.tiles.entrySet()) {
            if (dimension == null || entry.getKey().equals(dimension)) {
                entry.getValue().values().forEach(Tile::discard);
                entry.getValue().clear();
            }
        }
    }
}
