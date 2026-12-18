package com.mentalfrostbyte.jello.ai.plan;

import java.util.Arrays;

/**
 * One move of a planned path: from one feet position to the next, how, and what it breaks and places, in order.
 *
 * @param from   feet position before ({@link Pos} packed)
 * @param to     feet position after
 * @param kind   how
 * @param breaks blocks to break first, in order
 * @param places blocks to place, in order (bridge floor, tower block)
 * @param cost   estimated ticks for this move
 */
public record PathStep(long from, long to, MoveKind kind, long[] breaks, long[] places, double cost) {
    public boolean breaksAny() {
        return this.breaks.length > 0;
    }

    public boolean placesAny() {
        return this.places.length > 0;
    }

    @Override
    public String toString() {
        return this.kind + " " + Pos.str(this.from) + " -> " + Pos.str(this.to)
                + (this.breaks.length > 0 ? " break " + Arrays.stream(this.breaks).mapToObj(Pos::str).toList() : "")
                + (this.places.length > 0 ? " place " + Arrays.stream(this.places).mapToObj(Pos::str).toList() : "");
    }
}
