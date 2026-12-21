package com.mentalfrostbyte.compat.gl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * glTexImage2D's client-side unpack (format, unpack alignment, row length and skips) into tightly packed RGBA8, as
 * {@link GlState} stores texture pixels. Pure; moved out of {@code GlState} so it can be tested (b5-perf-startup).
 */
final class RgbaUnpack {
    private RgbaUnpack() {
    }

    static ByteBuffer toRgba8(int width, int height, int format, ByteBuffer pixels, int unpackRowLength,
                              int unpackAlignment, int unpackSkipRows, int unpackSkipPixels) {
        return toRgba8(width, height, format, pixels, unpackRowLength, unpackAlignment, unpackSkipRows, unpackSkipPixels,
                true);
    }

    /** {@code bulk} false: always the per-pixel loop (tests compare the two). */
    static ByteBuffer toRgba8(int width, int height, int format, ByteBuffer pixels, int unpackRowLength,
                              int unpackAlignment, int unpackSkipRows, int unpackSkipPixels, boolean bulk) {
        int components = switch (format) {
            case GL11.GL_RGBA, GlState.GL12_BGRA -> 4;
            case GL11.GL_RGB, GlState.GL12_BGR -> 3;
            case GL11.GL_LUMINANCE_ALPHA -> 2;
            default -> 1;
        };
        int rowPixels = unpackRowLength > 0 ? unpackRowLength : width;
        int rowBytes = rowPixels * components;
        int align = Math.max(1, unpackAlignment);
        int stride = (rowBytes + align - 1) / align * align;
        ByteBuffer out = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder());
        int base = pixels.position() + unpackSkipRows * stride + unpackSkipPixels * components;
        if (bulk && format == GL11.GL_RGBA && stride == width * 4 && base >= 0
                && base + (long) height * stride <= pixels.limit()) {
            // Tightly packed RGBA, all inside the buffer: the loop below would copy it byte for byte (b5-perf-startup)
            out.put(pixels.slice(base, width * height * 4));
            out.flip();
            return out;
        }

        for (int row = 0; row < height; row++) {
            int rowStart = base + row * stride;
            for (int col = 0; col < width; col++) {
                int p = rowStart + col * components;
                int r, g, b, a;
                if (p + components > pixels.limit()) {
                    r = g = b = 0;
                    a = 0;
                } else {
                    switch (format) {
                        case GL11.GL_RGBA -> {
                            r = pixels.get(p) & 0xFF;
                            g = pixels.get(p + 1) & 0xFF;
                            b = pixels.get(p + 2) & 0xFF;
                            a = pixels.get(p + 3) & 0xFF;
                        }
                        case GlState.GL12_BGRA -> {
                            b = pixels.get(p) & 0xFF;
                            g = pixels.get(p + 1) & 0xFF;
                            r = pixels.get(p + 2) & 0xFF;
                            a = pixels.get(p + 3) & 0xFF;
                        }
                        case GL11.GL_RGB -> {
                            r = pixels.get(p) & 0xFF;
                            g = pixels.get(p + 1) & 0xFF;
                            b = pixels.get(p + 2) & 0xFF;
                            a = 255;
                        }
                        case GlState.GL12_BGR -> {
                            b = pixels.get(p) & 0xFF;
                            g = pixels.get(p + 1) & 0xFF;
                            r = pixels.get(p + 2) & 0xFF;
                            a = 255;
                        }
                        case GL11.GL_LUMINANCE_ALPHA -> {
                            r = g = b = pixels.get(p) & 0xFF;
                            a = pixels.get(p + 1) & 0xFF;
                        }
                        case GL11.GL_ALPHA -> {
                            r = g = b = 255;
                            a = pixels.get(p) & 0xFF;
                        }
                        default -> {
                            r = g = b = pixels.get(p) & 0xFF;
                            a = 255;
                        }
                    }
                }

                out.put((byte) r).put((byte) g).put((byte) b).put((byte) a);
            }
        }

        out.flip();
        return out;
    }
}
