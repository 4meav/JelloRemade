package com.mentalfrostbyte.jello.atlas.data;

import com.mentalfrostbyte.Client;
import org.jspecify.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * The explored terrain of one world, kept on this computer: {@code <dir>/<dimension>/r.X.Z.bin}, 32×32 chunks a file.
 * Regions load on demand (safe from any thread) and the least recently used saved ones are dropped again.
 */
public final class TerrainStore implements ChunkSource {
    private static final int MAGIC = 0x4A41544C; // "JATL"
    private static final int VERSION = 1;
    private static final int REGION = 32;
    private static final int MAX_LOADED = 48;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "atlas-io");
        thread.setDaemon(true);
        return thread;
    });

    /** Told on the client thread when a chunk changed. */
    public interface Listener {
        void onChunk(String dimension, int chunkX, int chunkZ);
    }

    private static final class Region {
        final String dimension;
        final int rx;
        final int rz;
        final AtomicReferenceArray<ChunkData> chunks = new AtomicReferenceArray<>(REGION * REGION);
        volatile boolean dirty;
        volatile long lastUse;

        Region(String dimension, int rx, int rz) {
            this.dimension = dimension;
            this.rx = rx;
            this.rz = rz;
        }
    }

    private final Path dir;
    private final Map<String, Region> loaded = new ConcurrentHashMap<>();
    /** Per dimension, per region key: which of its chunks exist (1024 bits). */
    private final Map<String, Map<Long, long[]>> index = new ConcurrentHashMap<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<String> biomes = new CopyOnWriteArrayList<>();
    private final Map<String, Integer> biomeIds = new ConcurrentHashMap<>();
    private volatile long diskBytes;
    private volatile long revision;
    private long clock;

    private TerrainStore(Path dir) {
        this.dir = dir;
    }

    /** Opens the store for a world directory, reading only the region headers. */
    public static TerrainStore open(Path dir) {
        TerrainStore store = new TerrainStore(dir);
        try {
            Files.createDirectories(dir);
            Path biomes = dir.resolve("biomes.txt");
            if (Files.exists(biomes)) {
                for (String line : Files.readAllLines(biomes, StandardCharsets.UTF_8)) {
                    store.biomeIds.put(line, store.biomes.size());
                    store.biomes.add(line);
                }
            }
            long bytes = 0;
            try (DirectoryStream<Path> dims = Files.newDirectoryStream(dir, Files::isDirectory)) {
                for (Path dimension : dims) {
                    String name = dimension.getFileName().toString();
                    if (name.equals("snapshots")) {
                        continue;
                    }
                    try (DirectoryStream<Path> files = Files.newDirectoryStream(dimension, "r.*.bin")) {
                        for (Path file : files) {
                            bytes += Files.size(file);
                            store.readHeader(name, file);
                        }
                    }
                }
            }
            store.diskBytes = bytes;
        } catch (IOException e) {
            Client.logger.warn("Atlas: could not open {}", dir.getFileName(), e);
        }
        return store;
    }

    private void readHeader(String dimension, Path file) {
        String[] parts = file.getFileName().toString().split("\\.");
        try (DataInputStream in = new DataInputStream(Files.newInputStream(file))) {
            if (parts.length < 4 || in.readInt() != MAGIC || in.readInt() != VERSION) {
                return;
            }
            long[] bits = new long[16];
            for (int i = 0; i < 16; i++) {
                bits[i] = in.readLong();
            }
            this.indexFor(dimension).put(pack(Integer.parseInt(parts[1]), Integer.parseInt(parts[2])), bits);
        } catch (IOException | NumberFormatException e) {
            Client.logger.warn("Atlas: bad region file {}", file.getFileName(), e);
        }
    }

    private static long pack(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    public static int unpackX(long key) {
        return (int) (key >> 32);
    }

    public static int unpackZ(long key) {
        return (int) key;
    }

    private Map<Long, long[]> indexFor(String dimension) {
        return this.index.computeIfAbsent(dimension, k -> new ConcurrentHashMap<>());
    }

    public void addListener(Listener listener) {
        this.listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        this.listeners.remove(listener);
    }

    // ------------------------------------------------------------------------------------------------ biomes

    /** The table index of a biome id, adding it if new. Client thread. */
    public synchronized int biomeId(String id) {
        Integer known = this.biomeIds.get(id);
        if (known != null) {
            return known;
        }
        int index = this.biomes.size();
        this.biomes.add(id);
        this.biomeIds.put(id, index);
        List<String> copy = new ArrayList<>(this.biomes);
        IO.execute(() -> {
            try {
                Files.write(this.dir.resolve("biomes.txt"), copy, StandardCharsets.UTF_8);
            } catch (IOException e) {
                Client.logger.warn("Atlas: could not save the biome table", e);
            }
        });
        return index;
    }

    public String biomeName(int id) {
        return id >= 0 && id < this.biomes.size() ? this.biomes.get(id) : "";
    }

    // ------------------------------------------------------------------------------------------------ chunks

    /** Whether the chunk has been seen; answered from the region headers without loading. */
    public boolean has(String dimension, int chunkX, int chunkZ) {
        Map<Long, long[]> regions = this.index.get(dimension);
        if (regions == null) {
            return false;
        }
        long[] bits = regions.get(pack(chunkX >> 5, chunkZ >> 5));
        if (bits == null) {
            return false;
        }
        int i = (chunkX & 31) + (chunkZ & 31) * REGION;
        return (bits[i >>> 6] >>> (i & 63) & 1L) != 0L;
    }

    /** The chunk, loading its region from disk if needed (not for the render thread on a cold region), or null. */
    @Override
    public @Nullable ChunkData chunk(String dimension, int chunkX, int chunkZ) {
        if (!this.has(dimension, chunkX, chunkZ)) {
            return null;
        }
        return this.region(dimension, chunkX >> 5, chunkZ >> 5).chunks.get((chunkX & 31) + (chunkZ & 31) * REGION);
    }

    /** True when {@link #chunk} answers without touching the disk. */
    public boolean isLoaded(String dimension, int chunkX, int chunkZ) {
        return this.loaded.containsKey(key(dimension, chunkX >> 5, chunkZ >> 5));
    }

    /** Loads the chunk's region on the I/O thread. */
    public void request(String dimension, int chunkX, int chunkZ) {
        if (this.has(dimension, chunkX, chunkZ) && !this.isLoaded(dimension, chunkX, chunkZ)) {
            IO.execute(() -> this.region(dimension, chunkX >> 5, chunkZ >> 5));
        }
    }

    /** Goes up whenever a stored chunk changes: a cheap test for "draw the map again". */
    public long revision() {
        return this.revision;
    }

    /** Stores a sampled chunk; tells the listeners when it differs from what was there. Client thread. */
    public void put(String dimension, int chunkX, int chunkZ, ChunkData data) {
        Region region = this.region(dimension, chunkX >> 5, chunkZ >> 5);
        int i = (chunkX & 31) + (chunkZ & 31) * REGION;
        ChunkData old = region.chunks.get(i);
        if (old != null && old.sameAs(data)) {
            return;
        }
        region.chunks.set(i, data);
        region.dirty = true;
        this.revision++;
        long[] bits = this.indexFor(dimension).computeIfAbsent(pack(chunkX >> 5, chunkZ >> 5), k -> new long[16]);
        bits[i >>> 6] |= 1L << (i & 63);
        for (Listener listener : this.listeners) {
            listener.onChunk(dimension, chunkX, chunkZ);
        }
    }

    private static String key(String dimension, int rx, int rz) {
        return dimension + "/" + rx + "/" + rz;
    }

    private Region region(String dimension, int rx, int rz) {
        Region region = this.loaded.get(key(dimension, rx, rz));
        if (region == null) {
            synchronized (this) {
                region = this.loaded.get(key(dimension, rx, rz));
                if (region == null) {
                    region = this.read(dimension, rx, rz);
                    this.loaded.put(key(dimension, rx, rz), region);
                    this.evict(region);
                }
            }
        }
        region.lastUse = ++this.clock;
        return region;
    }

    private Path file(String dimension, int rx, int rz) {
        return this.dir.resolve(dimension).resolve("r." + rx + "." + rz + ".bin");
    }

    private Region read(String dimension, int rx, int rz) {
        Region region = new Region(dimension, rx, rz);
        Path file = this.file(dimension, rx, rz);
        if (!Files.exists(file)) {
            return region;
        }
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(file))) {
            DataInputStream header = new DataInputStream(raw);
            if (header.readInt() != MAGIC || header.readInt() != VERSION) {
                return region;
            }
            long[] bits = new long[16];
            for (int i = 0; i < 16; i++) {
                bits[i] = header.readLong();
            }
            DataInputStream in = new DataInputStream(new BufferedInputStream(new InflaterInputStream(raw)));
            for (int i = 0; i < REGION * REGION; i++) {
                if ((bits[i >>> 6] >>> (i & 63) & 1L) != 0L) {
                    region.chunks.set(i, ChunkData.read(in));
                }
            }
        } catch (IOException e) {
            Client.logger.warn("Atlas: could not read {}", file.getFileName(), e);
        }
        return region;
    }

    private void evict(Region keep) {
        if (this.loaded.size() <= MAX_LOADED) {
            return;
        }
        this.loaded.values().stream()
                .filter(r -> r != keep && !r.dirty)
                .sorted(Comparator.comparingLong(r -> r.lastUse))
                .limit(this.loaded.size() - MAX_LOADED)
                .toList()
                .forEach(r -> this.loaded.remove(key(r.dimension, r.rx, r.rz)));
    }

    /** Writes the changed regions on the I/O thread. */
    public void save() {
        for (Region region : this.loaded.values()) {
            if (region.dirty) {
                region.dirty = false;
                IO.execute(() -> this.write(region));
            }
        }
    }

    /** {@link #save} and wait for it, for shutdown. */
    public void saveAndWait() {
        this.save();
        try {
            IO.submit(() -> { }).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            Client.logger.warn("Atlas: the map was not saved in time", e);
        }
    }

    private void write(Region region) {
        Path file = this.file(region.dimension, region.rx, region.rz);
        ChunkData[] chunks = new ChunkData[REGION * REGION];
        long[] bits = new long[16];
        for (int i = 0; i < chunks.length; i++) {
            chunks[i] = region.chunks.get(i);
            if (chunks[i] != null) {
                bits[i >>> 6] |= 1L << (i & 63);
            }
        }
        try {
            Files.createDirectories(file.getParent());
            long before = Files.exists(file) ? Files.size(file) : 0;
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            try (OutputStream raw = new BufferedOutputStream(Files.newOutputStream(temp))) {
                DataOutputStream header = new DataOutputStream(raw);
                header.writeInt(MAGIC);
                header.writeInt(VERSION);
                for (long word : bits) {
                    header.writeLong(word);
                }
                header.flush();
                DeflaterOutputStream deflate = new DeflaterOutputStream(raw);
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(deflate));
                for (ChunkData chunk : chunks) {
                    if (chunk != null) {
                        chunk.write(out);
                    }
                }
                out.flush();
                deflate.finish();
            }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            this.diskBytes += Files.size(file) - before;
        } catch (IOException e) {
            Client.logger.warn("Atlas: could not save {}", file.getFileName(), e);
            region.dirty = true;
        }
    }

    // ------------------------------------------------------------------------------------------------ stats

    public int chunkCount(String dimension) {
        Map<Long, long[]> regions = this.index.get(dimension);
        if (regions == null) {
            return 0;
        }
        int n = 0;
        for (long[] bits : regions.values()) {
            for (long word : bits) {
                n += Long.bitCount(word);
            }
        }
        return n;
    }

    /** Explored area over all dimensions, in km². */
    public double exploredKm2() {
        int chunks = 0;
        for (String dimension : this.index.keySet()) {
            chunks += this.chunkCount(dimension);
        }
        return chunks * 256.0 / 1.0E6;
    }

    /** Bytes of the map on disk, including what is still only in memory (estimated). */
    public long diskBytes() {
        return this.diskBytes;
    }

    /** {@code {minChunkX, minChunkZ, maxChunkX, maxChunkZ}} of the explored chunks, or null. */
    public int @Nullable [] bounds(String dimension) {
        Map<Long, long[]> regions = this.index.get(dimension);
        if (regions == null || regions.isEmpty()) {
            return null;
        }
        int[] out = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        regions.forEach((region, bits) -> {
            for (int i = 0; i < REGION * REGION; i++) {
                if ((bits[i >>> 6] >>> (i & 63) & 1L) != 0L) {
                    int x = unpackX(region) * REGION + (i & 31);
                    int z = unpackZ(region) * REGION + (i >>> 5);
                    out[0] = Math.min(out[0], x);
                    out[1] = Math.min(out[1], z);
                    out[2] = Math.max(out[2], x);
                    out[3] = Math.max(out[3], z);
                }
            }
        });
        return out[0] == Integer.MAX_VALUE ? null : out;
    }

    public Path dir() {
        return this.dir;
    }
}
