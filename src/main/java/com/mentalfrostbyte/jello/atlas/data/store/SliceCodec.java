package com.mentalfrostbyte.jello.atlas.data.store;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;

/**
 * The slice (cave) record of Atlas map format 2: the underground masks of one 8×8-chunk tile. Pure Java.
 *
 * <p>Raw record (before deflate): {@code u8 version = 1}, {@code u64 slicePresence}, then for each chunk with slices,
 * in tile order, 8 sections of 16 layers (Y −64..63), each one tag:
 * <ul>
 *   <li>{@code 0x80 | code}: the whole section is one code (0 rock, 1 air, 2 fluid, 3 built);</li>
 *   <li>{@code 0x00}: 1,024 bytes follow, 4,096 voxels (layer-major, then column) at 2 bits, low bits first;</li>
 *   <li>{@code 0x40}: 1,536 bytes follow, the three raw masks of the section (air, fluid, built; 16 layers × 4 longs
 *   each), for the rare section whose masks overlap, so the record is lossless for any input.</li>
 * </ul>
 */
public final class SliceCodec {
    private static final int VERSION = 1;
    private static final int SECTIONS = ChunkData.SLICE_LAYERS / 16;
    private static final int WORDS = 4;
    private static final int MASK_LONGS = ChunkData.SLICE_LAYERS * WORDS;
    /** A whole tile's record at most, and per thread the buffer {@link #encode} writes it into before copying it out. */
    private static final int MAX_RECORD = 9 + 64 * SECTIONS * (1 + 1536);
    private static final ThreadLocal<ByteBuffer> OUT = ThreadLocal.withInitial(() -> ByteBuffer.allocate(0));
    private static final int TAG_PACKED = 0x00;
    private static final int TAG_RAW = 0x40;
    private static final int TAG_UNIFORM = 0x80;
    /** 8 bits spread to the even bits of 16. */
    private static final int[] SPREAD = new int[256];

    static {
        for (int v = 0; v < 256; v++) {
            int s = 0;
            for (int b = 0; b < 8; b++) {
                s |= (v >> b & 1) << (b * 2);
            }
            SPREAD[v] = s;
        }
    }

    private SliceCodec() {
    }

    /** Which chunks of {@code masks} (64 entries, null = no slices) have slices. */
    public static long presence(long[][] masks) {
        long bits = 0;
        for (int i = 0; i < masks.length; i++) {
            if (masks[i] != null) {
                bits |= 1L << i;
            }
        }
        return bits;
    }

    /** The raw slice record of a tile from each chunk's unpacked masks ({@link ChunkData#unpackSlices} form). */
    public static byte[] encode(long[][] masks) {
        long presence = presence(masks);
        int size = 9 + Long.bitCount(presence) * SECTIONS * (1 + 1536);
        ByteBuffer out = OUT.get();
        if (out.capacity() < size) { // the largest record (64 chunks) is made once per thread
            out = ByteBuffer.allocate(Math.max(size, MAX_RECORD));
            OUT.set(out);
        }
        out.clear();
        out.put((byte) VERSION);
        out.putLong(presence);
        for (long[] m : masks) {
            if (m == null) {
                continue;
            }
            for (int s = 0; s < SECTIONS; s++) {
                encodeSection(out, m, s);
            }
        }
        return java.util.Arrays.copyOf(out.array(), out.position());
    }

    private static void encodeSection(ByteBuffer out, long[] m, int s) {
        int first = s * 16 * WORDS;
        int last = first + 16 * WORDS;
        boolean overlap = false;
        boolean uniform = true;
        long lo0 = 0;
        long hi0 = 0;
        for (int w = first; w < last; w++) {
            long air = m[w];
            long fluid = m[MASK_LONGS + w];
            long built = m[2 * MASK_LONGS + w];
            if ((air & fluid | air & built | fluid & built) != 0) {
                overlap = true;
                break;
            }
            long lo = air | built;
            long hi = fluid | built;
            if (w == first) {
                lo0 = lo;
                hi0 = hi;
                uniform = (lo == 0 || lo == -1L) && (hi == 0 || hi == -1L);
            } else if (lo != lo0 || hi != hi0) {
                uniform = false;
            }
        }
        if (overlap) {
            out.put((byte) TAG_RAW);
            for (int which = 0; which < 3; which++) {
                for (int w = first; w < last; w++) {
                    out.putLong(m[which * MASK_LONGS + w]);
                }
            }
            return;
        }
        if (uniform) {
            out.put((byte) (TAG_UNIFORM | (lo0 != 0 ? 1 : 0) | (hi0 != 0 ? 2 : 0)));
            return;
        }
        out.put((byte) TAG_PACKED);
        for (int w = first; w < last; w++) {
            long lo = m[w] | m[2 * MASK_LONGS + w];
            long hi = m[MASK_LONGS + w] | m[2 * MASK_LONGS + w];
            for (int b = 0; b < 8; b++) {
                int v = SPREAD[(int) (lo >>> b * 8) & 0xFF] | SPREAD[(int) (hi >>> b * 8) & 0xFF] << 1;
                out.put((byte) v);
                out.put((byte) (v >>> 8));
            }
        }
    }

    /**
     * Decodes a raw slice record into 64 entries of unpacked masks (null where a chunk has no slices).
     *
     * @throws IOException when the record is malformed
     */
    public static long[][] decode(byte[] raw) throws IOException {
        try {
            ByteBuffer in = ByteBuffer.wrap(raw);
            int version = in.get() & 0xFF;
            if (version != VERSION) {
                throw new IOException("slice record version " + version);
            }
            long presence = in.getLong();
            long[][] out = new long[RegionCodec.CHUNKS_PER_TILE][];
            for (int i = 0; i < RegionCodec.CHUNKS_PER_TILE; i++) {
                if ((presence >>> i & 1L) == 0L) {
                    continue;
                }
                long[] m = ChunkData.newMasks();
                for (int s = 0; s < SECTIONS; s++) {
                    decodeSection(in, m, s);
                }
                out[i] = m;
            }
            return out;
        } catch (BufferUnderflowException e) {
            throw new IOException("slice record is cut short", e);
        }
    }

    /** The slice presence bits of a raw slice record, without decoding it. */
    public static long presence(byte[] raw) throws IOException {
        if (raw.length < 9) {
            throw new IOException("slice record is cut short");
        }
        return ByteBuffer.wrap(raw, 1, 8).getLong();
    }

    private static void decodeSection(ByteBuffer in, long[] m, int s) throws IOException {
        int first = s * 16 * WORDS;
        int last = first + 16 * WORDS;
        int tag = in.get() & 0xFF;
        if ((tag & TAG_UNIFORM) != 0) {
            if ((tag & 0x7C) != 0) {
                throw new IOException("slice tag " + tag);
            }
            int code = tag & 3;
            long[] parts = codeMasks(code);
            for (int w = first; w < last; w++) {
                m[w] = parts[0];
                m[MASK_LONGS + w] = parts[1];
                m[2 * MASK_LONGS + w] = parts[2];
            }
        } else if (tag == TAG_RAW) {
            for (int which = 0; which < 3; which++) {
                for (int w = first; w < last; w++) {
                    m[which * MASK_LONGS + w] = in.getLong();
                }
            }
        } else if (tag == TAG_PACKED) {
            for (int w = first; w < last; w++) {
                long lo = 0;
                long hi = 0;
                for (int b = 0; b < 8; b++) {
                    int v = in.get() & 0xFF | (in.get() & 0xFF) << 8;
                    lo |= (long) compact(v) << b * 8;
                    hi |= (long) compact(v >>> 1) << b * 8;
                }
                m[w] = lo & ~hi;
                m[MASK_LONGS + w] = hi & ~lo;
                m[2 * MASK_LONGS + w] = lo & hi;
            }
        } else {
            throw new IOException("slice tag " + tag);
        }
    }

    /** {air, fluid, built} words of a whole-word code. */
    private static long[] codeMasks(int code) {
        return switch (code) {
            case 1 -> new long[] {-1L, 0, 0};
            case 2 -> new long[] {0, -1L, 0};
            case 3 -> new long[] {0, 0, -1L};
            default -> new long[] {0, 0, 0};
        };
    }

    /** The even bits of 16 gathered into 8. */
    private static int compact(int v) {
        v &= 0x5555;
        v = (v | v >>> 1) & 0x3333;
        v = (v | v >>> 2) & 0x0F0F;
        v = (v | v >>> 4) & 0x00FF;
        return v;
    }

    /** The largest raw slice record: an upper bound for inflating one. */
    public static int maxBytes() {
        return 9 + RegionCodec.CHUNKS_PER_TILE * SECTIONS * (1 + 1536);
    }
}
