package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.mine.DigLeg;
import com.mentalfrostbyte.jello.ai.mine.TunnelPattern;
import com.mentalfrostbyte.jello.ai.plan.BreakTime;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.NavReader;
import com.mentalfrostbyte.jello.ai.plan.PathResult;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.PlanOptions;
import com.mentalfrostbyte.jello.ai.plan.Planner;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.plan.TestWorld;
import com.mentalfrostbyte.jello.ai.world.Nav;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The runner walking real plans with a crude body (plan 3.5): walk, step up, dig, bridge, doors, changes, stuck. */
class RunnerTest {
    private static final PlanOptions WALK = PlanOptions.defaults().withBreak(false).withPlace(false, 0).withBudget(500_000, 5_000);
    private static final PlanOptions BREAKING = PlanOptions.defaults().withPlace(false, 0).withBudget(500_000, 5_000)
            .withTools(BreakTime.with(Nav.TOOL_PICKAXE, 8f, 3));

    /** Feet-level physics good enough for steering: 0.2 blocks a tick, one-block jumps, instant falls, sneak edges. */
    private static final class Sim {
        final TestWorld world;
        final List<String> acts = new ArrayList<>();
        double x;
        double y;
        double z;
        float yaw;
        float pitch;
        long working = Long.MIN_VALUE;
        int workTicks;

        Sim(TestWorld world, int bx, int by, int bz) {
            this.world = world;
            this.x = bx + 0.5;
            this.y = by;
            this.z = bz + 0.5;
        }

        Probe probe() {
            NavReader reader = new NavReader(this.world);
            return reader::entry;
        }

        Body body() {
            return new Body(this.x, this.y, this.z, this.yaw, this.pitch, 1.62, true, false, false, false);
        }

        boolean solid(int bx, int by, int bz) {
            int e = this.probe().entry(bx, by, bz);
            return Nav.shape(e) != Nav.SHAPE_OPEN && !Nav.passable(e, false);
        }

        void step(Intent in) {
            if (!Float.isNaN(in.lookYaw)) {
                this.yaw = in.lookYaw;
            } else if (in.moving()) {
                this.yaw = in.moveYaw;
            }
            if (!Float.isNaN(in.lookPitch)) {
                this.pitch = in.lookPitch;
            }
            switch (in.act) {
                case BREAK, USE -> this.work(in);
                case PLACE -> {
                    int f = in.actFace;
                    int cx = Pos.x(in.actPos) + Aim.DX[f];
                    int cy = Pos.y(in.actPos) + Aim.DY[f];
                    int cz = Pos.z(in.actPos) + Aim.DZ[f];
                    this.world.set(cx, cy, cz, '#');
                    this.acts.add("place " + cx + " " + cy + " " + cz);
                }
                default -> {
                }
            }
            if (in.moving()) {
                double r = Math.toRadians(in.moveYaw);
                double nx = this.x - Math.sin(r) * 0.2;
                double nz = this.z + Math.cos(r) * 0.2;
                int fx = (int) Math.floor(nx);
                int fz = (int) Math.floor(nz);
                int fy = (int) Math.floor(this.y + 0.01);
                boolean feet = this.solid(fx, fy, fz);
                boolean head = this.solid(fx, fy + 1, fz);
                boolean edge = in.sneak && !this.solid(fx, fy - 1, fz);
                if (!feet && !head && !edge) {
                    this.x = nx;
                    this.z = nz;
                } else if (feet && !head && in.jump && !this.solid(fx, fy + 2, fz)) {
                    this.y = fy + 1;
                    this.x = nx;
                    this.z = nz;
                }
            }
            int fy = (int) Math.floor(this.y + 0.01);
            while (fy > -16 && !this.solid((int) Math.floor(this.x), fy - 1, (int) Math.floor(this.z))) {
                fy--;
            }
            this.y = fy;
        }

        /** Breaking or opening takes 3 ticks of hitting the same block. */
        private void work(Intent in) {
            if (in.actPos != this.working) {
                this.working = in.actPos;
                this.workTicks = 0;
            }
            if (++this.workTicks < 3) {
                return;
            }
            int bx = Pos.x(in.actPos);
            int by = Pos.y(in.actPos);
            int bz = Pos.z(in.actPos);
            if (in.act == Intent.Act.USE) {
                this.world.set(bx, by, bz, '.').set(bx, by + 1, bz, '.');
                this.acts.add("use " + bx + " " + by + " " + bz);
            } else {
                this.world.set(bx, by, bz, '.');
                this.acts.add("break " + bx + " " + by + " " + bz);
            }
            this.working = Long.MIN_VALUE;
        }
    }

    private static PathResult plan(TestWorld w, int x, int y, int z, int gx, int gy, int gz, PlanOptions options) {
        PathResult r = new Planner().plan(w, Pos.pack(x, y, z), Goals.block(gx, gy, gz), options);
        assertEquals(PathResult.Status.FOUND, r.status());
        return r;
    }

    private static PathRunner.State run(Sim sim, PathRunner runner, int maxTicks) {
        Intent in = new Intent();
        for (int t = 0; t < maxTicks; t++) {
            Probe probe = sim.probe();
            PathRunner.State state = runner.tick(sim.body(), probe, probe, in);
            if (state != PathRunner.State.RUNNING) {
                return state;
            }
            sim.step(in);
        }
        return PathRunner.State.RUNNING;
    }

    private static PathRunner runner(PathResult path) {
        return new PathRunner(path.steps(), new MoveSteer(true, Aim.REACH), true);
    }

    @Test
    void digsAStripLegFromAPattern() {
        TestWorld w = new TestWorld().floor(0).fill(1, 1, -1, 12, 3, 1, '#');
        Sim sim = new Sim(w, 0, 1, 0);
        DigLeg leg = TunnelPattern.strip(Pos.pack(0, 1, 0), 1, 0).next();
        PathRunner runner = new PathRunner(leg.steps(), new MoveSteer(true, Aim.REACH), true);
        assertEquals(PathRunner.State.DONE, run(sim, runner, 2000));
        assertEquals(8, (int) Math.floor(sim.x));
        for (int x = 1; x <= 8; x++) {
            assertFalse(sim.solid(x, 1, 0));
            assertFalse(sim.solid(x, 2, 0));
            assertTrue(sim.solid(x, 3, 0), "only 2 high");
        }
        assertEquals(16, sim.acts.size());
    }

    @Test
    void breaksBesideItWhereItStands() {
        TestWorld w = new TestWorld().floor(0).set(1, 1, 0, 'o').set(0, 2, 1, 'o').set(3, 1, 0, '#');
        Sim sim = new Sim(w, 0, 1, 0);
        long at = Pos.pack(0, 1, 0);
        long next = Pos.pack(1, 1, 0);
        List<PathStep> steps = List.of(
                new PathStep(at, at, MoveKind.WALK, new long[] {Pos.pack(1, 1, 0), Pos.pack(0, 2, 1)}, new long[0], 0),
                new PathStep(at, next, MoveKind.WALK, new long[0], new long[0], 4.6));
        PathRunner runner = new PathRunner(steps, new MoveSteer(true, Aim.REACH), true);
        assertEquals(PathRunner.State.DONE, run(sim, runner, 400));
        assertEquals(List.of("break 1 1 0", "break 0 2 1"), sim.acts);
        assertEquals(1, (int) Math.floor(sim.x));
    }

    /** Stairs taken at a run are one drop; a drop far ahead isn't planned yet, and one just left still counts. */
    @Test
    void stairsAreOnePlannedDrop() {
        List<PathStep> steps = new ArrayList<>();
        steps.add(step(0, 10, 1, 10, MoveKind.WALK));
        steps.add(step(1, 10, 2, 9, MoveKind.DESCEND));
        steps.add(step(2, 9, 3, 8, MoveKind.DESCEND));
        steps.add(step(3, 8, 4, 5, MoveKind.FALL));
        steps.add(step(4, 5, 5, 5, MoveKind.WALK));
        steps.add(step(5, 5, 6, 5, MoveKind.WALK));
        PathRunner runner = new PathRunner(steps, new MoveSteer(true, Aim.REACH), true);
        assertEquals(0, runner.plannedDrop());
        for (int i = 1; i <= 3; i++) {
            runner.skipTo(i);
            assertEquals(5, runner.plannedDrop(), "on step " + i);
        }
        runner.skipTo(4);
        assertEquals(5, runner.plannedDrop(), "just past it");
        runner.skipTo(5);
        assertEquals(0, runner.plannedDrop());
    }

    private static PathStep step(int fromX, int fromY, int toX, int toY, MoveKind kind) {
        return new PathStep(Pos.pack(fromX, fromY, 0), Pos.pack(toX, toY, 0), kind, new long[0], new long[0], 1);
    }

    @Test
    void walksFlat() {
        TestWorld w = new TestWorld().floor(0);
        Sim sim = new Sim(w, 0, 1, 0);
        assertEquals(PathRunner.State.DONE, run(sim, runner(plan(w, 0, 1, 0, 8, 1, 3, WALK)), 400));
        assertTrue(sim.body().at(Pos.pack(8, 1, 3)));
    }

    @Test
    void stepsUp() {
        TestWorld w = new TestWorld().floor(0).fill(4, 1, -32, 32, 1, 32, '#');
        Sim sim = new Sim(w, 0, 1, 0);
        PathResult path = plan(w, 0, 1, 0, 8, 2, 0, WALK);
        assertTrue(path.steps().stream().anyMatch(s -> s.kind() == MoveKind.ASCEND));
        assertEquals(PathRunner.State.DONE, run(sim, runner(path), 400));
        assertTrue(sim.body().at(Pos.pack(8, 2, 0)));
    }

    @Test
    void digsThroughAWall() {
        TestWorld w = new TestWorld().floor(0).fill(3, 1, -32, 3, 4, 32, '#');
        Sim sim = new Sim(w, 0, 1, 0);
        assertEquals(PathRunner.State.DONE, run(sim, runner(plan(w, 0, 1, 0, 6, 1, 0, BREAKING)), 400));
        assertTrue(sim.acts.contains("break 3 1 0"), sim.acts.toString());
        assertTrue(sim.acts.contains("break 3 2 0"), sim.acts.toString());
        assertTrue(sim.body().at(Pos.pack(6, 1, 0)));
    }

    @Test
    void bridgesAGap() {
        TestWorld w = new TestWorld().floor(0).fill(-32, -16, 3, 32, 0, 3, '.');
        Sim sim = new Sim(w, 0, 1, 0);
        assertEquals(PathRunner.State.DONE, run(sim, runner(plan(w, 0, 1, 0, 0, 1, 6, WALK.withPlace(true, 64))), 400));
        assertEquals(List.of("place 0 0 3"), sim.acts);
        assertTrue(sim.body().at(Pos.pack(0, 1, 6)));
    }

    @Test
    void opensADoor() {
        TestWorld w = new TestWorld().floor(0).fill(-32, 1, 3, 32, 3, 3, 'B');
        w.set(0, 1, 3, 'D').set(0, 2, 3, 'D');
        Sim sim = new Sim(w, 0, 1, 0);
        assertEquals(PathRunner.State.DONE, run(sim, runner(plan(w, 0, 1, 0, 0, 1, 6, WALK)), 400));
        assertEquals(List.of("use 0 1 3"), sim.acts);
    }

    @Test
    void noticesABlockOnTheWay() {
        TestWorld w = new TestWorld().floor(0);
        Sim sim = new Sim(w, 0, 1, 0);
        PathRunner runner = runner(plan(w, 0, 1, 0, 12, 1, 0, WALK));
        assertEquals(PathRunner.State.RUNNING, run(sim, runner, 5));
        w.set(6, 1, 0, '#').set(6, 2, 0, '#');
        assertEquals(PathRunner.State.CHANGED, run(sim, runner, 1));
        assertEquals(PathRunner.Why.CHANGED, runner.why());
        assertTrue(runner.changedAt() >= runner.index());
    }

    @Test
    void noticesAHoleInTheFloor() {
        TestWorld w = new TestWorld().floor(0);
        Sim sim = new Sim(w, 0, 1, 0);
        PathRunner runner = runner(plan(w, 0, 1, 0, 12, 1, 0, WALK));
        assertEquals(PathRunner.State.RUNNING, run(sim, runner, 5));
        w.fill(5, -16, 0, 5, 0, 0, '.');
        assertEquals(PathRunner.State.CHANGED, run(sim, runner, 1));
    }

    @Test
    void ownBreaksAreNoChange() {
        TestWorld w = new TestWorld().floor(0).fill(3, 1, -32, 3, 4, 32, '#');
        PathRunner runner = runner(plan(w, 0, 1, 0, 6, 1, 0, BREAKING));
        Sim sim = new Sim(w, 0, 1, 0);
        // Someone else digs the wall out first: those were planned breaks, so the path still holds.
        Intent in = new Intent();
        Probe probe = sim.probe();
        runner.tick(sim.body(), probe, probe, in);
        w.set(3, 1, 0, '.').set(3, 2, 0, '.');
        assertEquals(PathRunner.State.DONE, run(sim, runner, 400));
        assertFalse(sim.acts.stream().anyMatch(a -> a.startsWith("break")));
    }

    @Test
    void stuckWithoutProgress() {
        TestWorld w = new TestWorld().floor(0);
        Sim sim = new Sim(w, 0, 1, 0);
        PathRunner runner = runner(plan(w, 0, 1, 0, 8, 1, 0, WALK));
        Intent in = new Intent();
        PathRunner.State state = PathRunner.State.RUNNING;
        for (int t = 0; t < PathRunner.STUCK_TICKS + 5 && state == PathRunner.State.RUNNING; t++) {
            Probe probe = sim.probe();
            state = runner.tick(sim.body(), probe, probe, in);
        }
        assertEquals(PathRunner.State.STUCK, state);
        assertEquals(PathRunner.Why.NO_PROGRESS, runner.why());
    }

    @Test
    void skipsStepsAlreadyWalked() {
        TestWorld w = new TestWorld().floor(0);
        PathRunner runner = runner(plan(w, 0, 1, 0, 8, 1, 0, WALK));
        Sim sim = new Sim(w, 3, 1, 0);
        Intent in = new Intent();
        Probe probe = sim.probe();
        runner.tick(sim.body(), probe, probe, in);
        assertTrue(runner.index() >= 3, "index " + runner.index());
    }

    @Test
    void towerJumpsThenPlacesUnderTheFeet() {
        TestWorld w = new TestWorld().floor(0);
        Probe probe = new NavReader(w)::entry;
        PathStep tower = new PathStep(Pos.pack(0, 1, 0), Pos.pack(0, 2, 0), MoveKind.TOWER, new long[0],
                new long[]{Pos.pack(0, 1, 0)}, 10);
        MoveSteer steer = new MoveSteer(true, Aim.REACH);
        Intent in = new Intent();
        Body standing = new Body(0.5, 1, 0.5, 0, 0, 1.62, true, false, false, false);
        assertEquals(MoveSteer.Result.ACTING, steer.steer(standing, tower, null, probe, in, 0));
        assertTrue(in.jump);
        assertEquals(90f, in.lookPitch);
        assertEquals(Intent.Act.NONE, in.act);
        Body jumping = new Body(0.5, 2.1, 0.5, 0, 90, 1.62, false, false, false, false);
        steer.steer(jumping, tower, null, probe, in, 0);
        assertEquals(Intent.Act.PLACE, in.act);
        assertEquals(Pos.pack(0, 0, 0), in.actPos);
        assertEquals(1, in.actFace);
    }

    /** Bobbing at a channel's surface the way onto the farmland beside it is a level walk: no jump there either. */
    @Test
    void climbsGentlyOntoFarmlandOnALevelStepToo() {
        TestWorld w = new TestWorld().floor(0).set(0, 1, 0, 'w').set(1, 1, 0, '#');
        Probe probe = new NavReader(w)::entry;
        Intent in = new Intent();
        Body against = new Body(0.7, 1.6, 0.5, -90, 0, 1.62, false, true, false, true);
        Body low = new Body(0.7, 1.0, 0.5, -90, 0, 1.62, false, true, false, true);
        for (PathStep out : List.of(new PathStep(Pos.pack(0, 2, 0), Pos.pack(1, 2, 0), MoveKind.WALK, new long[0], new long[0], 5),
                new PathStep(Pos.pack(0, 1, 0), Pos.pack(1, 2, 0), MoveKind.ASCEND, new long[0], new long[0], 5))) {
            MoveSteer steer = new MoveSteer(true, Aim.REACH);
            steer.steer(against, out, null, probe, in, 0);
            assertTrue(in.jump, "stone: up with a jump");
            steer.soft(p -> p == Pos.pack(1, 1, 0));
            steer.steer(against, out, null, probe, in, 0);
            assertFalse(in.jump, "farmland: the lift alone");
            assertTrue(in.sneak);
            steer.steer(low, out, null, probe, in, 0);
            assertTrue(in.jump, "still too low for the lift");
        }
    }

    @Test
    void breaksFromTheStartWhenOutOfReach() {
        TestWorld w = new TestWorld().floor(0).set(3, 1, 0, '#');
        Probe probe = new NavReader(w)::entry;
        PathStep dig = new PathStep(Pos.pack(2, 1, 0), Pos.pack(3, 1, 0), MoveKind.WALK, new long[]{Pos.pack(3, 1, 0)},
                new long[0], 10);
        MoveSteer steer = new MoveSteer(true, Aim.REACH);
        Intent in = new Intent();
        Body far = new Body(-4.5, 1, 0.5, 0, 0, 1.62, true, false, false, false);
        assertEquals(MoveSteer.Result.MOVING, steer.steer(far, dig, null, probe, in, 0));
        assertEquals(Intent.Act.NONE, in.act);
        assertTrue(in.moving());
        Body near = new Body(2.5, 1, 0.5, 0, 0, 1.62, true, false, false, false);
        assertEquals(MoveSteer.Result.ACTING, steer.steer(near, dig, null, probe, in, 0));
        assertEquals(Intent.Act.BREAK, in.act);
        // From standing height the top of a feet-level block is nearer than its side.
        assertEquals(1, in.actFace);
    }

    /** A swimmer under water at (x, 2, 0) with this much air out of 300. */
    private static Body diver(double x, int air) {
        return new Body(x, 2.1, 0.5, -90, 0, 0.4, false, true, false, false, true, true, true, air, 300);
    }

    @Test
    void comesUpForAirWhereTheCeilingOpensOnlyWhenTheRestWouldRunOut() {
        // Water 1..3 deep under a ceiling at y=4, open above x=10; the path swims along y=2 from x=10 to x=30.
        TestWorld world = new TestWorld();
        world.fill(-2, 0, -2, 32, 0, 2, '#').fill(-2, 1, -2, 32, 3, 2, 'w').fill(-2, 4, -2, 32, 4, 2, '#');
        world.set(10, 4, 0, 'w');
        List<PathStep> steps = new ArrayList<>();
        for (int x = 10; x < 30; x++) {
            steps.add(new PathStep(Pos.pack(x, 2, 0), Pos.pack(x + 1, 2, 0), MoveKind.WALK, new long[0], new long[0], 7.0));
        }
        Probe live = new NavReader(world)::entry;
        MoveSteer steer = new MoveSteer(true, Aim.REACH);

        // Under the opening with 20 steps (140 ticks) to go and 150 air: it would arrive below the safety line.
        PathRunner low = new PathRunner(steps, steer, false);
        Intent in = new Intent();
        low.tick(diver(10.5, 150), live, live, in);
        assertTrue(in.jump);
        assertFalse(in.moving());
        // Still under: keeps going up; out of the water with a full bar: back on the path.
        low.tick(diver(10.5, 160), live, live, in);
        assertTrue(in.jump);
        Body breathing = new Body(10.5, 3.6, 0.5, -90, 0, 1.62, false, true, false, false, false, false, true, 300, 300);
        low.tick(breathing, live, live, in);
        assertTrue(in.moving());

        // Enough air for the rest: no stop.
        PathRunner plenty = new PathRunner(steps, steer, false);
        plenty.tick(diver(10.5, 290), live, live, in);
        assertTrue(in.moving());

        // Under the ceiling there is nowhere to breathe: carry on (the safety stop is the backstop).
        PathRunner ceiling = new PathRunner(steps, steer, false);
        ceiling.tick(diver(11.5, 150), live, live, in);
        assertTrue(in.moving());
    }

    @Test
    void sinksToSprintSwimInDeepWaterButWadesShallowWater() {
        TestWorld world = new TestWorld();
        world.fill(-2, 0, -2, 12, 0, 2, '#').fill(-2, 1, -2, 12, 1, 2, 'w');
        world.fill(-2, 0, 1, 12, 3, 2, 'w').fill(-2, -1, 1, 12, -1, 2, '#');
        Probe live = new NavReader(world)::entry;
        MoveSteer steer = new MoveSteer(true, Aim.REACH);
        Intent in = new Intent();

        // Knee-deep (z=0, floor at y=0): walk on, hopping, no sinking.
        PathStep wade = new PathStep(Pos.pack(0, 1, 0), Pos.pack(1, 1, 0), MoveKind.WALK, new long[0], new long[0], 5.0);
        Body standing = new Body(0.5, 1, 0.5, -90, 0, 1.62, true, true, false, false, false, false, true, 300, 300);
        steer.steer(standing, wade, null, live, in, 10);
        assertFalse(in.sneak);
        assertTrue(in.jump);

        // Deep (z=1, water from y=0 to 3): afloat at the surface with a long swim ahead, it sinks to start swimming.
        PathStep swim = new PathStep(Pos.pack(0, 3, 1), Pos.pack(1, 3, 1), MoveKind.WALK, new long[0], new long[0], 5.0);
        Body afloat = new Body(0.3, 3.3, 1.5, -90, 0, 1.62, false, true, false, false, false, false, true, 300, 300);
        steer.steer(afloat, swim, null, live, in, 10);
        assertTrue(in.sneak);
        assertTrue(in.sprint);
        // A short hop across: paddle.
        steer.steer(afloat, swim, null, live, in, 2);
        assertFalse(in.sneak);
        assertTrue(in.jump);
    }

    @Test
    void aSwimmerThatSankUnderItsStepIsThere() {
        // Water from y=0 to 4 at x=0..3; at x=3 a stone block at y=2 in the column.
        TestWorld world = new TestWorld();
        world.fill(-1, -1, -1, 4, -1, 1, '#').fill(0, 0, -1, 3, 4, 1, 'w').set(3, 2, 0, '#');
        Probe live = new NavReader(world)::entry;
        PathStep surface = new PathStep(Pos.pack(0, 4, 0), Pos.pack(1, 4, 0), MoveKind.WALK, new long[0], new long[0], 5.0);
        // Dived in from the bank: two blocks under the planned surface step, in its column.
        Body sunk = new Body(1.5, 2.3, 0.5, -90, 0, 0.4, false, true, false, false, true, true, true, 290, 300);
        assertTrue(MoveSteer.reached(sunk, surface, live));
        assertFalse(PathRunner.offPath(sunk, surface));
        // Bobbing a block over it, its own block air: there too.
        world.set(1, 5, 0, '.');
        Body bobbing = new Body(1.5, 5.05, 0.5, -90, 0, 1.62, false, true, false, false, false, false, true, 300, 300);
        assertTrue(MoveSteer.reached(bobbing, surface, live));
        // In the next column over: not yet.
        Body behind = new Body(0.5, 2.3, 0.5, -90, 0, 0.4, false, true, false, false, true, true, true, 290, 300);
        assertFalse(MoveSteer.reached(behind, surface, live));
        // Under a block in the column: not the same water.
        PathStep walled = new PathStep(Pos.pack(2, 4, 0), Pos.pack(3, 4, 0), MoveKind.WALK, new long[0], new long[0], 5.0);
        Body underIt = new Body(3.5, 1.3, 0.5, -90, 0, 0.4, false, true, false, false, true, true, true, 290, 300);
        assertFalse(MoveSteer.reached(underIt, walled, live));
        // On the bottom, or out of the water: only the step's own block.
        Body onBottom = new Body(1.5, 0.0, 0.5, -90, 0, 1.62, true, true, false, false, true, false, true, 290, 300);
        assertFalse(MoveSteer.reached(onBottom, surface, live));
    }

    @Test
    void climbsOutOfWaterOntoAFieldWithoutJumping() {
        // In a channel (water at x 0, y 0) against the field at x 1: feet from y 0 up to the field's top.
        TestWorld w = new TestWorld().floor(0).floor(-1);
        w.set(0, 0, 0, 'w');
        NavReader reader = new NavReader(w);
        PathStep out = new PathStep(Pos.pack(0, 0, 0), Pos.pack(1, 1, 0), MoveKind.ASCEND, new long[0], new long[0], 1);
        MoveSteer steer = new MoveSteer(true, Aim.REACH);
        Intent in = new Intent();
        steer.steer(wet(0.1, true), out, null, reader::entry, in, 0);
        assertTrue(in.jump);
        steer.steer(wet(0.7, true), out, null, reader::entry, in, 0);
        assertTrue(in.jump, "stone takes a jump");
        steer.soft(p -> p == Pos.pack(1, 0, 0));
        steer.steer(wet(0.1, true), out, null, reader::entry, in, 0);
        assertTrue(in.jump, "up to where the ledge lifts");
        steer.steer(wet(0.7, true), out, null, reader::entry, in, 0);
        assertFalse(in.jump);
        assertTrue(in.sneak, "holds the lift back");
        steer.steer(wet(0.95, false), out, null, reader::entry, in, 0);
        assertFalse(in.jump);
        assertFalse(in.sneak, "over the edge at full speed");
    }

    private static Body wet(double y, boolean blocked) {
        return new Body(0.7, y, 0.5, -90, 0, 1.62, false, true, false, blocked);
    }

    @Test
    void walksTheMiddleBesideABush() {
        TestWorld w = new TestWorld().floor(0);
        PathStep step = new PathStep(Pos.pack(0, 1, 0), Pos.pack(1, 1, 0), MoveKind.WALK, new long[0], new long[0], 1);
        PathStep on = new PathStep(Pos.pack(1, 1, 0), Pos.pack(2, 1, 0), MoveKind.WALK, new long[0], new long[0], 1);
        MoveSteer steer = new MoveSteer(true, Aim.REACH);
        Intent in = new Intent();
        Body b = new Body(0.6, 1, 0.5, -90, 0, 1.62, true, false, false, false);
        steer.steer(b, step, on, new NavReader(w)::entry, in, 0);
        assertTrue(in.sprint);
        w.set(1, 1, 1, 'c');
        steer.steer(b, step, on, new NavReader(w)::entry, in, 0);
        assertFalse(in.sprint, "a bush beside the next block");
        w.set(1, 1, 1, '.').set(2, 1, -1, 'c');
        steer.steer(b, step, on, new NavReader(w)::entry, in, 0);
        assertFalse(in.sprint, "and at its corner");
    }
}
