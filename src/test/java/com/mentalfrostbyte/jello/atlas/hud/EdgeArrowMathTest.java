package com.mentalfrostbyte.jello.atlas.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EdgeArrowMathTest {
    private static final float E = 1.0E-3F;

    @Test
    void ovalPointsLieOnTheOvalAlongTheDirection() {
        float rx = 400.0F;
        float ry = 290.0F;
        assertPoint(EdgeArrowMath.onOval(1, 0, rx, ry), rx, 0);
        assertPoint(EdgeArrowMath.onOval(-5, 0, rx, ry), -rx, 0);
        assertPoint(EdgeArrowMath.onOval(0, 1, rx, ry), 0, ry);
        assertPoint(EdgeArrowMath.onOval(0, -0.2F, rx, ry), 0, -ry);
        for (int degrees = 0; degrees < 360; degrees += 15) {
            double a = Math.toRadians(degrees);
            float dx = (float) Math.cos(a);
            float dy = (float) Math.sin(a);
            float[] at = EdgeArrowMath.onOval(dx, dy, rx, ry);
            double on = at[0] * at[0] / (rx * rx) + at[1] * at[1] / (ry * ry);
            assertEquals(1.0, on, 1.0E-4, "on the oval at " + degrees);
            // same direction as asked
            assertEquals(Math.atan2(dy, dx), Math.atan2(at[1], at[0]), 1.0E-4);
        }
    }

    @Test
    void noDirectionPointsDown() {
        assertPoint(EdgeArrowMath.onOval(0, 0, 100, 50), 0, 50);
        assertPoint(EdgeArrowMath.onBox(0, 0, 100, 50), 0, 50);
    }

    @Test
    void boxPointsSitOnTheNearestEdge() {
        assertPoint(EdgeArrowMath.onBox(1, 0, 914, 494), 914, 0);
        assertPoint(EdgeArrowMath.onBox(0, -1, 914, 494), 0, -494);
        float[] corner = EdgeArrowMath.onBox(1, 1, 100, 50);
        assertEquals(50.0F, corner[0], E);
        assertEquals(50.0F, corner[1], E);
        float[] wide = EdgeArrowMath.onBox(-3, 1, 100, 50);
        assertEquals(-100.0F, wide[0], E);
        assertEquals(100.0F / 3.0F, wide[1], E);
    }

    @Test
    void theOvalFollowsTheScreenHeight() {
        float[] oval = EdgeArrowMath.oval(1080.0F);
        assertEquals(291.6F, oval[1], 0.01F);
        assertEquals(291.6F * EdgeArrowMath.OVAL_WIDE, oval[0], 0.01F);
    }

    @Test
    void insideKeepsAnInset() {
        assertTrue(EdgeArrowMath.inside(10, 10, 100, 100, 0));
        assertFalse(EdgeArrowMath.inside(-1, 10, 100, 100, 0));
        assertFalse(EdgeArrowMath.inside(5, 50, 100, 100, 6));
        assertTrue(EdgeArrowMath.inside(100, 100, 100, 100, 0));
    }

    private static void assertPoint(float[] at, float x, float y) {
        assertEquals(x, at[0], E);
        assertEquals(y, at[1], E);
    }
}
