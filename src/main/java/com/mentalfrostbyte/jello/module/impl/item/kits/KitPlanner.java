package com.mentalfrostbyte.jello.module.impl.item.kits;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a regear has to do, worked out from a kit and the inventory as it is: the moves that put every locked item in its
 * slot, what is missing altogether, and which kit slots show as missing. Inventory indices as {@code Inventory} has them:
 * 0-8 hotbar, 9-35 main, 36-39 armour (feet to head), 40 off hand. Pure, for the tests.
 */
public final class KitPlanner {
    public static final int SLOTS = 41;
    public static final int OFFHAND = 40;

    /** Items by key ({@link KitItems#key}) and count. */
    public record Stack(String key, int count) {
    }

    /** Move the stack in inventory index {@code from} into {@code to}, swapping what is there back. */
    public record Move(int from, int to) {
    }

    /**
     * @param moves   moves for the locked slots, in order
     * @param missing item key to how many are missing, in kit order
     * @param shortBy per kit slot, how many of its items are missing (red on the board); 0 for a slot that is met
     */
    public record Plan(List<Move> moves, Map<String, Integer> missing, int[] shortBy) {
        public boolean done() {
            return this.moves.isEmpty() && this.missing.isEmpty();
        }

        public boolean unmet(int slot) {
            return this.shortBy[slot] > 0;
        }
    }

    /** Locked slots are settled hotbar first, then the off hand, armour and the main inventory. */
    private static final int[] ORDER = order();

    private KitPlanner() {
    }

    private static int[] order() {
        int[] order = new int[SLOTS];
        int i = 0;
        for (int s = 0; s < 9; s++) {
            order[i++] = s;
        }
        order[i++] = OFFHAND;
        for (int s = 36; s < 40; s++) {
            order[i++] = s;
        }
        for (int s = 9; s < 36; s++) {
            order[i++] = s;
        }
        return order;
    }

    public static Plan plan(@Nullable KitSlot[] kit, @Nullable Stack[] inventory) {
        Stack[] current = inventory.clone();
        boolean[] settled = new boolean[SLOTS];
        for (int s = 0; s < SLOTS; s++) {
            KitSlot want = kit[s];
            settled[s] = want != null && want.locked() && current[s] != null && current[s].key().equals(want.key());
        }

        List<Move> moves = new ArrayList<>();
        for (int s : ORDER) {
            KitSlot want = kit[s];
            if (want == null || !want.locked() || settled[s]) {
                continue;
            }
            int from = source(kit, current, settled, want.key(), s);
            if (from >= 0) {
                moves.add(new Move(from, s));
                Stack moved = current[from];
                current[from] = current[s];
                current[s] = moved;
                settled[s] = true;
            }
        }

        Map<String, Integer> missing = missing(kit, inventory);
        return new Plan(List.copyOf(moves), missing, shortBy(kit, settled, missing));
    }

    /**
     * Where to take {@code key} from for slot {@code target}: a stack not already settled, preferring one the kit does
     * not want there, then one from the main inventory over the hotbar.
     */
    private static int source(@Nullable KitSlot[] kit, @Nullable Stack[] current, boolean[] settled, String key, int target) {
        int best = -1;
        int bestScore = Integer.MAX_VALUE;
        for (int t = 0; t < SLOTS; t++) {
            if (t == target || settled[t] || current[t] == null || !current[t].key().equals(key)) {
                continue;
            }
            KitSlot there = kit[t];
            int score = there != null && there.key().equals(key) ? 2 : 0;
            if (t < 9) {
                score += 1;
            }
            if (score < bestScore) {
                bestScore = score;
                best = t;
            }
        }
        return best;
    }

    /** Kit totals minus inventory totals, for every key the kit needs more of. */
    public static Map<String, Integer> missing(@Nullable KitSlot[] kit, @Nullable Stack[] inventory) {
        Map<String, Integer> need = new LinkedHashMap<>();
        for (KitSlot slot : kit) {
            if (slot != null) {
                need.merge(slot.key(), slot.count(), Integer::sum);
            }
        }
        Map<String, Integer> have = new LinkedHashMap<>();
        for (Stack stack : inventory) {
            if (stack != null) {
                have.merge(stack.key(), stack.count(), Integer::sum);
            }
        }
        Map<String, Integer> missing = new LinkedHashMap<>();
        need.forEach((key, count) -> {
            int short_ = count - have.getOrDefault(key, 0);
            if (short_ > 0) {
                missing.put(key, short_);
            }
        });
        return missing;
    }

    /**
     * How short each kit slot goes, per missing key: first the locked slots no stack could be moved into (they stay
     * empty), then the rest of the shortfall from the last slot back (main inventory before armour and the hotbar).
     */
    private static int[] shortBy(@Nullable KitSlot[] kit, boolean[] settled, Map<String, Integer> missing) {
        int[] shortBy = new int[SLOTS];
        missing.forEach((key, count) -> {
            int left = count;
            for (int s : ORDER) {
                KitSlot slot = kit[s];
                if (left > 0 && slot != null && slot.locked() && !settled[s] && slot.key().equals(key)) {
                    shortBy[s] = Math.min(left, slot.count());
                    left -= shortBy[s];
                }
            }
            for (int i = ORDER.length - 1; i >= 0 && left > 0; i--) {
                KitSlot slot = kit[ORDER[i]];
                if (slot != null && shortBy[ORDER[i]] == 0 && slot.key().equals(key)) {
                    shortBy[ORDER[i]] = Math.min(left, slot.count());
                    left -= shortBy[ORDER[i]];
                }
            }
        });
        return shortBy;
    }

    /** Container slots (by index in {@code container}) worth taking for {@code missing}, in order. Updates nothing. */
    public static List<Integer> take(List<@Nullable Stack> container, Map<String, Integer> missing) {
        Map<String, Integer> left = new LinkedHashMap<>(missing);
        List<Integer> take = new ArrayList<>();
        for (int i = 0; i < container.size(); i++) {
            Stack stack = container.get(i);
            if (stack == null) {
                continue;
            }
            int want = left.getOrDefault(stack.key(), 0);
            if (want > 0) {
                take.add(i);
                left.put(stack.key(), want - stack.count());
            }
        }
        return take;
    }

    /** How many missing items {@code contents} would cover. */
    public static int covers(List<Stack> contents, Map<String, Integer> missing) {
        Map<String, Integer> left = new LinkedHashMap<>(missing);
        int covered = 0;
        for (Stack stack : contents) {
            int want = left.getOrDefault(stack.key(), 0);
            if (want > 0) {
                int used = Math.min(want, stack.count());
                covered += used;
                left.put(stack.key(), want - used);
            }
        }
        return covered;
    }
}
