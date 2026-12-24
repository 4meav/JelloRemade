package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.exec.ToolPicker;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The player's inventory as a mining job sees it: counts by item id, free slots, supplies, what a stash keeps. */
final class Bag {
    static final int SLOTS = Inventory.INVENTORY_SIZE;

    private Bag() {
    }

    static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /** Items by id in the 36 main and hotbar slots. */
    static Map<String, Integer> counts(Inventory inventory) {
        Map<String, Integer> out = new HashMap<>();
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) {
                out.merge(id(stack), stack.getCount(), Integer::sum);
            }
        }
        return out;
    }

    static int used(Inventory inventory) {
        int n = 0;
        for (int i = 0; i < SLOTS; i++) {
            if (!inventory.getItem(i).isEmpty()) {
                n++;
            }
        }
        return n;
    }

    /** Kept on a stash trip and never dropped: tools, weapons, food, torches and throwaway blocks. */
    static boolean keeps(ItemStack stack) {
        return stack.isDamageableItem() || stack.has(DataComponents.FOOD) || stack.is(Items.TORCH)
                || ToolPicker.throwaway(stack);
    }

    /**
     * Main inventory indexes of stacks to drop: junk ids, or everything not kept when {@code junk} is null. Only what came
     * since {@code had}: the player keeps as many of each item as there were then.
     */
    static int[] droppable(Inventory inventory, @Nullable Set<String> junk, Set<String> counted, Had had) {
        Map<Integer, Integer> since = had.since(inventory);
        int[] out = new int[SLOTS];
        int n = 0;
        boolean keptBlocks = false;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (keeps(stack)) {
                // Junk like cobblestone is also what it bridges with: one stack of those always stays.
                if (junk == null || !ToolPicker.throwaway(stack) || !keptBlocks) {
                    keptBlocks |= ToolPicker.throwaway(stack);
                    continue;
                }
            }
            String id = id(stack);
            if ((junk != null ? junk.contains(id) : !counted.contains(id)) && Had.take(since, stack, stack.getCount())) {
                out[n++] = i;
            }
        }
        return java.util.Arrays.copyOf(out, n);
    }

    static AiStatus.Supplies supplies(Inventory inventory, boolean hotbarOnly) {
        ItemStack held = inventory.getSelectedItem();
        String tool = held.isDamageableItem() ? id(held) : null;
        int left = held.isDamageableItem() ? held.getMaxDamage() - held.getDamageValue() : -1;
        int max = held.isDamageableItem() ? held.getMaxDamage() : -1;
        int torches = 0;
        for (int i = 0; i < SLOTS; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(Items.TORCH)) {
                torches += stack.getCount();
            }
        }
        int foodSlot = ToolPicker.food(inventory, hotbarOnly);
        String food = null;
        int foodCount = 0;
        if (foodSlot >= 0) {
            ItemStack f = inventory.getItem(foodSlot);
            food = id(f);
            for (int i = 0; i < ToolPicker.slots(hotbarOnly); i++) {
                if (inventory.getItem(i).is(f.getItem())) {
                    foodCount += inventory.getItem(i).getCount();
                }
            }
        }
        int throwSlot = ToolPicker.throwaway(inventory, hotbarOnly);
        String throwaway = throwSlot >= 0 ? id(inventory.getItem(throwSlot)) : null;
        int throwaways = ToolPicker.throwaways(inventory, hotbarOnly);
        return new AiStatus.Supplies(used(inventory), SLOTS, tool, left, max, null, torches, food, foodCount, throwaway,
                throwaways);
    }

    /** What the bag held when a job or goal began: the player's own, which is never dropped as junk. */
    static final class Had {
        /** Counts by item and components, so a renamed stack isn't taken for a plain one. */
        private final Map<Integer, Integer> had;

        Had(Inventory inventory) {
            this.had = byKind(inventory);
        }

        private static Map<Integer, Integer> byKind(Inventory inventory) {
            Map<Integer, Integer> out = new HashMap<>();
            for (int i = 0; i < SLOTS; i++) {
                ItemStack stack = inventory.getItem(i);
                if (!stack.isEmpty()) {
                    out.merge(ItemStack.hashItemAndComponents(stack), stack.getCount(), Integer::sum);
                }
            }
            return out;
        }

        /** After a chest took some: what is there now is the most that can still be the player's. */
        void lower(Inventory inventory) {
            Map<Integer, Integer> now = byKind(inventory);
            this.had.replaceAll((kind, n) -> Math.min(n, now.getOrDefault(kind, 0)));
        }

        /** How many of each came since, to be used up with {@link #take}. */
        Map<Integer, Integer> since(Inventory inventory) {
            Map<Integer, Integer> out = byKind(inventory);
            out.replaceAll((kind, n) -> Math.max(0, n - this.had.getOrDefault(kind, 0)));
            return out;
        }

        static int left(Map<Integer, Integer> since, ItemStack stack) {
            return since.getOrDefault(ItemStack.hashItemAndComponents(stack), 0);
        }

        /** Uses up {@code count} of them; false (and nothing used) when fewer came since. */
        static boolean take(Map<Integer, Integer> since, ItemStack stack, int count) {
            int left = left(since, stack);
            if (count > left) {
                return false;
            }
            since.put(ItemStack.hashItemAndComponents(stack), left - count);
            return true;
        }
    }

    /** Counts of what a job is after and what else it kept, against the counts at its start. */
    static final class Tally {
        private final Map<String, Integer> start;
        private final Set<String> counted;
        private final Set<String> ignore;
        private final Map<String, Integer> alsoKept = new LinkedHashMap<>();
        private int gained;
        private int stashed;

        Tally(Inventory inventory, Set<String> counted, List<String> junk) {
            this.start = counts(inventory);
            this.counted = counted;
            this.ignore = Set.copyOf(junk);
        }

        void update(Inventory inventory) {
            Map<String, Integer> now = counts(inventory);
            int g = this.stashed;
            for (String id : this.counted) {
                g += Math.max(0, now.getOrDefault(id, 0) - this.start.getOrDefault(id, 0));
            }
            this.gained = g;
            for (Map.Entry<String, Integer> e : now.entrySet()) {
                String id = e.getKey();
                int more = e.getValue() - this.start.getOrDefault(id, 0);
                if (more > 0 && !this.counted.contains(id) && !this.ignore.contains(id)) {
                    this.alsoKept.put(id, Math.max(more, this.alsoKept.getOrDefault(id, 0)));
                }
            }
        }

        /** Items about to go into a chest still count as gained. */
        void stashing(Inventory inventory) {
            Map<String, Integer> now = counts(inventory);
            for (String id : this.counted) {
                this.stashed += Math.max(0, now.getOrDefault(id, 0) - this.start.getOrDefault(id, 0));
                this.start.put(id, now.getOrDefault(id, 0));
            }
        }

        /** After the stash: what is left is the new baseline. */
        void stashed(Inventory inventory) {
            Map<String, Integer> now = counts(inventory);
            for (String id : this.counted) {
                this.start.put(id, now.getOrDefault(id, 0));
            }
        }

        int gained() {
            return this.gained;
        }

        Map<String, Integer> alsoKept() {
            return java.util.Collections.unmodifiableMap(new LinkedHashMap<>(this.alsoKept));
        }
    }
}
