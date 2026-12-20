package com.mentalfrostbyte.jello.atlas.seed;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executor;
import java.util.function.IntFunction;

/**
 * Compares a seed's land with the land the player has explored. Bare ground is compared, so trees and buildings on the
 * player's map don't count against a seed. A wrong seed fits almost no chunk and the right one nearly all.
 */
public final class SeedFit {
    public enum Verdict {
        /** The first chunks are being compared: nothing is known yet. */
        CHECKING,
        /** Too little land is explored to say. */
        TOO_LITTLE,
        FITS,
        /** Some of the land was made by another version, or was changed. */
        PART,
        WRONG
    }

    /** {@code matched} of the {@code checked} chunks fit; {@code done} once no more are compared. */
    public record Result(Verdict verdict, int matched, int checked, boolean done) {
    }

    static final Result BEGINNING = new Result(Verdict.CHECKING, 0, 0, false);
    static final Result UNKNOWN = new Result(Verdict.TOO_LITTLE, 0, 0, true);

    /** Chunks compared at most. */
    static final int SAMPLE = 392;
    /** Chunks that give the first answer, so a wrong seed is hidden before it is drawn. */
    static final int FIRST = 32;
    /** Below this nothing is said. */
    static final int LEAST = 24;
    /** Chunks from one 8×8 tile of the store: reading a few tiles is quicker than reading many. */
    private static final int FROM_TILE = 7;

    private final LandPredictor land;
    private final TerrainStore store;
    private final String dimension;
    private final List<int[]> chunks;
    /** Explored chunks when the check began. */
    private final int explored;
    private int compared;
    private int checked;
    private int matched;
    private volatile Result result = BEGINNING;
    private volatile boolean done;
    private volatile boolean stopped;

    private SeedFit(LandPredictor land, TerrainStore store, String dimension, List<int[]> chunks, int explored) {
        this.land = land;
        this.store = store;
        this.dimension = dimension;
        this.chunks = chunks;
        this.explored = explored;
    }

    /** Starts comparing on {@code pool}, a chunk at a time; {@link #result} tells how far it is. */
    static SeedFit start(LandPredictor land, TerrainStore store, String dimension, ExploredLand explored, Executor pool) {
        SeedFit fit = new SeedFit(land, store, dimension, sample(explored), explored.count());
        if (fit.chunks.size() < LEAST) {
            fit.result = UNKNOWN;
            fit.done = true;
        } else {
            pool.execute(() -> fit.step(pool));
        }
        return fit;
    }

    Result result() {
        return this.result;
    }

    boolean done() {
        return this.done;
    }

    /** Keeps showing an earlier check's answer until this one has its own. */
    void after(Result earlier) {
        if (this.result == BEGINNING) {
            this.result = earlier;
        }
    }

    /** Whether so much was explored since that comparing again may say more. */
    boolean outdated(int exploredNow) {
        return this.done && this.result.checked() < SAMPLE * 3 / 4 && exploredNow >= Math.max(LEAST, this.explored * 2);
    }

    void stop() {
        this.stopped = true;
    }

    /** Compares one chunk and queues the next, so the pool's other work gets its turn. */
    private void step(Executor pool) {
        if (this.stopped) {
            return;
        }
        int[] at = this.chunks.get(this.compared);
        Boolean fits = null;
        try {
            ChunkData real = this.store.chunk(this.dimension, at[0], at[1]);
            fits = real == null ? null : fits(real, this.store::biomeName, this.land.chunk(at[0], at[1]), this.land::biomeName,
                    this.land.dimension().height().getMinY());
        } catch (RuntimeException e) {
            Client.logger.warn("Atlas: comparing chunk {} {} with the seed failed", at[0], at[1], e);
        }
        this.add(fits);
        if (!this.done) {
            pool.execute(() -> this.step(pool));
        }
    }

    private void add(@Nullable Boolean fits) {
        this.compared++;
        if (fits != null) {
            this.checked++;
            this.matched += fits ? 1 : 0;
        }
        boolean last = this.compared >= this.chunks.size();
        if (last || this.checked >= FIRST) {
            this.result = new Result(verdict(this.matched, this.checked), this.matched, this.checked, last);
        }
        this.done = last;
    }

    static Verdict verdict(int matched, int checked) {
        if (checked < LEAST) {
            return Verdict.TOO_LITTLE;
        }
        return matched * 10L >= checked * 9L ? Verdict.FITS : matched * 4L <= checked ? Verdict.WRONG : Verdict.PART;
    }

    /** Explored chunks spread over the map, in an order that is the same every time. */
    static List<int[]> sample(ExploredLand explored) {
        List<int[]> tiles = explored.tiles();
        Random random = new Random(20261219L);
        Collections.shuffle(tiles, random);
        List<List<int[]>> picked = new ArrayList<>();
        int total = 0;
        for (int[] tile : tiles) {
            if (total >= SAMPLE) {
                break;
            }
            List<int[]> in = new ArrayList<>();
            for (int i = 0; i < 64; i++) {
                if (explored.has(tile[0] * 8 + i % 8, tile[1] * 8 + i / 8)) {
                    in.add(new int[] {tile[0] * 8 + i % 8, tile[1] * 8 + i / 8});
                }
            }
            Collections.shuffle(in, random);
            // a small map gives all it has
            int take = tiles.size() * FROM_TILE >= SAMPLE ? FROM_TILE : (SAMPLE + tiles.size() - 1) / tiles.size();
            in = in.subList(0, Math.min(Math.min(take, in.size()), SAMPLE - total));
            picked.add(in);
            total += in.size();
        }
        // one of each tile first, so the first answer looks at the whole map
        List<int[]> out = new ArrayList<>(total);
        for (int i = 0; out.size() < total; i++) {
            for (List<int[]> in : picked) {
                if (i < in.size()) {
                    out.add(in.get(i));
                }
            }
        }
        return out;
    }

    /** Whether a chunk of the player's map is the seed's land; null when it has too little bare ground to tell. */
    static @Nullable Boolean fits(ChunkData real, IntFunction<String> realBiome, ChunkData seed, IntFunction<String> seedBiome, int minY) {
        int bare = 0;
        int same = 0;
        boolean land = false;
        for (int i = 0; i < 256; i++) {
            int flags = real.flags[i];
            if ((flags & (ChunkData.FOLIAGE | ChunkData.BUILT | ChunkData.PATH)) != 0) {
                continue;
            }
            bare++;
            boolean empty = real.height[i] <= minY;
            boolean emptySeed = seed.height[i] <= minY;
            land |= !empty || !emptySeed;
            if (empty != emptySeed) {
                continue;
            }
            boolean water = (flags & ChunkData.WATER) != 0;
            if (empty || water == ((seed.flags[i] & ChunkData.WATER) != 0) && Math.abs(real.height[i] - seed.height[i]) <= 1
                    && (!water || Math.abs(floor(real, i) - floor(seed, i)) <= 1)) {
                same++;
            }
        }
        if (bare < 16 || !land) {
            return null;
        }
        if (same * 5 < bare * 2) { // the biomes have to match too, so this can be loose: giant fungi stand on much of the Nether
            return false;
        }
        int biomes = 0;
        for (int i = 0; i < 16; i++) {
            biomes += realBiome.apply(real.biome[i]).equals(seedBiome.apply(seed.biome[i])) ? 1 : 0;
        }
        return biomes >= 12;
    }

    /** Y of the ground under the water. */
    private static int floor(ChunkData chunk, int i) {
        return chunk.height[i] - (chunk.depth[i] & 0xFF);
    }
}
