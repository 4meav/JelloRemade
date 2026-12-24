package com.mentalfrostbyte.jello.ai.storage;

import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * What a sort would do, from what the containers held when they were last open. Nothing moves. The sort itself opens
 * every container first, so with some never opened, or changed since, it may come out differently.
 *
 * @param moves       what goes where
 * @param homes       item id or group to its containers
 * @param items       how many items move
 * @param trips       how often the bag is filled
 * @param opens       how often a container is opened to do it
 * @param neverOpened containers not in this plan because nobody has opened them
 * @param problem     why there is no plan ("Set your storage room first"), or null
 * @param rows        one for each container that has something to hold, for a list: the busiest first
 * @param ticks       about how long the sort takes, the look into every container included
 */
public record StoragePreview(List<Move> moves, Map<String, List<BlockPos>> homes, int items, int trips, int opens, int neverOpened,
                             @Nullable String problem, List<Row> rows, int ticks) {
    /** Why a container gets what it gets. */
    public enum Reason {
        /** {@link Row#of} is in an item frame on it. */
        FRAME,
        /** A sign on it says {@link Row#of}. */
        SIGN,
        /** The player's rule for {@link Row#of}. */
        RULE,
        /** At least half of it is of the group {@link Row#of} already. */
        MOSTLY,
        /** It was empty. */
        EMPTY,
        /** Some of the group {@link Row#of} is in it already. */
        SOME,
        /** It had room. */
        ROOM,
        /** Things with no container of their own share it. */
        SHARED
    }

    /**
     * What one container is for.
     *
     * @param words the item ids and groups that go in it
     * @param of    the word the reason is about, or null
     * @param items item ids in it after the sort, the most first
     * @param in    how many items come in
     * @param out   how many go out
     */
    public record Row(BlockPos pos, String block, List<String> words, Reason reason, @Nullable String of, List<String> items, int in, int out) {
    }

    /** @param from null: from the bag, where a sort that was stopped left it */
    public record Move(String item, int count, @Nullable BlockPos from, BlockPos to) {
    }

    static StoragePreview none(String problem) {
        return new StoragePreview(List.of(), Map.of(), 0, 0, 0, 0, problem, List.of(), 0);
    }
}
