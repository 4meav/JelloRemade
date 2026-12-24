package com.mentalfrostbyte.jello.ai.storage;

import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/** The order things have inside a tidy container: by group, then by item, the fullest stack first, empty slots last. */
public final class ChestOrder {
    private ChestOrder() {
    }

    /** For stacks; {@code book} tells the kinds of one item apart. */
    public static Comparator<ItemStack> of(KindBook book) {
        return Comparator.comparingInt((ItemStack s) -> StorageGroups.ALL.indexOf(StorageGroups.of(KindBook.id(s)))).thenComparing(KindBook::id)
                .thenComparing(book::key).thenComparingInt(s -> -s.getCount());
    }

    /**
     * The next two slots to swap to get {@code slots} (null: empty) into order, the one to fill first; null when they are.
     * As many swaps as there are slots at most.
     */
    public static <T> int @Nullable [] swap(List<@Nullable T> slots, Comparator<? super T> order) {
        for (int i = 0; i < slots.size(); i++) {
            int best = i;
            for (int j = i + 1; j < slots.size(); j++) {
                T a = slots.get(j);
                T b = slots.get(best);
                if (a != null && (b == null || order.compare(a, b) < 0)) {
                    best = j;
                }
            }
            if (best != i) {
                return new int[]{i, best};
            }
        }
        return null;
    }
}
