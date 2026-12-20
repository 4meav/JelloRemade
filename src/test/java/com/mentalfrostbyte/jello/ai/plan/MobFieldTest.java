package com.mentalfrostbyte.jello.ai.plan;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Mobs as extra cost (CR-B5-AI-MOBS): how plans leave them room, and when a moved mob is worth a new plan. */
class MobFieldTest {
    private static final PlanOptions WALK_ONLY = PlanOptions.defaults().withBreak(false).withPlace(false, 0).withBudget(500_000, 5_000);

    private static MobField zombie(double x, double y, double z) {
        return new MobField(List.of(new MobField.Mob(x + 0.5, y, z + 0.5, MobField.RANGE, MobField.COST)));
    }

    private static MobField creeper(double x, double y, double z) {
        return new MobField(List.of(new MobField.Mob(x + 0.5, y, z + 0.5, MobField.CREEPER_RANGE, MobField.CREEPER_COST)));
    }

    private static PathResult plan(TestWorld world, MobField mobs) {
        return new Planner().plan(world, Pos.pack(0, 1, 0), Goals.block(20, 1, 0), WALK_ONLY.withMobs(mobs));
    }

    private static double nearest(PathResult r, int x, int z) {
        return r.steps().stream().mapToDouble(s -> Math.hypot(Pos.x(s.to()) - x, Pos.z(s.to()) - z)).min().orElseThrow();
    }

    @Test
    void costFallsOffAndStopsAtOtherFloors() {
        MobField f = zombie(10, 1, 0);
        assertEquals(MobField.COST, f.cost(10, 1, 0), 0.01);
        assertTrue(f.cost(12, 1, 0) < f.cost(11, 1, 0));
        assertEquals(0, f.cost(15, 1, 0), 0.01);
        assertEquals(0, f.cost(10, 6, 0), 0.01, "a mob on another floor doesn't count");
        assertEquals(0, MobField.NONE.cost(0, 1, 0));
        // no mobs at all costs nothing to look at
        assertEquals(null, WALK_ONLY.withMobs(MobField.NONE).mobs());
    }

    @Test
    void goesAroundInTheOpen() {
        TestWorld w = new TestWorld().floor(0);
        assertEquals(0, nearest(plan(w, MobField.NONE), 10, 0), 0.01, "straight over the spot without the mob");
        PathResult around = plan(w, zombie(10, 1, 0));
        assertEquals(PathResult.Status.FOUND, around.status());
        assertTrue(nearest(around, 10, 0) >= 3, around.steps().toString());
        PathResult creeper = plan(w, creeper(10, 1, 0));
        assertTrue(nearest(creeper, 10, 0) >= 4, creeper.steps().toString());
    }

    @Test
    void goesThroughWhenThereIsNoOtherWay() {
        TestWorld w = new TestWorld().floor(0);
        w.fill(-2, 1, 1, 22, 3, 1, 'B').fill(-2, 1, -1, 22, 3, -1, 'B').fill(-2, 1, 0, -1, 3, 0, 'B').fill(21, 1, 0, 22, 3, 0, 'B');
        PathResult r = plan(w, zombie(10, 1, 0));
        assertEquals(PathResult.Status.FOUND, r.status());
        assertEquals(20, r.steps().size());
    }

    @Test
    void aMobThatCameCloserIsWorthANewPlan() {
        List<PathStep> straight = plan(new TestWorld().floor(0), MobField.NONE).steps();
        assertTrue(zombie(5, 1, 0).worse(MobField.NONE, straight, 0));
        assertFalse(MobField.NONE.worse(MobField.NONE, straight, 0));
        assertFalse(zombie(5, 1, 0).worse(zombie(5, 1, 0), straight, 0), "the plan knew");
        assertFalse(zombie(19, 1, 0).worse(MobField.NONE, straight, 0), "too far ahead to matter yet");
        assertFalse(zombie(2, 1, 0).worse(MobField.NONE, straight, 8), "behind the player");
    }

    @Test
    void knowsTheMobsItWasMadeFrom() {
        MobField f = zombie(5, 1, 0);
        assertTrue(f.knows(6.5, 1, 1.5, 3));
        assertFalse(f.knows(12, 1, 0, 3));
        assertFalse(MobField.NONE.knows(5, 1, 0, 3));
    }
}
