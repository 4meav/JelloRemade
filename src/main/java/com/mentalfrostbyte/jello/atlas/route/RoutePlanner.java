package com.mentalfrostbyte.jello.atlas.route;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;

import java.util.ArrayList;
import java.util.List;

/**
 * A walking route over the explored terrain (A* on a coarse grid): water and climbs cost more, lava is closed, ground
 * not yet explored is assumed flat. A hint to follow, not a guarantee; Baritone does its own pathing.
 */
public final class RoutePlanner {
    /** Blocks a second. */
    public static final double WALK = 4.317;
    public static final double SWIM = 2.2;
    private static final int MAX_CELLS = 600 * 600;
    private static final int MARGIN = 96;

    /** A polyline of {@code {x, z}} blocks with its length, time and the middles of its water crossings. */
    public record Path(List<int[]> points, double distance, double seconds, List<int[]> crossings) {
    }

    private RoutePlanner() {
    }

    public static Path plan(TerrainStore store, String dimension, int fromX, int fromZ, int toX, int toZ) {
        int minX = Math.min(fromX, toX) - MARGIN;
        int minZ = Math.min(fromZ, toZ) - MARGIN;
        int maxX = Math.max(fromX, toX) + MARGIN;
        int maxZ = Math.max(fromZ, toZ) + MARGIN;
        int cell = 2;
        while ((long) ((maxX - minX) / cell + 1) * ((maxZ - minZ) / cell + 1) > MAX_CELLS) {
            cell *= 2;
        }
        if (cell > 16) {
            return straight(fromX, fromZ, toX, toZ);
        }
        Grid grid = new Grid(store, dimension, minX, minZ, (maxX - minX) / cell + 1, (maxZ - minZ) / cell + 1, cell);
        List<int[]> cells = grid.search(grid.index(fromX, fromZ), grid.index(toX, toZ));
        if (cells == null) {
            return straight(fromX, fromZ, toX, toZ);
        }
        cells.set(0, new int[] {fromX, fromZ});
        cells.set(cells.size() - 1, new int[] {toX, toZ});
        double distance = 0;
        double seconds = 0;
        List<int[]> crossings = new ArrayList<>();
        int wetFrom = -1;
        for (int i = 1; i < cells.size(); i++) {
            int[] a = cells.get(i - 1);
            int[] b = cells.get(i);
            double d = Math.hypot(b[0] - a[0], b[1] - a[1]);
            boolean wet = grid.water(b[0], b[1]);
            distance += d;
            seconds += d / (wet ? SWIM : WALK);
            if (wet && wetFrom < 0) {
                wetFrom = i;
            } else if (!wet && wetFrom >= 0) {
                if (i - wetFrom >= 3) {
                    crossings.add(cells.get((wetFrom + i) / 2));
                }
                wetFrom = -1;
            }
        }
        return new Path(simplify(cells, 1.8), distance, seconds, crossings);
    }

    public static Path straight(int fromX, int fromZ, int toX, int toZ) {
        double d = Math.hypot(toX - fromX, toZ - fromZ);
        return new Path(List.of(new int[] {fromX, fromZ}, new int[] {toX, toZ}), d, d / WALK, List.of());
    }

    private static final class Grid {
        private final TerrainStore store;
        private final String dimension;
        private final int x0;
        private final int z0;
        private final int w;
        private final int h;
        private final int cell;
        private final short[] height;
        /** 0 not read, 1 unknown ground, 2 land, 3 water, 4 closed, 5 trees. */
        private final byte[] kind;

        private Grid(TerrainStore store, String dimension, int x0, int z0, int w, int h, int cell) {
            this.store = store;
            this.dimension = dimension;
            this.x0 = x0;
            this.z0 = z0;
            this.w = w;
            this.h = h;
            this.cell = cell;
            this.height = new short[w * h];
            this.kind = new byte[w * h];
        }

        int index(int x, int z) {
            int cx = Math.max(0, Math.min(this.w - 1, (x - this.x0) / this.cell));
            int cz = Math.max(0, Math.min(this.h - 1, (z - this.z0) / this.cell));
            return cx + cz * this.w;
        }

        private int kind(int i) {
            if (this.kind[i] == 0) {
                int x = this.x0 + i % this.w * this.cell;
                int z = this.z0 + i / this.w * this.cell;
                ChunkData chunk = this.store.chunk(this.dimension, x >> 4, z >> 4);
                if (chunk == null) {
                    this.kind[i] = 1;
                } else {
                    int column = (x & 15) + (z & 15) * 16;
                    int flags = chunk.flags[column];
                    this.height[i] = chunk.height[column];
                    this.kind[i] = (byte) ((flags & ChunkData.LAVA) != 0 ? 4 : (flags & ChunkData.WATER) != 0 ? 3
                            : (flags & ChunkData.FOLIAGE) != 0 ? 5 : 2);
                }
            }
            return this.kind[i];
        }

        boolean water(int x, int z) {
            return this.kind(this.index(x, z)) == 3;
        }

        List<int[]> search(int start, int goal) {
            int n = this.w * this.h;
            float[] cost = new float[n];
            int[] parent = new int[n];
            boolean[] closed = new boolean[n];
            java.util.Arrays.fill(cost, Float.MAX_VALUE);
            java.util.Arrays.fill(parent, -1);
            Heap open = new Heap();
            cost[start] = 0;
            open.add(start, 0);
            int gx = goal % this.w;
            int gz = goal / this.w;
            while (!open.isEmpty()) {
                int current = open.poll();
                if (closed[current]) {
                    continue;
                }
                if (current == goal) {
                    List<int[]> out = new ArrayList<>();
                    for (int i = goal; i >= 0; i = parent[i]) {
                        out.add(new int[] {this.x0 + i % this.w * this.cell, this.z0 + i / this.w * this.cell});
                    }
                    java.util.Collections.reverse(out);
                    if (out.size() < 2) {
                        out.add(out.get(0).clone());
                    }
                    return out;
                }
                closed[current] = true;
                int x = current % this.w;
                int z = current / this.w;
                int ck = this.kind(current);
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        int nx = x + dx;
                        int nz = z + dz;
                        if (dx == 0 && dz == 0 || nx < 0 || nz < 0 || nx >= this.w || nz >= this.h) {
                            continue;
                        }
                        int next = nx + nz * this.w;
                        if (closed[next]) {
                            continue;
                        }
                        int k = this.kind(next);
                        if (k == 4 && next != goal) {
                            continue;
                        }
                        float step = this.cell * (dx != 0 && dz != 0 ? 1.4142F : 1.0F);
                        float move = step * (k == 3 ? 2.0F : k == 1 ? 1.35F : k == 5 ? 1.5F : 1.0F);
                        if ((k == 2 || k == 3) && (ck == 2 || ck == 3)) {
                            int climb = Math.abs(this.height[next] - this.height[current]);
                            if (climb > this.cell / 2 + 1) {
                                move += (climb - 1) * 3.0F + (climb > 4 ? 24.0F : 0.0F);
                            }
                        }
                        float total = cost[current] + move;
                        if (total < cost[next]) {
                            cost[next] = total;
                            parent[next] = current;
                            double hx = Math.abs(nx - gx);
                            double hz = Math.abs(nz - gz);
                            float guess = (float) (this.cell * (Math.max(hx, hz) + 0.4142 * Math.min(hx, hz)));
                            open.add(next, total + guess * 1.02F);
                        }
                    }
                }
            }
            return null;
        }
    }

    /** A small binary heap of ints keyed by floats. */
    private static final class Heap {
        private int[] items = new int[1024];
        private float[] keys = new float[1024];
        private int size;

        boolean isEmpty() {
            return this.size == 0;
        }

        void add(int item, float key) {
            if (this.size == this.items.length) {
                this.items = java.util.Arrays.copyOf(this.items, this.size * 2);
                this.keys = java.util.Arrays.copyOf(this.keys, this.size * 2);
            }
            int i = this.size++;
            while (i > 0) {
                int up = (i - 1) / 2;
                if (this.keys[up] <= key) {
                    break;
                }
                this.items[i] = this.items[up];
                this.keys[i] = this.keys[up];
                i = up;
            }
            this.items[i] = item;
            this.keys[i] = key;
        }

        int poll() {
            int top = this.items[0];
            int item = this.items[--this.size];
            float key = this.keys[this.size];
            int i = 0;
            while (true) {
                int child = 2 * i + 1;
                if (child >= this.size) {
                    break;
                }
                if (child + 1 < this.size && this.keys[child + 1] < this.keys[child]) {
                    child++;
                }
                if (this.keys[child] >= key) {
                    break;
                }
                this.items[i] = this.items[child];
                this.keys[i] = this.keys[child];
                i = child;
            }
            this.items[i] = item;
            this.keys[i] = key;
            return top;
        }
    }

    /** Douglas-Peucker. */
    private static List<int[]> simplify(List<int[]> points, double tolerance) {
        if (points.size() < 3) {
            return points;
        }
        boolean[] keep = new boolean[points.size()];
        keep[0] = true;
        keep[points.size() - 1] = true;
        java.util.ArrayDeque<int[]> spans = new java.util.ArrayDeque<>();
        spans.push(new int[] {0, points.size() - 1});
        while (!spans.isEmpty()) {
            int[] span = spans.pop();
            int[] a = points.get(span[0]);
            int[] b = points.get(span[1]);
            double length = Math.hypot(b[0] - a[0], b[1] - a[1]);
            double worst = 0;
            int at = -1;
            for (int i = span[0] + 1; i < span[1]; i++) {
                int[] p = points.get(i);
                double d = length == 0 ? Math.hypot(p[0] - a[0], p[1] - a[1])
                        : Math.abs((double) (b[0] - a[0]) * (a[1] - p[1]) - (double) (a[0] - p[0]) * (b[1] - a[1])) / length;
                if (d > worst) {
                    worst = d;
                    at = i;
                }
            }
            if (worst > tolerance) {
                keep[at] = true;
                spans.push(new int[] {span[0], at});
                spans.push(new int[] {at, span[1]});
            }
        }
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            if (keep[i]) {
                out.add(points.get(i));
            }
        }
        return out;
    }
}
