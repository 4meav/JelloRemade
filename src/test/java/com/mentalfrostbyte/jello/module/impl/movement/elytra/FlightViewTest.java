package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import com.mentalfrostbyte.jello.ai.api.FlightView;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The {@link FlightView} snapshot the flight card and the path ribbon draw from. */
class FlightViewTest {
    private static final FlightPilot.Config DEFAULT = new FlightPilot.Config(40, true, 4, 20);

    /** One flight per test: JUnit makes a new instance for each. */
    private final RoughRockets.Tracker rough = new RoughRockets.Tracker();

    private FlightView view(FlightPilot pilot, FlightSim sim) {
        return FlightViews.of(pilot, sim, sim.x, sim.y, sim.z, "Home", sim.rockets, 4, sim.uses, this.rough);
    }

    @Test
    void theViewFollowsATrip() {
        FlightSim sim = new FlightSim((x, z) -> 64).at(0.5, 0.5);
        sim.rockets = 32;
        FlightPilot pilot = new FlightPilot(DEFAULT, 600.5, 0.5);
        Set<FlightView.Phase> phases = EnumSet.noneOf(FlightView.Phase.class);
        int firstEta = -1;
        int lastEta = -1;
        boolean sawLanding = false;
        while (sim.ticks < 12_000 && pilot.phase() != FlightPilot.Phase.DONE) {
            sim.step(pilot.tick(sim.input(), sim));
            FlightView view = view(pilot, sim);
            if (pilot.phase() == FlightPilot.Phase.DONE) {
                assertSame(FlightView.NONE, view);
                break;
            }
            assertTrue(view.flying());
            assertEquals(FlightViews.phase(pilot.phase()), view.phase());
            assertEquals("Home", view.label());
            assertEquals(600.5, view.targetX());
            phases.add(view.phase());

            FlightView.Profile profile = view.profile();
            assertEquals(FlightViews.PROFILE_STEP, profile.step());
            assertTrue(profile.ground().size() >= 1 && profile.ground().size() <= FlightViews.PROFILE_REACH / FlightViews.PROFILE_STEP + 1);
            assertEquals(64, profile.ground().getFirst());
            for (int ground : profile.ground()) {
                assertTrue(ground == 64 || ground == FlightView.UNKNOWN, "ground " + ground);
            }
            double length = Math.hypot(profile.dirX(), profile.dirZ());
            assertTrue(length == 0.0 || Math.abs(length - 1.0) < 1.0E-9);

            if (view.landing() != null) {
                sawLanding = true;
                assertFalse(view.landing().water());
                assertEquals(view.landing().x() + 0.5, view.course().toX());
                assertEquals(view.landing().z() + 0.5, view.course().toZ());
            }
            assertEquals(Math.hypot(view.course().toX() - sim.x, view.course().toZ() - sim.z), view.distanceLeft(), 1.0E-9);
            assertTrue(view.etaSeconds() >= 0 && view.rocketsNeeded() >= 0 && view.elytraSecondsNeeded() >= 0);
            if (firstEta < 0 && view.phase() == FlightView.Phase.CRUISE) {
                firstEta = view.etaSeconds();
            }
            lastEta = view.etaSeconds();
        }
        assertEquals(FlightPilot.Result.LANDED, pilot.result());
        assertTrue(phases.containsAll(EnumSet.of(FlightView.Phase.TAKE_OFF, FlightView.Phase.CRUISE, FlightView.Phase.LAND)), phases.toString());
        assertTrue(sawLanding, "no landing spot shown");
        assertTrue(firstEta > lastEta, "ETA " + firstEta + " -> " + lastEta);
    }

    @Test
    void theSpiralShowsInTheCourse() {
        FlightSim sim = new FlightSim((x, z) -> z >= 30 && z < 400 ? 184 : 64).at(0.5, 0.5);
        sim.rockets = 64;
        FlightPilot pilot = new FlightPilot(DEFAULT, 0.5, 900.5);
        boolean spiral = false;
        while (sim.ticks < 12_000 && pilot.phase() != FlightPilot.Phase.DONE) {
            sim.step(pilot.tick(sim.input(), sim));
            FlightView view = view(pilot, sim);
            if (view.course().shape() == FlightView.Course.Shape.SPIRAL) {
                spiral = true;
                assertEquals(FlightPilot.SPIRAL_RADIUS, view.course().radius());
                assertEquals(FlightView.Note.CLIMBING, view.note());
            }
        }
        assertTrue(spiral, "never showed the spiral");
    }

    @Test
    void aWaterLandingSaysSo() {
        FlightSim sim = new FlightSim((x, z) -> x > 300 ? 62 : 64).at(0.5, 0.5);
        sim.rockets = 32;
        sim.water = (x, z) -> x > 300 ? 1 : 0;
        FlightPilot pilot = new FlightPilot(DEFAULT, 800.5, 0.5);
        boolean water = false;
        while (sim.ticks < 12_000 && pilot.phase() != FlightPilot.Phase.DONE) {
            sim.step(pilot.tick(sim.input(), sim));
            FlightView.Landing landing = view(pilot, sim).landing();
            water |= landing != null && landing.water();
        }
        assertTrue(water);
    }

    @Test
    void theProfileMarksUnloadedAndVoidColumns() {
        TerrainView terrain = new TerrainView() {
            @Override
            public int ground(int x, int z) {
                return x > 100 ? UNKNOWN : x >= 50 && x < 60 ? VOID : 70;
            }

            @Override
            public Surface surface(int x, int z) {
                return Surface.SOLID;
            }
        };
        FlightView.Profile profile = FlightViews.profile(terrain, 0.5, 0.5, 300.5, 0.5);
        assertEquals(1.0, profile.dirX());
        assertEquals(0.0, profile.dirZ());
        List<Integer> ground = profile.ground();
        assertEquals(FlightViews.PROFILE_REACH / FlightViews.PROFILE_STEP + 1, ground.size());
        assertEquals(70, ground.get(0));
        assertEquals(FlightView.VOID, ground.get(7)); // x 56.5
        assertEquals(70, ground.get(8)); // x 64.5
        assertEquals(FlightView.UNKNOWN, ground.get(13)); // x 104.5
        assertFalse(FlightView.known(ground.get(7)));

        // short of the look-ahead it stops at the destination; over it, one sample and no direction
        assertEquals(6, FlightViews.profile(terrain, 0.5, 0.5, 40.5, 0.5).ground().size());
        FlightView.Profile here = FlightViews.profile(terrain, 0.5, 0.5, 0.5, 0.5);
        assertEquals(List.of(70), here.ground());
        assertEquals(0.0, here.dirX());
    }

    @Test
    void anEstimateBeforeTakeOff() {
        FlightSim flat = new FlightSim((x, z) -> 64);
        FlightEstimate e = FlightViews.estimate(flat, 0.5, 64.0, 0.5, 600.5, 0.5, FlightView.UNKNOWN, 40, 23, 2, 300, null);
        assertTrue(e.available());
        assertTrue(e.canFly());
        assertEquals(600.0, e.distance(), 1.0E-9);
        assertEquals(104, e.cruiseY());
        TripEstimate trip = TripEstimate.of(600.0, 64.0, 104, 64);
        assertEquals(trip.seconds(), e.airSeconds());
        assertEquals(trip.rockets(), e.rocketsNeeded());
        assertEquals(trip.usesNeeded(), e.elytraSecondsNeeded());
        assertEquals(23, e.rockets());
        assertEquals(2, e.rocketsKept());
        assertEquals(300, e.elytraSeconds());
        // 600 blocks in at most 64 columns: one every 10 blocks
        assertEquals(10, e.profile().step());
        assertEquals(61, e.profile().ground().size());
        assertEquals(1.0, e.profile().dirX());

        // a short trip keeps the 8-block step; a long one stays within 64 columns
        assertEquals(FlightViews.PROFILE_STEP, FlightViews.estimate(flat, 0.5, 64.0, 0.5, 40.5, 0.5, FlightView.UNKNOWN, 40, 0, 0, 0, null).profile().step());
        FlightEstimate far = FlightViews.estimate(flat, 0.5, 64.0, 0.5, 0.5, 5000.5, FlightView.UNKNOWN, 40, 0, 0, 0, null);
        assertTrue(far.profile().ground().size() <= FlightEstimate.PROFILE_COLUMNS, "" + far.profile().ground().size());
        assertTrue(far.rocketsNeeded() > e.rocketsNeeded());

        // a refusal comes with the numbers
        FlightEstimate refused = FlightViews.estimate(flat, 0.5, 64.0, 0.5, 600.5, 0.5, FlightView.UNKNOWN, 40, 0, 0, 300, "Need rockets");
        assertTrue(refused.available());
        assertFalse(refused.canFly());
        assertEquals("Need rockets", refused.refusal());
        assertEquals(e.airSeconds(), refused.airSeconds());
        assertFalse(FlightEstimate.UNAVAILABLE.available());
    }

    @Test
    void anEstimateUsesOnlyTheLoadedGround() {
        // a 150-high ridge at x 300..310, loaded only up to x 200; the place's chunk isn't loaded either
        TerrainView terrain = new TerrainView() {
            @Override
            public int ground(int x, int z) {
                return x > 200 ? UNKNOWN : 70;
            }

            @Override
            public Surface surface(int x, int z) {
                return Surface.SOLID;
            }
        };
        FlightEstimate e = FlightViews.estimate(terrain, 0.5, 70.0, 0.5, 900.5, 0.5, 120, 40, 0, 0, 0, null);
        assertEquals(110, e.cruiseY());
        assertEquals(TripEstimate.of(900.0, 70.0, 110, 120).seconds(), e.airSeconds());
        assertEquals(70, e.profile().ground().getFirst());
        assertEquals(FlightView.UNKNOWN, e.profile().ground().getLast());
    }

    @Test
    void aPreviewDrawsTheTripBeforeTakeOff() {
        // flat ground loaded within 200 blocks of the origin
        TerrainView terrain = new TerrainView() {
            @Override
            public int ground(int x, int z) {
                return Math.hypot(x, z) > 200 ? UNKNOWN : 64;
            }

            @Override
            public Surface surface(int x, int z) {
                return TerrainView.known(this.ground(x, z)) ? Surface.SOLID : Surface.NONE;
            }
        };
        // a place in loaded ground: the landing is where the pilot would land, the ribbon reaches it
        FlightEstimate near = FlightViews.estimate(terrain, 0.5, 64.0, 0.5, 120.5, 0.5, FlightView.UNKNOWN, 40, 23, 2, 300, null);
        FlightView v = FlightPreview.view(terrain, near, 0.5, 0.5, 120.5, 0.5, "Village");
        assertTrue(v.flying());
        assertEquals(FlightView.Phase.TAKE_OFF, v.phase());
        assertEquals("Village", v.label());
        assertNotNull(v.landing());
        assertTrue(v.landing().provisional());
        assertEquals(near.cruiseY(), v.cruiseY());
        assertEquals(near.rocketsNeeded(), v.rocketsNeeded());
        assertEquals(120, v.loadedAhead());
        SkyRibbon.Plan plan = SkyRibbon.plan(v, 0.5, 64.0, 0.5);
        assertNotNull(plan);
        assertFalse(plan.strip().isEmpty());

        // a place past the loaded ground: no landing yet, the loaded part ends where the chunks do
        FlightEstimate far = FlightViews.estimate(terrain, 0.5, 64.0, 0.5, 600.5, 0.5, FlightView.UNKNOWN, 40, 23, 2, 300, null);
        FlightView farView = FlightPreview.view(terrain, far, 0.5, 0.5, 600.5, 0.5, "Home");
        assertNull(farView.landing());
        assertEquals(200, farView.loadedAhead());
    }

    @Test
    void everyPhaseAndNoteHasItsName() {
        for (FlightPilot.Phase phase : FlightPilot.Phase.values()) {
            FlightView.Phase mapped = FlightViews.phase(phase);
            assertNotNull(mapped);
            assertEquals(phase == FlightPilot.Phase.DONE ? "IDLE" : phase.name(), mapped.name());
        }
        for (FlightPilot.Note note : FlightPilot.Note.values()) {
            assertEquals(note.name(), FlightViews.note(note).name());
        }
        assertFalse(FlightView.NONE.flying());
    }
}
