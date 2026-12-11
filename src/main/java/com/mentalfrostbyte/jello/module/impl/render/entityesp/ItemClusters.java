package com.mentalfrostbyte.jello.module.impl.render.entityesp;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.ToDoubleBiFunction;

/** ItemESP merging: single-linkage clusters of same-kind elements, each closer than a radius to another member. */
final class ItemClusters {
    private ItemClusters() {
    }

    /**
     * Groups {@code elements}: two elements share a cluster when they are of the same kind and a chain of same-kind
     * elements links them, each step at most {@code radius} apart. Order follows the first member of each cluster.
     * {@code radius} 0 or less keeps every element on its own.
     */
    static <T> List<List<T>> cluster(List<T> elements, BiPredicate<T, T> sameKind, ToDoubleBiFunction<T, T> distanceSq, double radius) {
        List<List<T>> clusters = new ArrayList<>();
        boolean[] assigned = new boolean[elements.size()];
        double radiusSq = radius * radius;
        for (int start = 0; start < elements.size(); start++) {
            if (assigned[start]) {
                continue;
            }
            assigned[start] = true;
            List<T> cluster = new ArrayList<>();
            Deque<Integer> open = new ArrayDeque<>();
            open.add(start);
            while (!open.isEmpty()) {
                int index = open.poll();
                T element = elements.get(index);
                cluster.add(element);
                if (radius <= 0.0) {
                    continue;
                }
                for (int other = start + 1; other < elements.size(); other++) {
                    if (!assigned[other] && sameKind.test(element, elements.get(other))
                            && distanceSq.applyAsDouble(element, elements.get(other)) <= radiusSq) {
                        assigned[other] = true;
                        open.add(other);
                    }
                }
            }
            clusters.add(cluster);
        }
        return clusters;
    }
}
