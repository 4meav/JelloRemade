package com.mentalfrostbyte.jello.ai.storage;

import java.util.ArrayList;
import java.util.List;

/** About how long a sort takes, in ticks: the walks between the containers, opening each, and a tick for every stack moved. */
final class SortTime {
    /** Blocks a tick on short ways round a room, turns included. */
    private static final double SPEED = 0.16;
    /** Turning to a container, opening it, its contents arriving, and closing it. */
    private static final int OPEN = 18;
    /** A container opens from this far. */
    private static final double REACH = 3.0;

    private SortTime() {
    }

    /**
     * @param look   the containers it opens first, only to see what is in them: goes to the nearest each time
     * @param visits those it opens to move things, in order
     * @param stacks stacks it moves, in and out
     */
    static int ticks(double x, double y, double z, List<double[]> look, List<double[]> visits, int stacks) {
        double[] at = {x, y, z};
        double way = 0.0;
        List<double[]> left = new ArrayList<>(look);
        while (!left.isEmpty()) {
            double[] next = left.getFirst();
            for (double[] c : left) {
                next = far(at, c) < far(at, next) ? c : next;
            }
            way += Math.max(0.0, far(at, next) - REACH);
            left.remove(next);
            at = far(at, next) > REACH ? next : at;
        }
        for (double[] next : visits) {
            way += Math.max(0.0, far(at, next) - REACH);
            at = far(at, next) > REACH ? next : at;
        }
        return (int) Math.round(way / SPEED + (look.size() + visits.size()) * (double) OPEN + stacks);
    }

    private static double far(double[] a, double[] b) {
        double dx = a[0] - b[0];
        double dy = a[1] - b[1];
        double dz = a[2] - b[2];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
