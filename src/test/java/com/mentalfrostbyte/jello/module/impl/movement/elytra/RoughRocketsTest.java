package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import com.mentalfrostbyte.jello.ai.api.FlightView;
import com.mentalfrostbyte.jello.ai.api.FlightView.RoughRocketPoint;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rough "about here" rocket points on {@link FlightEstimate} and {@link FlightView}. */
class RoughRocketsTest {
    @Test
    void theClimbsRocketsComeFirstThenTheCruisesOneEvery300Blocks() {
        // from the ground at 64 to x 3000, cruising at 104, landing on 64; 5 rockets
        List<RoughRocketPoint> p = RoughRockets.layout(0.5, 64.0, 0.5, 3000.5, 0.5, 104.0, 64, 5, true);
        assertEquals(5, p.size());
        // 40 up rounds to one climb rocket, at take-off; the climb ends 60 on (1 in 1.5)
        assertEquals(0.0, p.getFirst().along(), 1.0E-9);
        assertEquals(0.5, p.getFirst().x(), 1.0E-9);
        for (int j = 1; j <= 4; j++) {
            assertEquals(60.0 + 300.0 * j, p.get(j).along(), 1.0E-9);
            assertEquals(0.5 + p.get(j).along(), p.get(j).x(), 1.0E-9);
            assertEquals(0.5, p.get(j).z(), 1.0E-9);
        }

        // the count for that whole trip (12) doesn't fit 300 apart in the cruise, which ends 320 before the place
        // (40 down at 1 in 8): the 11 after take-off spread evenly over 60..2680
        List<RoughRocketPoint> all = RoughRockets.layout(0.5, 64.0, 0.5, 3000.5, 0.5, 104.0, 64, 12, true);
        assertEquals(12, all.size());
        for (int j = 1; j <= 11; j++) {
            assertEquals(60.0 + 2620.0 * (j - 0.5) / 11.0, all.get(j).along(), 1.0E-9);
        }

        // any heading: towards -z
        RoughRocketPoint north = RoughRockets.layout(0.0, 64.0, 0.0, 0.0, -3000.0, 104.0, 64, 5, true).get(1);
        assertEquals(0.0, north.x(), 1.0E-9);
        assertEquals(-360.0, north.z(), 1.0E-9);
    }

    @Test
    void aBigClimbPutsItsRocketsCloseTogetherAtTheStart() {
        // 120 up: four climb rockets 45 blocks apart, the climb ending 180 on
        List<RoughRocketPoint> p = RoughRockets.layout(0.0, 64.0, 0.0, 2000.0, 0.0, 184.0, 64, 11, true);
        assertEquals(11, p.size());
        for (int i = 0; i < 4; i++) {
            assertEquals(45.0 * i, p.get(i).along(), 1.0E-9);
        }
        assertTrue(p.get(4).along() > 180.0);
        // none on the glide down: it starts 960 before the place
        assertTrue(p.getLast().along() < 2000.0 - 960.0);
        for (int i = 1; i < p.size(); i++) {
            assertTrue(p.get(i).along() >= p.get(i - 1).along());
        }
    }

    @Test
    void noRocketsNoPointsAndOverThePlaceTheyAreRightHere() {
        assertTrue(RoughRockets.layout(0.0, 64.0, 0.0, 600.0, 0.0, 104.0, 64, 0, true).isEmpty());
        List<RoughRocketPoint> here = RoughRockets.layout(5.0, 100.0, 5.0, 5.0, 5.0, 100.0, 64, 2, false);
        assertEquals(2, here.size());
        for (RoughRocketPoint p : here) {
            assertEquals(5.0, p.x(), 1.0E-9);
            assertEquals(5.0, p.z(), 1.0E-9);
            assertEquals(0.0, p.along(), 1.0E-9);
        }
    }

    @Test
    void inFlightTheMarksStayPutAndDropOnceBehind() {
        RoughRockets.Tracker t = new RoughRockets.Tracker();
        // cruising at 100 towards x 2000: 300, 600, 900, 1200, 1500 from here
        List<RoughRocketPoint> a = t.update(FlightView.Phase.CRUISE, 0.0, 100.0, 0.0, 2000.0, 0.0, 100.0, 64, 5);
        assertEquals(5, a.size());
        assertEquals(300.0, a.getFirst().x(), 1.0E-9);

        // 250 on: the same places, along from where you are now
        List<RoughRocketPoint> b = t.update(FlightView.Phase.CRUISE, 250.0, 100.0, 0.0, 2000.0, 0.0, 100.0, 64, 5);
        assertEquals(5, b.size());
        assertEquals(300.0, b.getFirst().x(), 1.0E-9);
        assertEquals(50.0, b.getFirst().along(), 1.0E-9);

        // past the first: it drops, the rest stay where they were
        List<RoughRocketPoint> c = t.update(FlightView.Phase.CRUISE, 320.0, 100.0, 0.0, 2000.0, 0.0, 100.0, 64, 4);
        assertEquals(4, c.size());
        assertEquals(600.0, c.getFirst().x(), 1.0E-9);

        // a cruise height 10 higher keeps them; 20 higher lays them out again from you
        assertEquals(600.0, t.update(FlightView.Phase.CRUISE, 330.0, 100.0, 0.0, 2000.0, 0.0, 110.0, 64, 4).getFirst().x(), 1.0E-9);
        assertEquals(330.0, t.update(FlightView.Phase.CRUISE, 330.0, 100.0, 0.0, 2000.0, 0.0, 120.0, 64, 4).getFirst().x(), 1.0E-9);

        // a count two off lays them out again
        List<RoughRocketPoint> drift = t.update(FlightView.Phase.CRUISE, 340.0, 100.0, 0.0, 2000.0, 0.0, 120.0, 64, 6);
        assertEquals(6, drift.size());

        // a landing spot elsewhere lays them out again, on the line to it
        List<RoughRocketPoint> d = t.update(FlightView.Phase.CRUISE, 340.0, 120.0, 0.0, 2000.0, 300.0, 120.0, 64, 4);
        assertEquals(4, d.size());
        assertEquals(300.0, d.getFirst().along(), 1.0E-9);
        assertNotEquals(0.0, d.getFirst().z());

        // the glide down has none
        assertTrue(t.update(FlightView.Phase.DESCEND, 1500.0, 110.0, 200.0, 2000.0, 300.0, 110.0, 64, 0).isEmpty());
    }

    @Test
    void anEstimateHasAPointForEachRocket() {
        FlightSim flat = new FlightSim((x, z) -> 64);
        FlightEstimate e = FlightViews.estimate(flat, 0.5, 64.0, 0.5, 600.5, 0.5, FlightView.UNKNOWN, 40, 23, 2, 300, null);
        assertEquals(e.rocketsNeeded(), e.roughRocketPoints().size());
        assertEquals(0.0, e.roughRocketPoints().getFirst().along(), 1.0E-9);
        // all before the glide down, which starts 320 before the place
        assertTrue(e.roughRocketPoints().getLast().along() <= 600.0 - 320.0);
        assertTrue(FlightEstimate.UNAVAILABLE.roughRocketPoints().isEmpty());
        assertTrue(FlightView.NONE.roughRocketPoints().isEmpty());
    }

    @Test
    void aRealFlightKeepsItsMarksAheadAndAboutAsManyAsItsCount() {
        FlightSim sim = new FlightSim((x, z) -> x > 900 && x < 960 ? 150 : 64).at(0.5, 0.5);
        sim.rockets = 48;
        FlightPilot pilot = new FlightPilot(new FlightPilot.Config(40, true, 4, 20), 2400.5, 0.5);
        RoughRockets.Tracker rough = new RoughRockets.Tracker();
        int views = 0;
        int moves = 0;
        RoughRocketPoint lastFirst = null;
        while (sim.ticks < 20_000 && pilot.phase() != FlightPilot.Phase.DONE) {
            sim.step(pilot.tick(sim.input(), sim));
            FlightView v = FlightViews.of(pilot, sim, sim.x, sim.y, sim.z, "Home", sim.rockets, 4, sim.uses, rough);
            if (!v.flying()) {
                continue;
            }
            views++;
            List<RoughRocketPoint> p = v.roughRocketPoints();
            assertTrue(Math.abs(p.size() - v.rocketsNeeded()) <= 1, p.size() + " for " + v.rocketsNeeded());
            if (v.phase() == FlightView.Phase.DESCEND || v.phase() == FlightView.Phase.LAND) {
                assertTrue(p.isEmpty());
            }
            for (int i = 0; i < p.size(); i++) {
                assertTrue(p.get(i).along() >= 0.0 && p.get(i).along() <= v.distanceLeft() + 1.0E-6, "" + p.get(i));
                assertTrue(i == 0 || p.get(i).along() >= p.get(i - 1).along());
            }
            // the nearest mark stays put until it is passed or the flight replans: a handful of moves, not one a tick
            RoughRocketPoint first = p.isEmpty() ? null : p.getFirst();
            if (first != null && lastFirst != null && (first.x() != lastFirst.x() || first.z() != lastFirst.z())) {
                moves++;
            }
            lastFirst = first;
        }
        assertTrue(views > 1000, "" + views);
        assertTrue(moves < views / 20, moves + " moves in " + views + " views");
    }
}
