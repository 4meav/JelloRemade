package com.mentalfrostbyte.jello.ai.exec;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Steering against vanilla's boat: friction 0.9 on speed and spin, a key adds one degree a tick, rowing 0.04. */
class HelmTest {
    /** Rows to (tx, tz) from the origin, bow at {@code yaw}; returns the ticks it took, and fails when it never gets there. */
    private static int row(boolean legit, double yaw, double tx, double tz, double widest) {
        Helm helm = new Helm(legit);
        double x = 0;
        double z = 0;
        double vx = 0;
        double vz = 0;
        double spin = 0;
        for (int t = 1; t < 2000; t++) {
            double want = Math.toDegrees(Math.atan2(-(tx - x), tz - z));
            double off = ((want - yaw) % 360 + 540) % 360 - 180;
            helm.tick(off, spin);
            vx *= 0.9;
            vz *= 0.9;
            spin *= 0.9;
            spin += (helm.right() ? 1 : 0) - (helm.left() ? 1 : 0);
            yaw += spin;
            double f = helm.row() ? 0.04 : helm.left() != helm.right() ? 0.005 : 0;
            vx -= Math.sin(Math.toRadians(yaw)) * f;
            vz += Math.cos(Math.toRadians(yaw)) * f;
            x += vx;
            z += vz;
            double along = (x * tx + z * tz) / Math.hypot(tx, tz);
            double side = Math.abs(x * tz - z * tx) / Math.hypot(tx, tz);
            if (along > 5) {
                assertTrue(side < widest, "off the line by " + side + " at " + along);
            }
            if (Math.hypot(tx - x, tz - z) < 1) {
                return t;
            }
        }
        throw new AssertionError("never got there");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void getsThereFromAnyHeading(boolean legit) {
        for (int yaw = -180; yaw < 180; yaw += 15) {
            int ticks = row(legit, yaw, 60, 80, 8);
            assertTrue(ticks < 100 * 2.5 * 1.35 + 60, "yaw " + yaw + " took " + ticks);
        }
    }

    @Test
    void staysNearTheLineWhenItStartsStraight() {
        double yaw = Math.toDegrees(Math.atan2(-60, 80));
        assertTrue(row(false, yaw, 60, 80, 1.5) < 300);
        assertTrue(row(true, yaw, 60, 80, 3) < 320);
    }
}
