package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.plan.NavReader;
import com.mentalfrostbyte.jello.ai.plan.TestWorld;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Look angles, faces that can really be hit, and the Turner's pace. */
class AimTest {

    @Test
    void anglesFollowMinecraft() {
        assertEquals(0f, Aim.yaw(0, 1), 1e-4);
        assertEquals(90f, Aim.yaw(-1, 0), 1e-4);
        assertEquals(-90f, Aim.yaw(1, 0), 1e-4);
        assertEquals(90f, Aim.pitch(0, -1, 0), 1e-4);
        assertEquals(-45f, Aim.pitch(1, 1, 0), 1e-4);
        assertEquals(-170f, Aim.wrap(190f), 1e-4);
        assertEquals(170f, Aim.wrap(-190f), 1e-4);
        assertEquals(20f, Aim.off(170f, 0f, -170f, 0f), 1e-4);
    }

    @Test
    void hitsOnlyAFaceInSightAndReach() {
        TestWorld w = new TestWorld().floor(-1).set(2, 1, 0, '#');
        Probe probe = new NavReader(w)::entry;
        assertEquals(4, Aim.hitFace(probe, 0.5, 1.62, 0.5, 2, 1, 0, Aim.REACH));
        assertEquals(-1, Aim.hitFace(probe, -5.5, 1.62, 0.5, 2, 1, 0, Aim.REACH));
        w.set(1, 1, 0, '#');
        probe = new NavReader(w)::entry;
        assertEquals(-1, Aim.hitFace(probe, 0.5, 1.62, 0.5, 2, 1, 0, Aim.REACH));
        // From above, the top face shows.
        assertEquals(1, Aim.hitFace(probe, 2.5, 3.62, 0.5, 2, 1, 0, Aim.REACH));
    }

    @Test
    void bridgingNeedsTheEdge() {
        TestWorld w = new TestWorld().fill(-32, -1, -32, 0, -1, 32, '#');
        Probe probe = new NavReader(w)::entry;
        // From the middle of the last block the side of it is out of sight; from over the edge it shows.
        assertEquals(-1, Aim.placeSide(probe, 0.5, 1.62, 0.5, 1, -1, 0, Aim.REACH));
        assertEquals(4, Aim.placeSide(probe, 1.25, 1.62, 0.5, 1, -1, 0, Aim.REACH));
    }

    @Test
    void neverClicksBlocksThatDoSomething() {
        TestWorld w = new TestWorld().set(2, -1, 0, 'B');
        Probe probe = new NavReader(w)::entry;
        assertEquals(-1, Aim.placeSide(probe, 0.5, 1.62, 0.5, 1, -1, 0, Aim.REACH));
        w.set(2, -1, 0, '#');
        probe = new NavReader(w)::entry;
        assertEquals(5, Aim.placeSide(probe, 0.5, 1.62, 0.5, 1, -1, 0, Aim.REACH));
    }

    @Test
    void humanTurnsEaseInWithoutSnapping() {
        Turner turner = new Turner(Turner.Mode.HUMAN, new Random(7));
        float yaw = 0;
        float pitch = 0;
        int ticks = 0;
        double fastest = 0;
        while (Aim.off(yaw, pitch, 180f, 30f) > 0 && ticks < 100) {
            turner.turn(yaw, pitch, 180f, 30f);
            fastest = Math.max(fastest, Math.hypot(Aim.wrap(turner.yaw() - yaw), turner.pitch() - pitch));
            yaw = turner.yaw();
            pitch = turner.pitch();
            ticks++;
        }
        assertTrue(ticks > 6 && ticks < 40, "ticks " + ticks);
        assertTrue(fastest <= Turner.HUMAN_MAX * 1.15 + 0.5, "fastest " + fastest);
    }

    @Test
    void quickTurnsFasterAndYawStaysContinuous() {
        Turner quick = new Turner(Turner.Mode.QUICK, new Random(7));
        quick.turn(0, 0, 180f, 0);
        assertEquals(Turner.QUICK_MAX, Math.abs(quick.yaw()), 1e-3);
        quick.turn(170f, 0, -170f, 0);
        assertEquals(190f, quick.yaw(), 1e-3);
    }
}
