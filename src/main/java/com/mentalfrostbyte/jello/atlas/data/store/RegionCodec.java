package com.mentalfrostbyte.jello.atlas.data.store;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.BufferUnderflowException;
import java.util.function.IntUnaryOperator;
import java.util.zip.CRC32C;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * The surface record of Atlas map format 2: one 8×8-chunk tile (one 128×128 level-0 map tile), and the byte helpers
 * the other records share. Pure Java, no game classes; safe on any thread.
 *
 * <p>Raw record (before deflate), big-endian:
 * <pre>
 *   u8  version = 1           u8 flags (1 = u16 colour index, 2 = u16 biome)
 *   u64 presence              one bit per chunk of the tile, chunk = cx + cz * 8
 *   u16 K, K x (u8 r, u8 g, u8 b, u8 flags)        palette of (colour, flags)
 *   i16 base, u8 mode         height: mode 0 = 128x128 u8 MED residuals of (h - base); mode 1 = raw i16 (hi, lo planes)
 *   colour index plane        128x128 u8 (or hi, lo planes): index + 1, 0 = unexplored
 *   depth plane, light plane  128x128 u8 each
 *   biome grid                32x32 u8 (or hi, lo planes): index into the region's biome table
 *   kinds                     24 fields x present chunks x i16, field-major
 * </pre>
 * Planes are indexed {@code x + z * 128} in tile blocks; unexplored columns are 0 so deflate removes them.
 */
public final class RegionCodec {
    /** Chunks along one side of a tile, and tiles along one side of a region. */
    public static final int TILE_CHUNKS = 8;
    public static final int TILES_ACROSS = 4;
    public static final int TILES = TILES_ACROSS * TILES_ACROSS;
    public static final int TILE_BLOCKS = TILE_CHUNKS * 16;
    public static final int CHUNKS_PER_TILE = TILE_CHUNKS * TILE_CHUNKS;
    /** Record codecs: 0 stored, 1 zlib (Deflater). Other values are reserved. */
    public static final int CODEC_STORED = 0;
    public static final int CODEC_DEFLATE = 1;
    public static final int LEVEL = 6;

    private static final int VERSION = 1;
    private static final int PLANE = TILE_BLOCKS * TILE_BLOCKS;
    private static final int BIOME_ACROSS = TILE_CHUNKS * 4;
    private static final int KIND_FIELDS = ChunkData.KINDS * 3;

    private RegionCodec() {
    }

    // ------------------------------------------------------------------------------------------------ tile geometry

    /** The tile (0..15) of a chunk index within its region ({@code x + z * 32}). */
    public static int tileOf(int regionChunk) {
        return ((regionChunk & 31) >> 3) + ((regionChunk >> 5) >> 3) * TILES_ACROSS;
    }

    /** The chunk index within its tile ({@code cx + cz * 8}) of a chunk index within its region. */
    public static int inTile(int regionChunk) {
        return (regionChunk & 7) + ((regionChunk >> 5) & 7) * TILE_CHUNKS;
    }

    /** The chunk index within the region of chunk {@code inTile} of tile {@code tile}. */
    public static int regionChunk(int tile, int inTile) {
        int x = (tile % TILES_ACROSS) * TILE_CHUNKS + (inTile & 7);
        int z = (tile / TILES_ACROSS) * TILE_CHUNKS + (inTile >> 3);
        return x + z * 32;
    }

    // ------------------------------------------------------------------------------------------------ surface

    /**
     * The raw surface record of a tile. {@code chunks} has 64 entries (null = unexplored); {@code biomeToLocal} maps a
     * chunk's biome id to its index in the region's biome table. Slices are ignored here.
     */
    public static byte[] encodeSurface(ChunkData[] chunks, IntUnaryOperator biomeToLocal) {
        long presence = 0;
        int count = 0;
        for (int i = 0; i < CHUNKS_PER_TILE; i++) {
            if (chunks[i] != null) {
                presence |= 1L << i;
                count++;
            }
        }
        // palette of (colour, flags), in scan order
        it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap palette = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();
        palette.defaultReturnValue(-1);
        int[] paletteKeys = new int[64];
        int[] index = new int[PLANE];
        int[] heights = new int[PLANE];
        byte[] depth = new byte[PLANE];
        byte[] light = new byte[PLANE];
        int[] biomes = new int[BIOME_ACROSS * BIOME_ACROSS];
        int minH = Integer.MAX_VALUE;
        int maxH = Integer.MIN_VALUE;
        int maxBiome = 0;
        for (int i = 0; i < CHUNKS_PER_TILE; i++) {
            ChunkData c = chunks[i];
            if (c == null) {
                continue;
            }
            int bx0 = (i & 7) * 16;
            int bz0 = (i >> 3) * 16;
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    int column = x + z * 16;
                    int p = bx0 + x + (bz0 + z) * TILE_BLOCKS;
                    int key = (c.color[column] & 0xFFFFFF) << 8 | c.flags[column] & 0xFF;
                    int id = palette.get(key);
                    if (id < 0) {
                        id = palette.size();
                        palette.put(key, id);
                        if (id == paletteKeys.length) {
                            paletteKeys = java.util.Arrays.copyOf(paletteKeys, id * 2);
                        }
                        paletteKeys[id] = key;
                    }
                    index[p] = id + 1;
                    int h = c.height[column];
                    heights[p] = h;
                    minH = Math.min(minH, h);
                    maxH = Math.max(maxH, h);
                    depth[p] = c.depth[column];
                    light[p] = c.light[column];
                }
            }
            for (int b = 0; b < 16; b++) {
                int local = biomeToLocal.applyAsInt(c.biome[b]);
                biomes[(i & 7) * 4 + (b & 3) + ((i >> 3) * 4 + (b >> 2)) * BIOME_ACROSS] = local;
                maxBiome = Math.max(maxBiome, local);
            }
        }
        int k = palette.size();
        boolean wideIndex = k > 255;
        boolean wideBiome = maxBiome > 255;
        if (count == 0) {
            minH = maxH = 0;
        }
        int mode = maxH - minH > 255 ? 1 : 0;
        int base = minH;

        ByteBuffer out = ByteBuffer.allocate(2 + 8 + 2 + k * 4 + 3 + PLANE * 2 + PLANE * 2 + PLANE * 2
                + BIOME_ACROSS * BIOME_ACROSS * 2 + count * KIND_FIELDS * 2);
        out.put((byte) VERSION);
        out.put((byte) ((wideIndex ? 1 : 0) | (wideBiome ? 2 : 0)));
        out.putLong(presence);
        out.putShort((short) k);
        for (int i = 0; i < k; i++) {
            out.putInt(paletteKeys[i]);
        }
        out.putShort((short) base);
        out.put((byte) mode);
        if (mode == 0) {
            int[] grid = new int[PLANE];
            for (int p = 0; p < PLANE; p++) {
                grid[p] = index[p] == 0 ? 0 : heights[p] - base;
            }
            out.put(medEncode(grid, TILE_BLOCKS, TILE_BLOCKS));
        } else {
            for (int p = 0; p < PLANE; p++) {
                out.put((byte) (index[p] == 0 ? 0 : heights[p] >> 8));
            }
            for (int p = 0; p < PLANE; p++) {
                out.put((byte) (index[p] == 0 ? 0 : heights[p]));
            }
        }
        putPlane(out, index, wideIndex);
        out.put(depth);
        out.put(light);
        putPlane(out, biomes, wideBiome);
        for (int f = 0; f < KIND_FIELDS; f++) {
            for (int i = 0; i < CHUNKS_PER_TILE; i++) {
                ChunkData c = chunks[i];
                if (c != null) {
                    out.putShort(kindField(c, f));
                }
            }
        }
        return java.util.Arrays.copyOf(out.array(), out.position());
    }

    /**
     * Decodes a raw surface record into 64 chunks (null where unexplored), without slices. {@code localToBiome} maps a
     * region biome table index back to the caller's biome id.
     *
     * @throws IOException when the record is malformed
     */
    public static ChunkData[] decodeSurface(byte[] raw, IntUnaryOperator localToBiome) throws IOException {
        try {
            ByteBuffer in = ByteBuffer.wrap(raw);
            int version = in.get() & 0xFF;
            if (version != VERSION) {
                throw new IOException("surface record version " + version);
            }
            int flags = in.get() & 0xFF;
            boolean wideIndex = (flags & 1) != 0;
            boolean wideBiome = (flags & 2) != 0;
            long presence = in.getLong();
            int k = in.getShort() & 0xFFFF;
            int[] palette = new int[k];
            for (int i = 0; i < k; i++) {
                palette[i] = in.getInt();
            }
            int base = in.getShort();
            int mode = in.get() & 0xFF;
            int[] heights;
            if (mode == 0) {
                byte[] residual = new byte[PLANE];
                in.get(residual);
                heights = medDecode(residual, TILE_BLOCKS, TILE_BLOCKS);
                for (int p = 0; p < PLANE; p++) {
                    heights[p] += base;
                }
            } else if (mode == 1) {
                byte[] hi = new byte[PLANE];
                byte[] lo = new byte[PLANE];
                in.get(hi);
                in.get(lo);
                heights = new int[PLANE];
                for (int p = 0; p < PLANE; p++) {
                    heights[p] = (short) (hi[p] << 8 | lo[p] & 0xFF);
                }
            } else {
                throw new IOException("height mode " + mode);
            }
            int[] index = getPlane(in, PLANE, wideIndex);
            byte[] depth = new byte[PLANE];
            byte[] light = new byte[PLANE];
            in.get(depth);
            in.get(light);
            int[] biomes = getPlane(in, BIOME_ACROSS * BIOME_ACROSS, wideBiome);

            ChunkData[] chunks = new ChunkData[CHUNKS_PER_TILE];
            for (int i = 0; i < CHUNKS_PER_TILE; i++) {
                if ((presence >>> i & 1L) == 0L) {
                    continue;
                }
                ChunkData c = new ChunkData(null);
                int bx0 = (i & 7) * 16;
                int bz0 = (i >> 3) * 16;
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        int column = x + z * 16;
                        int p = bx0 + x + (bz0 + z) * TILE_BLOCKS;
                        int id = index[p] - 1;
                        if (id < 0 || id >= k) {
                            throw new IOException("colour index " + id + " of " + k);
                        }
                        c.color[column] = palette[id] >>> 8;
                        c.flags[column] = (byte) palette[id];
                        c.height[column] = (short) heights[p];
                        c.depth[column] = depth[p];
                        c.light[column] = light[p];
                    }
                }
                for (int b = 0; b < 16; b++) {
                    c.biome[b] = (short) localToBiome.applyAsInt(
                            biomes[(i & 7) * 4 + (b & 3) + ((i >> 3) * 4 + (b >> 2)) * BIOME_ACROSS]);
                }
                chunks[i] = c;
            }
            for (int f = 0; f < KIND_FIELDS; f++) {
                for (int i = 0; i < CHUNKS_PER_TILE; i++) {
                    if (chunks[i] != null) {
                        setKindField(chunks[i], f, in.getShort());
                    }
                }
            }
            return chunks;
        } catch (BufferUnderflowException | IndexOutOfBoundsException e) {
            throw new IOException("surface record is cut short", e);
        }
    }

    /** The presence bits of a raw surface record, without decoding it. */
    public static long surfacePresence(byte[] raw) throws IOException {
        if (raw.length < 10) {
            throw new IOException("surface record is cut short");
        }
        return ByteBuffer.wrap(raw, 2, 8).getLong();
    }

    private static short kindField(ChunkData c, int f) {
        int kind = f / 3;
        return switch (f % 3) {
            case 0 -> c.kindCount[kind];
            case 1 -> c.kindX[kind];
            default -> c.kindZ[kind];
        };
    }

    private static void setKindField(ChunkData c, int f, short v) {
        int kind = f / 3;
        switch (f % 3) {
            case 0 -> c.kindCount[kind] = v;
            case 1 -> c.kindX[kind] = v;
            default -> c.kindZ[kind] = v;
        }
    }

    private static void putPlane(ByteBuffer out, int[] values, boolean wide) {
        if (wide) {
            for (int v : values) {
                out.put((byte) (v >> 8));
            }
        }
        for (int v : values) {
            out.put((byte) v);
        }
    }

    private static int[] getPlane(ByteBuffer in, int n, boolean wide) {
        int[] out = new int[n];
        if (wide) {
            for (int i = 0; i < n; i++) {
                out[i] = (in.get() & 0xFF) << 8;
            }
        }
        for (int i = 0; i < n; i++) {
            out[i] |= in.get() & 0xFF;
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ MED predictor

    /** LOCO-I median edge predictor residuals (mod 256) of a {@code w × h} grid of values. */
    static byte[] medEncode(int[] grid, int w, int h) {
        byte[] out = new byte[w * h];
        for (int z = 0; z < h; z++) {
            for (int x = 0; x < w; x++) {
                int p = x + z * w;
                out[p] = (byte) (grid[p] - predict(grid, p, x, z, w));
            }
        }
        return out;
    }

    /** Inverse of {@link #medEncode}: values come back mod 256 (0..255). */
    static int[] medDecode(byte[] residual, int w, int h) {
        int[] grid = new int[w * h];
        for (int z = 0; z < h; z++) {
            for (int x = 0; x < w; x++) {
                int p = x + z * w;
                grid[p] = (predict(grid, p, x, z, w) + residual[p]) & 0xFF;
            }
        }
        return grid;
    }

    private static int predict(int[] g, int p, int x, int z, int w) {
        int west = x > 0 ? g[p - 1] : 0;
        int north = z > 0 ? g[p - w] : 0;
        int northWest = x > 0 && z > 0 ? g[p - w - 1] : 0;
        int max = Math.max(west, north);
        int min = Math.min(west, north);
        return northWest >= max ? min : northWest <= min ? max : west + north - northWest;
    }

    // ------------------------------------------------------------------------------------------------ bytes

    public static int crc(byte[] data) {
        CRC32C crc = new CRC32C();
        crc.update(data, 0, data.length);
        return (int) crc.getValue();
    }

    public static int crc(byte[] data, int off, int len) {
        CRC32C crc = new CRC32C();
        crc.update(data, off, len);
        return (int) crc.getValue();
    }

    public static byte[] deflate(byte[] raw, int level) {
        Deflater deflater = new Deflater(level);
        try {
            deflater.setInput(raw);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, raw.length / 4));
            byte[] buf = new byte[32768];
            while (!deflater.finished()) {
                out.write(buf, 0, deflater.deflate(buf));
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    /** Inflates a whole zlib stream; at most {@code max} bytes come out. */
    public static byte[] inflate(byte[] data, int max) throws IOException {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data);
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(max, Math.max(1024, data.length * 6)));
            byte[] buf = new byte[32768];
            while (!inflater.finished()) {
                int n = inflater.inflate(buf);
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    throw new IOException("compressed record is cut short");
                }
                out.write(buf, 0, n);
                if (out.size() > max) {
                    throw new IOException("record is larger than " + max + " bytes");
                }
            }
            return out.toByteArray();
        } catch (DataFormatException e) {
            throw new IOException("bad compressed record", e);
        } finally {
            inflater.end();
        }
    }

    /** Stored bytes back to the raw record, by codec. */
    public static byte[] unpack(byte[] stored, int codec, int max) throws IOException {
        return switch (codec) {
            case CODEC_STORED -> stored;
            case CODEC_DEFLATE -> inflate(stored, max);
            default -> throw new IOException("unknown record codec " + codec);
        };
    }

    /** The largest raw surface record: an upper bound for inflating one. */
    public static int maxSurfaceBytes() {
        return 2 + 8 + 2 + 65536 * 4 + 3 + PLANE * 2 * 3 + BIOME_ACROSS * BIOME_ACROSS * 2 + CHUNKS_PER_TILE * KIND_FIELDS * 2;
    }
}
