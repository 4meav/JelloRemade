package com.mentalfrostbyte.jello.atlas.data.store;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Moving a world's map from the old format (1) to the new one (2): merging, biome ids and the bit-for-bit check. The
 * old files themselves are never changed; the store decides when they may go ({@link StoreManifest}). Pure Java.
 */
public final class Migration {
    private Migration() {
    }

    /**
     * Rewrites the biome indices of chunks read from an old file (lines of its world's {@code biomes.txt}) as the store's
     * ids, in place. The chunks must be fresh from {@link V1Reader}: nobody else holds them yet.
     */
    public static void remapBiomes(ChunkData[] chunks, List<String> names, ToIntFunction<String> biomeId) {
        int[] ids = new int[names.size()];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = biomeId.applyAsInt(names.get(i));
        }
        int unknown = -1;
        for (ChunkData chunk : chunks) {
            if (chunk == null) {
                continue;
            }
            for (int b = 0; b < chunk.biome.length; b++) {
                int old = chunk.biome[b];
                int id;
                if (old >= 0 && old < ids.length) {
                    id = ids[old];
                } else {
                    if (unknown < 0) {
                        unknown = biomeId.applyAsInt("");
                    }
                    id = unknown;
                }
                chunk.biome[b] = (short) id;
            }
        }
    }

    /**
     * One region from both formats: where both have a chunk the newer file wins (old file time against the new file's
     * write time); chunks only one has are kept.
     */
    public static ChunkData[] merge(ChunkData[] v1, long v1Modified, ChunkData @Nullable [] v2, long v2WrittenAt) {
        if (v2 == null) {
            return v1;
        }
        boolean v1Newer = v1Modified > v2WrittenAt;
        ChunkData[] out = new ChunkData[v1.length];
        for (int i = 0; i < out.length; i++) {
            ChunkData a = v1[i];
            ChunkData b = v2[i];
            out[i] = a == null ? b : b == null ? a : v1Newer ? a : b;
        }
        return out;
    }

    /** The unpacked cave masks of every chunk (null where none), computed once for both writing and checking. */
    public static long[][] masks(ChunkData[] chunks) {
        long[][] out = new long[chunks.length][];
        for (int i = 0; i < chunks.length; i++) {
            out[i] = RegionBuilder.masks(chunks[i]);
        }
        return out;
    }

    /**
     * Reads a written region back and compares every chunk with what was meant to be written: every surface field and
     * every cave voxel, over the tiles set in {@code tiles} (bit t for tile t). Returns the number of chunks that differ
     * (0 when the file is exact).
     */
    public static int verify(RegionFile.Reader reader, ChunkData[] expected, long[][] masks, ToIntFunction<String> biomeId,
                             int tiles) {
        if (!reader.readable() || reader.header == null) {
            return countOf(expected);
        }
        List<String> names = reader.header.biomes;
        int[] ids = new int[names.size()];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = biomeId.applyAsInt(names.get(i));
        }
        int bad = 0;
        for (int tile = 0; tile < RegionCodec.TILES; tile++) {
            if ((tiles >>> tile & 1) == 0) {
                continue;
            }
            ChunkData[] surface;
            long[][] slices;
            try {
                surface = reader.surface(tile, local -> local >= 0 && local < ids.length ? ids[local] : -1);
                slices = reader.slices(tile);
            } catch (IOException e) {
                surface = null;
                slices = null;
            }
            for (int i = 0; i < RegionCodec.CHUNKS_PER_TILE; i++) {
                int r = RegionCodec.regionChunk(tile, i);
                ChunkData want = expected[r];
                ChunkData got = surface == null ? null : surface[i];
                if (want == null && got == null) {
                    continue;
                }
                if (want == null || got == null || !want.sameSurfaceAs(got)) {
                    bad++;
                    continue;
                }
                long[] gotMasks = slices == null ? null : slices[i];
                if (!Arrays.equals(masks[r], gotMasks)) {
                    bad++;
                }
            }
        }
        return bad;
    }

    private static int countOf(ChunkData[] chunks) {
        int n = 0;
        for (ChunkData c : chunks) {
            if (c != null) {
                n++;
            }
        }
        return n;
    }
}
