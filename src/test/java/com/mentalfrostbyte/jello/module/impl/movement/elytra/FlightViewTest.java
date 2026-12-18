package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.api.FlightView;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The {@link FlightView} snapshot the flight card and the path ribbon draw from. */
class FlightViewTest {
    private static final FlightPilot.Config DEFAULT = new FlightPilot.Config(40, true, 4, 20);

    private static FlightView view(FlightPilot pilot, FlightSim sim) {
        return FlightViews.of(pilot, sim, sim.x, sim.y, sim.z, "Home", sim.rockets, 4, sim.uses);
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
