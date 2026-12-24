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
 */
public record StoragePreview(List<Move> moves, Map<String, List<BlockPos>> homes, int items, int trips, int opens, int neverOpened,
                             @Nullable String problem) {
    /** @param from null: from the bag, where a sort that was stopped left it */
    public record Move(String item, int count, @Nullable BlockPos from, BlockPos to) {
    }

    static StoragePreview none(String problem) {
        return new StoragePreview(List.of(), Map.of(), 0, 0, 0, 0, problem);
    }
}
