package com.mentalfrostbyte.jello.module.impl.render.culling;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OcclusionRayTest {
    /** Opaque blocks given as "x,y,z". */
    private static OcclusionRay.Opacity blocks(String... positions) {
        Set<String> set = new HashSet<>(Set.of(positions));
        return (x, y, z) -> set.contains(x + "," + y + "," + z);
    }

    /** A wall of stone at x = 5, from y = -10 to 10 and z = -10 to 10. */
    private static final OcclusionRay.Opacity WALL = (x, y, z) -> x == 5 && Math.abs(y) <= 10 && Math.abs(z) <= 10;

    @Test
    void aWallBetweenHides() {
        assertFalse(OcclusionRay.clear(0.5, 0.5, 0.5, 10.5, 0.5, 0.5, WALL));
        assertFalse(OcclusionRay.clear(0.5, 1.62, 0.5, 9.2, -0.4, 3.7, WALL));
    }

    @Test
    void openAirAndGoingAroundTheWallAreClear() {
        assertTrue(OcclusionRay.clear(0.5, 0.5, 0.5, 10.5, 0.5, 0.5, blocks()));
        assertTrue(OcclusionRay.clear(0.5, 0.5, 0.5, 10.5, 0.5, 30.5, WALL), "passes x = 5 at z = 14, past the wall");
        assertTrue(OcclusionRay.clear(0.5, 0.5, 0.5, 4.5, 0.5, 0.5, WALL), "stops short of the wall");
    }

    @Test
    void theStartAndEndBlocksNeverCount() {
        // Camera inside stone, target point inside stone: only the blocks between count.
        assertTrue(OcclusionRay.clear(0.5, 0.5, 0.5, 3.5, 0.5, 0.5, blocks("0,0,0", "3,0,0")));
        assertFalse(OcclusionRay.clear(0.5, 0.5, 0.5, 3.5, 0.5, 0.5, blocks("0,0,0", "2,0,0", "3,0,0")));
        assertTrue(OcclusionRay.clear(0.2, 0.2, 0.2, 0.8, 0.9, 0.7, blocks("0,0,0")), "start and end in the same block");
    }

    @Test
    void negativeCoordinatesAndEveryDirection() {
        OcclusionRay.Opacity pillar = blocks("-3,64,-3");
        assertFalse(OcclusionRay.clear(-0.5, 64.5, -0.5, -5.5, 64.5, -5.5, pillar));
        assertFalse(OcclusionRay.clear(-5.5, 64.5, -5.5, -0.5, 64.5, -0.5, pillar));
        assertTrue(OcclusionRay.clear(-0.5, 64.5, -0.5, -5.5, 70.5, -5.5, pillar));
        assertFalse(OcclusionRay.clear(-2.5, 70.5, -2.5, -2.5, 60.5, -2.5, pillar), "straight down");
        assertTrue(OcclusionRay.clear(-3.5, 70.5, -3.5, -3.5, 60.5, -3.5, pillar), "straight down beside it (block -4)");
    }

    @Test
    void aBoxIsVisibleIfAnyCornerIs() {
        // A box behind the wall, poking out past its top edge (y up to 11.5): a corner line clears.
        double[] poking = {9.0, 9.0, -0.5, 10.0, 11.5, 0.5};
        assertTrue(CullingWorker.visible(0.5, 11.2, 0.5, poking, 0, WALL));
        double[] behind = {9.0, 0.0, -0.5, 10.0, 2.0, 0.5};
        assertFalse(CullingWorker.visible(0.5, 1.6, 0.5, behind, 0, WALL));
        assertTrue(CullingWorker.visible(9.5, 1.0, 0.0, behind, 0, WALL), "camera inside the box");
    }

    @Test
    void aBoxSeenOnlyThroughAWindowIsVisible() {
        // The wall at x = 5 with a one-block hole at (5, 0, 0), straight ahead. The box behind it is big and off to one
        // side: its centre and all 8 corners are behind stone, and only the middle of its near face shows through the hole.
        OcclusionRay.Opacity window = (x, y, z) -> WALL.opaque(x, y, z) && !(x == 5 && y == 0 && z == 0);
        double[] box = {9.0, -5.0, -5.0, 10.0, 2.0, 2.0};
        assertTrue(CullingWorker.visible(0.5, 0.5, 0.5, box, 0, window));
        assertFalse(CullingWorker.visible(0.5, 0.5, 0.5, box, 0, WALL), "the same box with the hole closed");
    }
}
