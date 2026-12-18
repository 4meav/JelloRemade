package com.mentalfrostbyte.jello.module.impl.render.b5;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkinVoxelsTest {
    private static final int OPAQUE = 0xFF336699;

    private static int[] skin() {
        return new int[64 * 64];
    }

    @Test
    void aSkinWithoutAnOuterLayerHasNoVoxels() {
        assertTrue(SkinVoxels.build(skin(), 64, 64, SkinVoxels.HAT).isEmpty());
    }

    @Test
    void oneFrontPixelIsOneCubeInFrontOfTheFaceShowingAllButItsBack() {
        int[] argb = skin();
        // the hat's front face starts at (40, 8); its top-left pixel sits at the head's top-left front corner
        argb[8 * 64 + 40] = OPAQUE;
        List<SkinVoxels.Voxel> voxels = SkinVoxels.build(argb, 64, 64, SkinVoxels.HAT);
        assertEquals(1, voxels.size());
        SkinVoxels.Voxel voxel = voxels.get(0);
        assertEquals(-4, voxel.x());
        assertEquals(-8, voxel.y());
        assertEquals(-5, voxel.z());
        assertEquals(40, voxel.pu());
        assertEquals(8, voxel.pv());
        assertEquals(0, voxel.faces() & SkinVoxels.SOUTH, "the face against the head is not drawn");
        assertEquals(SkinVoxels.DOWN | SkinVoxels.UP | SkinVoxels.NORTH | SkinVoxels.WEST | SkinVoxels.EAST, voxel.faces());
    }

    @Test
    void neighboursHideTheFacesBetweenThem() {
        int[] argb = skin();
        argb[8 * 64 + 40] = OPAQUE;
        argb[8 * 64 + 41] = OPAQUE;
        List<SkinVoxels.Voxel> voxels = SkinVoxels.build(argb, 64, 64, SkinVoxels.HAT);
        assertEquals(2, voxels.size());
        assertEquals(0, voxels.get(0).faces() & SkinVoxels.EAST);
        assertEquals(0, voxels.get(1).faces() & SkinVoxels.WEST);
    }

    @Test
    void faintPixelsAreHolesAndOldSkinsHaveOnlyAHat() {
        int[] argb = skin();
        argb[8 * 64 + 40] = 0x10FFFFFF;
        assertTrue(SkinVoxels.build(argb, 64, 64, SkinVoxels.HAT).isEmpty());
        assertTrue(SkinVoxels.build(new int[64 * 32], 64, 32, SkinVoxels.JACKET).isEmpty());
    }

    @Test
    void aFullJacketIsAHollowShell() {
        int[] argb = skin();
        java.util.Arrays.fill(argb, OPAQUE);
        List<SkinVoxels.Voxel> voxels = SkinVoxels.build(argb, 64, 64, SkinVoxels.JACKET);
        // 2 x (8x4) top and bottom + 2 x (4x12) sides + 2 x (8x12) front and back
        assertEquals(2 * 32 + 2 * 48 + 2 * 96, voxels.size());
    }
}
