package com.mentalfrostbyte.jello.ai.storage;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The storage room as it was last seen, for a screen or a chat line. Read-only; made by {@link Storage#view()}.
 *
 * @param room         the room, or null when none is set in this dimension
 * @param loaded       every part of the room is loaded, so no container is missing here
 * @param containers   all of them, those left out too
 * @param totals       every item over the containers in use, the most first
 * @param freeSlots    empty slots in the containers in use that were opened
 * @param slots        all their slots
 * @param neverOpened  containers in use nobody has opened: what is in them isn't known
 * @param keep         what the player wants on them
 * @param restockFirst jobs fetch what is missing before they start
 * @param switches     every switch that is on
 */
public record StorageView(@Nullable StorageRoom room, boolean loaded, List<Container> containers, List<Total> totals, int freeSlots, int slots,
                          int neverOpened, List<Keep> keep, boolean restockFirst, Set<StorageSwitch> switches) {
    /**
     * @param pos      a double chest's lower half
     * @param name     "Chest", "Barrel"
     * @param labels   item ids and groups its frames and signs name
     * @param rules    item ids and groups the player's rules send here
     * @param leftOut  the player said not to use it
     * @param shut     a block on top keeps it from opening
     * @param opened   it was opened once, so {@code used} and {@code items} are known
     * @param size     its slots
     * @param seenAt   when it was last open, in ms; 0 for never
     */
    public record Container(BlockPos pos, @Nullable BlockPos otherHalf, String name, Set<String> labels, Set<String> rules, boolean leftOut,
                            boolean shut, boolean opened, int used, int size, Map<String, Integer> items, long seenAt) {
    }

    /** @param containers in how many containers it is */
    public record Total(String item, int count, int containers) {
    }

    /**
     * @param have   on the player now
     * @param stored in chests Jello knows, in reach of a restock
     * @param inRoom those of them in the storage room
     */
    public record Keep(String item, int count, int have, int stored, int inRoom) {
    }
}
