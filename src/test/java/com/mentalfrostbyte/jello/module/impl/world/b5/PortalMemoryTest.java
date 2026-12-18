package com.mentalfrostbyte.jello.module.impl.world.b5;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortalMemoryTest {
    private static final UUID OLD = UUID.randomUUID();
    private static final UUID OWN = UUID.randomUUID();

    /** The inside of a standard 4 x 5 frame: 2 wide, 3 high, along X, bottom at y = 65. */
    private static PortalMemory.Portal portal(int x, int z) {
        Set<BlockPos> blocks = new HashSet<>();
        for (int dx = 0; dx < 2; dx++) {
            for (int dy = 0; dy < 3; dy++) {
                blocks.add(new BlockPos(x + dx, 65 + dy, z));
            }
        }
        return PortalMemory.shape(new BlockPos(x + 1, 67, z), blocks::contains);
    }

    @Test
    void aPortalsShapeIsItsBoxAndTheMiddleOfItsBottomRow() {
        PortalMemory.Portal portal = portal(10, 20);
        assertEquals(new BlockPos(10, 65, 20), portal.min());
        assertEquals(new BlockPos(11, 67, 20), portal.max());
        assertEquals(new BlockPos(10, 65, 20), portal.spot());
        assertNull(PortalMemory.shape(new BlockPos(0, 0, 0), pos -> false));
    }

    @Test
    void nothingChangesWhileEveryPortalIsStillThere() {
        List<PortalMemory.Saved> saved = List.of(new PortalMemory.Saved(OLD, new BlockPos(10, 65, 20), true),
                new PortalMemory.Saved(OWN, new BlockPos(30, 65, 20), true));
        assertTrue(PortalMemory.tidy(portal(10, 20), saved, pos -> true).nothing());
        // a hub: the portal beside this one still stands
        assertTrue(PortalMemory.tidy(portal(30, 20), saved, pos -> true).nothing());
    }

    @Test
    void aPortalThatMovedTakesItsWaypointAlong() {
        List<PortalMemory.Saved> saved = List.of(new PortalMemory.Saved(OLD, new BlockPos(10, 65, 20), true));
        assertEquals(new PortalMemory.Tidy(OLD, List.of()), PortalMemory.tidy(portal(30, 20), saved, pos -> false));
    }

    @Test
    void whenTheNewPortalHasItsOwnTheGoneOneIsRemoved() {
        List<PortalMemory.Saved> saved = List.of(new PortalMemory.Saved(OLD, new BlockPos(10, 65, 20), true),
                new PortalMemory.Saved(OWN, new BlockPos(30, 65, 20), true));
        assertEquals(new PortalMemory.Tidy(null, List.of(OLD)),
                PortalMemory.tidy(portal(30, 20), saved, pos -> !pos.equals(new BlockPos(10, 65, 20))));
    }

    @Test
    void namedOrFarWaypointsAreLeftAlone() {
        List<PortalMemory.Saved> named = List.of(new PortalMemory.Saved(OLD, new BlockPos(10, 65, 20), false));
        assertTrue(PortalMemory.tidy(portal(30, 20), named, pos -> false).nothing());
        List<PortalMemory.Saved> far = List.of(new PortalMemory.Saved(OLD, new BlockPos(100, 65, 20), true));
        assertTrue(PortalMemory.tidy(portal(30, 20), far, pos -> false).nothing());
    }
}
