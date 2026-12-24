package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.plan.NavReader;
import com.mentalfrostbyte.jello.ai.world.McNavWorld;
import com.mentalfrostbyte.jello.ai.world.Nav;

/**
 * {@link CaveView} over Jello AI's block map, and what the flight card asks of the ground: under a roof that is the
 * floor below the height last flown at, not the roof.
 */
final class CaveWorld implements CaveView, TerrainView {
    private NavReader reader = new NavReader(McNavWorld.get().world(false));
    private int y;

    CaveWorld(double y) {
        this.y = (int) Math.floor(y);
    }

    /** Reads the blocks as they are now; {@code y}: the height flown at. */
    void refresh(double y) {
        this.reader = new NavReader(McNavWorld.get().world(false));
        this.y = (int) Math.floor(y);
    }

    @Override
    public int cell(int x, int y, int z) {
        int e = this.reader.entry(x, y, z);
        if (Nav.unknown(e)) {
            return CaveView.UNKNOWN;
        }
        if (Nav.dangerous(e)) {
            return HAZARD;
        }
        if (Nav.shape(e) == Nav.SHAPE_OPEN && !Nav.liquid(e) && !Nav.has(e, Nav.F_SLOW)) {
            return OPEN;
        }
        return Nav.shape(e) == Nav.SHAPE_FULL && !Nav.has(e, Nav.F_LOW_STEP) ? FLOOR : ROCK;
    }

    @Override
    public int ground(int x, int z) {
        int at = this.cell(x, this.y, z);
        if (at == CaveView.UNKNOWN) {
            return TerrainView.UNKNOWN;
        }
        int step = at == OPEN ? -1 : 1;
        for (int y = this.y; y > 0 && y < 128; y += step) {
            int next = this.cell(x, y + step, z);
            if (step < 0 ? next != OPEN : next == OPEN) {
                return step < 0 ? y : y + 1;
            }
        }
        return VOID;
    }

    @Override
    public Surface surface(int x, int z) {
        int g = this.ground(x, z);
        return !TerrainView.known(g) ? Surface.NONE : switch (this.cell(x, g - 1, z)) {
            case FLOOR -> Surface.SOLID;
            case OPEN, CaveView.UNKNOWN -> Surface.NONE;
            default -> Surface.HAZARD;
        };
    }
}
