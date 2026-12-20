package com.mentalfrostbyte.jello.ai.render;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiRibbonTest {
    /** A level walk of 30 blocks at feet height 64, its surface {@code over} above the feet. */
    private static AiRoute walk(double over) {
        List<BlockPos> path = new ArrayList<>();
        for (int x = 0; x < 30; x++) {
            path.add(new BlockPos(x, 64, 0));
        }

        AiRoute route = AiRoute.of(path);
        route.top = route.y.clone();
        for (int i = 0; i < route.n; i++) {
            route.top[i] += over;
        }

        return route;
    }

    @Test
    void theLineLiesAboveTheWaterItCrosses() {
        AiRoute water = walk(8.0 / 9.0);
        for (int k = 0; k < water.sn; k++) {
            assertTrue(AiRibbon.lift(water, k, 65.6) > 64.0 + 8.0 / 9.0);
            assertEquals(water.sy[k] + 0.32, AiRibbon.lift(water, k, 64.4), 1.0E-9); // from below, the surface would hide it
        }
    }

    @Test
    void onDryGroundAndUnderWaterItKeepsItsHeight() {
        for (double over : new double[]{0.0, 1.0}) {
            AiRoute route = walk(over);
            for (int k = 0; k < route.sn; k++) {
                assertEquals(route.sy[k] + 0.32, AiRibbon.lift(route, k, 65.6), 1.0E-9);
            }
        }
    }
}
