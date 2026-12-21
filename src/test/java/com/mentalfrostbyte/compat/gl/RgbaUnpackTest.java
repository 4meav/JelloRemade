package com.mentalfrostbyte.compat.gl;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** b5-perf-startup: the bulk copy for tightly packed RGBA gives the same bytes as the per-pixel unpack. */
class RgbaUnpackTest {
    @Test
    void bulkCopyMatchesThePerPixelUnpack() {
        Random random = new Random(42);
        int[][] sizes = {{1, 1}, {3, 5}, {16, 16}, {1024, 64}, {7, 9}};
        int[] formats = {GL11.GL_RGBA, GlState.GL12_BGRA, GL11.GL_RGB, GL11.GL_ALPHA};
        for (int[] size : sizes) {
            int w = size[0];
            int h = size[1];
            for (int format : formats) {
                for (int rowLength : new int[]{0, w + 3}) {
                    for (int alignment : new int[]{1, 4, 8}) {
                        for (int skip : new int[]{0, 1}) {
                            for (int extra : new int[]{0, -5, 64}) { // short buffers read as zeros past the end
                                int bytes = Math.max(0, (rowLength > 0 ? rowLength : w) * 4 * (h + skip) + 16 + extra);
                                ByteBuffer pixels = ByteBuffer.allocateDirect(bytes);
                                for (int i = 0; i < bytes; i++) {
                                    pixels.put((byte) random.nextInt());
                                }
                                pixels.flip();
                                pixels.position(Math.min(bytes, 2 * skip));
                                ByteBuffer fast = RgbaUnpack.toRgba8(w, h, format, pixels, rowLength, alignment, skip, skip, true);
                                ByteBuffer slow = RgbaUnpack.toRgba8(w, h, format, pixels, rowLength, alignment, skip, skip, false);
                                assertEquals(slow, fast, w + "x" + h + " format " + format + " rowLength " + rowLength
                                        + " alignment " + alignment + " skip " + skip + " extra " + extra);
                                assertEquals(w * h * 4, fast.remaining());
                            }
                        }
                    }
                }
            }
        }
    }
}
