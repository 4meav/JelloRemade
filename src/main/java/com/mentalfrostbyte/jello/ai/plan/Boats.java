package com.mentalfrostbyte.jello.ai.plan;

import com.mentalfrostbyte.jello.ai.world.Nav;

import java.util.ArrayList;
import java.util.List;

/**
 * Boat crossings in a planned path (CR-B5-AI-BOATS): long stretches of open water at the surface become
 * {@link MoveKind#BOAT} steps, priced at a boat's speed plus getting in and out, when that beats swimming them. Pure.
 */
public final class Boats {
    /** What a plan may count on. */
    public enum Use {
        /** No boat, or not allowed. */
        NO,
        /** A boat in the inventory: getting in costs time. */
        CARRIED,
        /** The player sits in one. */
        RIDING
    }

    /** Water this close to a bank is too narrow for a boat's middle, but its bow still reaches over it. */
    static final int EDGE = 3;
    /** From a higher bank than this the water is out of reach: the boat goes in once the player swims. */
    static final int BANK = 2;
    /** Points along the straight way that must be open water before it is worth looking for a crossing. */
    private static final int WORTH = 5;

    private Boats() {
    }

    /** Still water at the feet, air at the head: where a swimmer and a boat are at the surface. */
    static boolean surface(NavReader r, int x, int y, int z) {
        int feet = r.entry(x, y, z);
        int head = r.entry(x, y + 1, z);
        return Nav.has(feet, Nav.F_WATER) && Nav.has(feet, Nav.F_SOURCE) && Nav.passable(feet, false)
                && !Nav.has(head, Nav.F_WATER) && Nav.passable(head, false) && !Nav.dangerous(head);
    }

    /** A boat fits here and can turn: water all around, air above it. */
    static boolean open(NavReader r, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!surface(r, x + dx, y, z + dz)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean open(NavReader r, long pos) {
        return open(r, Pos.x(pos), Pos.y(pos), Pos.z(pos));
    }

    /**
     * What a step costs in the search that looks for crossings: open water at a boat's speed, and getting in and out
     * once where the open water starts. Water a boat doesn't fit in costs what swimming it does.
     */
    static double price(NavReader r, long from, int x, int y, int z, double cost, boolean riding) {
        if (!open(r, x, y, z)) {
            return cost;
        }
        if (Pos.y(from) == y && open(r, from)) {
            return Math.hypot(x - Pos.x(from), z - Pos.z(from)) * Costs.BOAT;
        }
        return Costs.BOAT + (riding ? 0 : Costs.BOAT_IN + Costs.BOAT_OUT);
    }

    /** Open water lies between {@code start} and {@code goal}'s anchor, or beside the way there. */
    static boolean worthIt(NavReader r, long start, Goal goal) {
        long anchor = goal.anchor();
        if (anchor == Long.MIN_VALUE) {
            return false;
        }
        double dx = Pos.x(anchor) - Pos.x(start);
        double dz = Pos.z(anchor) - Pos.z(start);
        double length = Math.hypot(dx, dz);
        if (length * Costs.SWIM < Costs.BOAT_IN + Costs.BOAT_OUT) {
            return false;
        }
        int top = Math.max(Pos.y(start), Pos.y(anchor)) + 2;
        int bottom = Math.max(Math.min(Pos.y(start), Pos.y(anchor)), Pos.y(start) - 30) - 12;
        int found = 0;
        for (double along = 0; along <= length; along += 4) {
            for (int side = -1; side <= 1; side++) {
                int x = (int) Math.floor(Pos.x(start) + dx / length * along - dz / length * side * 12);
                int z = (int) Math.floor(Pos.z(start) + dz / length * along + dx / length * side * 12);
                boolean air = false;
                for (int y = top; y >= bottom; y--) {
                    boolean passable = Nav.passable(r.entry(x, y, z), false);
                    if (air && !passable) {
                        break;
                    }
                    air |= passable;
                    if (surface(r, x, y, z)) {
                        if (open(r, x, y, z) && ++found >= WORTH) {
                            return true;
                        }
                        break;
                    }
                }
            }
        }
        return false;
    }

    /** {@code steps} with every crossing that pays by boat; the same list when there is none. */
    static List<PathStep> board(NavReader r, List<PathStep> steps, Use use) {
        if (use == Use.NO) {
            return steps;
        }
        List<PathStep> out = null;
        int n = steps.size();
        int free = 0;
        int i = 0;
        while (i < n) {
            if (!floats(r, steps.get(i)) || !open(r, steps.get(i).to())) {
                i++;
                continue;
            }
            int j = i + 1;
            while (j < n && level(steps, i, j) && floats(r, steps.get(j)) && open(r, steps.get(j).to())) {
                j++;
            }
            int from = edge(r, steps, i, free, -1);
            if (Pos.y(steps.get(from).from()) - Pos.y(steps.get(from).to()) > BANK) {
                from++;
            }
            int to = edge(r, steps, j - 1, n - 1, 1) + 1;
            boolean riding = use == Use.RIDING && from == 0;
            if (from < to && pays(steps, from, to, riding)) {
                if (out == null) {
                    out = new ArrayList<>(steps);
                }
                for (int k = from; k < to; k++) {
                    PathStep s = steps.get(k);
                    double cost = flat(s) * Costs.BOAT + (k == from && !riding ? Costs.BOAT_IN : 0)
                            + (k == to - 1 && to < n ? Costs.BOAT_OUT : 0);
                    out.set(k, new PathStep(s.from(), s.to(), MoveKind.BOAT, s.breaks(), s.places(), cost));
                }
                free = to;
            }
            i = Math.max(j, to);
        }
        return out == null ? steps : out;
    }

    /**
     * From the open step {@code at} on toward {@code last}: the farthest step still at the surface, when that is within
     * {@link #EDGE}; else {@code at} itself.
     */
    private static int edge(NavReader r, List<PathStep> steps, int at, int last, int dir) {
        int k = at;
        while (k != last && level(steps, at, k + dir) && floats(r, steps.get(k + dir))) {
            k += dir;
            if (Math.abs(k - at) > EDGE) {
                return at;
            }
        }
        return k;
    }

    private static boolean level(List<PathStep> steps, int a, int b) {
        return Pos.y(steps.get(a).to()) == Pos.y(steps.get(b).to());
    }

    private static boolean floats(NavReader r, PathStep s) {
        return !s.breaksAny() && !s.placesAny() && surface(r, Pos.x(s.to()), Pos.y(s.to()), Pos.z(s.to()));
    }

    private static double flat(PathStep s) {
        return Math.hypot(Pos.x(s.to()) - Pos.x(s.from()), Pos.z(s.to()) - Pos.z(s.from()));
    }

    private static boolean pays(List<PathStep> steps, int from, int to, boolean riding) {
        double swim = 0;
        double boat = riding ? 0 : Costs.BOAT_IN + (to < steps.size() ? Costs.BOAT_OUT : 0);
        for (int k = from; k < to; k++) {
            swim += steps.get(k).cost();
            boat += flat(steps.get(k)) * Costs.BOAT;
        }
        return boat < swim;
    }

    static double cost(List<PathStep> steps) {
        double sum = 0;
        for (PathStep s : steps) {
            sum += s.cost();
        }
        return sum;
    }
}
