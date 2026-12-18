package com.mentalfrostbyte.jello.atlas.data.store;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;

/**
 * Turns the chunks of a region into format-2 records and back. The store uses it per tile; conversion and the
 * benchmark use it for whole regions. Pure Java.
 */
public final class RegionBuilder {
    private RegionBuilder() {
    }

    /** A region's biome table being built: the caller's ids to the region's own indices. */
    public static final class BiomeTable {
        private final IntFunction<String> names;
        private final Map<String, Integer> local = new HashMap<>();
        private final Map<Integer, Integer> byId = new HashMap<>();
        private final java.util.List<String> list;

        /** Starts from the table a region file already has, so copied records keep meaning the same biomes. */
        public BiomeTable(IntFunction<String> names, java.util.List<String> existing) {
            this.names = names;
            this.list = new java.util.ArrayList<>(existing);
            for (int i = 0; i < this.list.size(); i++) {
                this.local.putIfAbsent(this.list.get(i), i);
            }
        }

        public int localOf(int id) {
            Integer known = this.byId.get(id);
            if (known != null) {
                return known;
            }
            String name = this.names.apply(id);
            int index = this.local.computeIfAbsent(name, n -> {
                this.list.add(n);
                return this.list.size() - 1;
            });
            this.byId.put(id, index);
            return index;
        }

        public java.util.List<String> names() {
            return this.list;
        }
    }

    /** The unpacked masks of a chunk's slices, or null when it has none (or they can't be read). */
    public static long @Nullable [] masks(@Nullable ChunkData chunk) {
        return chunk == null || !chunk.hasSlices() ? null : chunk.unpackSlices();
    }

    /** The 64 chunks of tile {@code tile} from a region-order array of 1024. */
    public static ChunkData[] tileChunks(ChunkData[] region, int tile) {
        ChunkData[] out = new ChunkData[RegionCodec.CHUNKS_PER_TILE];
        for (int i = 0; i < out.length; i++) {
            out[i] = region[RegionCodec.regionChunk(tile, i)];
        }
        return out;
    }

    /** The records of a whole region; {@code overview} may be null. */
    public static Built build(int rx, int rz, ChunkData[] region, IntFunction<String> biomeName,
                              OverviewCodec.@Nullable Overview overview, int rendererVersion) {
        return build(rx, rz, region, null, biomeName, overview, rendererVersion);
    }

    /** As {@link #build(int, int, ChunkData[], IntFunction, OverviewCodec.Overview, int)} with the caves already unpacked (region order). */
    public static Built build(int rx, int rz, ChunkData[] region, long @Nullable [][] regionMasks, IntFunction<String> biomeName,
                              OverviewCodec.@Nullable Overview overview, int rendererVersion) {
        RegionFile.Header meta = new RegionFile.Header();
        meta.rx = rx;
        meta.rz = rz;
        meta.rendererVersion = rendererVersion;
        BiomeTable table = new BiomeTable(biomeName, java.util.List.of());
        RegionFile.Blob[] surface = new RegionFile.Blob[RegionCodec.TILES];
        RegionFile.Blob[] slices = new RegionFile.Blob[RegionCodec.TILES];
        for (int tile = 0; tile < RegionCodec.TILES; tile++) {
            ChunkData[] chunks = tileChunks(region, tile);
            long presence = 0;
            long[][] masks = new long[RegionCodec.CHUNKS_PER_TILE][];
            for (int i = 0; i < chunks.length; i++) {
                if (chunks[i] != null) {
                    presence |= 1L << i;
                    masks[i] = regionMasks != null ? regionMasks[RegionCodec.regionChunk(tile, i)] : masks(chunks[i]);
                }
            }
            if (presence == 0) {
                continue;
            }
            meta.presence[tile] = presence;
            surface[tile] = RegionFile.Blob.pack(RegionCodec.encodeSurface(chunks, table::localOf));
            long slicePresence = SliceCodec.presence(masks);
            if (slicePresence != 0) {
                meta.slicePresence[tile] = slicePresence;
                slices[tile] = RegionFile.Blob.pack(SliceCodec.encode(masks));
            }
        }
        meta.biomes.addAll(table.names());
        RegionFile.Blob over = overview == null || overview.isEmpty() ? null : RegionFile.Blob.pack(OverviewCodec.encode(overview));
        return new Built(meta, surface, slices, over);
    }

    /** Everything to write for a region. */
    public record Built(RegionFile.Header meta, RegionFile.Blob[] surface, RegionFile.Blob[] slices,
                        RegionFile.@Nullable Blob overview) {
        public long write(java.nio.file.Path file, long now) throws IOException {
            return RegionFile.write(file, this.meta, this.surface, this.slices, this.overview, now);
        }

        public long bytes() {
            long n = 0;
            for (RegionFile.Blob b : this.surface) {
                n += b == null ? 0 : b.stored().length;
            }
            for (RegionFile.Blob b : this.slices) {
                n += b == null ? 0 : b.stored().length;
            }
            return n + (this.overview == null ? 0 : this.overview.stored().length);
        }
    }

    /** The result of reading a whole region: chunks in region order, and the tiles that could not be read. */
    public record Read(ChunkData[] chunks, int badTiles) {
    }

    /**
     * Reads every tile of an open region file, with slices ({@link ChunkData#packSlices} form) when {@code slices}.
     * Tiles whose records fail their check come back empty and are counted.
     */
    public static Read readAll(RegionFile.Reader reader, ToIntFunction<String> biomeId, boolean slices) {
        ChunkData[] out = new ChunkData[1024];
        int bad = 0;
        RegionFile.Header header = reader.header;
        if (header == null) {
            return new Read(out, 0);
        }
        int[] ids = new int[header.biomes.size()];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = biomeId.applyAsInt(header.biomes.get(i));
        }
        for (int tile = 0; tile < RegionCodec.TILES; tile++) {
            try {
                ChunkData[] chunks = reader.surface(tile, local -> local >= 0 && local < ids.length ? ids[local] : -1);
                if (chunks == null) {
                    continue;
                }
                long[][] masks = null;
                if (slices) {
                    try {
                        masks = reader.slices(tile);
                    } catch (IOException e) {
                        bad++; // the surface still reads; only this tile's caves are lost
                    }
                }
                for (int i = 0; i < chunks.length; i++) {
                    ChunkData c = chunks[i];
                    if (c == null) {
                        continue;
                    }
                    if (masks != null && masks[i] != null) {
                        c = c.withSlices(ChunkData.packSlices(masks[i]));
                    }
                    out[RegionCodec.regionChunk(tile, i)] = c;
                }
            } catch (IOException e) {
                bad++;
            }
        }
        return new Read(out, bad);
    }
}
