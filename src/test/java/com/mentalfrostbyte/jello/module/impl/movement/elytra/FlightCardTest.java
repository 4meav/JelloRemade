package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.api.FlightView;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The E1 Profile card's words and side view, and the sky ribbon's course: everything but the drawing. */
class FlightCardTest {
    private static final FlightView.Course STRAIGHT = new FlightView.Course(FlightView.Course.Shape.STRAIGHT, 1000.0, 0.0, 0.0, 0.0, 0.0);

    private static FlightView view(FlightView.Phase phase, FlightView.Note note, FlightView.@Nullable Landing landing,
                                   FlightView.Course course, int cruiseY, int loadedAhead, List<Integer> ground) {
        return new FlightView(phase, note, 1000.0, 0.0, "Home", landing, course, cruiseY, 146, loadedAhead,
                new FlightView.Profile(0.0, 0.0, 1.0, 0.0, 8, ground), 1240.0, 41, 23, 4, 2, 312, 41);
    }

    private static FlightView cruise(FlightView.Note note) {
        return view(FlightView.Phase.CRUISE, note, null, STRAIGHT, 186, 256, List.of(120, 130, 146));
    }

    // ---- words ------------------------------------------------------------------------------------------------------

    @Test
    void theStateWordAndColourFollowThePhase() {
        assertEquals(new FlightCardText.State("Cruising", FlightCardText.Tone.BLUE), FlightCardText.state(cruise(FlightView.Note.NONE)));
        assertEquals(FlightCardText.Tone.AMBER, FlightCardText.state(view(FlightView.Phase.CLIMB, FlightView.Note.NONE, null, STRAIGHT,
                186, 256, List.of())).tone());
        assertEquals("Climbing", FlightCardText.state(view(FlightView.Phase.TAKE_OFF, FlightView.Note.NONE, null, STRAIGHT,
                186, 256, List.of())).word());
        assertEquals("Holding", FlightCardText.state(view(FlightView.Phase.HOLD, FlightView.Note.NONE, null, STRAIGHT,
                186, 256, List.of())).word());
        assertEquals(new FlightCardText.State("Landing", FlightCardText.Tone.MINT), FlightCardText.state(view(FlightView.Phase.LAND,
                FlightView.Note.NONE, null, STRAIGHT, 186, 256, List.of())));
        // the "landing now" notes win over any phase
        for (FlightView.Note note : List.of(FlightView.Note.ELYTRA_LOW, FlightView.Note.NO_PROGRESS, FlightView.Note.LANDING_SHORT)) {
            assertEquals(new FlightCardText.State("Landing now", FlightCardText.Tone.CORAL), FlightCardText.state(cruise(note)));
            assertEquals("—", FlightCardText.eta(cruise(note)));
        }
    }

    @Test
    void theStatusLineSaysWhy() {
        assertEquals("Cruising at Y 186 · 40 over the highest ground", FlightCardText.status(cruise(FlightView.Note.NONE)));
        assertEquals("Climbing to Y 186", FlightCardText.status(view(FlightView.Phase.CLIMB, FlightView.Note.NONE, null, STRAIGHT,
                186, 256, List.of())));
        assertEquals("Taking off", FlightCardText.status(view(FlightView.Phase.TAKE_OFF, FlightView.Note.NONE, null, STRAIGHT,
                186, 256, List.of())));
        assertEquals("Landing at Home", FlightCardText.status(view(FlightView.Phase.DESCEND, FlightView.Note.NONE,
                new FlightView.Landing(1000, 64, 0, false, false), STRAIGHT, 186, 256, List.of())));
        assertEquals("Water landing", FlightCardText.status(view(FlightView.Phase.LAND, FlightView.Note.NONE,
                new FlightView.Landing(1000, 62, 0, true, false), STRAIGHT, 186, 256, List.of())));
        assertEquals("Landing short · Home is out of reach", FlightCardText.status(cruise(FlightView.Note.LANDING_SHORT)));
        assertEquals("Chunks ahead not loaded · slowing down", FlightCardText.status(cruise(FlightView.Note.CHUNKS_NOT_LOADED)));
        assertEquals("No spare rockets · gliding only", FlightCardText.status(cruise(FlightView.Note.OUT_OF_ROCKETS)));
        assertEquals(FlightCardText.Tone.AMBER, FlightCardText.statusTone(cruise(FlightView.Note.OUT_OF_ROCKETS)));
        assertEquals(FlightCardText.Tone.BLUE, FlightCardText.statusTone(cruise(FlightView.Note.PULLING_UP)));
        assertEquals("Cruising", FlightCardText.status(view(FlightView.Phase.CRUISE, FlightView.Note.NONE, null, STRAIGHT,
                FlightView.UNKNOWN, 256, List.of())));
    }

    @Test
    void numbersReadAsOnTheBoard() {
        assertEquals("1,240", FlightCardText.distance(1239.6));
        assertEquals("0", FlightCardText.distance(-3.0));
        assertEquals("0:41", FlightCardText.clock(41));
        assertEquals("5:12", FlightCardText.clock(312));
        assertEquals("1:02:03", FlightCardText.clock(3723));
        assertEquals("23 · 4 spare", FlightCardText.rockets(23, 4));
        assertEquals("12 · no spare", FlightCardText.rockets(12, 0));
        assertEquals("52 · Y 186", FlightCardText.height(186.4, 134));
        assertEquals("Y 186", FlightCardText.height(186.4, FlightView.UNKNOWN));
        FlightView v = cruise(FlightView.Note.NONE);
        assertFalse(FlightCardText.rocketsShort(v));
        assertTrue(FlightCardText.rocketsShort(new FlightView(v.phase(), v.note(), 0, 0, "", null, STRAIGHT, 0, 0, 0, v.profile(),
                0, 0, 5, 4, 2, 0, 0)));
        assertTrue(FlightCardText.elytraShort(new FlightView(v.phase(), v.note(), 0, 0, "", null, STRAIGHT, 0, 0, 0, v.profile(),
                0, 0, 0, 0, 0, 30, 41)));
        // landing now: the distance is to the target, the trip that is cut short
        assertEquals(1000.0, FlightCardText.shownDistance(cruise(FlightView.Note.ELYTRA_LOW), 0.0, 0.0), 1.0E-9);
        assertEquals(1240.0, FlightCardText.shownDistance(cruise(FlightView.Note.NONE), 0.0, 0.0), 1.0E-9);
    }

    // ---- side view --------------------------------------------------------------------------------------------------

    @Test
    void longProfilesAreReadDownKeepingTheHighestGround() {
        List<Integer> ground = new ArrayList<>();
        for (int i = 0; i < 128; i++) {
            ground.add(i == 7 ? 200 : i >= 120 ? FlightView.UNKNOWN : 60);
        }
        ground.set(100, FlightView.VOID);
        ground.set(101, FlightView.VOID);
        List<Integer> columns = FlightCardProfile.columns(ground);
        assertEquals(FlightCardProfile.MAX_COLUMNS, columns.size());
        assertEquals(200, columns.get(3));
        assertEquals(60, columns.get(4));
        assertEquals(FlightView.VOID, columns.get(50));
        assertEquals(FlightView.UNKNOWN, columns.get(63));
        assertEquals(List.of(1, 2), FlightCardProfile.columns(List.of(1, 2)));
    }

    @Test
    void theCourseClimbsLevelsAndGlidesDown() {
        // from Y 100, climb to 140 at 1 in 1.5 (60 blocks), level, glide 1 in 8 down to 64 at 1000 ahead
        double[] c = FlightCardProfile.course(FlightView.Phase.CLIMB, 140, 1000.0, 64.0, 100.0, 1200.0);
        assertArrayEquals(new double[]{0, 100, 60, 140, 1000 - 76 * 8, 140, 1000, 64}, c, 1.0E-9);
        // cruising 10 below the cruise height: back up as gently as the glide, not the take-off climb
        assertArrayEquals(new double[]{0, 130, 80, 140, 300, 140}, FlightCardProfile.course(FlightView.Phase.CRUISE, 140, Double.NaN,
                Double.NaN, 130.0, 300.0), 1.0E-9);
        // no landing: level to the end of the stretch
        assertArrayEquals(new double[]{0, 140, 300, 140}, FlightCardProfile.course(FlightView.Phase.CRUISE, 140, Double.NaN,
                Double.NaN, 140.0, 300.0), 1.0E-9);
        // descending: straight for the spot
        assertArrayEquals(new double[]{0, 120, 50, 64}, FlightCardProfile.course(FlightView.Phase.DESCEND, 140, 50.0, 64.0,
                120.0, 300.0), 1.0E-9);
        // a spot too close to level out: climb then straight down, still going forward
        double[] close = FlightCardProfile.course(FlightView.Phase.CRUISE, 140, 40.0, 64.0, 100.0, 300.0);
        for (int i = 2; i < close.length; i += 2) {
            assertTrue(close[i] > close[i - 2], "ahead goes forward");
        }
        assertEquals(64.0, close[close.length - 1], 1.0E-9);
        // no cruise height yet: level at your height
        assertArrayEquals(new double[]{0, 90, 300, 90}, FlightCardProfile.course(FlightView.Phase.TAKE_OFF, FlightView.UNKNOWN,
                Double.NaN, Double.NaN, 90.0, 300.0), 1.0E-9);
    }

    @Test
    void theSideViewPlacesYouTheSpotAndTheLoadedEdge() {
        List<Integer> ground = new ArrayList<>();
        for (int i = 0; i < 33; i++) {
            ground.add(i < 25 ? 100 : FlightView.UNKNOWN);
        }
        FlightView v = view(FlightView.Phase.CRUISE, FlightView.Note.NONE, new FlightView.Landing(127, 100, 0, false, true),
                STRAIGHT, 150, 200, ground);
        FlightCardProfile.Shape s = FlightCardProfile.of(v, 150.0, 0.0F, 0.0F, 256.0F + FlightCardProfile.INSET, 64.0F);
        assertEquals(33, s.columns());
        assertEquals(FlightCardProfile.INSET, s.youX(), 1.0E-4);
        assertEquals(FlightCardProfile.INSET + 127.5F, s.landingX(), 1.0E-3);
        assertEquals(FlightCardProfile.INSET + 25 * 8.0F, s.edgeX(), 1.0E-3);
        assertEquals(FlightCardProfile.Kind.UNKNOWN, s.kinds()[30]);
        assertTrue(s.youY() < s.groundTop()[0], "you fly above the ground");
        assertTrue(Float.isNaN(s.flagX()), "the target is past the stretch drawn");
        // the line ends on the spot
        assertEquals(s.landingY(), s.line()[s.line().length - 1], 1.0E-3);
        float[][] parts = FlightCard.splitAt(new float[]{0, 0, 10, 10, 20, 0}, 15.0F);
        assertArrayEquals(new float[]{0, 0, 10, 10, 15, 5}, parts[0], 1.0E-4F);
        assertArrayEquals(new float[]{15, 5, 20, 0}, parts[1], 1.0E-4F);
        assertEquals(0, FlightCard.splitAt(new float[]{0, 0, 10, 10}, Float.NaN)[1].length);
    }

    @Test
    void theEditorSampleIsACruise() {
        FlightView sample = FlightCard.sample();
        assertTrue(sample.flying());
        assertEquals("Cruising", FlightCardText.state(sample).word());
        FlightCardProfile.Shape s = FlightCardProfile.of(sample, 186.0, 16.0F, 80.0F, 348.0F, 63.0F);
        assertFalse(Float.isNaN(s.landingX()));
        assertFalse(Float.isNaN(s.flagX()));
        assertTrue(Float.isNaN(s.edgeX()));
    }

    // ---- sky ribbon -------------------------------------------------------------------------------------------------

    @Test
    void theRibbonRunsToTheLoadedEdgeThenBeads() {
        FlightView v = view(FlightView.Phase.CRUISE, FlightView.Note.CHUNKS_NOT_LOADED, null, STRAIGHT, 150, 300, List.of());
        SkyRibbon.Plan plan = SkyRibbon.plan(v, 0.0, 150.0, 0.0);
        assertNotNull(plan);
        assertEquals(0.0, plan.strip().getFirst().s());
        assertEquals(SkyRibbon.FULL, plan.strip().getLast().x(), 1.0E-6);
        for (int i = 1; i < plan.strip().size(); i++) {
            assertTrue(plan.strip().get(i).s() > plan.strip().get(i - 1).s());
            assertEquals(150.0, plan.strip().get(i).y(), 1.0E-9);
        }
        assertTrue(plan.strip().size() > 20 && plan.strip().size() < 80, "points " + plan.strip().size());
        // beads every 14 from 230 to the edge at 300
        assertEquals(5, plan.beads().size());
        assertEquals(SkyRibbon.FULL + SkyRibbon.BEAD_STEP, plan.beads().getFirst().x(), 1.0E-6);
        assertNotNull(plan.edge());
        assertEquals(300.0, plan.edge().x(), 1.0E-6);
        assertTrue(plan.notLoaded());
        assertNull(plan.landing());

        // nothing loaded: no strip, still the pin
        SkyRibbon.Plan none = SkyRibbon.plan(view(FlightView.Phase.TAKE_OFF, FlightView.Note.NONE, null, STRAIGHT, 150, 0, List.of()),
                0.0, 64.0, 0.0);
        assertNotNull(none);
        assertTrue(none.strip().isEmpty());
        assertNull(SkyRibbon.plan(FlightView.NONE, 0.0, 64.0, 0.0));
    }

    @Test
    void theRibbonEndsOnTheLandingSpot() {
        FlightView.Landing spot = new FlightView.Landing(99, 64, 0, false, false);
        FlightView v = view(FlightView.Phase.CRUISE, FlightView.Note.NONE, spot, STRAIGHT, 100, 400, List.of());
        List<SkyRibbon.Point> course = SkyRibbon.course(v, 0.5, 100.0, 0.5);
        SkyRibbon.Point last = course.getLast();
        assertEquals(99.5, last.x(), 1.0E-9);
        assertEquals(64.0, last.y(), 1.0E-9);
        SkyRibbon.Plan plan = SkyRibbon.plan(v, 0.5, 100.0, 0.5);
        assertNotNull(plan);
        assertEquals(FlightCardText.Tone.MINT.argb, plan.ring());
        assertEquals(64.0, plan.strip().getLast().y(), 1.0E-9);
        assertNull(plan.edge());
        assertTrue(plan.beads().isEmpty());
        SkyRibbon.Plan low = SkyRibbon.plan(view(FlightView.Phase.CRUISE, FlightView.Note.ELYTRA_LOW, spot, STRAIGHT, 100, 400,
                List.of()), 0.5, 100.0, 0.5);
        assertNotNull(low);
        assertEquals(FlightCardText.Tone.CORAL.argb, low.ring());
    }

    @Test
    void aSpiralRisesOneAndAHalfTurnsAnticlockwiseThenLeaves() {
        FlightView.Course spiral = new FlightView.Course(FlightView.Course.Shape.SPIRAL, 1000.0, 0.0, 0.0, 0.0, 20.0);
        FlightView v = view(FlightView.Phase.CLIMB, FlightView.Note.CLIMBING, null, spiral, 160, 256, List.of());
        List<SkyRibbon.Point> course = SkyRibbon.course(v, 20.0, 100.0, 0.0);
        double turned = 0.0;
        double last = 0.0;
        int ring = 0;
        for (int i = 1; i < course.size(); i++) {
            SkyRibbon.Point p = course.get(i);
            if (Math.abs(Math.hypot(p.x(), p.z()) - 20.0) > 1.0E-6) {
                break;
            }
            double a = Math.atan2(p.z(), p.x());
            double step = a - last;
            step = step < -Math.PI ? step + Math.PI * 2.0 : step > Math.PI ? step - Math.PI * 2.0 : step;
            assertTrue(step > 0.0, "anticlockwise, as the pilot circles");
            turned += step;
            last = a;
            ring++;
        }
        assertTrue(turned >= Math.PI * 3.0 - 1.0E-6 && turned < Math.PI * 5.0, "turned " + turned);
        assertTrue(ring >= 48);
        // risen to the cruise height on the ring, then level on to the destination
        assertEquals(160.0, course.get(ring).y(), 1.0E-9);
        assertEquals(1000.0, course.getLast().x(), 1.0E-6);
        assertEquals(160.0, course.getLast().y(), 1.0E-9);
        // it leaves heading for the destination: the ring's last point is where the orbit points at it (+x)
        SkyRibbon.Point exit = course.get(ring);
        assertEquals(0.0, exit.x(), 1.0E-6);
        assertEquals(-20.0, exit.z(), 1.0E-6);

        FlightView.Course circle = new FlightView.Course(FlightView.Course.Shape.CIRCLE, 0.0, 0.0, 0.0, 0.0, 12.0);
        List<SkyRibbon.Point> hold = SkyRibbon.course(view(FlightView.Phase.HOLD, FlightView.Note.WAITING_FOR_CHUNKS, null, circle,
                FlightView.UNKNOWN, 256, List.of()), 12.0, 90.0, 0.0);
        assertEquals(SkyRibbon.RING_SEGMENTS + 1, hold.size());
        for (SkyRibbon.Point p : hold) {
            assertEquals(90.0, p.y(), 1.0E-9);
        }
    }

    @Test
    void aRealFlightAlwaysHasACourseFromYou() {
        FlightSim sim = new FlightSim((x, z) -> x > 200 && x < 260 ? 150 : 64).at(0.5, 0.5);
        sim.rockets = 32;
        FlightPilot pilot = new FlightPilot(new FlightPilot.Config(40, true, 4, 20), 600.5, 0.5);
        int plans = 0;
        RoughRockets.Tracker rough = new RoughRockets.Tracker();
        while (sim.ticks < 12_000 && pilot.phase() != FlightPilot.Phase.DONE) {
            sim.step(pilot.tick(sim.input(), sim));
            FlightView v = FlightViews.of(pilot, sim, sim.x, sim.y, sim.z, "Home", sim.rockets, 4, sim.uses, rough);
            SkyRibbon.Plan plan = SkyRibbon.plan(v, sim.x, sim.y, sim.z);
            if (!v.flying()) {
                assertNull(plan);
                continue;
            }
            assertNotNull(plan);
            plans++;
            if (!plan.strip().isEmpty()) {
                assertEquals(sim.x, plan.strip().getFirst().x(), 1.0E-9);
                for (SkyRibbon.Point p : plan.strip()) {
                    assertTrue(Math.hypot(p.x() - sim.x, p.z() - sim.z) <= SkyRibbon.FULL + 1.0E-6);
                    assertFalse(Double.isNaN(p.y()));
                }
            }
            FlightCardProfile.Shape shape = FlightCardProfile.of(v, sim.y, 16.0F, 80.0F, 348.0F, 63.0F);
            for (int i = 0; i + 1 < shape.line().length; i += 2) {
                assertFalse(Float.isNaN(shape.line()[i]) || Float.isNaN(shape.line()[i + 1]));
            }
        }
        assertTrue(plans > 100);
    }
}
