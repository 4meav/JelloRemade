package com.mentalfrostbyte.jello.atlas.seed;

import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Which chunks of a dimension the player has explored, as they were at one moment: where the map shows their own land and
 * predicted land stays away. It only reads the store's list of chunks. Immutable; any thread.
 */
final class ExploredLand {
    static final ExploredLand NONE = new ExploredLand(Map.of());

    private static final int LEVELS = 5;

    private final Map<Long, long[]> regions;
    private final int count;
    private final int[] @Nullable [] outlines = new int[LEVELS][];

    private ExploredLand(Map<Long, long[]> regions) {
        this.regions = regions;
        int n = 0;
        for (long[] words : regions.values()) {
            for (long word : words) {
                n += Long.bitCount(word);
            }
        }
        this.count = n;
    }

    static ExploredLand of(TerrainStore store, String dimension) {
        Map<Long, long[]> regions = new HashMap<>();
        store.explored(dimension, (rx, rz, bits) -> regions.put(key(rx, rz), bits));
        return regions.isEmpty() ? NONE : new ExploredLand(regions);
    }

    private static long key(int rx, int rz) {
        return (long) rx << 32 | rz & 0xFFFFFFFFL;
    }

    boolean same(ExploredLand other) {
        if (this.count != other.count || this.regions.size() != other.regions.size()) {
            return false;
        }
        for (Map.Entry<Long, long[]> entry : this.regions.entrySet()) {
            if (!Arrays.equals(entry.getValue(), other.regions.get(entry.getKey()))) {
                return false;
            }
        }
        return true;
    }

    int count() {
        return this.count;
    }

    boolean has(int chunkX, int chunkZ) {
        long[] words = this.regions.get(key(chunkX >> 5, chunkZ >> 5));
        int i = (chunkX & 31) + (chunkZ & 31) * 32;
        return words != null && (words[i >> 6] >>> (i & 63) & 1L) != 0;
    }

    /** True when every chunk of a square is explored. */
    boolean covers(int chunkX, int chunkZ, int across) {
        for (int x = 0; x < across; x++) {
            for (int z = 0; z < across; z++) {
                if (!this.has(chunkX + x, chunkZ + z)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** A number that changes with the explored chunks of a square; 0 when it has none. */
    long signature(int chunkX, int chunkZ, int across) {
        long out = 0;
        if (across >= 32) {
            for (int rx = chunkX >> 5; rx <= chunkX + across - 1 >> 5; rx++) {
                for (int rz = chunkZ >> 5; rz <= chunkZ + across - 1 >> 5; rz++) {
                    long[] words = this.regions.get(key(rx, rz));
                    if (words != null) {
                        out = out * 31 + key(rx, rz) * 7 + Arrays.hashCode(words);
                    }
                }
            }
            return out;
        }
        for (int z = 0; z < across; z++) {
            for (int x = 0; x < across; x++) {
                if (this.has(chunkX + x, chunkZ + z)) {
                    out = out * 31 + x + z * 64 + 1;
                }
            }
        }
        return out;
    }

    /** Cells across a square that {@link #open} looks at. */
    private static final int OPEN_CELLS = 64;

    /** The unexplored parts of a square as rectangles, {@code x0, z0, x1, z1} in blocks each. */
    int[] open(int chunkX, int chunkZ, int across) {
        int cell = Math.max(1, across / OPEN_CELLS);
        int n = across / cell;
        int[] out = new int[64];
        int used = 0;
        int above = 0; // where the rectangles of the row before start
        int[] row = new int[n + 2];
        for (int z = 0; z < n; z++) {
            int count = 0;
            for (int x = 0; x <= n; x++) {
                boolean free = x < n && !this.has(chunkX + x * cell + cell / 2, chunkZ + z * cell + cell / 2);
                if (free != (count % 2 == 1)) {
                    row[count++] = x;
                }
            }
            boolean same = used - above == count * 2;
            for (int i = 0; same && i < count; i += 2) {
                same = out[above + i * 2] == (chunkX + row[i] * cell) * 16 && out[above + i * 2 + 2] == (chunkX + row[i + 1] * cell) * 16;
            }
            if (same && z > 0) {
                for (int i = above + 3; i < used; i += 4) {
                    out[i] += cell * 16;
                }
                continue;
            }
            above = used;
            for (int i = 0; i < count; i += 2) {
                if (used + 4 > out.length) {
                    out = Arrays.copyOf(out, out.length * 2);
                }
                out[used++] = (chunkX + row[i] * cell) * 16;
                out[used++] = (chunkZ + z * cell) * 16;
                out[used++] = (chunkX + row[i + 1] * cell) * 16;
                out[used++] = (chunkZ + (z + 1) * cell) * 16;
            }
        }
        return Arrays.copyOf(out, used);
    }

    /** The 8×8 chunk tiles with explored land, {@code {x, z}} each, in a fixed order. */
    List<int[]> tiles() {
        List<int[]> out = new ArrayList<>();
        for (long key : new TreeSet<>(this.regions.keySet())) {
            int rx = (int) (key >> 32);
            int rz = (int) key;
            for (int t = 0; t < 16; t++) {
                for (int i = 0; i < 64; i++) {
                    if (this.has(rx * 32 + t % 4 * 8 + i % 8, rz * 32 + t / 4 * 8 + i / 8)) {
                        out.add(new int[] {rx * 4 + t % 4, rz * 4 + t / 4});
                        break;
                    }
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ outline

    /** The outline level whose cells are a few pixels at least: level n has cells of 2^n chunks. */
    static int outlineLevel(double pixelsPerBlock) {
        int level = 0;
        while (level < LEVELS - 1 && pixelsPerBlock * (16 << level) < 5) {
            level++;
        }
        return level;
    }

    /** The edges between explored and unexplored land, {@code x0, z0, x1, z1} in chunks each, or null until worked out. */
    int @Nullable [] outline(int level) {
        return this.outlines[level];
    }

    /** Works out {@link #outline}: worker threads. */
    void trace(int level) {
        if (this.outlines[level] != null) {
            return;
        }
        ExploredLand cells = this;
        for (int i = 0; i < level; i++) {
            cells = cells.halved();
        }
        int[] out = new int[256];
        int n = 0;
        for (long key : cells.regions.keySet()) {
            int x0 = (int) (key >> 32) * 32;
            int z0 = (int) key * 32;
            // edges north of each row of cells, and south of the last when the next region has none of its own
            for (int z = 0; z <= 32; z++) {
                if (z == 32 && cells.regions.containsKey(key((int) (key >> 32), (int) key + 1))) {
                    break;
                }
                int from = Integer.MIN_VALUE;
                for (int x = 0; x <= 32; x++) {
                    boolean edge = x < 32 && cells.has(x0 + x, z0 + z) != cells.has(x0 + x, z0 + z - 1);
                    if (edge && from == Integer.MIN_VALUE) {
                        from = x;
                    } else if (!edge && from != Integer.MIN_VALUE) {
                        out = n + 4 > out.length ? Arrays.copyOf(out, out.length * 2) : out;
                        out[n++] = x0 + from;
                        out[n++] = z0 + z;
                        out[n++] = x0 + x;
                        out[n++] = z0 + z;
                        from = Integer.MIN_VALUE;
                    }
                }
            }
            for (int x = 0; x <= 32; x++) {
                if (x == 32 && cells.regions.containsKey(key((int) (key >> 32) + 1, (int) key))) {
                    break;
                }
                int from = Integer.MIN_VALUE;
                for (int z = 0; z <= 32; z++) {
                    boolean edge = z < 32 && cells.has(x0 + x, z0 + z) != cells.has(x0 + x - 1, z0 + z);
                    if (edge && from == Integer.MIN_VALUE) {
                        from = z;
                    } else if (!edge && from != Integer.MIN_VALUE) {
                        out = n + 4 > out.length ? Arrays.copyOf(out, out.length * 2) : out;
                        out[n++] = x0 + x;
                        out[n++] = z0 + from;
                        out[n++] = x0 + x;
                        out[n++] = z0 + z;
                        from = Integer.MIN_VALUE;
                    }
                }
            }
        }
        for (int i = 0; i < n; i++) {
            out[i] <<= level;
        }
        this.outlines[level] = Arrays.copyOf(out, n);
    }

    /** The same land in cells twice as wide: explored when any of the four is. */
    private ExploredLand halved() {
        Map<Long, long[]> out = new HashMap<>();
        for (Map.Entry<Long, long[]> entry : this.regions.entrySet()) {
            int rx = (int) (entry.getKey() >> 32);
            int rz = (int) (long) entry.getKey();
            long[] into = out.computeIfAbsent(key(rx >> 1, rz >> 1), k -> new long[16]);
            long[] words = entry.getValue();
            for (int w = 0; w < 16; w++) {
                for (long bits = words[w]; bits != 0; bits &= bits - 1) {
                    int i = w * 64 + Long.numberOfTrailingZeros(bits);
                    int x = (rx & 1) * 16 + (i & 31) / 2;
                    int z = (rz & 1) * 16 + (i >> 5) / 2;
                    into[x + z * 32 >> 6] |= 1L << (x + z * 32 & 63);
                }
            }
        }
        return new ExploredLand(out);
    }
}
