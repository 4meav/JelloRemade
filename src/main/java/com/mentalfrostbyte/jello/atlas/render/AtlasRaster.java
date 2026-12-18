package com.mentalfrostbyte.jello.atlas.render;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.ChunkSource;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;

/**
 * Turns stored chunks into map pixels, one pixel a block (plus {@link #upscale} for sharper textures). Safe on any
 * thread; unexplored columns come out transparent.
 */
public final class AtlasRaster {
    /** What a map image shows. */
    public enum Mode {
        /** The surface (or the Nether floor) as on the Atlas. */
        SURFACE,
        /** A horizontal slice at {@code sliceY}. */
        SLICE,
        /** Block light, darker is darker. */
        LIGHT
    }

    public record Request(String dimension, Mode mode, int sliceY) {
        public static Request surface(String dimension) {
            return new Request(dimension, Mode.SURFACE, 0);
        }
    }

    private static final int CAVE = 0xA9C9E6;
    private static final int CAVE_EDGE = 0xE6F2FF;
    private static final int ROCK = 0x1C2739;
    private static final int TUNNEL = 0xD9A85C;
    private static final int SLICE_WATER = 0x3F82D8;
    private static final int SLICE_LAVA = 0xE4701F;

    private AtlasRaster() {
    }

    /** {@code width × height} blocks starting at world ({@code x0}, {@code z0}) as ARGB, row by row. */
    public static int[] blocks(ChunkSource store, Request request, int x0, int z0, int width, int height) {
        int[] out = new int[width * height];
        // one block of margin to the north and west for the shading
        int mw = width + 2;
        int mh = height + 2;
        short[] heights = new short[mw * mh];
        boolean[] known = new boolean[mw * mh];
        ChunkData[] chunks = new ChunkData[mw * mh];
        long[][] masks = request.mode() == Mode.SLICE ? new long[mw * mh][] : null;
        java.util.Map<ChunkData, long[]> unpacked = new java.util.IdentityHashMap<>();
        ChunkData chunk = null;
        int chunkX = Integer.MIN_VALUE;
        int chunkZ = Integer.MIN_VALUE;
        for (int x = 0; x < mw; x++) {
            int wx = x0 + x - 1;
            for (int z = 0; z < mh; z++) {
                int wz = z0 + z - 1;
                if (wx >> 4 != chunkX || wz >> 4 != chunkZ) {
                    chunkX = wx >> 4;
                    chunkZ = wz >> 4;
                    chunk = store.chunk(request.dimension(), chunkX, chunkZ);
                }
                if (chunk == null) {
                    continue;
                }
                int i = x + z * mw;
                int column = (wx & 15) + (wz & 15) * 16;
                chunks[i] = chunk;
                known[i] = true;
                heights[i] = chunk.height[column];
                if (masks != null) {
                    masks[i] = unpacked.computeIfAbsent(chunk, ChunkData::unpackSlices);
                }
            }
        }
        for (int z = 0; z < height; z++) {
            for (int x = 0; x < width; x++) {
                int i = x + 1 + (z + 1) * mw;
                if (!known[i]) {
                    continue;
                }
                ChunkData data = chunks[i];
                int column = (x0 + x & 15) + (z0 + z & 15) * 16;
                int rgb = switch (request.mode()) {
                    case SURFACE -> surface(data, column, heights, known, i, mw, x0 + x, z0 + z);
                    case SLICE -> masks[i] == null ? surface(data, column, heights, known, i, mw, x0 + x, z0 + z)
                            : slice(data, column, masks, i, mw, request.sliceY(), x0 + x, z0 + z);
                    case LIGHT -> light(data, column, surface(data, column, heights, known, i, mw, x0 + x, z0 + z));
                };
                out[x + z * width] = 0xFF000000 | rgb;
            }
        }
        return out;
    }

    private static final int VANILLA_ICE = 0xA0A0FF;
    private static final int ICE = 0xB4D4F4;

    private static int surface(ChunkData data, int column, short[] heights, boolean[] known, int i, int stride, int wx, int wz) {
        int base = data.color[column];
        if ((base & 0xFFFFFF) == VANILLA_ICE) {
            base = ICE; // the vanilla map colour reads lavender; frozen water should read as ice
        }
        int flags = data.flags[column];
        int h = heights[i];
        if ((flags & ChunkData.WATER) != 0) {
            int depth = data.depth[column] & 0xFF;
            float t = Math.min(1.0F, depth / 14.0F);
            int shallow = mix(base, 0x6FB7E8, 0.45F);
            int deep = mix(base, 0x1E4C8F, 0.55F);
            int rgb = mix(shallow, deep, t);
            // a pale shoreline where the water meets land
            if (depth <= 2 && (isLand(heights, known, i - 1, h) || isLand(heights, known, i + 1, h)
                    || isLand(heights, known, i - stride, h) || isLand(heights, known, i + stride, h))) {
                rgb = mix(rgb, 0xBFE3F5, 0.35F);
            }
            return shade(rgb, noise(wx, wz) * 0.03F);
        }
        int west = known[i - 1] ? heights[i - 1] : h;
        int north = known[i - stride] ? heights[i - stride] : h;
        int northWest = known[i - stride - 1] ? heights[i - stride - 1] : h;
        float slope = (h - northWest) * 0.6F + (h - west) * 0.2F + (h - north) * 0.2F;
        float k = Math.max(-0.26F, Math.min(0.22F, slope * 0.085F));
        k += Math.max(-0.08F, Math.min(0.12F, (h - 64) * 0.0022F));
        if ((flags & ChunkData.FOLIAGE) != 0) {
            k += noise(wx, wz) * 0.09F;
        } else {
            k += noise(wx, wz) * 0.025F;
        }
        if ((flags & ChunkData.BUILT) != 0) {
            // a crisp north edge sets roofs apart from the ground
            if (h - north >= 2) {
                k += 0.12F;
            }
        }
        return shade(base, k);
    }

    private static boolean isLand(short[] heights, boolean[] known, int i, int waterSurface) {
        return known[i] && heights[i] > waterSurface;
    }

    private static int slice(ChunkData data, int column, long[][] masks, int i, int stride, int y, int wx, int wz) {
        int h = data.height[column];
        if (h < y) {
            // above the ground at this height: the land below, dimmed
            return mix(data.color[column], 0x101828, 0.55F);
        }
        long[] m = masks[i];
        if (ChunkData.sliceBit(m, 2, y, column)) {
            return TUNNEL;
        }
        if (ChunkData.sliceBit(m, 1, y, column)) {
            return y < -54 ? SLICE_LAVA : SLICE_WATER;
        }
        if (ChunkData.sliceBit(m, 0, y, column)) {
            boolean edge = solidAt(masks, i - 1, column, -1, y) || solidAt(masks, i + 1, column, 1, y)
                    || solidAt(masks, i - stride, column, -16, y) || solidAt(masks, i + stride, column, 16, y);
            int rgb = edge ? CAVE_EDGE : CAVE;
            return shade(rgb, noise(wx, wz) * 0.04F - (ChunkData.sliceBit(m, 0, y - 3, column) ? 0.09F : 0.0F));
        }
        return shade(ROCK, noise(wx, wz) * 0.16F);
    }

    /** Whether the neighbouring column (offset {@code delta} in column index) is rock at {@code y}. */
    private static boolean solidAt(long[][] masks, int i, int column, int delta, int y) {
        long[] m = masks[i];
        if (m == null) {
            return false;
        }
        int x = column & 15;
        int z = column >> 4;
        if (delta == -1) {
            x = (x + 15) & 15;
        } else if (delta == 1) {
            x = (x + 1) & 15;
        } else if (delta == -16) {
            z = (z + 15) & 15;
        } else {
            z = (z + 1) & 15;
        }
        int c = x + z * 16;
        return !ChunkData.sliceBit(m, 0, y, c) && !ChunkData.sliceBit(m, 1, y, c) && !ChunkData.sliceBit(m, 2, y, c);
    }

    private static int light(ChunkData data, int column, int surface) {
        int level = data.light[column] & 0xFF;
        int dark = mix(surface, 0x0B1430, 0.72F);
        if (level == 0) {
            return dark;
        }
        return mix(dark, 0xFFD97A, Math.min(1.0F, level / 15.0F));
    }

    /** A stable speckle in -1..1. */
    public static float noise(int x, int z) {
        int n = x * 374761393 + z * 668265263;
        n = (n ^ n >>> 13) * 1274126177;
        return ((n ^ n >>> 16) & 0xFF) / 127.5F - 1.0F;
    }

    public static int shade(int rgb, float k) {
        float r = rgb >> 16 & 0xFF;
        float g = rgb >> 8 & 0xFF;
        float b = rgb & 0xFF;
        if (k >= 0) {
            r += (255 - r) * k;
            g += (255 - g) * k;
            b += (255 - b) * k;
        } else {
            r *= 1 + k;
            g *= 1 + k;
            b *= 1 + k;
        }
        return clamp(r) << 16 | clamp(g) << 8 | clamp(b);
    }

    public static int mix(int a, int b, float t) {
        float r = (a >> 16 & 0xFF) * (1 - t) + (b >> 16 & 0xFF) * t;
        float g = (a >> 8 & 0xFF) * (1 - t) + (b >> 8 & 0xFF) * t;
        float bl = (a & 0xFF) * (1 - t) + (b & 0xFF) * t;
        return clamp(r) << 16 | clamp(g) << 8 | clamp(bl);
    }

    private static int clamp(float v) {
        return v <= 0 ? 0 : v >= 255 ? 255 : Math.round(v);
    }

    /**
     * A smooth {@code factor}-times enlargement: bilinear with a soft step, so block edges stay crisp but without
     * stair steps. Transparent pixels stay transparent.
     */
    public static int[] upscale(int[] pixels, int width, int height, int factor) {
        if (factor <= 1) {
            return pixels;
        }
        int w = width * factor;
        int h = height * factor;
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            float fy = (y + 0.5F) / factor - 0.5F;
            int y0 = (int) Math.floor(fy);
            float ty = step(fy - y0);
            int ya = Math.max(0, y0);
            int yb = Math.min(height - 1, y0 + 1);
            for (int x = 0; x < w; x++) {
                int own = pixels[x / factor + y / factor * width];
                if ((own >>> 24) == 0) {
                    continue;
                }
                float fx = (x + 0.5F) / factor - 0.5F;
                int x0 = (int) Math.floor(fx);
                float tx = step(fx - x0);
                int xa = Math.max(0, x0);
                int xb = Math.min(width - 1, x0 + 1);
                int c00 = opaque(pixels[xa + ya * width], own);
                int c10 = opaque(pixels[xb + ya * width], own);
                int c01 = opaque(pixels[xa + yb * width], own);
                int c11 = opaque(pixels[xb + yb * width], own);
                out[x + y * w] = 0xFF000000 | mix(mix(c00, c10, tx), mix(c01, c11, tx), ty);
            }
        }
        return out;
    }

    private static float step(float t) {
        float u = Math.max(0, Math.min(1, (t - 0.2F) / 0.6F));
        return u * u * (3 - 2 * u);
    }

    private static int opaque(int argb, int fallback) {
        return (argb >>> 24) == 0 ? fallback : argb;
    }

    /**
     * The zoomed-out pixel of an {@code n × n} block of {@code pixels}: the mean colour of its explored pixels, or
     * transparent when fewer than half are explored. Level 1 and 2 map tiles and the stored overviews use this.
     */
    public static int average(int[] pixels, int stride, int x0, int z0, int n) {
        int r = 0;
        int g = 0;
        int b = 0;
        int count = 0;
        for (int x = x0; x < x0 + n; x++) {
            for (int z = z0; z < z0 + n; z++) {
                int p = pixels[x + z * stride];
                if (p >>> 24 != 0) {
                    r += p >> 16 & 0xFF;
                    g += p >> 8 & 0xFF;
                    b += p & 0xFF;
                    count++;
                }
            }
        }
        return count * 2 < n * n ? 0 : 0xFF000000 | r / count << 16 | g / count << 8 | b / count;
    }

    public static BufferedImage image(int[] argb, int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, width, height, argb, 0, width);
        return image;
    }

    /** The surface height of a block, or null where unexplored. */
    public static @Nullable Integer height(ChunkSource store, String dimension, int x, int z) {
        ChunkData chunk = store.chunk(dimension, x >> 4, z >> 4);
        return chunk == null ? null : (int) chunk.height[(x & 15) + (z & 15) * 16];
    }
}
