package com.mentalfrostbyte.jello.atlas.data;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Everything Jello Atlas keeps about one chunk. Columns are indexed {@code x + z * 16}. Instances are not changed after
 * they are stored, so raster and path threads may read them without locks.
 */
public final class ChunkData {
    public static final int COLUMNS = 256;
    /** Lowest and highest (inclusive) Y of the slice masks. */
    public static final int SLICE_MIN_Y = -64;
    public static final int SLICE_MAX_Y = 63;
    public static final int SLICE_LAYERS = SLICE_MAX_Y - SLICE_MIN_Y + 1;
    /** Longs per layer of a mask (256 bits). */
    private static final int WORDS = 4;

    /** Column flags. */
    public static final int WATER = 1;
    public static final int LAVA = 2;
    public static final int FOLIAGE = 4;
    public static final int BUILT = 8;
    public static final int SNOW = 16;
    public static final int PATH = 32;

    /** Surface build kinds counted for timeline features. */
    public static final int KIND_FARM = 0;
    public static final int KIND_WOOD = 1;
    public static final int KIND_STONE = 2;
    public static final int KIND_PATH = 3;
    public static final int KIND_PEN = 4;
    public static final int KIND_SMITHY = 5;
    public static final int KIND_STORAGE = 6;
    public static final int KIND_TOWER = 7;
    public static final int KINDS = 8;

    /** Surface height (Y of the top block) of each column. */
    public final short[] height = new short[COLUMNS];
    /** 0xRRGGBB of the top block, with biome tint. */
    public final int[] color = new int[COLUMNS];
    /** Water depth in blocks, 0 when dry. */
    public final byte[] depth = new byte[COLUMNS];
    /** Block light above the surface, 0..15. */
    public final byte[] light = new byte[COLUMNS];
    public final byte[] flags = new byte[COLUMNS];
    /** Index into the store's biome table, one per 4x4 columns ({@code (x >> 2) + (z >> 2) * 4}). */
    public final short[] biome = new short[16];

    /** Counts of each build kind on the surface, and the sum of their column offsets for a centroid. */
    public final short[] kindCount = new short[KINDS];
    public final short[] kindX = new short[KINDS];
    public final short[] kindZ = new short[KINDS];

    /** Deflated slice masks (air, fluid, built), or null when this dimension does not keep them. */
    private final byte[] slices;

    public ChunkData(byte[] slices) {
        this.slices = slices;
    }

    public boolean hasSlices() {
        return this.slices != null;
    }

    /** True when the two chunks would draw the same. */
    public boolean sameAs(ChunkData other) {
        return java.util.Arrays.equals(this.height, other.height) && java.util.Arrays.equals(this.color, other.color)
                && java.util.Arrays.equals(this.depth, other.depth) && java.util.Arrays.equals(this.light, other.light)
                && java.util.Arrays.equals(this.flags, other.flags) && java.util.Arrays.equals(this.biome, other.biome)
                && java.util.Arrays.equals(this.slices, other.slices);
    }

    /** The decompressed slice masks: air at {@code [0 ..)}, fluid and built after it. Null when not kept. */
    public long[] unpackSlices() {
        if (this.slices == null) {
            return null;
        }
        byte[] raw = new byte[SLICE_LAYERS * WORDS * 3 * Long.BYTES];
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(this.slices);
            int off = 0;
            while (off < raw.length && !inflater.finished()) {
                int n = inflater.inflate(raw, off, raw.length - off);
                if (n == 0) {
                    break;
                }
                off += n;
            }
        } catch (DataFormatException e) {
            return null;
        } finally {
            inflater.end();
        }
        long[] out = new long[SLICE_LAYERS * WORDS * 3];
        java.nio.ByteBuffer.wrap(raw).asLongBuffer().get(out);
        return out;
    }

    /** Whether {@code column} is set in mask {@code which} (0 air, 1 fluid, 2 built) of layer {@code y}. */
    public static boolean sliceBit(long[] masks, int which, int y, int column) {
        int layer = y - SLICE_MIN_Y;
        if (layer < 0 || layer >= SLICE_LAYERS) {
            return which == 0 && y > SLICE_MAX_Y;
        }
        return (masks[(which * SLICE_LAYERS + layer) * WORDS + (column >>> 6)] >>> (column & 63) & 1L) != 0L;
    }

    /** Builder side of {@link #sliceBit}. */
    public static void setSliceBit(long[] masks, int which, int y, int column) {
        int layer = y - SLICE_MIN_Y;
        masks[(which * SLICE_LAYERS + layer) * WORDS + (column >>> 6)] |= 1L << (column & 63);
    }

    public static long[] newMasks() {
        return new long[SLICE_LAYERS * WORDS * 3];
    }

    public static byte[] packSlices(long[] masks) {
        byte[] raw = new byte[masks.length * Long.BYTES];
        java.nio.ByteBuffer.wrap(raw).asLongBuffer().put(masks);
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        try {
            deflater.setInput(raw);
            deflater.finish();
            byte[] buf = new byte[raw.length + 64];
            int off = 0;
            while (!deflater.finished() && off < buf.length) {
                off += deflater.deflate(buf, off, buf.length - off);
            }
            return java.util.Arrays.copyOf(buf, off);
        } finally {
            deflater.end();
        }
    }

    void write(DataOutputStream out) throws IOException {
        for (short v : this.height) {
            out.writeShort(v);
        }
        for (int v : this.color) {
            out.writeByte(v >> 16);
            out.writeByte(v >> 8);
            out.writeByte(v);
        }
        out.write(this.depth);
        out.write(this.light);
        out.write(this.flags);
        for (short v : this.biome) {
            out.writeShort(v);
        }
        for (int i = 0; i < KINDS; i++) {
            out.writeShort(this.kindCount[i]);
            out.writeShort(this.kindX[i]);
            out.writeShort(this.kindZ[i]);
        }
        out.writeInt(this.slices == null ? -1 : this.slices.length);
        if (this.slices != null) {
            out.write(this.slices);
        }
    }

    static ChunkData read(DataInputStream in) throws IOException {
        short[] height = new short[COLUMNS];
        for (int i = 0; i < COLUMNS; i++) {
            height[i] = in.readShort();
        }
        int[] color = new int[COLUMNS];
        for (int i = 0; i < COLUMNS; i++) {
            color[i] = in.readUnsignedByte() << 16 | in.readUnsignedByte() << 8 | in.readUnsignedByte();
        }
        byte[] depth = in.readNBytes(COLUMNS);
        byte[] light = in.readNBytes(COLUMNS);
        byte[] flags = in.readNBytes(COLUMNS);
        short[] biome = new short[16];
        for (int i = 0; i < 16; i++) {
            biome[i] = in.readShort();
        }
        short[] count = new short[KINDS];
        short[] sumX = new short[KINDS];
        short[] sumZ = new short[KINDS];
        for (int i = 0; i < KINDS; i++) {
            count[i] = in.readShort();
            sumX[i] = in.readShort();
            sumZ[i] = in.readShort();
        }
        int length = in.readInt();
        byte[] slices = length < 0 ? null : in.readNBytes(length);
        ChunkData data = new ChunkData(slices);
        System.arraycopy(height, 0, data.height, 0, COLUMNS);
        System.arraycopy(color, 0, data.color, 0, COLUMNS);
        System.arraycopy(depth, 0, data.depth, 0, COLUMNS);
        System.arraycopy(light, 0, data.light, 0, COLUMNS);
        System.arraycopy(flags, 0, data.flags, 0, COLUMNS);
        System.arraycopy(biome, 0, data.biome, 0, 16);
        System.arraycopy(count, 0, data.kindCount, 0, KINDS);
        System.arraycopy(sumX, 0, data.kindX, 0, KINDS);
        System.arraycopy(sumZ, 0, data.kindZ, 0, KINDS);
        return data;
    }
}
