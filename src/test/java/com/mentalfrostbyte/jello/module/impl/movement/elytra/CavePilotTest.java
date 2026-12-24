package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import org.junit.jupiter.api.Test;

import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Trips under the roof of a made-up Nether ({@link CaveSim}). */
class CavePilotTest {
    private static final FlightPilot.Config DEFAULT = new FlightPilot.Config(40, true, 4, 20);

    private static CaveSim trip(long seed, double open, FlightPilot.Config config, int rockets, int uses, double[] off) {
        CaveSim sim = new CaveSim(CaveSim.nether(seed, open)).onAFloorNear(0, 0);
        sim.rockets = rockets;
        sim.uses = uses;
        double tx = sim.x + 500 * Math.cos(seed);
        double tz = sim.z + 500 * Math.sin(seed);
        CavePilot pilot = new CavePilot(config, tx, Double.NaN, tz, sim);
        sim.fly(pilot, 5000);
        assertEquals(FlightPilot.Result.LANDED, pilot.result(), "seed " + seed + " " + pilot.phase() + " " + pilot.note() + " at " + sim.x + " " + sim.y + " " + sim.z
                + " spot " + pilot.spot() + " rockets " + sim.rockets + " ticks " + sim.ticks + " off " + sim.distanceTo(tx, tz) + " v " + sim.vy);
        assertFalse(sim.inLava, "seed " + seed + " in lava");
        off[0] = sim.distanceTo(tx, tz);
        return sim;
    }

    @Test
    void fliesThroughOpenCavesUnhurt() {
        LongStream.rangeClosed(1, 16).parallel().forEach(seed -> {
            double[] off = new double[1];
            CaveSim sim = trip(seed, 0.12, DEFAULT, 64, 400, off);
            assertEquals(0, sim.damage + sim.wallDamage, 0.01, "seed " + seed + " hurt");
            assertTrue(off[0] < 30, "seed " + seed + " came down " + off[0] + " away");
        });
    }

    /** Where it is tight it may give up and land on the way, and brush a wall, but never badly. */
    @Test
    void tightCavesDontKill() {
        LongStream.rangeClosed(1, 12).parallel().forEach(seed -> {
            CaveSim sim = trip(seed, -0.12, DEFAULT, 64, 400, new double[1]);
            assertTrue(sim.damage + sim.wallDamage < 10, "seed " + seed + " hurt " + (sim.damage + sim.wallDamage));
        });
    }

    @Test
    void landsOnTheWayWithFewRocketsOrAWornElytra() {
        LongStream.rangeClosed(1, 8).parallel().forEach(seed -> {
            assertTrue(trip(seed, 0.12, DEFAULT, 6, 400, new double[1]).damage < 0.01, "seed " + seed + " few rockets");
            assertTrue(trip(seed, 0.12, DEFAULT, 64, 32, new double[1]).uses > 1, "seed " + seed + " worn elytra");
        });
    }

    @Test
    void findsTheFloorOfAKnownHeight() {
        CaveSim sim = new CaveSim(CaveSim.nether(2)).onAFloorNear(0, 0);
        CaveSim at = new CaveSim(sim.blocks).onAFloorNear(300, 0);
        CavePilot pilot = new CavePilot(DEFAULT, at.x, at.y, at.z, sim);
        sim.fly(pilot, 3000);
        assertEquals(FlightPilot.Result.LANDED, pilot.result());
        assertTrue(Math.abs(sim.y - at.y) <= 10 && sim.distanceTo(at.x, at.z) < 16, "came down at " + sim.x + " " + sim.y + " " + sim.z
                + ", not " + at.x + " " + at.y + " " + at.z);
    }

    @Test
    void takesOffOnlyWhereThereIsRoom() {
        // A corridor three high, opening into a hall from x = 20 on.
        CaveSim sim = new CaveSim((x, y, z) -> y < 60 || y > 100 || Math.abs(z) > 40 || x < 20 && (y > 62 || Math.abs(z) > 1) ? CaveView.FLOOR
                : CaveView.OPEN).standing(5, 60, 0);
        assertFalse(CavePilot.canTakeOff(sim, sim.x, sim.y, sim.z, 500, 0));
        LandingFinder.Spot spot = CavePilot.takeOffSpot(sim, sim.x, sim.y, sim.z, 500, 0, 32);
        assertNotNull(spot);
        assertTrue(spot.x() >= 20, "take-off at " + spot);
        assertNull(CavePilot.takeOffSpot(sim, 40.5, 60, 0.5, 500, 0, 32), "right here will do");
    }
}
