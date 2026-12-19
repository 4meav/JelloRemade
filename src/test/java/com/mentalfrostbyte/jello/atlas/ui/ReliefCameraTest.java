package com.mentalfrostbyte.jello.atlas.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A right-click on the 3D relief finds the ground under it: the camera's way from the screen back to the world. */
class ReliefCameraTest {
    private static ReliefView.Camera camera(float yaw, float pitch) {
        return new ReliefView.Camera(-160, 96, 320, 240, 40, 68, 118, 1.6F, yaw, 316, 0, 960, 720, pitch);
    }

    @Test
    void theSpotUnderTheCursorComesBack() {
        float[] screen = new float[3];
        double[] world = new double[2];
        for (float yaw : new float[]{0, 37, 135, 250, 359}) {
            for (float pitch : new float[]{18, 52, 85}) {
                ReliefView.Camera camera = camera(yaw, pitch);
                for (double[] at : new double[][]{{0, 70, 200}, {-150, 118, 100}, {155, 44, 330}, {12.5, 64, 216.5}}) {
                    camera.project(at[0], at[1], at[2], screen, 0);
                    assertTrue(camera.unproject(screen[0], screen[1], at[1], world));
                    assertEquals(at[0], world[0], 0.1, () -> "x at yaw " + yaw + ", pitch " + pitch);
                    assertEquals(at[2], world[1], 0.1, () -> "z at yaw " + yaw + ", pitch " + pitch);
                }
            }
        }
    }

    @Test
    void theSkyIsNoSpot() {
        // far over the horizon at the lowest tilt
        assertFalse(camera(0, 18).unproject(796, -4000, 64, new double[2]));
    }
}
