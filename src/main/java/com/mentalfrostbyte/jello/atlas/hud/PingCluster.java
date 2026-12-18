package com.mentalfrostbyte.jello.atlas.hud;

import java.util.ArrayList;
import java.util.List;

/**
 * Stacks (board 03): pings whose badges land within 28 px of each other on screen merge into one badge with a count.
 * Single linkage, so a chain of near badges is one stack. No game: tests drive it.
 */
public final class PingCluster {
    public static final float RADIUS = 28.0F;

    private PingCluster() {
    }

    /** Groups of indexes into ({@code xs}, {@code ys}), each in input order; groups ordered by their first index. */
    public static List<List<Integer>> groups(float[] xs, float[] ys, float radius) {
        int n = xs.length;
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) {
            parent[i] = i;
        }
        float r2 = radius * radius;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                float dx = xs[i] - xs[j];
                float dy = ys[i] - ys[j];
                if (dx * dx + dy * dy <= r2) {
                    int a = root(parent, i);
                    int b = root(parent, j);
                    if (a != b) {
                        parent[Math.max(a, b)] = Math.min(a, b);
                    }
                }
            }
        }
        List<List<Integer>> out = new ArrayList<>();
        int[] slot = new int[n];
        java.util.Arrays.fill(slot, -1);
        for (int i = 0; i < n; i++) {
            int r = root(parent, i);
            if (slot[r] < 0) {
                slot[r] = out.size();
                out.add(new ArrayList<>());
            }
            out.get(slot[r]).add(i);
        }
        return out;
    }

    private static int root(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }
}
