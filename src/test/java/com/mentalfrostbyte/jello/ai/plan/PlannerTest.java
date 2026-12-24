package com.mentalfrostbyte.jello.ai.plan;

import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.ai.world.SeenMap;
import com.mentalfrostbyte.jello.ai.world.SeenView;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Planner behaviour on ASCII worlds (plan 3.8). */
class PlannerTest {
    private static final PlanOptions WALK_ONLY = PlanOptions.defaults().withBreak(false).withPlace(false, 0).withBudget(500_000, 5_000);
    private static final PlanOptions BREAKING = PlanOptions.defaults().withPlace(false, 0).withBudget(500_000, 5_000)
            .withTools(BreakTime.with(Nav.TOOL_PICKAXE, 8f, 3));

    private static PathResult plan(TestWorld world, int x, int y, int z, Goal goal, PlanOptions options) {
        return new Planner().plan(world, Pos.pack(x, y, z), goal, options);
    }

    private static long count(PathResult result, MoveKind kind) {
        return result.steps().stream().filter(s -> s.kind() == kind).count();
    }

    private static TestWorld flat() {
        return new TestWorld().floor(0);
    }

    @Test
    void flatWalk() {
        PathResult r = plan(flat(), 0, 1, 0, Goals.block(10, 1, 0), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status());
        assertEquals(10, r.steps().size());
        assertEquals(0, r.breakCount());
        assertEquals(Pos.pack(10, 1, 0), r.end());
        assertEquals(10 * Costs.SPRINT, r.cost(), 0.01);
    }

    @Test
    void diagonalsCutCorners() {
        PathResult r = plan(flat(), 0, 1, 0, Goals.block(8, 1, 8), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status());
        assertEquals(8, r.steps().size());
    }

    @Test
    void diagonalNeedsBothCornersClear() {
        TestWorld w = flat();
        w.set(1, 1, 0, '#').set(1, 2, 0, '#');
        PathResult r = plan(w, 0, 1, 0, Goals.block(1, 1, 1), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status());
        assertEquals(2, r.steps().size(), "must go around the corner, not through it");
    }

    @Test
    void stepUpAndSlabs() {
        TestWorld w = flat();
        w.set(3, 1, 0, '#');
        w.set(4, 1, 0, '#').set(4, 2, 0, 's');
        // walls either side so the steps must be climbed
        w.fill(0, 1, 1, 10, 4, 1, 'B').fill(0, 1, -1, 10, 4, -1, 'B');
        w.fill(5, 1, 0, 10, 2, 0, '#');
        PathResult r = plan(w, 0, 1, 0, Goals.block(8, 3, 0), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status());
        assertEquals(2, count(r, MoveKind.ASCEND));
        // the slab step costs no jump
        PathStep slab = r.steps().stream().filter(s -> s.kind() == MoveKind.ASCEND && Pos.y(s.to()) == 3).findFirst().orElseThrow();
        assertEquals(Costs.SPRINT, slab.cost(), 0.01);
    }

    @Test
    void ladder() {
        TestWorld w = flat();
        // a 5 high wall with a ladder on its face
        w.fill(-10, 1, 2, 10, 5, 2, 'B');
        w.fill(-10, 1, 3, 10, 5, 3, 'B');
        w.fill(-10, 5, 4, 10, 5, 10, '#');
        w.fill(0, 1, 1, 0, 6, 1, 'H');
        w.fill(-10, 6, 1, 10, 6, 1, '.');
        w.set(0, 5, 1, 'H');
        PathResult r = plan(w, 0, 1, 0, Goals.block(0, 6, 6), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status(), r.steps().toString());
        assertTrue(count(r, MoveKind.CLIMB_UP) >= 3, r.steps().toString());
    }

    @Test
    void doorsOpenWhenAllowed() {
        TestWorld w = flat();
        w.fill(-32, 1, 3, 32, 3, 3, 'B');
        w.set(0, 1, 3, 'D').set(0, 2, 3, 'D');
        PathResult r = plan(w, 0, 1, 0, Goals.block(0, 1, 6), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status());
        assertTrue(r.steps().stream().anyMatch(s -> Pos.z(s.to()) == 3));
        PlanOptions noDoors = new PlanOptions(false, false, 0, false, 3, false, true, false, true, false, BreakTime.HAND, 500_000, 5_000, 5, null, null);
        assertEquals(PathResult.Status.NO_PATH, plan(w, 0, 1, 0, Goals.block(0, 1, 6), noDoors).status());
    }

    @Test
    void waterCrossing() {
        TestWorld w = new TestWorld();
        w.fill(-32, -5, -32, 32, -5, 32, '#');
        w.fill(-32, -4, -32, 32, 0, 32, '#');
        w.fill(-32, -4, 3, 32, 0, 5, 'w');
        PathResult swim = plan(w, 0, 1, 0, Goals.block(0, 1, 8), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, swim.status(), swim.steps().toString());
        PlanOptions dry = WALK_ONLY.withMovement(false, 3, false, false, false);
        assertEquals(PathResult.Status.NO_PATH, plan(w, 0, 1, 0, Goals.block(0, 1, 8), dry).status());
        PathResult bridge = plan(w, 0, 1, 0, Goals.block(0, 1, 8), dry.withPlace(true, 64));
        assertEquals(PathResult.Status.FOUND, bridge.status());
        assertEquals(3, bridge.placeCount());
    }

    @Test
    void bridgeOverAGap() {
        TestWorld w = flat();
        w.fill(-32, -16, 3, 32, 0, 5, '.');
        PathResult none = plan(w, 0, 1, 0, Goals.block(0, 1, 8), WALK_ONLY);
        assertEquals(PathResult.Status.NO_PATH, none.status());
        PathResult r = plan(w, 0, 1, 0, Goals.block(0, 1, 8), WALK_ONLY.withPlace(true, 64));
        assertEquals(PathResult.Status.FOUND, r.status());
        assertEquals(3, r.placeCount());
        assertEquals(List.of(Pos.pack(0, 0, 3)), List.of(r.steps().stream().filter(PathStep::placesAny).findFirst().orElseThrow().places()[0]));
    }

    @Test
    void pillarUp() {
        TestWorld w = flat();
        w.fill(4, 1, -2, 8, 3, 2, 'B');
        PathResult walk = plan(w, 0, 1, 0, Goals.block(6, 4, 0), WALK_ONLY);
        assertEquals(PathResult.Status.NO_PATH, walk.status());
        PathResult r = plan(w, 0, 1, 0, Goals.block(6, 4, 0), WALK_ONLY.withPlace(true, 64));
        assertEquals(PathResult.Status.FOUND, r.status(), r.steps().toString());
        assertTrue(count(r, MoveKind.TOWER) >= 2 || r.placeCount() >= 2, r.steps().toString());
    }

    @Test
    void dropLimit() {
        TestWorld w = new TestWorld();
        w.fill(-32, -4, -32, 32, -4, 32, '#');
        w.fill(-32, -3, -32, 32, 0, 0, 'B');
        // a ledge: floor at y=0 for z<=0, a 4 drop to y=-3 for z>0
        PathResult r3 = plan(w, 0, 1, 0, Goals.block(0, -3, 3), WALK_ONLY);
        assertEquals(PathResult.Status.NO_PATH, r3.status());
        PathResult r4 = plan(w, 0, 1, 0, Goals.block(0, -3, 3), WALK_ONLY.withMovement(false, 4, true, false, false));
        assertEquals(PathResult.Status.FOUND, r4.status());
        assertEquals(1, count(r4, MoveKind.FALL));
    }

    @Test
    void deepWaterBreaksAnyFall() {
        TestWorld w = new TestWorld();
        w.fill(-32, -16, -32, 32, -16, 32, '#');
        w.fill(-32, -15, -32, 32, 0, 0, 'B');
        w.fill(-32, -15, 1, 32, -13, 32, 'w');
        PathResult r = plan(w, 0, 1, 0, Goals.near(0, -13, 4, 1), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status(), r.steps().toString());
        assertEquals(1, count(r, MoveKind.FALL));
    }

    @Test
    void neverThroughLava() {
        TestWorld w = flat();
        w.fill(-32, 0, 3, 32, 0, 5, 'L');
        PathResult r = plan(w, 0, 1, 0, Goals.block(0, 1, 8), WALK_ONLY.withMovement(true, 3, true, false, false));
        assertEquals(PathResult.Status.NO_PATH, r.status());
        for (PathStep step : r.steps()) {
            assertTrue(Pos.z(step.to()) < 3);
        }
    }

    /**
     * Land at feet Y 3, a 51-block water tunnel (Y 1..2) sealed under an unbreakable ridge, open pools at both ends,
     * and a dry way round the ridge at Z 21+ about 140 blocks long.
     */
    private static TestWorld sealedSwim() {
        TestWorld w = new TestWorld();
        w.fill(-32, 0, -32, 32, 2, 32, '#');
        w.fill(-25, 3, -32, 25, 6, 20, 'B');
        w.fill(-30, 1, -22, 30, 2, -18, 'w');
        w.fill(-25, 1, -22, 25, 2, -21, '#').fill(-25, 1, -19, 25, 2, -18, '#');
        return w;
    }

    @Test
    void goesRoundASealedSwimLongerThanABar() {
        // Priced as a swim alone, the tunnel is cheaper than the way round; but its middle is more than half a bar of
        // air from either pool, so no swimmer gets through on one breath.
        PathResult r = plan(sealedSwim(), -31, 3, -20, Goals.block(31, 3, -20), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status(), r.steps().toString());
        for (PathStep step : r.steps()) {
            assertFalse(Pos.y(step.to()) < 3 && Math.abs(Pos.x(step.to())) <= 25, "swam the tunnel: " + r.steps());
        }
        assertTrue(r.steps().stream().anyMatch(s -> Pos.z(s.to()) >= 21), r.steps().toString());
    }

    @Test
    void neverDropsOntoASoftFloorButWalksOverIt() {
        // A ledge (feet at y 2 for x <= 0) above a field (feet at y 1 for x > 0) whose floor is soft (farmland).
        TestWorld w = new TestWorld().floor(0);
        w.fill(-32, 1, -32, 0, 1, 32, '#');
        LongOpenHashSet soft = new LongOpenHashSet();
        for (int x = 1; x <= 32; x++) {
            for (int z = -32; z <= 32; z++) {
                soft.add(Pos.pack(x, 0, z));
            }
        }
        PlanOptions o = WALK_ONLY.withSoft(soft::contains);
        assertEquals(PathResult.Status.NO_PATH, plan(w, -2, 2, 0, Goals.block(4, 1, 0), o).status(),
                "every way down lands on the field");
        // One firm spot at the field's edge: down there, then over the field on foot.
        soft.remove(Pos.pack(1, 0, 3));
        PathResult r = plan(w, -2, 2, 0, Goals.block(4, 1, 0), o);
        assertEquals(PathResult.Status.FOUND, r.status(), r.steps().toString());
        for (PathStep s : r.steps()) {
            if (s.kind() == MoveKind.DESCEND || s.kind() == MoveKind.FALL) {
                assertEquals(Pos.pack(1, 1, 3), s.to(), "the only drop is onto the firm spot");
            }
        }
        assertEquals(PathResult.Status.FOUND, plan(w, -2, 2, 0, Goals.block(4, 1, 0), WALK_ONLY).status());
    }

    @Test
    void refusesASealedSwimLongerThanABarWhenThereIsNoOtherWay() {
        TestWorld w = sealedSwim();
        w.fill(-32, 3, 21, 32, 6, 32, 'B');
        PathResult r = plan(w, -31, 3, -20, Goals.block(31, 3, -20), WALK_ONLY);
        assertEquals(PathResult.Status.NO_AIR, r.status(), r.steps().toString());
        assertFalse(r.usable());
        assertTrue(r.steps().isEmpty());
        // Already in the tunnel, past the middle: it swims out (getting out comes first).
        PathResult out = plan(w, 3, 1, -20, Goals.block(31, 3, -20), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, out.status(), out.steps().toString());
    }

    @Test
    void aSealedSwimWithinABarCostsNothingMore() {
        // Air in the ridge's middle: no step is further than half a bar from it, so the tunnel is priced as a swim.
        TestWorld w = sealedSwim();
        w.fill(-1, 3, -20, 1, 6, -20, '.');
        w.fill(-1, 2, -20, 1, 2, -20, 'w');
        PathResult r = plan(w, -31, 3, -20, Goals.block(31, 3, -20), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status(), r.steps().toString());
        assertTrue(r.steps().stream().anyMatch(s -> Pos.y(s.to()) == 1 && Pos.x(s.to()) == 10), r.steps().toString());
        // With the way round walled off too, it still swims: no stretch is longer than a bar.
        w.fill(-32, 3, 21, 32, 6, 32, 'B');
        PathResult walled = plan(w, -31, 3, -20, Goals.block(31, 3, -20), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, walled.status(), walled.steps().toString());
    }

    @Test
    void keepsAwayFromLavaWhenItCan() {
        TestWorld w = flat();
        w.set(5, 1, 0, 'L');
        w.fill(5, 0, 0, 5, 0, 0, '#');
        PathResult r = plan(w, 0, 1, 0, Goals.block(10, 1, 0), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status());
        for (PathStep step : r.steps()) {
            int dz = Math.abs(Pos.z(step.to()));
            int dx = Math.abs(Pos.x(step.to()) - 5);
            assertFalse(dx + dz <= 1, "walked next to lava: " + step);
        }
    }

    @Test
    void digsThroughAWall() {
        TestWorld w = flat();
        w.fill(-32, 1, 3, 32, 6, 3, '#');
        assertEquals(PathResult.Status.NO_PATH, plan(w, 0, 1, 0, Goals.block(0, 1, 6), WALK_ONLY).status());
        PathResult r = plan(w, 0, 1, 0, Goals.block(0, 1, 6), BREAKING);
        assertEquals(PathResult.Status.FOUND, r.status());
        assertEquals(2, r.breakCount());
    }

    @Test
    void neverBreaksChestsOrBedrock() {
        TestWorld w = flat();
        w.fill(-32, 1, 3, 32, 6, 3, 'C');
        assertEquals(PathResult.Status.NO_PATH, plan(w, 0, 1, 0, Goals.block(0, 1, 6), BREAKING).status());
        w.fill(-32, 1, 3, 32, 6, 3, 'B');
        assertEquals(PathResult.Status.NO_PATH, plan(w, 0, 1, 0, Goals.block(0, 1, 6), BREAKING).status());
    }

    @Test
    void neverBreaksIntoLava() {
        TestWorld w = flat();
        w.fill(-32, 1, 3, 32, 6, 4, 'B');
        w.set(0, 1, 3, '#').set(0, 2, 3, '#').set(0, 1, 4, 'L');
        PathResult r = plan(w, 0, 1, 0, Goals.block(0, 1, 6), BREAKING);
        assertEquals(PathResult.Status.NO_PATH, r.status());
        assertEquals(0, r.breakCount());
    }

    @Test
    void staircaseDown() {
        TestWorld w = new TestWorld();
        w.fill(-32, -10, -32, 32, 0, 32, '#');
        PathResult r = plan(w, 0, 1, 0, Goals.block(0, -4, 6), BREAKING);
        assertEquals(PathResult.Status.FOUND, r.status(), r.steps().toString());
        assertTrue(count(r, MoveKind.DESCEND) >= 5);
        assertEquals(0, count(r, MoveKind.DIG_DOWN), "straight down is off by default");
    }

    @Test
    void digStraightDownWhenAllowed() {
        TestWorld w = new TestWorld();
        w.fill(-32, -10, -32, 32, 0, 32, '#');
        PathResult r = plan(w, 0, 1, 0, Goals.block(0, -4, 0), BREAKING.withMovement(false, 3, true, false, true));
        assertEquals(PathResult.Status.FOUND, r.status());
        assertEquals(5, count(r, MoveKind.DIG_DOWN));
    }

    @Test
    void parkourOnlyWhenOn() {
        TestWorld w = flat();
        w.fill(-32, -16, 3, 32, 0, 4, '.');
        Goal goal = Goals.block(0, 1, 8);
        assertEquals(PathResult.Status.NO_PATH, plan(w, 0, 1, 0, goal, WALK_ONLY).status());
        PathResult r = plan(w, 0, 1, 0, goal, WALK_ONLY.withMovement(true, 3, true, false, false));
        assertEquals(PathResult.Status.FOUND, r.status());
        assertEquals(1, count(r, MoveKind.PARKOUR));
    }

    @Test
    void cactusAndMagmaAreAvoided() {
        TestWorld w = flat();
        w.fill(-32, 0, 3, 32, 0, 3, 'm');
        assertEquals(PathResult.Status.NO_PATH, plan(w, 0, 1, 0, Goals.block(0, 1, 6), WALK_ONLY).status());
    }

    @Test
    void partialPathWhenOutOfNodes() {
        TestWorld w = new TestWorld(-200, -16, 200, 16, -4, 8).fill(-200, 0, -16, 200, 0, 16, '#');
        PathResult r = new Planner().plan(w, Pos.pack(-190, 1, 0), Goals.block(190, 1, 0), WALK_ONLY.withBudget(300, 5_000));
        assertEquals(PathResult.Status.PARTIAL, r.status());
        assertTrue(Pos.x(r.end()) > -190 + 5);
    }

    @Test
    void replansAfterAChange() {
        TestWorld w = flat();
        Goal goal = Goals.block(10, 1, 0);
        PathResult first = plan(w, 0, 1, 0, goal, WALK_ONLY);
        assertTrue(first.steps().stream().anyMatch(s -> s.to() == Pos.pack(6, 1, 0)));
        w.fill(6, 1, -1, 6, 2, 1, 'B');
        long mid = first.steps().get(2).to();
        PathResult second = new Planner().plan(w, mid, goal, WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, second.status());
        assertTrue(second.steps().stream().noneMatch(s -> Pos.x(s.to()) == 6 && Math.abs(Pos.z(s.to())) <= 1));
    }

    @Test
    void followKeepsDistance() {
        PathResult r = plan(flat(), 0, 1, 0, Goals.near(12, 1, 0, 3), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status());
        assertEquals(9, Pos.x(r.end()));
    }

    @Test
    void reachStandsBesideAnOre() {
        TestWorld w = new TestWorld();
        w.fill(-32, -10, -32, 32, 0, 32, '#');
        w.set(6, 0, 0, 'o');
        PathResult r = plan(w, 0, 1, 0, Goals.reach(6, 0, 0, 4.5), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status());
        long end = r.end();
        assertFalse(Pos.x(end) == 6 && Pos.z(end) == 0);
    }

    @Test
    void legitPlansThroughUnseenCavesAsStone() {
        TestWorld w = new TestWorld();
        w.fill(-32, -10, -32, 32, 10, 32, '#');
        // a real tunnel the player has not seen
        w.fill(0, 1, 0, 0, 2, 10, '.');
        Goal goal = Goals.block(0, 1, 10);
        PathResult jello = new Planner().plan(w, Pos.pack(0, 1, 0), goal, BREAKING);
        assertEquals(0, jello.breakCount());
        SeenMap seen = new SeenMap();
        seen.mark(0, 1, 0);
        seen.mark(0, 2, 0);
        seen.mark(0, 0, 0);
        PathResult legit = new Planner().plan(new SeenView(w, seen), Pos.pack(0, 1, 0), goal, BREAKING);
        assertEquals(PathResult.Status.FOUND, legit.status());
        assertTrue(legit.breakCount() > 0, "unseen tunnel must count as stone");
        for (int z = 0; z <= 10; z++) {
            seen.mark(0, 1, z);
            seen.mark(0, 2, z);
            seen.mark(0, 0, z);
        }
        PathResult seenTunnel = new Planner().plan(new SeenView(w, seen), Pos.pack(0, 1, 0), goal, BREAKING);
        assertEquals(0, seenTunnel.breakCount());
    }

    @Test
    void cobwebIsSlow() {
        TestWorld w = flat();
        w.fill(-32, 1, 3, 32, 2, 3, 'B');
        w.set(0, 1, 3, 'W').set(0, 2, 3, '.');
        w.set(4, 1, 3, '.').set(4, 2, 3, '.');
        PathResult r = plan(w, 0, 1, 0, Goals.block(0, 1, 6), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status());
    }

    @Test
    void blockedPositionsAreAvoided() {
        PlanOptions opts = WALK_ONLY.withBlocked(p -> Pos.x(p) == 5 && Pos.z(p) == 0, null);
        PathResult r = plan(flat(), 0, 1, 0, Goals.block(10, 1, 0), opts);
        assertEquals(PathResult.Status.FOUND, r.status());
        assertTrue(r.steps().stream().noneMatch(s -> s.to() == Pos.pack(5, 1, 0)));
    }

    @Test
    void scaffoldingClimbs() {
        TestWorld w = flat();
        w.fill(-32, 1, 3, 32, 4, 3, 'B');
        w.fill(-32, 4, 4, 32, 4, 10, '#');
        w.fill(0, 1, 2, 0, 5, 2, 'S');
        PathResult r = plan(w, 0, 1, 0, Goals.block(0, 5, 6), WALK_ONLY);
        assertEquals(PathResult.Status.FOUND, r.status(), r.steps().toString());
    }

    @Test
    void packing() {
        long p = Pos.pack(-29_999_984, -64, 29_999_984);
        assertEquals(-29_999_984, Pos.x(p));
        assertEquals(-64, Pos.y(p));
        assertEquals(29_999_984, Pos.z(p));
        long q = Pos.pack(5, 319, -7);
        assertEquals(5, Pos.x(q));
        assertEquals(319, Pos.y(q));
        assertEquals(-7, Pos.z(q));
    }

    @Test
    void breakTimes() {
        int stone = TestWorld.PALETTE.get('#');
        assertEquals(150, BreakTime.HAND.ticks(stone), 0.01, "stone by hand: 1.5 * 100");
        assertEquals(6, BreakTime.with(Nav.TOOL_PICKAXE, 8f, 3).ticks(stone), 0.01, "diamond pickaxe");
        int ore = TestWorld.PALETTE.get('o');
        assertFalse(BreakTime.with(Nav.TOOL_PICKAXE, 4f, 1).harvests(ore), "stone pickaxe cannot harvest diamond");
        assertTrue(BreakTime.with(Nav.TOOL_PICKAXE, 6f, 2).harvests(ore));
        assertEquals(Double.POSITIVE_INFINITY, BreakTime.HAND.ticks(TestWorld.PALETTE.get('B')));
    }

    @Test
    void goesRoundWaterInASoftFieldWhenItCan() {
        // A field (floor at y 0) with a channel at x 3; the channel ends at z 6, past the field's edge.
        TestWorld w = new TestWorld().floor(0);
        w.fill(3, 0, -32, 3, 0, 6, 'w');
        w.fill(3, -1, -32, 3, -1, 6, 'B');
        LongOpenHashSet soft = new LongOpenHashSet();
        for (int x = -6; x <= 12; x++) {
            for (int z = -32; z <= 6; z++) {
                if (x != 3) {
                    soft.add(Pos.pack(x, 0, z));
                }
            }
        }
        PlanOptions o = WALK_ONLY.withSoft(soft::contains);
        PathResult round = plan(w, 0, 1, -8, Goals.block(6, 1, -8), o);
        assertEquals(PathResult.Status.FOUND, round.status());
        assertTrue(round.steps().stream().noneMatch(s -> Pos.y(s.to()) == 0), "never in the water: " + round.steps());
        assertTrue(plan(w, 0, 1, -8, Goals.block(6, 1, -8), WALK_ONLY).steps().stream().anyMatch(s -> Pos.y(s.to()) == 0),
                "without a field it wades through");
        // Nowhere round: through the water then, rather than not at all.
        w.fill(3, 0, 7, 3, 0, 32, 'w');
        w.fill(3, -1, 7, 3, -1, 32, 'B');
        PathResult through = plan(w, 0, 1, -8, Goals.block(6, 1, -8), o);
        assertEquals(PathResult.Status.FOUND, through.status());
    }

    /** A ledge 20 above a stone floor, nothing else to climb down by. */
    private static TestWorld ledge() {
        TestWorld w = flat();
        w.fill(-3, 1, -3, 0, 20, 3, 'B');
        return w;
    }

    @Test
    void longDropLandsInPouredWaterWithABucket() {
        TestWorld w = ledge();
        assertEquals(PathResult.Status.NO_PATH, plan(w, -1, 21, 0, Goals.block(8, 1, 0), WALK_ONLY).status());
        PathResult r = plan(w, -1, 21, 0, Goals.block(8, 1, 0), WALK_ONLY.withBucket(64));
        assertEquals(PathResult.Status.FOUND, r.status(), r.steps().toString());
        assertEquals(1, count(r, MoveKind.BUCKET_FALL), r.steps().toString());
        PathStep fall = r.steps().stream().filter(s -> s.kind() == MoveKind.BUCKET_FALL).findFirst().orElseThrow();
        assertEquals(20, Pos.y(fall.from()) - Pos.y(fall.to()));
        assertEquals(PathResult.Status.NO_PATH, plan(w, -1, 21, 0, Goals.block(8, 1, 0), WALK_ONLY.withBucket(19)).status());
    }

    @Test
    void shortDropsNeedNoBucketAndStairsBeatIt() {
        TestWorld w = flat();
        w.fill(-3, 1, -3, 0, 3, 3, 'B');
        PathResult r = plan(w, -1, 4, 0, Goals.block(4, 1, 0), WALK_ONLY.withBucket(64));
        assertEquals(0, count(r, MoveKind.BUCKET_FALL), r.steps().toString());
        assertEquals(1, count(r, MoveKind.FALL), r.steps().toString());
        // 5 down, with steps right beside: quicker than getting the bucket out.
        w = flat();
        w.fill(-3, 1, -3, 0, 5, 3, 'B');
        for (int i = 1; i <= 4; i++) {
            w.fill(i, 1, 0, i, 5 - i, 0, 'B');
        }
        r = plan(w, 0, 6, 0, Goals.block(6, 1, 0), WALK_ONLY.withBucket(64));
        assertEquals(0, count(r, MoveKind.BUCKET_FALL), r.steps().toString());
    }

    @Test
    void waterIsOnlyPouredWhereItStaysAndDoesNoHarm() {
        for (char floor : new char[]{'s', 'm', 'c'}) {
            TestWorld w = ledge();
            w.fill(-32, 0, -32, 32, 0, 32, floor);
            assertEquals(PathResult.Status.NO_PATH, plan(w, -1, 21, 0, Goals.block(8, 1, 0), WALK_ONLY.withBucket(64)).status(),
                    "poured on '" + floor + "'");
        }
        PlanOptions farm = WALK_ONLY.withBucket(64).withSoft(p -> Pos.y(p) == 0);
        assertEquals(PathResult.Status.NO_PATH, plan(ledge(), -1, 21, 0, Goals.block(8, 1, 0), farm).status());
        int stone = Nav.entry(Nav.SHAPE_FULL, 0, 1.5f, Nav.TOOL_PICKAXE, true, 0);
        assertTrue(Nav.holdsWater(stone));
        assertFalse(Nav.holdsWater(Nav.soaking(stone)), "leaves and chests take the water in");
        assertTrue(Nav.floor(Nav.soaking(stone)));
        assertEquals(Nav.tier(stone), Nav.tier(Nav.soaking(stone)));
    }
}
