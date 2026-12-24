package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.Known;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.SeenMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Where blocks of the wanted types are in the loaded chunks (Nearest known mining, Go to a block, Mine setup's counts;
 * plan 4.1, open question 7: loaded chunks only). Scans a few chunk sections per tick on the client thread, skipping
 * sections whose palette can't hold a wanted block, and publishes each full pass at once. Jello Legit keeps only what
 * the player has seen.
 */
final class KnownBlocks {
    /** Chunks out from the player that a pass covers. */
    static final int RADIUS = 10;
    /** Client time per tick. */
    static final long BUDGET_NANOS = 250_000L;
    /** Client time per tick while a wanted block has had no full pass yet (a job is waiting for it). */
    static final long FIRST_PASS_NANOS = 1_000_000L;
    /** A new pass starts at most this often. */
    static final int PASS_TICKS = 40;
    /** What was found around a place this many chunks away says nothing about here. */
    static final int FAR_CHUNKS = 4;
    /** What was found is forgotten once nothing has asked for this long: the next job looks for itself. */
    static final int KEEP_TICKS = 60;
    /** Positions kept per block type. */
    static final int MAX_PER_TYPE = 4096;

    private final Map<Block, String> wanted = new LinkedHashMap<>();
    private Map<String, long[]> published = Map.of();
    private final Map<String, LongArrayList> building = new HashMap<>();
    private int pass = -1;
    private int centerX;
    private int centerZ;
    private int centerY;
    private int sinceStart;
    /** Which pass is under way or was the last, and which one {@link #published} comes from. */
    private long passes;
    private long publishedPass;
    private int unused;
    /** A job waits for the pass under way. */
    private boolean awaited;
    private @Nullable ClientLevel level;

    /** Chunk offsets of a pass, nearest first, so the closest blocks are found early. */
    private static final int[] ORDER = order();

    /** Adds block ids to look for; ids that are not blocks are ignored. A new one restarts the pass, nearest first. */
    void want(Iterable<String> blockIds) {
        for (String id : blockIds) {
            Block block = block(id);
            if (block != null && this.wanted.putIfAbsent(block, id) == null) {
                this.pass = -1;
                this.sinceStart = PASS_TICKS;
            }
        }
    }

    /**
     * Looks again from here at once, for a job that has nothing left to go for: what was published may be from before it
     * began or from before the chunks were there. The number of the pass to wait for ({@link #published(long)}).
     */
    long again() {
        this.pass = -1;
        this.sinceStart = PASS_TICKS;
        this.awaited = true;
        return this.passes + 1;
    }

    /** True once what is known comes from pass {@code number} or a later one. */
    boolean published(long number) {
        return this.publishedPass >= number;
    }

    /** True when a pass centred on one chunk says little about what is around another. */
    static boolean far(int cx, int cz, int fromX, int fromZ) {
        return Math.max(Math.abs(cx - fromX), Math.abs(cz - fromZ)) > FAR_CHUNKS;
    }

    private static int[] order() {
        int side = RADIUS * 2 + 1;
        return java.util.stream.IntStream.range(0, side * side).boxed()
                .sorted(java.util.Comparator.comparingInt(i -> {
                    int dx = i % side - RADIUS;
                    int dz = i / side - RADIUS;
                    return dx * dx + dz * dz;
                }))
                .mapToInt(Integer::intValue).toArray();
    }

    /**
     * The sections of a chunk by how far they are from section {@code from}, the one below first: of a block there is
     * more of than {@link #MAX_PER_TYPE} (stone) the ones around the player are kept, not the deepest.
     */
    static int[] nearestFirst(int count, int from) {
        int at = Math.clamp(from, 0, count - 1);
        int[] out = new int[count];
        int n = 0;
        for (int d = 0; n < count; d++) {
            if (at - d >= 0) {
                out[n++] = at - d;
            }
            if (d > 0 && at + d < count) {
                out[n++] = at + d;
            }
        }
        return out;
    }

    static @Nullable Block block(String id) {
        Identifier key = Identifier.tryParse(id);
        if (key == null || !BuiltInRegistries.BLOCK.containsKey(key)) {
            return null;
        }
        Block block = BuiltInRegistries.BLOCK.getValue(key);
        return block == Blocks.AIR ? null : block;
    }

    void clear() {
        this.published = Map.of();
        this.building.clear();
        this.pass = -1;
        this.level = null;
    }

    /** A tick in which nothing needs what is known. */
    void rest() {
        if (++this.unused == KEEP_TICKS) {
            this.published = Map.of();
            this.pass = -1;
        }
    }

    void tick(ClientLevel level, BlockPos center) {
        this.unused = 0;
        if (this.wanted.isEmpty()) {
            return;
        }
        if (level != this.level) {
            this.clear();
            this.level = level;
        }
        this.sinceStart++;
        if ((this.pass >= 0 || !this.published.isEmpty())
                && far(center.getX() >> 4, center.getZ() >> 4, this.centerX, this.centerZ)) {
            this.published = Map.of();
            this.pass = -1;
        }
        int side = RADIUS * 2 + 1;
        if (this.pass < 0) {
            if (this.sinceStart < PASS_TICKS && !this.published.isEmpty()) {
                return;
            }
            this.pass = 0;
            this.passes++;
            this.sinceStart = 0;
            this.centerX = center.getX() >> 4;
            this.centerZ = center.getZ() >> 4;
            this.centerY = center.getY();
            this.building.clear();
        }
        boolean first = !this.published.keySet().containsAll(this.wanted.values());
        long deadline = System.nanoTime() + (first || this.awaited ? FIRST_PASS_NANOS : BUDGET_NANOS);
        Set<Block> blocks = this.wanted.keySet();
        while (this.pass < side * side && System.nanoTime() < deadline) {
            int i = ORDER[this.pass++];
            int cx = this.centerX + i % side - RADIUS;
            int cz = this.centerZ + i / side - RADIUS;
            if (!level.hasChunk(cx, cz)) {
                continue;
            }
            LevelChunk chunk = level.getChunk(cx, cz);
            LevelChunkSection[] sections = chunk.getSections();
            for (int s : nearestFirst(sections.length, level.getSectionIndex(this.centerY))) {
                LevelChunkSection section = sections[s];
                if (section == null || section.hasOnlyAir() || !section.maybeHas(state -> blocks.contains(state.getBlock()))) {
                    continue;
                }
                int baseY = level.getSectionYFromSectionIndex(s) << 4;
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            BlockState state = section.getBlockState(x, y, z);
                            String id = this.wanted.get(state.getBlock());
                            if (id != null) {
                                LongArrayList list = this.building.computeIfAbsent(id, k -> new LongArrayList());
                                if (list.size() < MAX_PER_TYPE) {
                                    list.add(Pos.pack((cx << 4) + x, baseY + y, (cz << 4) + z));
                                }
                            }
                        }
                    }
                }
            }
        }
        if (this.pass >= side * side) {
            Map<String, long[]> out = new HashMap<>();
            for (String id : this.wanted.values()) {
                LongArrayList list = this.building.get(id);
                out.put(id, list == null ? new long[0] : list.toLongArray());
            }
            this.published = Map.copyOf(out);
            this.publishedPass = this.passes;
            this.awaited = false;
            this.building.clear();
            this.pass = -1;
        }
    }

    /** True once a full pass has looked for {@code blockId}. */
    boolean ready(String blockId) {
        return this.published.containsKey(blockId);
    }

    /** Positions of {@code blockIds} from the last pass; Jello Legit: only seen ones. */
    long[] positions(List<String> blockIds, @Nullable SeenMap seen) {
        LongArrayList out = new LongArrayList();
        for (String id : blockIds) {
            long[] found = this.published.get(id);
            if (found == null) {
                continue;
            }
            for (long p : found) {
                if (seen == null || seen.seen(Pos.x(p), Pos.y(p), Pos.z(p))) {
                    out.add(p);
                }
            }
        }
        return out.toLongArray();
    }

    Known known(String blockId, long from, @Nullable SeenMap seen) {
        long[] found = this.positions(List.of(blockId), seen);
        if (found.length == 0) {
            return new Known(0, null, -1, seen != null);
        }
        long best = found[0];
        double bestD = Double.MAX_VALUE;
        for (long p : found) {
            double d = Pos.dist(from, p);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return new Known(found.length, RouteBuild.pos(best), bestD, seen != null);
    }
}
