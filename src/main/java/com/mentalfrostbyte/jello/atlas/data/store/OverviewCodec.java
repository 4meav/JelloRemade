package com.mentalfrostbyte.jello.atlas.data.store;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;

/**
 * The overview record of Atlas map format 2: a whole region at 1:8 (64×64 cells), shaded as the zoomed-out map shows
 * it, plus each cell's mean surface height. Pure Java.
 *
 * <p>Raw record (before deflate): {@code u8 version = 1}, a 4,096-bit coverage map (512 bytes), the R, G and B planes
 * (4,096 bytes each, 0 where not covered), then {@code i16 base, u8 mode} and the heights: mode 0 = 64×64 u8 MED
 * residuals of (h − base), mode 1 = raw i16 as hi and lo planes.
 */
public final class OverviewCodec {
    public static final int SIZE = 64;
    public static final int CELLS = SIZE * SIZE;
    /** Blocks per overview cell. */
    public static final int SCALE = 8;
    private static final int VERSION = 1;

    private OverviewCodec() {
    }

    /** A decoded overview: ARGB cells (alpha 0 = not covered) and mean heights, both {@code x + z * 64}. */
    public record Overview(int[] argb, short[] height) {
        public static Overview empty() {
            return new Overview(new int[CELLS], new short[CELLS]);
        }

        public boolean isEmpty() {
            for (int p : this.argb) {
                if (p >>> 24 != 0) {
                    return false;
                }
            }
            return true;
        }
    }

    public static byte[] encode(Overview overview) {
        int[] argb = overview.argb();
        short[] height = overview.height();
        ByteBuffer out = ByteBuffer.allocate(1 + CELLS / 8 + CELLS * 3 + 3 + CELLS * 2);
        out.put((byte) VERSION);
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (int i = 0; i < CELLS; i += 8) {
            int bits = 0;
            for (int b = 0; b < 8; b++) {
                if (argb[i + b] >>> 24 != 0) {
                    bits |= 1 << b;
                    min = Math.min(min, height[i + b]);
                    max = Math.max(max, height[i + b]);
                }
            }
            out.put((byte) bits);
        }
        for (int shift = 16; shift >= 0; shift -= 8) {
            for (int p : argb) {
                out.put((byte) (p >>> 24 == 0 ? 0 : p >> shift));
            }
        }
        if (min == Integer.MAX_VALUE) {
            min = max = 0;
        }
        int mode = max - min > 255 ? 1 : 0;
        out.putShort((short) min);
        out.put((byte) mode);
        if (mode == 0) {
            int[] grid = new int[CELLS];
            for (int i = 0; i < CELLS; i++) {
                grid[i] = argb[i] >>> 24 == 0 ? 0 : height[i] - min;
            }
            out.put(RegionCodec.medEncode(grid, SIZE, SIZE));
        } else {
            for (int i = 0; i < CELLS; i++) {
                out.put((byte) (argb[i] >>> 24 == 0 ? 0 : height[i] >> 8));
            }
            for (int i = 0; i < CELLS; i++) {
                out.put((byte) (argb[i] >>> 24 == 0 ? 0 : height[i]));
            }
        }
        return java.util.Arrays.copyOf(out.array(), out.position());
    }

    /** @throws IOException when the record is malformed */
    public static Overview decode(byte[] raw) throws IOException {
        try {
            ByteBuffer in = ByteBuffer.wrap(raw);
            int version = in.get() & 0xFF;
            if (version != VERSION) {
                throw new IOException("overview record version " + version);
            }
            byte[] cover = new byte[CELLS / 8];
            in.get(cover);
            byte[] r = new byte[CELLS];
            byte[] g = new byte[CELLS];
            byte[] b = new byte[CELLS];
            in.get(r);
            in.get(g);
            in.get(b);
            int base = in.getShort();
            int mode = in.get() & 0xFF;
            int[] argb = new int[CELLS];
            short[] height = new short[CELLS];
            int[] grid;
            if (mode == 0) {
                byte[] residual = new byte[CELLS];
                in.get(residual);
                grid = RegionCodec.medDecode(residual, SIZE, SIZE);
                for (int i = 0; i < CELLS; i++) {
                    grid[i] += base;
                }
            } else if (mode == 1) {
                byte[] hi = new byte[CELLS];
                byte[] lo = new byte[CELLS];
                in.get(hi);
                in.get(lo);
                grid = new int[CELLS];
                for (int i = 0; i < CELLS; i++) {
                    grid[i] = (short) (hi[i] << 8 | lo[i] & 0xFF);
                }
            } else {
                throw new IOException("overview height mode " + mode);
            }
            for (int i = 0; i < CELLS; i++) {
                if ((cover[i >> 3] >> (i & 7) & 1) != 0) {
                    argb[i] = 0xFF000000 | (r[i] & 0xFF) << 16 | (g[i] & 0xFF) << 8 | b[i] & 0xFF;
                    height[i] = (short) grid[i];
                }
            }
            return new Overview(argb, height);
        } catch (BufferUnderflowException e) {
            throw new IOException("overview record is cut short", e);
        }
    }

    public static int maxBytes() {
        return 1 + CELLS / 8 + CELLS * 3 + 3 + CELLS * 2;
    }
}
