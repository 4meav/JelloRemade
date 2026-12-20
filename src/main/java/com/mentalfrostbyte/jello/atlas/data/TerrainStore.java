package com.mentalfrostbyte.jello.atlas.data;

import com.mentalfrostbyte.jello.atlas.data.store.AtomicFiles;
import com.mentalfrostbyte.jello.atlas.data.store.IoScheduler;
import com.mentalfrostbyte.jello.atlas.data.store.Migration;
import com.mentalfrostbyte.jello.atlas.data.store.OverviewCodec;
import com.mentalfrostbyte.jello.atlas.data.store.RegionBuilder;
import com.mentalfrostbyte.jello.atlas.data.store.RegionCodec;
import com.mentalfrostbyte.jello.atlas.data.store.RegionFile;
import com.mentalfrostbyte.jello.atlas.data.store.SliceCodec;
import com.mentalfrostbyte.jello.atlas.data.store.StoreManifest;
import com.mentalfrostbyte.jello.atlas.data.store.StoreStats;
import com.mentalfrostbyte.jello.atlas.data.store.TileCache;
import com.mentalfrostbyte.jello.atlas.data.store.V1Reader;
import com.mentalfrostbyte.jello.atlas.render.OverviewRaster;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * The explored terrain of one world, kept on this computer as {@code <dir>/<dimension>/r.X.Z.jatl} (format 2: 32×32
 * chunks a file in 16 tiles of 8×8, see {@link RegionFile}). Old {@code r.X.Z.bin} files (format 1) are read and moved
 * over in the background, and kept as they are for a grace period ({@link StoreManifest}).
 *
 * <p>Threads: nothing here touches the disk on the calling thread. {@link #open} returns at once; {@link #put},
 * {@link #peek} and {@link #has} never wait. {@link #chunk} waits for a tile to load and is for worker threads; on the
 * game thread it answers like {@link #peek}. Tiles load on {@link IoScheduler}'s readers and are saved by its writer;
 * memory is held to a byte budget ({@link TileCache}).
 */
public final class TerrainStore implements ChunkSource {
    private static final Logger LOG = LogManager.getLogger("Jello");
    private static final int REGION = 32;
    private static final long TEMP_AGE = 24L * 60 * 60 * 1000;
    public static final String TIMELINE = "timeline";
    public static final String SNAPSHOTS = "snapshots";

    private static volatile BooleanSupplier gameThread = () -> false;
    private static volatile boolean warnGameThread;
    private static final AtomicBoolean WARNED = new AtomicBoolean();
    /** Tests: told before each map file is read ({@code "read"}) or written ({@code "write"}), on that thread. */
    static volatile @Nullable BiConsumer<String, Path> diskHook;

    /** Told on the client thread when a chunk changed. */
    public interface Listener {
        void onChunk(String dimension, int chunkX, int chunkZ);

        /** The store has read its file list (any thread): what was drawn as unexplored may be explored. */
        default void onReady() {
        }
    }

    /** One region (32×32 chunks): what is on disk, its lock, and its far-zoom picture. */
    private static final class Region {
        final String dimension;
        final int rx;
        final int rz;
        final Path file;
        final Path v1File;
        /** Which chunks are explored, region order ({@code x + z * 32}). */
        final AtomicLongArray presence = new AtomicLongArray(16);
        /** Reads share it; replacing the file takes it alone (Windows can't rename over an open file). */
        final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
        /** Held while an old file is read into the new one. */
        final ReentrantLock convert = new ReentrantLock();
        /** Tiles whose far-zoom cells must be drawn again. */
        final AtomicInteger staleTiles = new AtomicInteger();
        final Object overviewLock = new Object();
        volatile RegionFile.Status status = RegionFile.Status.MISSING;
        volatile boolean readOnly;
        volatile boolean pendingV1;
        volatile boolean v1Skip;
        volatile long v1Size;
        volatile long v1Modified;
        /** [size, time] of the old file whose chunks the next write moves over; null when none. */
        volatile long @Nullable [] converting;
        volatile long fileBytes;
        volatile long sliceBytes;
        volatile long overviewBytes;
        OverviewCodec.@Nullable Overview overview;
        volatile boolean overviewUnsaved;
        /** "Forget caves": the next write leaves the caves out, and loads until then ignore them. */
        volatile boolean dropCaves;

        Region(Path worldDir, String dimension, int rx, int rz) {
            this.dimension = dimension;
            this.rx = rx;
            this.rz = rz;
            Path dimDir = worldDir.resolve(dimension);
            this.file = RegionFile.file(dimDir, rx, rz);
            this.v1File = V1Reader.file(dimDir, rx, rz);
        }

        boolean has(int i) {
            return (this.presence.get(i >>> 6) >>> (i & 63) & 1L) != 0L;
        }

        void set(int i) {
            long bit = 1L << (i & 63);
            if ((this.presence.get(i >>> 6) & bit) == 0) {
                this.presence.getAndAccumulate(i >>> 6, bit, (a, b) -> a | b);
            }
        }

        void or(long[] bits) {
            for (int w = 0; w < 16; w++) {
                if (bits[w] != 0) {
                    this.presence.getAndAccumulate(w, bits[w], (a, b) -> a | b);
                }
            }
        }

        int count() {
            int n = 0;
            for (int w = 0; w < 16; w++) {
                n += Long.bitCount(this.presence.get(w));
            }
            return n;
        }

        /** Bit t set when tile t has an explored chunk. */
        int tiles() {
            int mask = 0;
            for (int t = 0; t < RegionCodec.TILES; t++) {
                int tx = t % RegionCodec.TILES_ACROSS;
                int tz = t / RegionCodec.TILES_ACROSS;
                for (int z = tz * 8; z < tz * 8 + 8; z++) {
                    long word = this.presence.get(z >> 1);
                    if ((word >>> ((z & 1) * 32 + tx * 8) & 0xFFL) != 0) {
                        mask |= 1 << t;
                        break;
                    }
                }
            }
            return mask;
        }
    }

    private final Path dir;
    private final TileCache cache;
    private final Map<String, Map<Long, Region>> regions = new ConcurrentHashMap<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Map<String, Integer> biomeIds = new ConcurrentHashMap<>();
    private volatile String[] biomeNames = new String[0];
    private final CompletableFuture<Void> scanned = new CompletableFuture<>();
    private final AtomicLong revision = new AtomicLong();
    private final AtomicLong unsaved = new AtomicLong();
    private final AtomicBoolean saveQueued = new AtomicBoolean();
    private final AtomicBoolean trimQueued = new AtomicBoolean();
    private final AtomicBoolean sweeping = new AtomicBoolean();
    private volatile @Nullable StoreManifest manifest;
    private volatile @Nullable List<String> v1Biomes;
    private volatile long timelineBytes;
    private volatile long oldExtraBytes;
    private final AtomicInteger damaged = new AtomicInteger();
    private volatile boolean closed;
    private volatile String focusDimension = "";
    private volatile String name = "";
    private volatile int focusX;
    private volatile int focusZ;

    private TerrainStore(Path dir, long budget) {
        this.dir = dir;
        this.cache = new TileCache(budget);
    }

    /** Opens the store of a world folder. Returns at once: the file list is read in the background. */
    public static TerrainStore open(Path dir) {
        return open(dir, TileCache.defaultBudget());
    }

    /** As {@link #open(Path)} with a memory budget in bytes. */
    public static TerrainStore open(Path dir, long budget) {
        TerrainStore store = new TerrainStore(dir, budget);
        IoScheduler.read(IoScheduler.Priority.VISIBLE, store::scan);
        return store;
    }

    /**
     * Tells the store how to recognise the game (client and render) thread, where it must never wait on the disk; with
     * {@code warn}, the first {@link #chunk} call there is logged (development runs).
     */
    public static void watchGameThread(BooleanSupplier onGameThread, boolean warn) {
        gameThread = onGameThread;
        warnGameThread = warn;
    }

    private static boolean onGameThread() {
        try {
            return gameThread.getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static void hook(String what, Path file) {
        BiConsumer<String, Path> h = diskHook;
        if (h != null) {
            h.accept(what, file);
        }
    }

    public void addListener(Listener listener) {
        this.listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        this.listeners.remove(listener);
    }

    /** True once the file list has been read; until then {@link #has} knows only what was sampled since. */
    public boolean ready() {
        return this.scanned.isDone();
    }

    private void awaitScan() {
        if (!this.scanned.isDone()) {
            this.scanned.join();
        }
    }

    public static int unpackX(long key) {
        return (int) (key >> 32);
    }

    public static int unpackZ(long key) {
        return (int) key;
    }

    private static long pack(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    private static int inTile(int chunkX, int chunkZ) {
        return (chunkX & 7) + (chunkZ & 7) * RegionCodec.TILE_CHUNKS;
    }

    private static int tileIndex(int tileX, int tileZ) {
        return (tileX & 3) + (tileZ & 3) * RegionCodec.TILES_ACROSS;
    }

    private @Nullable Region region(String dimension, int rx, int rz) {
        Map<Long, Region> map = this.regions.get(dimension);
        return map == null ? null : map.get(pack(rx, rz));
    }

    private Region regionFor(String dimension, int rx, int rz) {
        return this.regions.computeIfAbsent(dimension, k -> new ConcurrentHashMap<>())
                .computeIfAbsent(pack(rx, rz), k -> new Region(this.dir, dimension, rx, rz));
    }

    // ------------------------------------------------------------------------------------------------ opening

    private void scan() {
        long now = System.currentTimeMillis();
        try {
            StoreManifest m = StoreManifest.load(this.dir);
            this.manifest = m;
            if (Files.isDirectory(this.dir)) {
                try (DirectoryStream<Path> dims = Files.newDirectoryStream(this.dir, Files::isDirectory)) {
                    for (Path dimDir : dims) {
                        String name = dimDir.getFileName().toString();
                        if (name.equals(SNAPSHOTS) || name.equals(TIMELINE)) {
                            continue;
                        }
                        AtomicFiles.cleanTemp(dimDir, now, TEMP_AGE);
                        try (DirectoryStream<Path> files = Files.newDirectoryStream(dimDir, "r.*")) {
                            for (Path file : files) {
                                this.scanFile(name, file, m, now);
                            }
                        }
                    }
                }
                m.opened();
                if (!this.name.isEmpty()) {
                    m.describe(this.name, now);
                }
                if (m.oldFilesDue(now)) {
                    this.removeOldFiles(now);
                }
                m.save();
            }
            this.refreshSideBytes();
        } catch (IOException | RuntimeException e) {
            LOG.warn("Atlas: could not read the map folder {}", this.dir.getFileName(), e);
        } finally {
            this.scanned.complete(null);
            this.revision.incrementAndGet();
            for (Listener listener : this.listeners) {
                listener.onReady();
            }
            this.startSweeper();
        }
    }

    private void scanFile(String dimension, Path file, StoreManifest m, long now) {
        String name = file.getFileName().toString();
        try {
            if (name.endsWith(RegionFile.SUFFIX)) {
                int[] c = RegionFile.coords(name);
                if (c != null) {
                    this.readHeader(this.regionFor(dimension, c[0], c[1]), now);
                }
            } else if (name.endsWith(V1Reader.SUFFIX)) {
                int[] c = V1Reader.coords(name);
                if (c == null) {
                    return;
                }
                Region r = this.regionFor(dimension, c[0], c[1]);
                long size = Files.size(file);
                long modified = Files.getLastModifiedTime(file).toMillis();
                r.v1Size = size;
                r.v1Modified = modified;
                if (!m.isConverted(StoreManifest.key(dimension, name), size, modified)) {
                    hook("read", file);
                    long[] bits = V1Reader.presence(file);
                    if (bits != null) {
                        r.or(bits);
                        r.pendingV1 = true;
                    }
                }
            }
        } catch (IOException e) {
            LOG.warn("Atlas: could not look at {}", name, e);
        }
    }

    private void readHeader(Region r, long now) {
        RegionFile.Status status;
        RegionFile.Header header;
        long size;
        String problem;
        r.lock.readLock().lock();
        try (RegionFile.Reader reader = RegionFile.open(r.file)) {
            hook("read", r.file);
            status = reader.status;
            header = reader.header;
            size = reader.size;
            problem = reader.problem;
        } finally {
            r.lock.readLock().unlock();
        }
        switch (status) {
            case OK, NEWER -> {
                if (header != null) {
                    r.or(header.regionPresence());
                    this.sizes(r, header, size);
                }
                r.readOnly = status == RegionFile.Status.NEWER;
                r.status = status;
            }
            case DAMAGED -> {
                r.lock.writeLock().lock();
                try {
                    Path aside = AtomicFiles.setAside(r.file, now);
                    LOG.warn("Atlas: {} could not be read ({}); kept as {}", r.file.getFileName(), problem,
                            aside == null ? "it is" : aside.getFileName());
                    r.status = aside == null ? RegionFile.Status.DAMAGED : RegionFile.Status.MISSING;
                } finally {
                    r.lock.writeLock().unlock();
                }
                this.damaged.incrementAndGet();
            }
            case UNAVAILABLE -> {
                LOG.warn("Atlas: {} is in use ({}); it is read again later", r.file.getFileName(), problem);
                r.status = status;
            }
            case MISSING -> r.status = status;
        }
    }

    private void sizes(Region r, RegionFile.Header header, long fileSize) {
        long slices = 0;
        for (RegionFile.Ref ref : header.slices) {
            slices += ref.length();
        }
        r.fileBytes = fileSize;
        r.sliceBytes = slices;
        r.overviewBytes = header.overview.length();
    }

    private List<String> v1Biomes() {
        List<String> names = this.v1Biomes;
        if (names == null) {
            synchronized (this) {
                names = this.v1Biomes;
                if (names == null) {
                    names = V1Reader.biomes(this.dir);
                    this.v1Biomes = names;
                }
            }
        }
        return names;
    }

    private void refreshSideBytes() {
        this.timelineBytes = folderBytes(this.dir.resolve(TIMELINE)) + folderBytes(this.dir.resolve(SNAPSHOTS));
        Path biomes = this.dir.resolve("biomes.txt");
        long extra = 0;
        try {
            if (Files.exists(biomes)) {
                extra = Files.size(biomes);
            }
        } catch (IOException ignored) {
            // counted as 0
        }
        this.oldExtraBytes = extra;
    }

    /** Reads the sizes of the timeline and old files again (after the timeline or a removal changed them). */
    public void refreshStats() {
        IoScheduler.read(IoScheduler.Priority.PREFETCH, this::refreshSideBytes);
    }

    private static long folderBytes(Path folder) {
        if (!Files.isDirectory(folder)) {
            return 0;
        }
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).mapToLong(p -> {
                try {
                    return Files.size(p);
                } catch (IOException e) {
                    return 0;
                }
            }).sum();
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------------------------------------ biomes

    /** The id of a biome name, added if new. Never waits on the disk. */
    public int biomeId(String id) {
        Integer known = this.biomeIds.get(id);
        if (known != null) {
            return known;
        }
        synchronized (this.biomeIds) {
            known = this.biomeIds.get(id);
            if (known != null) {
                return known;
            }
            String[] names = this.biomeNames;
            String[] grown = Arrays.copyOf(names, names.length + 1);
            grown[names.length] = id;
            this.biomeNames = grown;
            this.biomeIds.put(id, names.length);
            return names.length;
        }
    }

    public String biomeName(int id) {
        String[] names = this.biomeNames;
        return id >= 0 && id < names.length ? names[id] : "";
    }

    // ------------------------------------------------------------------------------------------------ chunks

    /** Whether the chunk has been seen; answered from memory. */
    public boolean has(String dimension, int chunkX, int chunkZ) {
        Region r = this.region(dimension, chunkX >> 5, chunkZ >> 5);
        return r != null && r.has((chunkX & 31) + (chunkZ & 31) * REGION);
    }

    /**
     * The chunk without its caves (unless they are in memory anyway), waiting for its tile to load: for worker threads.
     * On the game thread it does not wait and answers like {@link #peek}.
     */
    @Override
    public @Nullable ChunkData chunk(String dimension, int chunkX, int chunkZ) {
        return this.get(dimension, chunkX, chunkZ, false);
    }

    /** As {@link #chunk}, with the caves ({@link ChunkData#unpackSlices}). */
    public @Nullable ChunkData chunkWithSlices(String dimension, int chunkX, int chunkZ) {
        return this.get(dimension, chunkX, chunkZ, true);
    }

    /** A {@link ChunkSource} that answers with caves, for slice pictures. */
    public ChunkSource withSlices() {
        return this::chunkWithSlices;
    }

    private @Nullable ChunkData get(String dimension, int chunkX, int chunkZ, boolean slices) {
        if (onGameThread()) {
            if (warnGameThread && WARNED.compareAndSet(false, true)) {
                LOG.warn("Atlas: TerrainStore.chunk() on the game thread; use peek()", new Throwable());
            }
            return slices ? this.peekWithSlices(dimension, chunkX, chunkZ) : this.peek(dimension, chunkX, chunkZ);
        }
        this.awaitScan();
        if (!this.has(dimension, chunkX, chunkZ)) {
            return null;
        }
        int i = inTile(chunkX, chunkZ);
        for (int attempt = 0; attempt < 4; attempt++) {
            TileCache.Tile tile = this.cache.tile(dimension, chunkX >> 3, chunkZ >> 3);
            TileCache.Request request = this.request(tile, slices, IoScheduler.Priority.NORMAL);
            if (request.retry()) {
                continue;
            }
            if (!request.ready().isDone()) {
                if (IoScheduler.onReadThread()) {
                    this.load(tile);
                }
                request.ready().join();
            }
            ChunkData chunk = slices ? tile.peekWithSlices(i) : tile.peek(i);
            if (chunk != null || !tile.evicted()) {
                return chunk;
            }
        }
        return null;
    }

    /** The chunk if it is in memory, else null while its tile loads (asked for here, on screen first). Never waits. */
    public @Nullable ChunkData peek(String dimension, int chunkX, int chunkZ) {
        if (!this.has(dimension, chunkX, chunkZ)) {
            return null;
        }
        TileCache.Tile tile = this.cache.tile(dimension, chunkX >> 3, chunkZ >> 3);
        ChunkData chunk = tile.peek(inTile(chunkX, chunkZ));
        if (chunk == null && !tile.loaded()) {
            this.request(tile, false, IoScheduler.Priority.VISIBLE);
        }
        return chunk;
    }

    /** As {@link #peek}, but only once the tile's caves are in memory too. */
    public @Nullable ChunkData peekWithSlices(String dimension, int chunkX, int chunkZ) {
        if (!this.has(dimension, chunkX, chunkZ)) {
            return null;
        }
        TileCache.Tile tile = this.cache.tile(dimension, chunkX >> 3, chunkZ >> 3);
        if (!tile.slicesLoaded()) {
            this.request(tile, true, IoScheduler.Priority.VISIBLE);
            return null;
        }
        return tile.peek(inTile(chunkX, chunkZ));
    }

    /** True when {@link #peek} answers without waiting for a load. */
    public boolean isLoaded(String dimension, int chunkX, int chunkZ) {
        TileCache.Tile tile = this.cache.get(dimension, chunkX >> 3, chunkZ >> 3);
        return tile != null && tile.loaded();
    }

    /** Loads the chunk's tile in the background. */
    public void request(String dimension, int chunkX, int chunkZ) {
        if (this.has(dimension, chunkX, chunkZ)) {
            this.request(this.cache.tile(dimension, chunkX >> 3, chunkZ >> 3), false, IoScheduler.Priority.NEAR);
        }
    }

    private TileCache.Request request(TileCache.Tile tile, boolean slices, IoScheduler.Priority priority) {
        TileCache.Request request = tile.request(slices, priority.ordinal(), System.currentTimeMillis());
        if (request.queue()) {
            IoScheduler.read(priority, () -> this.load(tile));
        }
        return request;
    }

    /** Goes up whenever a stored chunk changes: a cheap test for "draw the map again". */
    public long revision() {
        return this.revision.get();
    }

    /** Stores a sampled chunk; tells the listeners when it (may) differ from what was there. Client thread; never waits. */
    public void put(String dimension, int chunkX, int chunkZ, ChunkData data) {
        Region region = this.regionFor(dimension, chunkX >> 5, chunkZ >> 5);
        int i = inTile(chunkX, chunkZ);
        TileCache.Put result;
        TileCache.Tile tile;
        do {
            tile = this.cache.tile(dimension, chunkX >> 3, chunkZ >> 3);
            result = tile.put(i, data);
        } while (result == TileCache.Put.RETRY);
        if (result == TileCache.Put.SAME) {
            return;
        }
        if (result == TileCache.Put.PENDING) {
            this.request(tile, true, IoScheduler.Priority.NEAR);
        } else {
            this.markStale(dimension, chunkX, chunkZ);
        }
        region.set((chunkX & 31) + (chunkZ & 31) * REGION);
        this.revision.incrementAndGet();
        for (Listener listener : this.listeners) {
            listener.onChunk(dimension, chunkX, chunkZ);
        }
        if (this.unsaved.addAndGet(TileCache.weigh(data)) > this.cache.budget() / 4) {
            this.save();
        }
        if (this.cache.overBudget()) {
            this.trimSoon();
        }
    }

    /** The far-zoom cells of the tiles that draw this chunk (its own and, at an edge, the next) must be drawn again. */
    private void markStale(String dimension, int chunkX, int chunkZ) {
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                int x = chunkX + dx;
                int z = chunkZ + dz;
                Region r = this.region(dimension, x >> 5, z >> 5);
                if (r != null) {
                    int bit = 1 << tileIndex(x >> 3, z >> 3);
                    if ((r.staleTiles.get() & bit) == 0) {
                        r.staleTiles.getAndUpdate(v -> v | bit);
                    }
                }
            }
        }
    }

    private void markStale(TileCache.Tile tile, long changed) {
        for (int i = 0; changed != 0 && i < RegionCodec.CHUNKS_PER_TILE; i++) {
            if ((changed >>> i & 1L) != 0) {
                this.markStale(tile.dimension, tile.tx * 8 + (i & 7), tile.tz * 8 + (i >> 3));
            }
        }
    }

    private void trimSoon() {
        if (this.trimQueued.compareAndSet(false, true)) {
            IoScheduler.read(IoScheduler.Priority.PREFETCH, () -> {
                this.trimQueued.set(false);
                long pinned = this.cache.trim();
                if (pinned > this.cache.budget() / 4) {
                    this.save();
                }
            });
        }
    }

    // ------------------------------------------------------------------------------------------------ loading

    /** Loads what a tile still needs. Reader threads (or the writer, for pending puts). */
    private void load(TileCache.Tile tile) {
        this.awaitScan();
        Region r = this.region(tile.dimension, tile.tx >> 2, tile.tz >> 2);
        if (r != null && r.pendingV1) {
            this.importV1(r);
        }
        TileCache.LoadPlan plan = tile.beginLoad();
        if (plan == null) {
            return;
        }
        long now = System.currentTimeMillis();
        ChunkData[] surface = null;
        long[][] masks = null;
        boolean slicesKnown = false;
        boolean bad = false;
        boolean failed = false;
        try {
            if (r == null || r.status == RegionFile.Status.MISSING || r.status == RegionFile.Status.DAMAGED) {
                slicesKnown = true;
            } else {
                int t = tileIndex(tile.tx, tile.tz);
                r.lock.readLock().lock();
                try (RegionFile.Reader reader = RegionFile.open(r.file)) {
                    hook("read", r.file);
                    if (reader.status == RegionFile.Status.UNAVAILABLE) {
                        failed = true;
                    } else if (!reader.readable() || reader.header == null) {
                        slicesKnown = true;
                    } else {
                        int[] ids = this.ids(reader.header.biomes);
                        if (plan.surface()) {
                            try {
                                surface = reader.surface(t, local -> local >= 0 && local < ids.length ? ids[local] : -1);
                            } catch (IOException e) {
                                bad = true;
                                LOG.warn("Atlas: part of {} could not be read; it is kept as it is", r.file.getFileName());
                            }
                        }
                        boolean caves = reader.header.slices[t].present() && !r.dropCaves;
                        if (plan.slices() || !caves) {
                            if (caves) {
                                try {
                                    masks = reader.slices(t);
                                } catch (IOException e) {
                                    LOG.warn("Atlas: the caves of part of {} could not be read", r.file.getFileName());
                                }
                            }
                            slicesKnown = true;
                        }
                    }
                } finally {
                    r.lock.readLock().unlock();
                }
            }
        } catch (RuntimeException e) {
            failed = true;
            LOG.warn("Atlas: a map tile failed to load", e);
        }
        long changed = tile.finishLoad(plan, surface, masks, slicesKnown, bad, failed, now);
        this.markStale(tile, changed);
        if (tile.wantsMore(now)) {
            // asked for more (its caves) while this load ran
            IoScheduler.Priority again = tile.hasPending() ? IoScheduler.Priority.NEAR : IoScheduler.Priority.NORMAL;
            this.request(tile, tile.needsSlices(), again);
        }
        if (this.cache.overBudget()) {
            this.trimSoon();
        }
    }

    private int[] ids(List<String> names) {
        int[] ids = new int[names.size()];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = this.biomeId(names.get(i));
        }
        return ids;
    }

    /** Reads an old-format region into memory (merged with the new file, newer wins); the next save writes it. */
    private void importV1(Region r) {
        r.convert.lock();
        try {
            if (!r.pendingV1) {
                return;
            }
            hook("read", r.v1File);
            V1Reader.Region v1 = V1Reader.read(r.v1File);
            if (v1.status() == V1Reader.Status.MISSING || v1.status() == V1Reader.Status.UNKNOWN) {
                r.pendingV1 = false;
                return;
            }
            if (v1.status() == V1Reader.Status.DAMAGED) {
                LOG.warn("Atlas: the old map file {} is damaged ({}); what could be read is kept, the file stays as it is",
                        r.v1File.getFileName(), v1.problem());
            }
            Migration.remapBiomes(v1.chunks(), this.v1Biomes(), this::biomeId);
            ChunkData[] v2 = null;
            long writtenAt = 0;
            if (r.status == RegionFile.Status.OK || r.status == RegionFile.Status.NEWER) {
                r.lock.readLock().lock();
                try (RegionFile.Reader reader = RegionFile.open(r.file)) {
                    hook("read", r.file);
                    if (reader.readable() && reader.header != null) {
                        v2 = RegionBuilder.readAll(reader, this::biomeId, true).chunks();
                        writtenAt = reader.header.writtenAt;
                    }
                } finally {
                    r.lock.readLock().unlock();
                }
            }
            ChunkData[] merged = Migration.merge(v1.chunks(), v1.modified(), v2, writtenAt);
            if (r.dropCaves) {
                withoutCaves(merged);
            }
            for (int t = 0; t < RegionCodec.TILES; t++) {
                ChunkData[] chunks = RegionBuilder.tileChunks(merged, t);
                boolean any = false;
                for (ChunkData c : chunks) {
                    any |= c != null;
                }
                if (!any) {
                    continue;
                }
                int tx = r.rx * RegionCodec.TILES_ACROSS + t % RegionCodec.TILES_ACROSS;
                int tz = r.rz * RegionCodec.TILES_ACROSS + t / RegionCodec.TILES_ACROSS;
                while (this.cache.tile(r.dimension, tx, tz).fill(chunks) == -1) {
                    Thread.onSpinWait();
                }
            }
            int all = r.tiles();
            r.staleTiles.getAndUpdate(v -> v | all);
            r.converting = v1.status() == V1Reader.Status.OK ? new long[]{v1.size(), v1.modified()} : null;
            r.pendingV1 = false;
        } finally {
            r.convert.unlock();
        }
        this.save(); // write the moved region soon: it holds memory until then
    }

    // ------------------------------------------------------------------------------------------------ far zoom

    /**
     * The region's far-zoom picture (64×64 cells of 8×8 blocks), brought up to date first: a copy. Waits for tiles to
     * load, so it is for worker threads; null on the game thread or for an unexplored region.
     */
    public OverviewCodec.@Nullable Overview overview(String dimension, int rx, int rz) {
        if (onGameThread()) {
            return null;
        }
        this.awaitScan();
        Region r = this.region(dimension, rx, rz);
        if (r == null || r.count() == 0) {
            return null;
        }
        synchronized (r.overviewLock) {
            OverviewCodec.Overview overview = this.freshOverview(r);
            return new OverviewCodec.Overview(overview.argb().clone(), overview.height().clone());
        }
    }

    /** Loads (or starts) the region's picture and draws its stale tiles again. Holds the region's picture lock. */
    private OverviewCodec.Overview freshOverview(Region r) {
        synchronized (r.overviewLock) {
            if (r.overview == null) {
                OverviewCodec.Overview loaded = null;
                if (r.status == RegionFile.Status.OK || r.status == RegionFile.Status.NEWER) {
                    r.lock.readLock().lock();
                    try (RegionFile.Reader reader = RegionFile.open(r.file)) {
                        hook("read", r.file);
                        if (reader.readable() && reader.header != null
                                && reader.header.rendererVersion == OverviewRaster.VERSION) {
                            loaded = reader.overview();
                        }
                    } catch (IOException e) {
                        loaded = null;
                    } finally {
                        r.lock.readLock().unlock();
                    }
                }
                if (loaded == null || r.pendingV1) {
                    loaded = OverviewCodec.Overview.empty();
                    int all = r.tiles();
                    r.staleTiles.getAndUpdate(v -> v | all);
                }
                r.overview = loaded;
            }
            int stale = r.staleTiles.getAndSet(0) & 0xFFFF;
            for (int t = 0; t < RegionCodec.TILES; t++) {
                if ((stale >>> t & 1) != 0) {
                    OverviewRaster.tile(this, r.dimension, r.rx, r.rz, t, r.overview);
                }
            }
            if (stale != 0) {
                r.overviewUnsaved = true;
            }
            return r.overview;
        }
    }

    // ------------------------------------------------------------------------------------------------ saving

    /** Writes what changed, in the background. */
    public void save() {
        if (this.saveQueued.compareAndSet(false, true)) {
            IoScheduler.write(this::saveNow);
        }
    }

    /** {@link #save} and wait for it (up to 10 s), for shutdown. */
    public void saveAndWait() {
        this.save();
        if (!IoScheduler.awaitWrites(10, TimeUnit.SECONDS)) {
            LOG.warn("Atlas: the map was not saved in time");
        }
    }

    /** The world's name as the player knows it, kept in {@code store.json} for the list of every world's map. */
    public void name(String name) {
        this.name = name;
        StoreManifest m = this.manifest;
        if (m != null) {
            m.describe(name, System.currentTimeMillis());
        }
    }

    /** "Forget caves": drops every cave kept for this world, from memory now and from the disk with a save started now. */
    public void forgetCaves() {
        for (Map<Long, Region> map : this.regions.values()) {
            for (Region r : map.values()) {
                r.dropCaves = true;
            }
        }
        this.cache.forEach(TileCache.Tile::dropSlices);
        IoScheduler.write(() -> {
            this.awaitScan();
            for (Map<Long, Region> map : this.regions.values()) {
                for (Region r : map.values()) {
                    r.dropCaves = true;
                }
            }
            this.cache.forEach(TileCache.Tile::dropSlices);
            this.saveNow();
        });
    }

    /**
     * "Clear this map": forgets everything without saving and removes this world's map folder, timeline included. The
     * store is closed; {@code then} runs on the writer once the folder is gone (open a new store there).
     */
    public void clear(Runnable then) {
        this.closed = true;
        this.cache.discard(null);
        IoScheduler.write(() -> {
            this.awaitScan();
            this.manifest = null; // nothing of this map is written again
            this.cache.discard(null);
            this.regions.clear();
            deleteFolder(this.dir);
            then.run();
        });
    }

    /** Removes another world's map folder on the writer, then runs {@code then} there. Not for a world that is open. */
    public static void deleteWorld(Path dir, Runnable then) {
        IoScheduler.write(() -> {
            deleteFolder(dir);
            then.run();
        });
    }

    private static void deleteFolder(Path dir) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> files = Files.walk(dir)) {
            for (Path p : files.sorted(Comparator.reverseOrder()).toList()) {
                try {
                    hook("write", p);
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    LOG.warn("Atlas: could not remove {}", p.getFileName(), e);
                }
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("Atlas: could not clear the map folder {}", dir.getFileName(), e);
        }
    }

    /** Stops background work for this world after saving it; the store still answers. */
    public void close() {
        this.closed = true;
        this.save();
    }

    private void saveNow() {
        this.saveQueued.set(false);
        this.unsaved.set(0);
        this.awaitScan();
        long now = System.currentTimeMillis();
        Set<Region> todo = new LinkedHashSet<>();
        this.cache.forEach(tile -> {
            if (tile.dirty()) {
                todo.add(this.regionFor(tile.dimension, tile.tx >> 2, tile.tz >> 2));
            }
        });
        for (Map<Long, Region> map : this.regions.values()) {
            for (Region r : map.values()) {
                if (r.overviewUnsaved || r.dropCaves || (r.staleTiles.get() & 0xFFFF) != 0 && r.overviewBytes > 0) {
                    todo.add(r);
                }
            }
        }
        for (Region r : todo) {
            this.writeRegion(r, now);
        }
        if (this.cache.overBudget()) {
            this.trimSoon(); // what was just saved may go now
        }
        StoreManifest m = this.manifest;
        if (m != null) {
            if (this.closed || !m.described()) {
                StoreStats stats = this.stats();
                m.summary(stats.chunks(), stats.total());
            }
            try {
                m.save();
            } catch (IOException e) {
                LOG.warn("Atlas: could not save {}", StoreManifest.FILE, e);
            }
        }
    }

    private static void withoutCaves(ChunkData[] chunks) {
        for (int i = 0; i < chunks.length; i++) {
            if (chunks[i] != null && chunks[i].hasSlices()) {
                chunks[i] = chunks[i].withSlices(null);
            }
        }
    }

    private void writeRegion(Region r, long now) {
        if (r.readOnly || r.count() == 0) {
            return;
        }
        List<TileCache.Tile> tiles = this.cache.region(r.dimension, r.rx, r.rz);
        for (TileCache.Tile tile : tiles) {
            if (tile.hasPending()) {
                // puts still waiting for their tile: load it now so they are saved
                this.request(tile, true, IoScheduler.Priority.NEAR).ready().join();
            }
        }
        TileCache.Snapshot[] snapshots = new TileCache.Snapshot[RegionCodec.TILES];
        boolean any = false;
        boolean dropCaves = r.dropCaves;
        long[] converting;
        r.convert.lock();
        try {
            converting = r.converting;
            for (TileCache.Tile tile : tiles) {
                TileCache.Snapshot snapshot = tile.beginSave();
                if (snapshot != null) {
                    snapshots[tileIndex(tile.tx, tile.tz)] = snapshot;
                    any = true;
                }
            }
        } finally {
            r.convert.unlock();
        }
        if (!any && !dropCaves && !r.overviewUnsaved && ((r.staleTiles.get() & 0xFFFF) == 0 || r.overviewBytes == 0)) {
            return;
        }
        boolean ok = false;
        boolean exact = true;
        try {
            byte[] overviewBytes;
            synchronized (r.overviewLock) {
                OverviewCodec.Overview overview = this.freshOverview(r);
                overviewBytes = overview.isEmpty() ? null : OverviewCodec.encode(overview);
                r.overviewUnsaved = false;
            }
            RegionFile.Header meta = new RegionFile.Header();
            meta.rx = r.rx;
            meta.rz = r.rz;
            meta.rendererVersion = OverviewRaster.VERSION;
            RegionFile.Blob[] surface = new RegionFile.Blob[RegionCodec.TILES];
            RegionFile.Blob[] slices = new RegionFile.Blob[RegionCodec.TILES];
            ChunkData[] expected = new ChunkData[REGION * REGION];
            long[][] expectedMasks = new long[REGION * REGION][];
            int written = 0;
            r.lock.writeLock().lock();
            try {
                try (RegionFile.Reader old = RegionFile.open(r.file)) {
                    hook("read", r.file);
                    if (old.status == RegionFile.Status.NEWER) {
                        r.readOnly = true;
                        return;
                    }
                    if (old.status == RegionFile.Status.UNAVAILABLE) {
                        throw new IOException(r.file.getFileName() + " is in use");
                    }
                    boolean readable = old.status == RegionFile.Status.OK && old.readable() && old.header != null;
                    RegionBuilder.BiomeTable table = new RegionBuilder.BiomeTable(this::biomeName,
                            readable ? old.header.biomes : List.of());
                    for (int t = 0; t < RegionCodec.TILES; t++) {
                        TileCache.Snapshot snapshot = snapshots[t];
                        if (snapshot != null) {
                            this.encodeTile(snapshot.chunks(), table, meta, surface, slices, t, expected, expectedMasks);
                            written |= 1 << t;
                        } else if (readable && old.header.presence[t] != 0) {
                            surface[t] = this.copy(old, old.header.surface[t]);
                            meta.presence[t] = old.header.presence[t];
                            if (old.header.slices[t].present() && !dropCaves) {
                                slices[t] = this.copy(old, old.header.slices[t]);
                                meta.slicePresence[t] = old.header.slicePresence[t];
                            }
                        }
                    }
                    meta.biomes.addAll(table.names());
                }
                RegionFile.Blob overview = overviewBytes == null ? null : RegionFile.Blob.pack(overviewBytes);
                hook("write", r.file);
                long bytes = RegionFile.write(r.file, meta, surface, slices, overview, now);
                if (converting != null) {
                    try (RegionFile.Reader check = RegionFile.open(r.file)) {
                        hook("read", r.file);
                        int differ = Migration.verify(check, expected, expectedMasks, this::biomeId, written);
                        exact = differ == 0;
                        if (!exact) {
                            LOG.warn("Atlas: {} chunks of {} came back different; the old file stays the source",
                                    differ, r.file.getFileName());
                        }
                    }
                }
                long caves = 0;
                for (RegionFile.Blob b : slices) {
                    caves += b == null ? 0 : b.stored().length;
                }
                r.fileBytes = bytes;
                r.sliceBytes = caves;
                r.overviewBytes = overview == null ? 0 : overview.stored().length;
                r.status = RegionFile.Status.OK;
                if (dropCaves) {
                    r.dropCaves = false;
                }
                ok = true;
            } finally {
                r.lock.writeLock().unlock();
            }
        } catch (RegionFile.NewerFileException e) {
            r.readOnly = true;
        } catch (IOException | RuntimeException e) {
            LOG.warn("Atlas: could not save {}", r.file.getFileName(), e);
        } finally {
            for (TileCache.Snapshot snapshot : snapshots) {
                if (snapshot != null) {
                    snapshot.tile().endSave(snapshot.sequence(), ok);
                }
            }
            if (!ok) {
                r.overviewUnsaved = true;
            }
        }
        if (ok && converting != null) {
            StoreManifest m = this.manifest;
            if (exact && m != null && r.converting == converting) {
                m.markConverted(StoreManifest.key(r.dimension, r.v1File.getFileName().toString()), converting[0], converting[1]);
                r.converting = null;
                this.startSweeper();
            } else if (!exact) {
                r.converting = null;
                r.v1Skip = true;
            }
        }
    }

    private RegionFile.Blob copy(RegionFile.Reader old, RegionFile.Ref ref) throws IOException {
        RegionFile.Blob blob = old.copy(ref);
        if (blob == null) {
            throw new IOException("could not copy part of " + old.file.getFileName());
        }
        return blob;
    }

    private void encodeTile(ChunkData[] chunks, RegionBuilder.BiomeTable table, RegionFile.Header meta,
                            RegionFile.Blob[] surface, RegionFile.Blob[] slices, int tile,
                            ChunkData[] expected, long[][] expectedMasks) {
        long presence = 0;
        long[][] masks = new long[RegionCodec.CHUNKS_PER_TILE][];
        for (int i = 0; i < chunks.length; i++) {
            if (chunks[i] != null) {
                presence |= 1L << i;
                masks[i] = RegionBuilder.masks(chunks[i]);
                int r = RegionCodec.regionChunk(tile, i);
                expected[r] = chunks[i];
                expectedMasks[r] = masks[i];
            }
        }
        if (presence == 0) {
            return;
        }
        meta.presence[tile] = presence;
        surface[tile] = RegionFile.Blob.pack(RegionCodec.encodeSurface(chunks, table::localOf));
        long caves = SliceCodec.presence(masks);
        if (caves != 0) {
            meta.slicePresence[tile] = caves;
            slices[tile] = RegionFile.Blob.pack(SliceCodec.encode(masks));
        }
    }

    // ------------------------------------------------------------------------------------------------ old files

    /** Where the player is, so old files nearest to them move first. */
    public void focus(String dimension, int blockX, int blockZ) {
        this.focusDimension = dimension;
        this.focusX = blockX;
        this.focusZ = blockZ;
    }

    private void startSweeper() {
        if (!this.closed && this.sweeping.compareAndSet(false, true)) {
            IoScheduler.write(this::sweep);
        }
    }

    /** Moves one old region to the new format on the writer, nearest first, then queues itself again. */
    private void sweep() {
        if (this.closed) {
            this.sweeping.set(false);
            return;
        }
        Region next = null;
        double best = Double.MAX_VALUE;
        boolean waiting = false;
        for (Map<Long, Region> map : this.regions.values()) {
            for (Region r : map.values()) {
                if (r.converting != null) {
                    waiting = true;
                }
                if (!r.pendingV1 || r.v1Skip) {
                    continue;
                }
                double dx = r.rx * 512.0 + 256 - this.focusX;
                double dz = r.rz * 512.0 + 256 - this.focusZ;
                double d = dx * dx + dz * dz + (r.dimension.equals(this.focusDimension) ? 0 : 1.0E15);
                if (d < best) {
                    best = d;
                    next = r;
                }
            }
        }
        if (next == null) {
            this.sweeping.set(false);
            StoreManifest m = this.manifest;
            if (!waiting && m != null && m.converting()) {
                m.allConverted(System.currentTimeMillis());
                try {
                    m.save();
                } catch (IOException e) {
                    LOG.warn("Atlas: could not save {}", StoreManifest.FILE, e);
                }
            }
            return;
        }
        try {
            this.convert(next);
        } catch (RuntimeException e) {
            next.v1Skip = true;
            LOG.warn("Atlas: could not move {} to the new format", next.v1File.getFileName(), e);
        }
        IoScheduler.write(this::sweep);
    }

    /** Converts one old region straight to a new file, checked bit for bit; through memory when it is in use. */
    private void convert(Region r) {
        if (!this.cache.region(r.dimension, r.rx, r.rz).isEmpty()) {
            this.importV1(r);
            this.save();
            return;
        }
        if (!r.convert.tryLock()) {
            return;
        }
        try {
            if (!r.pendingV1) {
                return;
            }
            long now = System.currentTimeMillis();
            hook("read", r.v1File);
            V1Reader.Region v1 = V1Reader.read(r.v1File);
            if (v1.status() != V1Reader.Status.OK) {
                if (v1.status() == V1Reader.Status.MISSING) {
                    r.pendingV1 = false;
                } else {
                    r.v1Skip = true;
                }
                return;
            }
            Migration.remapBiomes(v1.chunks(), this.v1Biomes(), this::biomeId);
            ChunkData[] v2 = null;
            long writtenAt = 0;
            boolean hadFile = false;
            r.lock.readLock().lock();
            try (RegionFile.Reader reader = RegionFile.open(r.file)) {
                hook("read", r.file);
                if (reader.status == RegionFile.Status.NEWER || reader.status == RegionFile.Status.UNAVAILABLE) {
                    r.v1Skip = reader.status == RegionFile.Status.NEWER;
                    return;
                }
                if (reader.readable() && reader.header != null) {
                    v2 = RegionBuilder.readAll(reader, this::biomeId, true).chunks();
                    writtenAt = reader.header.writtenAt;
                    hadFile = true;
                }
            } finally {
                r.lock.readLock().unlock();
            }
            ChunkData[] merged = Migration.merge(v1.chunks(), v1.modified(), v2, writtenAt);
            boolean dropCaves = r.dropCaves;
            if (dropCaves) {
                withoutCaves(merged);
            }
            long[][] masks = Migration.masks(merged);
            RegionBuilder.Built built = RegionBuilder.build(r.rx, r.rz, merged, masks, this::biomeName, null, OverviewRaster.VERSION);
            r.lock.writeLock().lock();
            try {
                hook("write", r.file);
                long bytes = built.write(r.file, now);
                int differ;
                try (RegionFile.Reader check = RegionFile.open(r.file)) {
                    hook("read", r.file);
                    differ = Migration.verify(check, merged, masks, this::biomeId, 0xFFFF);
                }
                if (differ != 0) {
                    Path aside = AtomicFiles.setAside(r.file, now);
                    LOG.warn("Atlas: {} chunks of {} came back different; kept as {}, the old file stays the source",
                            differ, r.file.getFileName(), aside == null ? "it is" : aside.getFileName());
                    r.v1Skip = true;
                    r.status = aside == null ? RegionFile.Status.OK : RegionFile.Status.MISSING;
                    if (!hadFile && aside != null) {
                        r.fileBytes = 0;
                    }
                    return;
                }
                long caves = 0;
                for (RegionFile.Blob b : built.slices()) {
                    caves += b == null ? 0 : b.stored().length;
                }
                r.fileBytes = bytes;
                r.sliceBytes = caves;
                r.overviewBytes = 0;
                r.status = RegionFile.Status.OK;
                if (dropCaves) {
                    r.dropCaves = false;
                }
            } finally {
                r.lock.writeLock().unlock();
            }
            // the picture is drawn again from the new file when next asked for (not here: the convert lock is held)
            int all = r.tiles();
            r.staleTiles.getAndUpdate(v -> v | all);
            r.pendingV1 = false;
            StoreManifest m = this.manifest;
            if (m != null) {
                m.markConverted(StoreManifest.key(r.dimension, r.v1File.getFileName().toString()), v1.size(), v1.modified());
                try {
                    m.save();
                } catch (IOException e) {
                    LOG.warn("Atlas: could not save {}", StoreManifest.FILE, e);
                }
            }
        } catch (IOException e) {
            LOG.warn("Atlas: could not write {}", r.file.getFileName(), e);
            r.v1Skip = true;
        } finally {
            r.convert.unlock();
        }
    }

    /** True while old-format files are still being moved to the new format (or the file list is being read). */
    public boolean converting() {
        if (!this.ready()) {
            return true;
        }
        for (Map<Long, Region> map : this.regions.values()) {
            for (Region r : map.values()) {
                if (r.pendingV1 && !r.v1Skip || r.converting != null) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Removes the old files now if every one has been moved over (the panel's "Remove now"). */
    public void removeOldFilesNow() {
        IoScheduler.write(() -> {
            StoreManifest m = this.manifest;
            if (m != null && !m.converting() && m.keepOldUntil() != 0) {
                this.removeOldFiles(System.currentTimeMillis());
                this.refreshSideBytes();
            }
        });
    }

    /** Deletes the old files that were converted and are still exactly as they were then; changed ones stay. */
    private void removeOldFiles(long now) {
        StoreManifest m = this.manifest;
        if (m == null) {
            return;
        }
        int kept = 0;
        int removed = 0;
        for (Map.Entry<String, long[]> entry : m.converted().entrySet()) {
            Path file = this.dir.resolve(entry.getKey());
            try {
                if (!Files.exists(file)) {
                    continue;
                }
                if (Files.size(file) == entry.getValue()[0] && Files.getLastModifiedTime(file).toMillis() == entry.getValue()[1]) {
                    Files.delete(file);
                    removed++;
                    int slash = entry.getKey().indexOf('/');
                    int[] c = V1Reader.coords(file.getFileName().toString());
                    if (slash > 0 && c != null) {
                        Region r = this.region(entry.getKey().substring(0, slash), c[0], c[1]);
                        if (r != null) {
                            r.v1Size = 0;
                        }
                    }
                } else {
                    kept++;
                }
            } catch (IOException e) {
                kept++;
            }
        }
        if (kept == 0) {
            try {
                Files.deleteIfExists(this.dir.resolve("biomes.txt"));
                if (Files.exists(this.dir.resolve(TIMELINE).resolve("index.json"))) {
                    Files.deleteIfExists(this.dir.resolve(SNAPSHOTS).resolve("index.json"));
                }
            } catch (IOException e) {
                LOG.warn("Atlas: could not remove an old map file", e);
            }
        }
        m.removedOld(now);
        try {
            m.save();
        } catch (IOException e) {
            LOG.warn("Atlas: could not save {}", StoreManifest.FILE, e);
        }
        LOG.info("Atlas: removed {} old map files of {} ({} kept)", removed, this.dir.getFileName(), kept);
    }

    // ------------------------------------------------------------------------------------------------ stats

    public int chunkCount(String dimension) {
        Map<Long, Region> map = this.regions.get(dimension);
        if (map == null) {
            return 0;
        }
        int n = 0;
        for (Region r : map.values()) {
            n += r.count();
        }
        return n;
    }

    /** Told which chunks of one region (32×32 chunks) are explored: 16 words, chunk {@code x + z * 32} of the region. */
    public interface RegionVisitor {
        void region(int regionX, int regionZ, long[] explored);
    }

    /** The explored chunks of a dimension, region by region, as they are now. From memory; any thread. */
    public void explored(String dimension, RegionVisitor visitor) {
        Map<Long, Region> map = this.regions.get(dimension);
        if (map == null) {
            return;
        }
        for (Region r : map.values()) {
            long[] bits = new long[16];
            long any = 0;
            for (int w = 0; w < 16; w++) {
                bits[w] = r.presence.get(w);
                any |= bits[w];
            }
            if (any != 0) {
                visitor.region(r.rx, r.rz, bits);
            }
        }
    }

    /** Explored area over all dimensions, in km². */
    public double exploredKm2() {
        int chunks = 0;
        for (String dimension : this.regions.keySet()) {
            chunks += this.chunkCount(dimension);
        }
        return chunks * 256.0 / 1.0E6;
    }

    /** Bytes of this world's map on disk: map, caves, timeline and old files. */
    public long diskBytes() {
        return this.stats().total();
    }

    /** The sizes the Storage panel shows. Cheap; from memory. */
    public StoreStats stats() {
        Map<String, long[]> per = new TreeMap<>();
        int newer = 0;
        long old = this.oldExtraBytes;
        for (Map.Entry<String, Map<Long, Region>> entry : this.regions.entrySet()) {
            long[] sums = per.computeIfAbsent(entry.getKey(), k -> new long[4]);
            for (Region r : entry.getValue().values()) {
                sums[0] += Math.max(0, r.fileBytes - r.sliceBytes - r.overviewBytes);
                sums[1] += r.sliceBytes;
                sums[2] += r.overviewBytes;
                sums[3] += r.count();
                if (r.readOnly) {
                    newer++;
                }
                old += r.v1Size;
            }
        }
        List<StoreStats.Dimension> dims = new ArrayList<>();
        per.forEach((id, s) -> {
            if (s[3] > 0 || s[0] + s[1] + s[2] > 0) {
                dims.add(new StoreStats.Dimension(id, s[0], s[1], s[2], (int) s[3]));
            }
        });
        dims.sort(Comparator.comparingLong(StoreStats.Dimension::total).reversed());
        StoreManifest m = this.manifest;
        long until = m == null || m.converting() ? 0 : m.keepOldUntil();
        return new StoreStats(List.copyOf(dims), this.timelineBytes, old, old > 0 ? until : 0, newer, this.damaged.get(), this.ready());
    }

    /** Bytes of chunks held in memory (about) and the budget. */
    public long memoryBytes() {
        return this.cache.used();
    }

    public long memoryBudget() {
        return this.cache.budget();
    }

    /** {@code {minChunkX, minChunkZ, maxChunkX, maxChunkZ}} of the explored chunks, or null. */
    public int @Nullable [] bounds(String dimension) {
        Map<Long, Region> map = this.regions.get(dimension);
        if (map == null || map.isEmpty()) {
            return null;
        }
        int[] out = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Region r : map.values()) {
            for (int w = 0; w < 16; w++) {
                long bits = r.presence.get(w);
                while (bits != 0) {
                    int i = w * 64 + Long.numberOfTrailingZeros(bits);
                    bits &= bits - 1;
                    int x = r.rx * REGION + (i & 31);
                    int z = r.rz * REGION + (i >>> 5);
                    out[0] = Math.min(out[0], x);
                    out[1] = Math.min(out[1], z);
                    out[2] = Math.max(out[2], x);
                    out[3] = Math.max(out[3], z);
                }
            }
        }
        return out[0] == Integer.MAX_VALUE ? null : out;
    }

    public Path dir() {
        return this.dir;
    }
}
