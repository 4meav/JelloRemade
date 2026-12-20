package com.mentalfrostbyte.jello.ai.plan;

import com.mentalfrostbyte.jello.ai.world.ColumnSummary;
import com.mentalfrostbyte.jello.ai.world.NavWorld;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * The long-trip half of plan 3.3: A* over chunk columns using {@link ColumnSummary} (water, lava, steepness), giving
 * a corridor the fine planner follows segment by segment, and the Explore frontier. Chunks never seen cost a little
 * more than plain land, so the corridor prefers what is known but still crosses the unknown in a straight line.
 */
public final class CoarsePlanner {
    private CoarsePlanner() {
    }

    /** Column summaries by chunk coordinates; null when never seen. */
    @FunctionalInterface
    public interface Columns {
        ColumnSummary get(int cx, int cz);
    }

    /** Farthest the corridor reaches in chunks; goals beyond are aimed at along the straight line. */
    public static final int REACH = 64;
    private static final int MAX_NODES = 40_000;

    /** What a chunk of water costs on top of walking one: swum, by boat (quicker than walking), or gone round if at all possible. */
    public static final double SWIM = 2.5;
    public static final double BOAT = Costs.BOAT / Costs.WALK - 1;
    public static final double ROUND = 20;

    /** Chunk-to-chunk cost: 16 blocks of walking, more for water, lava and steep ground. */
    static double stepCost(ColumnSummary column, boolean diagonal) {
        return stepCost(column, diagonal, SWIM);
    }

    /** @param water {@link #SWIM}, {@link #BOAT} or {@link #ROUND} */
    static double stepCost(ColumnSummary column, boolean diagonal, double water) {
        double base = 16 * Costs.WALK * (diagonal ? Costs.DIAGONAL : 1);
        if (column == null) {
            return base * 1.25;
        }
        double factor = 1 + column.water() / 255.0 * water + column.lava() / 255.0 * 12 + Math.min(4, column.roughness()) * 0.25;
        return base * factor;
    }

    /**
     * Chunk path from the start chunk toward the goal chunk, as packed chunk keys ({@link NavWorld#columnKey}), start
     * first. A goal farther than {@link #REACH} chunks is clamped onto the straight line.
     */
    public static List<Long> corridor(Columns columns, int scx, int scz, int gcx, int gcz) {
        return corridor(columns, scx, scz, gcx, gcz, SWIM);
    }

    /** @param water as in {@link #stepCost(ColumnSummary, boolean, double)} */
    static List<Long> corridor(Columns columns, int scx, int scz, int gcx, int gcz, double water) {
        double dist = Math.hypot(gcx - scx, gcz - scz);
        if (dist > REACH) {
            double t = REACH / dist;
            gcx = scx + (int) Math.round((gcx - scx) * t);
            gcz = scz + (int) Math.round((gcz - scz) * t);
        }
        int minX = Math.min(scx, gcx) - 8;
        int maxX = Math.max(scx, gcx) + 8;
        int minZ = Math.min(scz, gcz) - 8;
        int maxZ = Math.max(scz, gcz) + 8;
        final int goalX = gcx;
        final int goalZ = gcz;

        record Node(long key, double f) {
        }
        Map<Long, Double> g = new HashMap<>();
        Map<Long, Long> parent = new HashMap<>();
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
        long start = NavWorld.columnKey(scx, scz);
        long goal = NavWorld.columnKey(goalX, goalZ);
        g.put(start, 0.0);
        open.add(new Node(start, heuristic(scx, scz, goalX, goalZ)));
        long best = start;
        double bestH = heuristic(scx, scz, goalX, goalZ);
        int expanded = 0;
        while (!open.isEmpty() && expanded++ < MAX_NODES) {
            Node node = open.poll();
            long key = node.key;
            int cx = (int) (key >> 32);
            int cz = (int) key;
            double gNow = g.get(key);
            if (node.f > gNow + heuristic(cx, cz, goalX, goalZ) + 1e-6) {
                continue;
            }
            if (key == goal) {
                best = goal;
                break;
            }
            double hNow = heuristic(cx, cz, goalX, goalZ);
            if (hNow < bestH) {
                bestH = hNow;
                best = key;
            }
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    int nx = cx + dx;
                    int nz = cz + dz;
                    if (nx < minX || nx > maxX || nz < minZ || nz > maxZ) {
                        continue;
                    }
                    long nk = NavWorld.columnKey(nx, nz);
                    double ng = gNow + stepCost(columns.get(nx, nz), dx != 0 && dz != 0, water);
                    Double old = g.get(nk);
                    if (old == null || ng < old) {
                        g.put(nk, ng);
                        parent.put(nk, key);
                        open.add(new Node(nk, ng + heuristic(nx, nz, goalX, goalZ)));
                    }
                }
            }
        }
        List<Long> out = new ArrayList<>();
        for (Long k = best; k != null; k = parent.get(k)) {
            out.add(k);
        }
        java.util.Collections.reverse(out);
        return out;
    }

    private static double heuristic(int cx, int cz, int gx, int gz) {
        return Math.hypot(gx - cx, gz - cz) * 16 * Costs.WALK;
    }

    /**
     * The fine planner's goal for the next segment: {@code goal} itself when its anchor is loaded and within
     * {@code fineRadius} blocks, otherwise the farthest loaded corridor chunk centre within that radius (a column goal
     * with some slack). Null when the goal has no anchor (the caller plans the goal directly).
     */
    public static Goal segmentGoal(NavWorld world, Columns columns, long start, Goal goal, int fineRadius) {
        return segmentGoal(world, columns, start, goal, fineRadius, SWIM);
    }

    /** @param water as in {@link #stepCost(ColumnSummary, boolean, double)} */
    public static Goal segmentGoal(NavWorld world, Columns columns, long start, Goal goal, int fineRadius, double water) {
        long anchor = goal.anchor();
        if (anchor == Long.MIN_VALUE) {
            return null;
        }
        int sx = Pos.x(start);
        int sz = Pos.z(start);
        int ax = Pos.x(anchor);
        int az = Pos.z(anchor);
        if (Math.hypot(ax - sx, az - sz) <= fineRadius && world.columnLoaded(ax, az)) {
            return goal;
        }
        List<Long> path = corridor(columns, sx >> 4, sz >> 4, ax >> 4, az >> 4, water);
        for (int i = path.size() - 1; i >= 1; i--) {
            long key = path.get(i);
            int bx = ((int) (key >> 32) << 4) + 8;
            int bz = ((int) key << 4) + 8;
            if (Math.hypot(bx - sx, bz - sz) <= fineRadius && world.columnLoaded(bx, bz)) {
                return Goals.columnNear(bx, bz, 6);
            }
        }
        // Nothing loaded along the way: aim at the loaded edge straight toward the goal.
        double d = Math.hypot(ax - sx, az - sz);
        for (int r = fineRadius; r >= 16; r -= 8) {
            int bx = sx + (int) Math.round((ax - sx) / d * r);
            int bz = sz + (int) Math.round((az - sz) / d * r);
            if (world.columnLoaded(bx, bz)) {
                return Goals.columnNear(bx, bz, 6);
            }
        }
        return goal;
    }

    /**
     * Explore: the nearest chunk never seen next to a seen one, within {@code radius} chunks, preferring direction
     * ({@code dirX, dirZ}; both 0 for any). Returns a packed chunk key, or {@link Long#MIN_VALUE} when none.
     */
    public static long frontier(Columns columns, int cx, int cz, int radius, double dirX, double dirZ) {
        double dirLen = Math.hypot(dirX, dirZ);
        long best = Long.MIN_VALUE;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                if (columns.get(x, z) != null) {
                    continue;
                }
                if (columns.get(x + 1, z) == null && columns.get(x - 1, z) == null && columns.get(x, z + 1) == null
                        && columns.get(x, z - 1) == null) {
                    continue;
                }
                double dist = Math.hypot(dx, dz);
                double score = dist;
                if (dirLen > 0) {
                    double cos = (dx * dirX + dz * dirZ) / (dirLen * Math.max(dist, 1e-6));
                    if (cos < 0.5) {
                        continue;
                    }
                    score = dist * (2 - cos);
                }
                if (score < bestScore) {
                    bestScore = score;
                    best = NavWorld.columnKey(x, z);
                }
            }
        }
        return best;
    }
}
