package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Whole trips, flown by the pilot over made-up terrain with vanilla's maths ({@link FlightSim}). */
class FlightPilotTest {
    private static final FlightPilot.Config DEFAULT = new FlightPilot.Config(40, true, 4, 20);

    /** Rolling hills, a 150-high ridge across the course at x 560-640, and scattered 6-high tree clumps. */
    static int hills(int x, int z) {
        int g = (int) (70 + 10 * Math.sin(x / 53.0) * Math.cos(z / 41.0) + 6 * Math.sin((x + z) / 97.0));
        if (x > 560 && x < 640) {
            g = Math.max(g, 150 - Math.abs(x - 600) / 4);
        }
        return trees(x, z) != 0 ? g + 6 : g;
    }

    /** The tree clumps of {@link #hills}: leaves on top. */
    static int trees(int x, int z) {
        return (FlightSim.hash(x >> 2, z >> 2) & 63) == 0 ? 1 : 0;
    }

    /** {@link #hills} with its trees as leaves, as the game's heightmap and block check see them. */
    static FlightSim hillsSim() {
        FlightSim sim = new FlightSim(FlightPilotTest::hills);
        sim.leaves = FlightPilotTest::trees;
        return sim;
    }

    private static void assertSafeLanding(FlightSim sim, FlightPilot pilot) {
        assertEquals(FlightPilot.Result.LANDED, pilot.result(), "result after " + sim.ticks + " ticks, phase " + pilot.phase());
        assertEquals(0.0, sim.damage, "fall damage (touchdown sink " + sim.touchdownSink + ")");
        assertEquals(0.0, sim.wallDamage, "wall damage");
        assertTrue(sim.touchdownSink < GlideModel.SAFE_SINK, "touchdown sink " + sim.touchdownSink);
    }

    @Test
    void fliesOverHillsAndARidgeAndLandsNearTheTarget() {
        FlightSim sim = hillsSim().at(0.5, 0.5);
        sim.rockets = 64;
        FlightPilot pilot = new FlightPilot(DEFAULT, 1250.5, 40.5);
        sim.fly(pilot, 12_000);
        assertSafeLanding(sim, pilot);
        assertTrue(sim.distanceTo(1250.5, 40.5) <= 20.0, "landed " + sim.distanceTo(1250.5, 40.5) + " from the target");
        assertTrue(pilot.spot() != null && pilot.spot().distanceTo(sim.x, sim.z) <= 5.0, "landed off the spot");
        assertTrue(sim.rockets >= DEFAULT.keepSpare(), "spares used: " + sim.rockets + " left");
        assertTrue(sim.ticks < 20 * 120, "took " + sim.ticks / 20 + " s");
    }

    @Test
    void circlesWhileChunksAheadLoadAndStillArrives() {
        FlightSim sim = hillsSim().at(0.5, 0.5);
        sim.rockets = 64;
        sim.loadLag = 100;
        FlightPilot pilot = new FlightPilot(DEFAULT, 1250.5, 40.5);
        sim.fly(pilot, 20_000);
        assertSafeLanding(sim, pilot);
        assertTrue(sim.heldTicks > 0, "never waited for chunks");
        assertTrue(sim.distanceTo(1250.5, 40.5) <= 20.0, "landed " + sim.distanceTo(1250.5, 40.5) + " from the target");
    }

    @Test
    void glidesWithoutRocketsWhenHighEnough() {
        FlightSim sim = new FlightSim((x, z) -> 64).gliding(0.5, 200.0, 0.5, 1.0);
        FlightPilot pilot = new FlightPilot(DEFAULT, 0.5, 1000.5);
        sim.fly(pilot, 12_000);
        assertSafeLanding(sim, pilot);
        assertTrue(sim.distanceTo(0.5, 1000.5) <= 20.0, "landed " + sim.distanceTo(0.5, 1000.5) + " from the target");
    }

    @Test
    void landsShortSafelyWhenOutOfReach() {
        FlightSim sim = new FlightSim((x, z) -> 64).gliding(0.5, 150.0, 0.5, 1.0);
        FlightPilot pilot = new FlightPilot(DEFAULT, 0.5, 3000.5);
        sim.fly(pilot, 12_000);
        assertSafeLanding(sim, pilot);
        assertEquals(FlightPilot.Note.LANDING_SHORT, pilot.note());
    }

    @Test
    void neverLandsInLava() {
        FlightSim sim = new FlightSim((x, z) -> 64).at(0.5, 0.5);
        sim.rockets = 32;
        sim.hazard = (x, z) -> Math.hypot(x - 600, z) < 12 ? 1 : 0;
        FlightPilot pilot = new FlightPilot(DEFAULT, 600.5, 0.5);
        sim.fly(pilot, 12_000);
        assertSafeLanding(sim, pilot);
        assertNotEquals(TerrainView.Surface.HAZARD, sim.surface((int) Math.floor(sim.x), (int) Math.floor(sim.z)));
    }

    @Test
    void landsInWaterWhenThatIsAllThereIs() {
        FlightSim sim = new FlightSim((x, z) -> x > 300 ? 62 : 64).at(0.5, 0.5);
        sim.rockets = 32;
        sim.water = (x, z) -> x > 300 ? 1 : 0;
        FlightPilot pilot = new FlightPilot(DEFAULT, 800.5, 0.5);
        sim.fly(pilot, 12_000);
        assertEquals(FlightPilot.Result.LANDED, pilot.result());
        assertTrue(sim.inWater);
        assertEquals(0.0, sim.damage);
    }

    @Test
    void aTargetOnTheBeachLandsAFewBlocksInland() {
        // the sea starts at x 603; the target is on the beach two blocks from it
        FlightSim sim = new FlightSim((x, z) -> x > 602 ? 62 : 64).at(0.5, 0.5);
        sim.rockets = 32;
        sim.water = (x, z) -> x > 602 ? 1 : 0;
        FlightPilot pilot = new FlightPilot(DEFAULT, 600.5, 0.5);
        sim.fly(pilot, 12_000);
        assertSafeLanding(sim, pilot);
        assertFalse(sim.inWater);
        LandingFinder.Spot spot = pilot.spot();
        assertTrue(spot != null && spot.dry(), "spot " + spot);
        assertTrue(spot.x() <= 602 - LandingFinder.DRY, "spot at x " + spot.x());
        assertTrue(sim.distanceTo(600.5, 0.5) <= 20.0, "landed " + sim.distanceTo(600.5, 0.5) + " from the target");
    }

    @Test
    void fliesOnTheNetherRoof() {
        FlightSim sim = new FlightSim((x, z) -> 128).gliding(0.5, 132.0, 0.5, 0.5);
        sim.rockets = 32;
        FlightPilot pilot = new FlightPilot(DEFAULT, 0.5, 600.5);
        sim.fly(pilot, 12_000);
        assertSafeLanding(sim, pilot);
        assertTrue(sim.distanceTo(0.5, 600.5) <= 20.0);
    }

    @Test
    void crossesTheEndVoidToAnIsland() {
        FlightSim sim = new FlightSim((x, z) -> Math.hypot(x, z) < 150 ? 60 : Math.hypot(x - 900, z) < 70 ? 64 : TerrainView.VOID)
                .at(0.5, 0.5);
        sim.rockets = 64;
        FlightPilot pilot = new FlightPilot(DEFAULT, 900.5, 0.5);
        sim.fly(pilot, 12_000);
        assertSafeLanding(sim, pilot);
        assertTrue(sim.distanceTo(900.5, 0.5) <= 20.0);
    }

    @Test
    void landsBeforeTheElytraWearsOut() {
        FlightSim sim = hillsSim().at(0.5, 0.5);
        sim.rockets = 64;
        sim.uses = 60;
        FlightPilot pilot = new FlightPilot(DEFAULT, 4000.5, 0.5);
        sim.fly(pilot, 12_000);
        assertSafeLanding(sim, pilot);
        assertEquals(FlightPilot.Note.ELYTRA_LOW, pilot.note());
        assertTrue(sim.uses > 1, "the elytra wore out in the air");
    }

    @Test
    void takesOffFromTheGroundWithJumpsAndARocket() {
        FlightSim sim = new FlightSim((x, z) -> 64).at(0.5, 0.5);
        sim.rockets = 8;
        FlightPilot pilot = new FlightPilot(DEFAULT, 0.5, 2000.5);
        for (int i = 0; i < 200; i++) {
            sim.step(pilot.tick(sim.input(), sim));
        }
        assertTrue(sim.gliding, "not gliding after 10 s");
        assertTrue(sim.y > 90.0, "only climbed to " + sim.y);
        assertEquals(FlightPilot.Phase.CRUISE, pilot.phase());
    }

    @Test
    void takesOffStraightUpBesideATree() {
        // a tree clump right in front, towards the target
        FlightSim sim = new FlightSim((x, z) -> Math.abs(x) <= 2 && z >= 2 && z <= 5 ? 72 : 64).at(0.5, 0.5);
        sim.rockets = 8;
        FlightPilot pilot = new FlightPilot(DEFAULT, 0.5, 2000.5);
        for (int i = 0; i < 200; i++) {
            sim.step(pilot.tick(sim.input(), sim));
        }
        assertTrue(sim.gliding, "not gliding after 10 s");
        assertEquals(0.0, sim.wallDamage, "flew into the tree");
        assertTrue(sim.y > 90.0, "only climbed to " + sim.y);
    }

    @Test
    void spiralsUpACliffTooSteepToClimbStraight() {
        // a 120-high wall 30 blocks ahead of the take-off
        FlightSim sim = new FlightSim((x, z) -> z >= 30 && z < 400 ? 184 : 64).at(0.5, 0.5);
        sim.rockets = 64;
        FlightPilot pilot = new FlightPilot(DEFAULT, 0.5, 900.5);
        boolean spiralled = false;
        while (sim.ticks < 12_000 && pilot.phase() != FlightPilot.Phase.DONE) {
            sim.step(pilot.tick(sim.input(), sim));
            spiralled |= pilot.note() == FlightPilot.Note.CLIMBING;
        }
        assertTrue(spiralled, "never spiralled");
        assertSafeLanding(sim, pilot);
        assertTrue(sim.distanceTo(0.5, 900.5) <= 20.0, "landed " + sim.distanceTo(0.5, 900.5) + " from the target");
    }

    @Test
    void aStopOverTheSeaLandsOnDryLandNotInTheWaterBelow() {
        // cruising out to sea (land up to z 0; the target 3000 blocks out, not loaded): stopped well past the shore, it
        // turns back and lands on dry land
        FlightSim sim = new FlightSim((x, z) -> z > 0 ? 62 : 64).gliding(0.5, 150.0, 60.5, 1.0);
        sim.rockets = 16;
        sim.water = (x, z) -> z > 0 ? 1 : 0;
        FlightPilot pilot = new FlightPilot(DEFAULT, 0.5, 3000.5);
        sim.fly(pilot, 40);
        assertTrue(sim.z > FlightPilot.SEARCH_RADIUS + LandingFinder.DRY && !sim.onGround, "out at sea at z " + sim.z);
        pilot.stopHere(sim, sim.input());
        assertEquals(FlightPilot.Note.STOPPED, pilot.note());
        sim.fly(pilot, 12_000);
        assertSafeLanding(sim, pilot);
        assertFalse(sim.inWater);
        LandingFinder.Spot spot = pilot.spot();
        assertTrue(spot != null && spot.dry() && spot.z() <= -LandingFinder.DRY, "spot " + spot);
        assertEquals(FlightPilot.Note.STOPPED, pilot.note());
    }

    @Test
    void aStopFarOutAtSeaComesDownInTheWater() {
        // no land within reach: the water below (the autopilot keeps the player afloat), not a long glide to nowhere
        FlightSim sim = new FlightSim((x, z) -> z > 0 ? 62 : 64).gliding(0.5, 150.0, 400.5, 1.0);
        sim.water = (x, z) -> z > 0 ? 1 : 0;
        FlightPilot pilot = new FlightPilot(DEFAULT, 0.5, 3000.5);
        sim.fly(pilot, 40);
        pilot.stopHere(sim, sim.input());
        sim.fly(pilot, 12_000);
        assertEquals(FlightPilot.Result.LANDED, pilot.result());
        assertTrue(sim.inWater);
        assertEquals(0.0, sim.damage);
    }

    @Test
    void dropsFromHighUpBeforeTheElytraWearsOut() {
        // high over the plain with 25 seconds of elytra left: a slow landing alone would take over 30
        FlightSim sim = new FlightSim((x, z) -> 64).gliding(0.5, 250.0, 0.5, 1.5);
        sim.uses = 26;
        FlightPilot pilot = new FlightPilot(DEFAULT, 0.5, 3000.5);
        sim.fly(pilot, 12_000);
        assertSafeLanding(sim, pilot);
        assertEquals(FlightPilot.Note.ELYTRA_LOW, pilot.note());
        assertTrue(sim.uses > 1, "the elytra wore out in the air");
    }

    @Test
    void randomTripsAllLandSafely() {
        java.util.Random random = new java.util.Random(11);
        for (int i = 0; i < 24; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double distance = 300 + random.nextDouble() * 1500;
            int sx = random.nextInt(2000) - 1000;
            int sz = random.nextInt(2000) - 1000;
            double tx = Math.floor(sx + Math.cos(angle) * distance) + 0.5;
            double tz = Math.floor(sz + Math.sin(angle) * distance) + 0.5;
            FlightSim sim = hillsSim();
            if (random.nextBoolean()) {
                sim.gliding(sx + 0.5, Math.max(100 + random.nextInt(150), hills(sx, sz) + 10), sz + 0.5, random.nextDouble() * 1.5);
                sim.rockets = random.nextInt(40);
            } else {
                sim.at(sx + 0.5, sz + 0.5);
                sim.rockets = 8 + random.nextInt(56);
            }
            sim.loadLag = random.nextInt(3) == 0 ? random.nextInt(150) : 0;
            FlightPilot.Config config = new FlightPilot.Config(20 + random.nextInt(60), true, random.nextInt(6), 20);
            FlightPilot pilot = new FlightPilot(config, tx, tz);
            sim.fly(pilot, 30_000);
            String trip = "trip " + i + " from " + sx + "," + sz + " to " + tx + "," + tz + ": ";
            assertEquals(FlightPilot.Result.LANDED, pilot.result(), trip + "result");
            assertEquals(0.0, sim.damage + sim.wallDamage, trip + "damage");
            if (pilot.note() == FlightPilot.Note.NONE) {
                assertTrue(sim.distanceTo(tx, tz) <= 25.0, trip + "landed " + sim.distanceTo(tx, tz) + " from the target");
            }
        }
    }

    @Test
    void orbitKeepsTheCircle() {
        FlightPilot.Input in = new FlightPilot.Input(40.0, 100.0, 0.0, 0.0, 0.0, 1.0, 0.0F, 0.0F, false, true, false, false, 0, 100);
        // on the circle due east of the centre, anticlockwise from above (+x to +z is clockwise in Minecraft's view):
        // the tangent there points along +z or -z, never back towards the centre
        float yaw = FlightPilot.orbitYaw(in, 0.0, 0.0, 40.0);
        GlideModel.Motion look = GlideModel.look(yaw, 0.0);
        assertTrue(Math.abs(look.x()) < 0.05, "should run along the circle, x " + look.x());
    }
}
