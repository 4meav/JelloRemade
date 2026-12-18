package com.mentalfrostbyte.jello.ui6.gfx;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RibbonStripTest {
    @Test
    void facingTheCameraAcrossIsPerpendicularToTheLineAndTheView() {
        RibbonStrip strip = new RibbonStrip();
        // a line running away from the camera along +z, 2 below and 3 to the side
        for (int i = 0; i < 4; i++) {
            strip.add(3.0, -2.0, 5.0 + i * 2.0, 1.0F);
        }

        strip.prepare(RibbonStrip.Facing.CAMERA);
        for (int i = 0; i < 4; i++) {
            double x = 3.0;
            double y = -2.0;
            double z = 5.0 + i * 2.0;
            assertEquals(1.0, Math.sqrt(strip.ax[i] * strip.ax[i] + strip.ay[i] * strip.ay[i] + strip.az[i] * strip.az[i]), 1.0E-9);
            assertEquals(0.0, strip.az[i], 1.0E-9);
            assertEquals(0.0, strip.ax[i] * x + strip.ay[i] * y + strip.az[i] * z, 1.0E-9);
        }
    }

    @Test
    void lyingFlatAcrossIsLevelAndPerpendicularToTheLine() {
        RibbonStrip strip = new RibbonStrip();
        strip.add(0.0, -1.0, 0.0, 1.0F).add(3.0, 0.0, 4.0, 1.0F);
        strip.prepare(RibbonStrip.Facing.UP);
        for (int i = 0; i < 2; i++) {
            assertEquals(0.0, strip.ay[i], 1.0E-9);
            assertEquals(0.0, strip.ax[i] * 3.0 + strip.az[i] * 4.0, 1.0E-9);
            assertEquals(1.0, Math.hypot(strip.ax[i], strip.az[i]), 1.0E-9);
        }
    }

    @Test
    void lookingStraightAlongTheLineFallsBackToLevel() {
        RibbonStrip strip = new RibbonStrip();
        strip.add(0.0, 0.0, 2.0, 1.0F).add(0.0, 0.0, 4.0, 1.0F);
        strip.prepare(RibbonStrip.Facing.CAMERA);
        assertEquals(0.0, strip.ay[0], 1.0E-9);
        assertEquals(1.0, Math.abs(strip.ax[0]), 1.0E-9);
    }

    @Test
    void profilesAndAlpha() {
        RibbonStrip.Profile soft = RibbonStrip.Profile.soft(0xD93B99FD, 0xFFDDEEFF, 0.55);
        assertEquals(0x003B99FD, soft.colors()[0]);
        assertEquals(0xFFDDEEFF, soft.colors()[2]);
        assertEquals(0x803B99FD, RibbonStrip.scale(0xFF3B99FD, 0.5F) & 0xFFFFFFFF);
        assertEquals(0x003B99FD, RibbonStrip.scale(0xFF3B99FD, -1.0F));
        assertThrows(IllegalArgumentException.class, () -> new RibbonStrip.Profile(new double[]{0.0}, new int[]{0}, false));
    }

    @Test
    void growsPastItsFirstArrays() {
        RibbonStrip strip = new RibbonStrip();
        for (int i = 0; i < 200; i++) {
            strip.add(i, 0.0, 10.0, 1.0F);
        }

        assertEquals(200, strip.size());
        strip.prepare(RibbonStrip.Facing.UP);
        assertEquals(1.0, Math.abs(strip.az[199]), 1.0E-9);
        assertEquals(0, strip.clear().size());
    }
}
