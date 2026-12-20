package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.AiStatus.Stuck.Attempt;
import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Origin;
import com.mentalfrostbyte.jello.ai.api.QueuedJob;
import com.mentalfrostbyte.jello.ai.api.RouteDetail;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.NavReader;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.plan.TestWorld;
import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobsTest {
    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
    }

    private static final JobSpec SPEC = new JobSpec.Explore(null, 100, "Explore");

    private static long p(int x, int y, int z) {
        return Pos.pack(x, y, z);
    }

    private static PathStep step(long from, long to, MoveKind kind, long[] breaks, long[] places) {
        return new PathStep(from, to, kind, breaks, places, 5);
    }

    private static PathStep walk(long from, long to) {
        return step(from, to, MoveKind.WALK, new long[0], new long[0]);
    }

    @Test
    void aJobWaitsWhileAStoppedFlightLands() {
        boolean[] inAir = {true};
        ElytraFlight landing = new ElytraFlight() {
            @Override
            public boolean ready() {
                return true;
            }

            @Override
            public String unavailableReason() {
                return null;
            }

            @Override
            public StartResult flyTo(BlockPos pos, boolean yKnown, ResourceKey<Level> dim, String label) {
                return StartResult.refused("no");
            }

            @Override
            public boolean flying() {
                return inAir[0];
            }

            @Override
            public void stop() {
            }
        };
        assertTrue(JelloAiEngine.waitsForLanding(landing, false), "a walk behind a landing flight waits");
        assertFalse(JelloAiEngine.waitsForLanding(landing, true), "the job that took off flies its own flight");
        inAir[0] = false;
        assertFalse(JelloAiEngine.waitsForLanding(landing, false), "on touchdown the walk starts");
        assertFalse(JelloAiEngine.waitsForLanding(ElytraFlight.IDLE, false), "no autopilot, no wait");
    }

    @Test
    void aFlightThatCameDownShortWalksTheRest() {
        assertEquals(FlyJob.After.WALK_REST, FlyJob.after(ElytraFlight.Ending.Outcome.LANDED, 40), "landed 40 blocks away");
        assertEquals(FlyJob.After.WALK_REST, FlyJob.after(ElytraFlight.Ending.Outcome.FAILED, 300),
                "came down without landing at the place (no place to land, elytra worn)");
        assertEquals(FlyJob.After.DONE, FlyJob.after(ElytraFlight.Ending.Outcome.LANDED, 2.5), "within the arrival radius");
        assertEquals(FlyJob.After.DONE, FlyJob.after(ElytraFlight.Ending.Outcome.LANDED, FlyJob.ARRIVE));
        assertEquals(FlyJob.After.STOPPED, FlyJob.after(ElytraFlight.Ending.Outcome.STOPPED, 40), "the player stopped it");
    }

    @Test
    void aDeathIsSeenEvenWhenTheRespawnComesAtOnce() {
        assertTrue(JelloAiEngine.died(true, false, true), "on the death screen");
        assertTrue(JelloAiEngine.died(false, true, true), "back already, no tick in between");
        assertFalse(JelloAiEngine.died(false, true, false), "another dimension or server");
        assertFalse(JelloAiEngine.died(false, false, true));
    }

    @Test
    void onlyAWorkingJobKeepsTheWorldRunningBehindScreens() {
        for (AiStatus.Phase phase : AiStatus.Phase.values()) {
            boolean works = phase == AiStatus.Phase.PLANNING || phase == AiStatus.Phase.RUNNING;
            assertEquals(works, JelloAiEngine.keepsWorldRunning(phase, false), phase.name());
        }
        assertTrue(JelloAiEngine.keepsWorldRunning(AiStatus.Phase.STUCK, true), "it answers by itself soon");
        assertFalse(JelloAiEngine.keepsWorldRunning(AiStatus.Phase.PAUSED, true), "the player paused it: vanilla pausing");
    }

    @Test
    void queueAddsMovesRemovesAndClears() {
        JobQueue queue = new JobQueue();
        queue.add(1, SPEC, Origin.PLAYER, 0);
        queue.add(2, SPEC, Origin.TELL_JELLO, 0);
        queue.add(3, SPEC, Origin.PLAYER, 0);
        List<QueuedJob> before = queue.list();
        assertTrue(queue.move(3, 0));
        assertEquals(List.of(3L, 1L, 2L), queue.list().stream().map(QueuedJob::id).toList());
        assertEquals(List.of(1L, 2L, 3L), before.stream().map(QueuedJob::id).toList(), "a snapshot does not change");
        assertThrows(UnsupportedOperationException.class, () -> queue.list().clear());
        assertTrue(queue.remove(1));
        assertFalse(queue.remove(1));
        assertFalse(queue.move(9, 0));
        assertEquals(Origin.TELL_JELLO, queue.list().get(1).origin());
        assertEquals(3, queue.poll().id());
        assertTrue(queue.clear());
        assertFalse(queue.clear());
        assertNull(queue.poll());
        assertTrue(queue.isEmpty());
    }

    @Test
    void historyKeepsTheLatestHundredNewestFirst() {
        JobHistory history = new JobHistory();
        for (int i = 1; i <= JobHistory.MAX + 5; i++) {
            history.add(new JobRecord(i, SPEC, JobRecord.Outcome.DONE, null, JelloAiEngine.NAME, 0, 0, null, 0, Map.of(),
                    null, List.of()));
        }
        assertEquals(JobHistory.MAX, history.list().size());
        assertEquals(JobHistory.MAX + 5, history.list().get(0).id());
        assertNull(history.find(5));
        assertNotNull(history.find(6));
    }

    @Test
    void theLadderClimbsThenRunsOut() {
        Ladder ladder = new Ladder(true, true);
        assertEquals(new Attempt(Attempt.Kind.AGAIN, 1), ladder.next());
        assertEquals(new Attempt(Attempt.Kind.WIDER, 4), ladder.next());
        assertEquals(4, ladder.radius());
        assertEquals(new Attempt(Attempt.Kind.WIDER, 8), ladder.next());
        assertFalse(ladder.triedColumn());
        assertEquals(Attempt.Kind.COLUMN, ladder.next().kind());
        assertTrue(ladder.triedColumn());
        assertEquals(Attempt.Kind.OTHER_WAY, ladder.next().kind());
        assertEquals(new Attempt(Attempt.Kind.AGAIN, 3), ladder.next());
        assertNull(ladder.next());
        assertEquals(6, ladder.tried().size());
        assertEquals(8, ladder.radius());

        ladder.reset();
        assertEquals(0, ladder.radius());
        assertTrue(ladder.tried().isEmpty());
        assertEquals(Attempt.Kind.AGAIN, ladder.next().kind());
    }

    @Test
    void aGoToThatDoesntGetThereHoldsTheQueue() {
        JobSpec go = new JobSpec.GoTo(BlockPos.ZERO, Level.OVERWORLD, true, "home", JobSpec.Precision.NEAR, 2, false, false);
        JobQueue queue = new JobQueue();
        assertFalse(queue.waitsFor(go), "nothing behind it: it fails as before");
        queue.add(2, go, Origin.PLAYER, 0);
        assertTrue(queue.waitsFor(go));
        assertFalse(queue.waitsFor(new JobSpec.Follow("Alex", false, 3, "Alex")), "only a Go to");
        assertEquals(List.of(AiChoice.RETRY, AiChoice.NEXT_JOB, AiChoice.STOP),
                JobQueue.withNextJob(List.of(AiChoice.RETRY, AiChoice.GUIDE_ME, AiChoice.STOP)));
        assertEquals(List.of(AiChoice.ALLOW_BREAKING, AiChoice.RETRY, AiChoice.NEXT_JOB, AiChoice.STOP),
                JobQueue.withNextJob(List.of(AiChoice.ALLOW_BREAKING, AiChoice.RETRY, AiChoice.GUIDE_ME, AiChoice.STOP)));
    }

    @Test
    void aWalkThatEndsAboveOrBelowThePlaceSaysSo() {
        assertEquals(86, WalkJobs.GoTo.off(true, 86, 5));
        assertEquals(-1, WalkJobs.GoTo.off(true, -1, 8));
        assertEquals(3, WalkJobs.GoTo.off(false, 3, 2.6), "a floor over the place");
        assertEquals(1, WalkJobs.GoTo.off(false, 1, 0));
        assertEquals(0, WalkJobs.GoTo.off(false, 1, 4), "beside it, as the ground goes: there");
        assertEquals(0, WalkJobs.GoTo.off(false, 0, 4));
        assertEquals("No way down: stopped 86 blocks above", WalkJobs.GoTo.offReason(86));
        assertEquals("No way down: stopped 1 block above", WalkJobs.GoTo.offReason(1));
        assertEquals("No way up: stopped 12 blocks below", WalkJobs.GoTo.offReason(-12));
        assertEquals("No way up: stopped 1 block below", WalkJobs.GoTo.offReason(-1));
    }

    @Test
    void aLadderWithoutWideningOrColumnIsShort() {
        Ladder ladder = new Ladder(false, false);
        assertEquals(Attempt.Kind.AGAIN, ladder.next().kind());
        assertEquals(Attempt.Kind.OTHER_WAY, ladder.next().kind());
        assertEquals(Attempt.Kind.AGAIN, ladder.next().kind());
        assertNull(ladder.next());
    }

    @Test
    void stepsBecomeRouteMoves() {
        long a = p(0, 1, 0);
        long b = p(1, 1, 0);
        int door = Nav.entry(Nav.SHAPE_DOOR, Nav.F_OPENABLE, 3, Nav.TOOL_AXE, false, 0);
        int water = Nav.entry(Nav.SHAPE_OPEN, Nav.F_WATER | Nav.F_REPLACEABLE, -1, 0, false, 0);
        assertEquals(RouteDetail.Move.WALK, RouteBuild.move(walk(a, b), Nav.AIR));
        assertEquals(RouteDetail.Move.DOOR, RouteBuild.move(walk(a, b), door));
        assertEquals(RouteDetail.Move.SWIM, RouteBuild.move(walk(a, b), water));
        assertEquals(RouteDetail.Move.JUMP, RouteBuild.move(step(a, p(1, 2, 0), MoveKind.ASCEND, new long[0], new long[0]), Nav.AIR));
        assertEquals(RouteDetail.Move.FALL, RouteBuild.move(step(a, p(1, -3, 0), MoveKind.FALL, new long[0], new long[0]), Nav.AIR));
        assertEquals(RouteDetail.Move.CLIMB, RouteBuild.move(step(a, p(0, 2, 0), MoveKind.CLIMB_UP, new long[0], new long[0]), Nav.AIR));
        assertEquals(RouteDetail.Move.DIG, RouteBuild.move(step(a, b, MoveKind.WALK, new long[]{b}, new long[0]), Nav.AIR));
        assertEquals(RouteDetail.Move.PLACE, RouteBuild.move(step(a, b, MoveKind.WALK, new long[]{b}, new long[]{p(1, 0, 0)}), Nav.AIR));
        assertEquals(RouteDetail.Move.PLACE, RouteBuild.move(step(a, p(0, 2, 0), MoveKind.TOWER, new long[0], new long[]{a}), Nav.AIR));
    }

    @Test
    void hazardsAreLavaNearTheRouteAndDeepDropsBesideIt() {
        TestWorld world = new TestWorld().floor(0);
        world.set(2, 1, 2, 'L');
        world.fill(3, -10, 1, 3, 0, 1, '.');
        world.set(3, -11, 1, '#');
        long start = p(0, 1, 0);
        List<PathStep> steps = List.of(walk(start, p(1, 1, 0)), walk(p(1, 1, 0), p(2, 1, 0)), walk(p(2, 1, 0), p(3, 1, 0)),
                walk(p(3, 1, 0), p(4, 1, 0)), walk(p(4, 1, 0), p(5, 1, 0)));
        List<RouteDetail.Hazard> hazards = RouteBuild.hazards(new NavReader(world), start, steps);
        RouteDetail.Hazard lava = hazards.stream().filter(h -> h.kind() == RouteDetail.Hazard.Kind.LAVA).findFirst().orElseThrow();
        assertEquals(new BlockPos(2, 1, 2), lava.pos());
        assertEquals(0, lava.node(), "found from the first node within two blocks");
        RouteDetail.Hazard drop = hazards.stream().filter(h -> h.kind() == RouteDetail.Hazard.Kind.DROP).findFirst().orElseThrow();
        assertEquals(new BlockPos(3, 1, 1), drop.pos());
        assertEquals(3, drop.node());
        assertEquals(11, drop.height());
        assertEquals(2, hazards.size(), "flat ground beside the route is no hazard");
    }

    @Test
    void aRouteViewCountsWhatIsLeftAndDrawsTheRestRough() {
        long start = p(0, 1, 0);
        List<PathStep> steps = List.of(
                step(start, p(1, 1, 0), MoveKind.WALK, new long[]{p(1, 1, 0), p(1, 2, 0)}, new long[0]),
                step(p(1, 1, 0), p(2, 2, 0), MoveKind.ASCEND, new long[0], new long[0]),
                step(p(2, 2, 0), p(3, 1, 0), MoveKind.DESCEND, new long[]{p(3, 1, 0)}, new long[]{p(3, 0, 0)}),
                walk(p(3, 1, 0), p(4, 1, 0)));
        RouteView view = RouteBuild.view(RouteView.State.READY, null, start, steps, 1, null, new BlockPos(40, 1, 0),
                new BlockPos(40, 1, 0), List.of(), null, List.of(), List.of(), null, 12, null, null);
        assertEquals(5, view.path().size());
        assertEquals(1, view.index());
        assertEquals(List.of(new BlockPos(3, 1, 0)), view.toBreak(), "breaks of walked steps are not counted");
        assertEquals(List.of(new BlockPos(3, 0, 0)), view.toPlace());
        assertEquals(List.of(new BlockPos(4, 1, 0), new BlockPos(40, 1, 0)), view.rough());
        assertEquals(1, view.climb());
        assertEquals(1, view.maxDrop());
        assertEquals(15 + 36 * 4.6, view.etaTicks(), 1e-6, "three steps left at 5 ticks, then 36 blocks rough");
        RouteDetail detail = view.detail();
        assertEquals(5, detail.size());
        assertEquals(RouteDetail.Move.DIG, detail.move(1));
        assertEquals(RouteDetail.Move.JUMP, detail.move(2));
        assertEquals(RouteDetail.Move.PLACE, detail.move(3));
        assertEquals(20f, detail.ticksAt(4), 1e-6);
        assertEquals(12, view.planMillis());
    }

    @Test
    void anEmptyRouteHasNoDetail() {
        RouteView view = RouteBuild.view(RouteView.State.PLANNING, null, p(0, 1, 0), List.of(), 0, null, null, null,
                List.of(), null, List.of(), List.of(), null, 0, null, null);
        assertEquals(RouteDetail.NONE, view.detail());
        assertEquals(1, view.path().size());
        assertTrue(view.rough().isEmpty());
    }
}
