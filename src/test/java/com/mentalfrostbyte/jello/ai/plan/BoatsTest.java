package com.mentalfrostbyte.jello.ai.plan;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Crossing water by boat (CR-B5-AI-BOATS): only where it beats swimming, and only over open water. */
class BoatsTest {
    /** A lake from x = {@code x0} to {@code x1}, two deep, 41 wide, with stone banks; feet on the banks at y 2. */
    private static TestWorld lake(int x0, int x1) {
        TestWorld w = new TestWorld(-20, -20, 200, 20, -16, 48);
        for (int x = -20; x <= 200; x++) {
            for (int z = -20; z <= 20; z++) {
                boolean water = x >= x0 && x <= x1;
                w.set(x, -1, z, '#');
                w.set(x, 0, z, water ? 'w' : '#');
                w.set(x, 1, z, water ? 'w' : '#');
            }
        }
        return w;
    }

    private static PathResult plan(TestWorld w, long start, Goal goal, Boats.Use boat) {
        PlanOptions o = PlanOptions.defaults().withBreak(false).withBudget(400_000, 5000).withBoat(boat);
        return new Planner().plan(w, start, goal, o);
    }

    /** With "Keep out of water" on. */
    private static PathResult dry(TestWorld w, long start, Goal goal, Boats.Use boat) {
        PlanOptions o = PlanOptions.defaults().withBreak(false).withMovement(false, 3, true, true, false).withBudget(400_000, 5000).withBoat(boat);
        return new Planner().plan(w, start, goal, o);
    }

    private static int swims(TestWorld w, PathResult r) {
        return Boats.swims(new NavReader(w), r.steps());
    }

    private static int boats(PathResult r) {
        return (int) r.steps().stream().filter(s -> s.kind() == MoveKind.BOAT).count();
    }

    @Test
    void takesTheBoatOverALongLake() {
        TestWorld w = lake(5, 124);
        long start = Pos.pack(0, 2, 0);
        Goal goal = Goals.block(130, 2, 0);
        PathResult swim = plan(w, start, goal, Boats.Use.NO);
        PathResult boat = plan(w, start, goal, Boats.Use.CARRIED);
        assertEquals(PathResult.Status.FOUND, boat.status());
        assertEquals(0, boats(swim));
        assertEquals(120, boats(boat), 2);
        assertTrue(boat.cost() < swim.cost() * 0.75, boat.cost() + " against " + swim.cost());
        double sum = boat.steps().stream().mapToDouble(PathStep::cost).sum();
        assertEquals(sum, boat.cost(), 0.01, "the time shown is the boat's");
        // gets in from the bank and out onto the other
        PathStep first = boat.steps().stream().filter(s -> s.kind() == MoveKind.BOAT).findFirst().orElseThrow();
        assertEquals(4, Pos.x(first.from()));
        assertEquals(MoveKind.ASCEND, boat.steps().get(boat.steps().indexOf(first) + boats(boat)).kind());
    }

    @Test
    void swimsAShortOne() {
        PathResult r = plan(lake(5, 24), Pos.pack(0, 2, 0), Goals.block(30, 2, 0), Boats.Use.CARRIED);
        assertEquals(PathResult.Status.FOUND, r.status());
        assertEquals(0, boats(r));
    }

    @Test
    void staysInTheBoatItSitsIn() {
        TestWorld w = lake(5, 40);
        PathResult r = plan(w, Pos.pack(15, 1, 0), Goals.block(45, 2, 0), Boats.Use.RIDING);
        assertTrue(boats(r) > 20, "no new boat to place, so even a short rest is quicker in it");
    }

    @Test
    void aWayThatEndsOnTheWaterNeedsNoGettingOut() {
        TestWorld w = lake(5, 180);
        PathResult r = plan(w, Pos.pack(0, 2, 0), Goals.columnNear(150, 0, 6), Boats.Use.CARRIED);
        assertEquals(MoveKind.BOAT, r.steps().getLast().kind());
        double boat = r.steps().stream().filter(s -> s.kind() == MoveKind.BOAT)
                .mapToDouble(s -> Math.hypot(Pos.x(s.to()) - Pos.x(s.from()), Pos.z(s.to()) - Pos.z(s.from()))).sum();
        double cost = r.steps().stream().filter(s -> s.kind() == MoveKind.BOAT).mapToDouble(PathStep::cost).sum();
        assertEquals(boat * Costs.BOAT + Costs.BOAT_IN, cost, 0.01);
    }

    @Test
    void goesAroundWhatABoatCantPass() {
        TestWorld w = lake(5, 124);
        // a wall across the lake with a gap one wide in front and one five wide to the side
        for (int z = -20; z <= 20; z++) {
            if (z != 0 && (z < 8 || z > 12)) {
                for (int y = 0; y <= 4; y++) {
                    w.set(60, y, z, '#');
                }
            }
        }
        PathResult r = plan(w, Pos.pack(0, 2, 0), Goals.block(130, 2, 0), Boats.Use.CARRIED);
        assertTrue(boats(r) > 100);
        PathStep through = r.steps().stream().filter(s -> Pos.x(s.to()) == 60).findFirst().orElseThrow();
        assertEquals(10, Pos.z(through.to()), 1, "through the wide gap");
    }

    @Test
    void keepingOutOfWaterStillTakesTheBoat() {
        TestWorld w = lake(5, 124);
        PathResult r = dry(w, Pos.pack(0, 2, 0), Goals.block(130, 2, 0), Boats.Use.CARRIED);
        assertEquals(PathResult.Status.FOUND, r.status());
        assertEquals(120, boats(r), 2);
        assertEquals(0, swims(w, r));
        // a pond too short for a boat to be quicker: it saves the swim
        TestWorld pond = lake(5, 9);
        assertTrue(swims(pond, dry(pond, Pos.pack(0, 2, 0), Goals.block(14, 2, 0), Boats.Use.NO)) > 0, "without a boat: the only way");
        PathResult over = dry(pond, Pos.pack(0, 2, 0), Goals.block(14, 2, 0), Boats.Use.CARRIED);
        assertEquals(0, swims(pond, over));
        assertTrue(boats(over) > 0);
    }

    /** A bank too high to get in from, with a low one further on: it walks there instead of swimming to the boat. */
    @Test
    void neverSwimsToTheBoatWhenItCanWalkToOne() {
        TestWorld w = new TestWorld(-20, -40, 100, 40, -16, 48);
        for (int x = -20; x <= 100; x++) {
            for (int z = -40; z <= 40; z++) {
                boolean water = x >= 5 && x <= 80;
                w.set(x, -1, z, '#');
                w.set(x, 0, z, water ? 'w' : '#');
                w.set(x, 1, z, water ? 'w' : '#');
                if (x < 5 && z > -25) {
                    w.set(x, 2, z, '#');
                    w.set(x, 3, z, '#');
                }
            }
        }
        for (int step = 0; step < 2; step++) {
            for (int x = -20; x < 0; x++) {
                w.set(x, 3 - step, -25 - step, '#'); // down to the low bank, away from the water
            }
        }
        w.set(-1, 2, -25, '#');
        PathResult r = dry(w, Pos.pack(3, 4, 0), Goals.block(85, 2, 0), Boats.Use.CARRIED);
        assertEquals(PathResult.Status.FOUND, r.status());
        assertEquals(0, swims(w, r));
        PathStep first = r.steps().stream().filter(s -> s.kind() == MoveKind.BOAT).findFirst().orElseThrow();
        assertTrue(Pos.z(first.from()) < -24, "from the low bank, not at z " + Pos.z(first.from()));
    }

    @Test
    void withoutSwimmingItGoesRoundOrNotAtAll() {
        TestWorld w = lake(5, 24);
        PlanOptions o = PlanOptions.defaults().withBreak(false).withMovement(false, 3, true, true, false).withBudget(400_000, 5000).withoutSwimming();
        assertEquals(PathResult.Status.NO_PATH, new Planner().plan(w, Pos.pack(0, 2, 0), Goals.block(30, 2, 0), o).status());
        for (int x = 5; x <= 24; x++) {
            w.set(x, 1, 20, '#');
        }
        PathResult round = new Planner().plan(w, Pos.pack(0, 2, -15), Goals.block(30, 2, -15), o);
        assertEquals(PathResult.Status.FOUND, round.status());
        assertEquals(0, swims(w, round));
    }

    @Test
    void findsTheNearestBank() {
        TestWorld w = lake(5, 124);
        NavReader r = new NavReader(w);
        assertEquals(Pos.pack(4, 2, 0), Boats.shore(r, Pos.pack(20, 1, 0), 112));
        assertEquals(Pos.pack(4, 2, 0), Boats.shore(r, Pos.pack(20, 0, 0), 112), "from under water too");
        assertEquals(Pos.pack(125, 2, 0), Boats.shore(r, Pos.pack(110, 1, 0), 112));
        assertEquals(Long.MIN_VALUE, Boats.shore(r, Pos.pack(60, 1, 0), 30), "too far");
        long bank = Pos.pack(0, 2, 0);
        assertEquals(bank, Boats.shore(r, bank, 112), "on land already");
        w.set(30, 0, 0, '#');
        assertEquals(Pos.pack(30, 1, 0), Boats.shore(new NavReader(w), Pos.pack(40, 1, 0), 112), "shallow enough to stand in");
    }

    @Test
    void looksForWaterOnTheSurfaceOnly() {
        TestWorld w = lake(5, 124);
        NavReader r = new NavReader(w);
        long start = Pos.pack(0, 2, 0);
        assertTrue(Boats.worthIt(r, start, Goals.block(130, 2, 0)));
        assertFalse(Boats.worthIt(r, start, Goals.block(10, 2, 0)), "too near for a boat to pay");
        for (int x = 5; x <= 124; x++) {
            for (int z = -20; z <= 20; z++) {
                w.set(x, 4, z, '#');
            }
        }
        assertFalse(Boats.worthIt(new NavReader(w), Pos.pack(0, 6, 0), Goals.block(130, 6, 0)), "a flooded cave under the floor");
    }

    @Test
    void walksWhereThatIsQuicker() {
        TestWorld w = lake(5, 124);
        for (int x = 5; x <= 124; x++) {
            for (int z = -3; z <= 3; z++) {
                w.set(x, 1, z, '#');
            }
        }
        PathResult r = plan(w, Pos.pack(0, 2, 0), Goals.block(130, 2, 0), Boats.Use.CARRIED);
        assertEquals(0, boats(r), "a causeway: 120 blocks of sprinting against getting in and out");
        assertFalse(r.steps().isEmpty());
    }
}
