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
