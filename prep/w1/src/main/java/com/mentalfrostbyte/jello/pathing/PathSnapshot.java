package com.mentalfrostbyte.jello.pathing;

import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * C5: the path to draw (in-world line, minimap). Positions are feet blocks in the current dimension.
 *
 * @param positions    the executing path's nodes; empty when none
 * @param currentIndex the player's index into {@code positions}; nodes before it are walked
 * @param calculating  {@code positions} is a best-so-far preview of a path still being calculated
 * @param next         the planned next segment, if Baritone calculated one ahead; may be empty
 */
public record PathSnapshot(List<BlockPos> positions, int currentIndex, boolean calculating, List<BlockPos> next) {
    public static final PathSnapshot EMPTY = new PathSnapshot(List.of(), 0, false, List.of());

    public PathSnapshot {
        positions = List.copyOf(positions);
        next = List.copyOf(next);
    }

    public boolean isEmpty() {
        return this.positions.isEmpty();
    }
}
