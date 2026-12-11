package com.mentalfrostbyte.jello.pathing;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * C5: one-glance status for the Hub and the HUD path element. Unknown numbers are {@code -1}.
 *
 * @param state           the active goto's state, or PATHING/PAUSED/IDLE for non-goto processes (mine, follow...)
 * @param process         what is in control, e.g. "Goto", "Mine", "Follow", "Guide"; null when idle
 * @param goalText        human-readable goal, e.g. "Home (Nether, via portal)"; null when idle
 * @param goalPos         goal position in the current dimension, or null (follow, explore...)
 * @param goalDimension   dimension of {@code goalPos}, or null
 * @param distance        straight-line blocks from the player to {@code goalPos}; -1 unknown
 * @param etaTicks        Baritone's estimate to the goal; in guide mode, from the current speed; -1 unknown
 * @param segmentEtaTicks ticks left in the current path segment; -1 unknown
 * @param pathIndex       player's index into the current path; -1 none
 * @param pathLength      nodes in the current path; -1 none
 * @param progress        0..1 of the straight-line distance covered since the goto started; -1 unknown
 * @param activeGoto      the running goto, or null
 */
public record PathStatus(
        GotoState state,
        @Nullable String process,
        @Nullable String goalText,
        @Nullable BlockPos goalPos,
        @Nullable ResourceKey<Level> goalDimension,
        double distance,
        double etaTicks,
        double segmentEtaTicks,
        int pathIndex,
        int pathLength,
        float progress,
        @Nullable GotoHandle activeGoto
) {
    public static final PathStatus IDLE = new PathStatus(GotoState.IDLE, null, null, null, null, -1, -1, -1, -1, -1, -1, null);

    public boolean isIdle() {
        return this.state == GotoState.IDLE;
    }
}
