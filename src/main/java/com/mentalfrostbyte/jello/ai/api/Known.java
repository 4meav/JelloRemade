package com.mentalfrostbyte.jello.ai.api;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * What Jello AI knows of one block type (Mine setup, board 09 "3 seen", "nearest 14 m").
 *
 * @param count    blocks it may target (Jello Legit: seen; Jello: in loaded chunks)
 * @param nearest  the nearest of them, or null
 * @param distance straight-line blocks to {@code nearest}, -1 when none
 * @param seenOnly true in Jello Legit: {@code count} is what the player has seen
 */
public record Known(int count, @Nullable BlockPos nearest, double distance, boolean seenOnly) {
    public static final Known NONE = new Known(0, null, -1, false);
}
