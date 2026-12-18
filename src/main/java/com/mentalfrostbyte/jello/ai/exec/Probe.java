package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.plan.Pos;

/**
 * Block entries ({@code Nav} packed) the runner checks while it walks: the live world for "is it broken yet", the
 * planner's view for "has the path changed". {@code Nav.UNKNOWN} where nothing is known.
 */
@FunctionalInterface
public interface Probe {
    int entry(int x, int y, int z);

    default int entry(long pos) {
        return this.entry(Pos.x(pos), Pos.y(pos), Pos.z(pos));
    }
}
