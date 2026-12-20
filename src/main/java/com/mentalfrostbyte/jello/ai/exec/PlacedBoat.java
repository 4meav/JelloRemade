package com.mentalfrostbyte.jello.ai.exec;

import it.unimi.dsi.fastutil.ints.IntSet;

import java.util.List;

/**
 * Which boat is the one Jello AI just put on the water. Somebody else's empty boat can float at the same spot: only a
 * boat that wasn't there before the click is Jello AI's, so it never breaks or takes another one. No game classes.
 */
final class PlacedBoat {
    /** A boat near by, where it floats, and whether nobody sits in it. */
    record Afloat(int id, double x, double y, double z, boolean empty) {
    }

    /** The new boat floats this near the spot clicked. */
    static final double NEAR = 1.6;
    /** Two boats (1.375 across) with their middles this far apart don't touch. */
    static final double APART = 1.5;

    private PlacedBoat() {
    }

    /** The id of the empty boat near the spot that isn't one of {@code before}, or -1. */
    static int find(IntSet before, List<Afloat> now, double x, double y, double z) {
        int best = -1;
        double nearest = NEAR * NEAR;
        for (Afloat b : now) {
            double d = (b.x() - x) * (b.x() - x) + (b.y() - y) * (b.y() - y) + (b.z() - z) * (b.z() - z);
            if (b.empty() && !before.contains(b.id()) && d < nearest) {
                best = b.id();
                nearest = d;
            }
        }
        return best;
    }

    /** A boat is in the way of a new one at the spot. */
    static boolean taken(List<Afloat> there, double x, double y, double z) {
        for (Afloat b : there) {
            if (Math.abs(b.x() - x) < APART && Math.abs(b.z() - z) < APART && Math.abs(b.y() - y) < 1.5) {
                return true;
            }
        }
        return false;
    }
}
