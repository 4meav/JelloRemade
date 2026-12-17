package com.mentalfrostbyte.jello.module.impl.item.sort;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The left clicks that tidy a set of slots: partial stacks of a kind are merged first, then the stacks are put in order
 * from the first slot on. It works on plain numbers, a kind per distinct item (items that stack together) and a count
 * per slot, and leaves the cursor empty after every move.
 */
public final class SortPlanner {
    private SortPlanner() {
    }

    /**
     * @param kind  what each slot holds, -1 for nothing; an index into {@code max} and {@code rank}
     * @param count how many each slot holds
     * @param max   the largest stack of each kind
     * @param rank  the order of each kind, lowest first
     * @return the slots (indices into {@code kind}) to left-click, in order
     */
    public static List<Integer> plan(int[] kind, int[] count, int[] max, long[] rank) {
        int[] k = kind.clone();
        int[] c = count.clone();
        List<Integer> clicks = new ArrayList<>();
        merge(k, c, max, clicks);
        order(k, c, rank, clicks);
        return clicks;
    }

    private static void merge(int[] k, int[] c, int[] max, List<Integer> clicks) {
        for (int i = 0; i < k.length; i++) {
            for (int j = i + 1; j < k.length && k[i] >= 0 && c[i] < max[k[i]]; j++) {
                if (k[j] != k[i] || c[j] >= max[k[j]]) {
                    continue;
                }
                clicks.add(j);
                clicks.add(i);
                int moved = Math.min(c[j], max[k[i]] - c[i]);
                c[i] += moved;
                c[j] -= moved;
                if (c[j] > 0) {
                    clicks.add(j);
                } else {
                    k[j] = -1;
                }
            }
        }
    }

    private record Stack(int kind, int count) {
    }

    private static void order(int[] k, int[] c, long[] rank, List<Integer> clicks) {
        List<Stack> wanted = new ArrayList<>();
        for (int i = 0; i < k.length; i++) {
            if (k[i] >= 0) {
                wanted.add(new Stack(k[i], c[i]));
            }
        }
        // by rank, one kind together, full stacks first
        wanted.sort(Comparator.<Stack>comparingLong(s -> rank[s.kind()]).thenComparingInt(Stack::kind)
                .thenComparing(Comparator.comparingInt(Stack::count).reversed()));
        for (int p = 0; p < wanted.size(); p++) {
            Stack stack = wanted.get(p);
            if (k[p] == stack.kind() && c[p] == stack.count()) {
                continue;
            }
            int q = p + 1;
            while (k[q] != stack.kind() || c[q] != stack.count()) {
                q++;
            }
            // pick up, put down, and take back what was there. A full stack onto the partial one of its kind tops it
            // up and leaves the rest on the cursor, which comes to the same as a swap.
            clicks.add(q);
            clicks.add(p);
            if (k[p] >= 0) {
                clicks.add(q);
            }
            int heldKind = k[p];
            int heldCount = c[p];
            k[p] = k[q];
            c[p] = c[q];
            k[q] = heldKind;
            c[q] = heldCount;
        }
    }
}
