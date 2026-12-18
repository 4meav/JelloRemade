package com.mentalfrostbyte.jello.ai.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * A finished job, for the Hub's done card, the history list and "Run again" (boards 06, 11, 24).
 *
 * @param id          the job's id
 * @param spec        what was asked
 * @param outcome     how it ended
 * @param reason      why it stopped or failed ("Left the server", "You moved: paused, then stopped"), or null
 * @param engine      engine that ran it
 * @param startedAtMs wall clock at start
 * @param endedAtMs   wall clock at the end
 * @param dimension   where it ran
 * @param walked      blocks walked
 * @param loot        items gained, by item id, most first
 * @param mining      final mining counts, or null for walking jobs
 * @param route       sampled positions walked (for the Atlas), at most a few hundred
 * @param origin      who asked for it (history: "by …")
 */
public record JobRecord(long id, JobSpec spec, Outcome outcome, @Nullable String reason, String engine,
                        long startedAtMs, long endedAtMs, @Nullable ResourceKey<Level> dimension, double walked,
                        Map<String, Integer> loot, AiStatus.@Nullable Mining mining, List<BlockPos> route,
                        Origin origin) {

    public JobRecord {
        java.util.Objects.requireNonNull(origin);
    }

    /** Asked for by the player. */
    public JobRecord(long id, JobSpec spec, Outcome outcome, @Nullable String reason, String engine,
                     long startedAtMs, long endedAtMs, @Nullable ResourceKey<Level> dimension, double walked,
                     Map<String, Integer> loot, AiStatus.@Nullable Mining mining, List<BlockPos> route) {
        this(id, spec, outcome, reason, engine, startedAtMs, endedAtMs, dimension, walked, loot, mining, route,
                Origin.PLAYER);
    }

    public enum Outcome {
        /** Reached the goal or the count. */
        DONE,
        /** The player (or a world change, death, disconnect) ended it. */
        STOPPED,
        /** Gave up, see {@code reason}. */
        FAILED
    }

    public long durationMs() {
        return Math.max(0, this.endedAtMs - this.startedAtMs);
    }

    /** Safety stops during the job (history shows a "Safety stop" mark when above 0). */
    public int safetyStops() {
        return this.mining != null ? this.mining.safetyStops() : 0;
    }
}
