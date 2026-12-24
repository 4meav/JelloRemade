package com.mentalfrostbyte.jello.ai.report;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Origin;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.mentalfrostbyte.jello.ai.report.Reports.T0;
import static org.junit.jupiter.api.Assertions.*;

class JobWatchTest {
    private static final JobSpec WALK = new JobSpec.Explore(null, 0, "Around");

    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
    }

    private static AiStatus status(JobSpec job, AiStatus.Phase phase, AiStatus.@Nullable GoalRun goal, AiStatus.@Nullable Mining mining) {
        AiStatus.SafetyStop stop = phase == AiStatus.Phase.SAFETY_STOP
                ? new AiStatus.SafetyStop(AiStatus.SafetyStop.Reason.LAVA, new BlockPos(1, 2, 3), null) : null;
        AiStatus.Stuck stuck = phase == AiStatus.Phase.STUCK ? new AiStatus.Stuck("No way there", false, List.of(), null, 10) : null;
        return new AiStatus(phase, 7, job, "Jello", AiStatus.StepKind.NONE, 0, 0, -1, -1, 0, 0, T0, null, mining, null, stop, stuck,
                null, false, List.of(), null, goal, null);
    }

    private static AiStatus.GoalRun run(int have, int current, AiStatus.@Nullable Planner planner) {
        return new AiStatus.GoalRun("minecraft:diamond", have, 32,
                List.of(new AiStatus.GoalStep("Mine diamonds", AiStatus.GoalStep.State.NOW, null, ""),
                        new AiStatus.GoalStep("Bring them home", AiStatus.GoalStep.State.NEXT, null, "")),
                current, List.of(), JobSpec.Away.WhenDone.STAY, 0, -1, 0, planner);
    }

    private static JobWatch watch(JobSpec spec) {
        return new JobWatch(ReportStore.newId(T0), 7, spec, Origin.PLAYER, T0, Level.OVERWORLD);
    }

    @Test
    void timeGoesToTheStepItIsAtAndGapsToNone() {
        JobWatch w = watch(Reports.goal(null));
        long now = T0;
        for (int i = 0; i < 100; i++) {
            w.look(now += 50, status(Reports.goal(null), AiStatus.Phase.RUNNING, run(0, 0, null), null), null, null, null, 0);
        }
        now += 3_600_000; // the computer slept
        w.look(now, status(Reports.goal(null), AiStatus.Phase.RUNNING, run(0, 1, null), null), null, null, null, 0);
        for (int i = 0; i < 40; i++) {
            w.look(now += 50, status(Reports.goal(null), AiStatus.Phase.RUNNING, run(0, 1, null), null), null, null, null, 0);
        }
        w.look(now += 1000, status(Reports.goal(null), AiStatus.Phase.PAUSED, run(0, 1, null), null), null, null, null, 0);
        List<JobReport.StepTime> steps = w.running(now).steps();
        assertEquals(List.of(5000L, 2000L, 1000L), steps.stream().map(JobReport.StepTime::ms).toList());
        assertEquals("Mine diamonds", steps.get(0).label());
    }

    @Test
    void aGoalGainsWhatTheBagHasMoreOf() {
        JobWatch w = watch(Reports.goal(null));
        AiStatus s = status(Reports.goal(null), AiStatus.Phase.RUNNING, run(5, 0, null), null);
        w.look(T0, s, null, Map.of("minecraft:diamond", 5, "minecraft:bread", 10), null, 0);
        w.changed(T0, s);
        w.look(T0 + 50, s, null, Map.of("minecraft:diamond", 2, "minecraft:bread", 4, "minecraft:redstone", 9), null, 0);
        // 30 went into the chest: the goal counts them, the bag doesn't.
        w.changed(T0 + 50, status(Reports.goal(null), AiStatus.Phase.RUNNING, run(32, 0, null), null));
        JobRecord record = new JobRecord(7, Reports.goal(null), JobRecord.Outcome.DONE, null, "Jello", T0, T0 + 100, Level.OVERWORLD, 5,
                Map.of("minecraft:diamond", 32), null, List.of());
        assertEquals(Map.of("minecraft:diamond", 27, "minecraft:redstone", 9), w.ended(record, JobReport.End.DONE).gained());
    }

    @Test
    void theFirstItemIsAMomentOnce() {
        JobWatch w = watch(Reports.goal(null));
        assertNull(w.changed(T0, status(Reports.goal(null), AiStatus.Phase.RUNNING, run(5, 0, null), null)));
        assertEquals(JobReport.Picture.Moment.FIRST_ITEM, w.changed(T0, status(Reports.goal(null), AiStatus.Phase.RUNNING, run(6, 0, null), null)));
        assertNull(w.changed(T0, status(Reports.goal(null), AiStatus.Phase.RUNNING, run(7, 0, null), null)));
    }

    @Test
    void stopsKeepHowTheyWereSolved() {
        JobWatch w = watch(WALK);
        w.changed(T0, status(WALK, AiStatus.Phase.RUNNING, null, null));
        assertEquals(JobReport.Picture.Moment.STOP, w.changed(T0 + 1000, status(WALK, AiStatus.Phase.SAFETY_STOP, null, null)));
        assertEquals(500, w.waiting(T0 + 1500));
        w.answered(T0 + 3000, AiChoice.values()[0], true);
        w.changed(T0 + 3000, status(WALK, AiStatus.Phase.RUNNING, null, null));
        w.changed(T0 + 4000, status(WALK, AiStatus.Phase.STUCK, null, null));
        w.changed(T0 + 5000, status(WALK, AiStatus.Phase.RUNNING, null, null));
        w.changed(T0 + 6000, status(WALK, AiStatus.Phase.SAFETY_STOP, null, null));
        w.died(T0 + 7000, "minecraft:overworld", new BlockPos(9, 9, 9));
        assertEquals(-1, w.waiting(T0 + 7000));
        List<JobReport.Stop> stops = w.running(T0 + 8000).stops();
        assertEquals(List.of(JobReport.Stop.Solved.ANSWERED, JobReport.Stop.Solved.NEW_PLAN, JobReport.Stop.Solved.DIED),
                stops.stream().map(JobReport.Stop::solved).toList());
        assertTrue(stops.get(0).byPlayer());
        assertEquals(2000, stops.get(0).tookMs());
        assertNull(stops.get(1).reason());
        assertEquals("No way there", stops.get(1).text());
        assertEquals(1, w.running(T0 + 8000).deaths().size());
    }

    @Test
    void aToolThatBreaksOrIsSpentCountsOnce() {
        JobWatch w = watch(WALK);
        AiStatus s = status(WALK, AiStatus.Phase.RUNNING, null, null);
        // Broke: one use left, then an empty hand.
        w.look(T0, s, null, null, new JobWatch.Held(0, "minecraft:stone_pickaxe", 1), 0);
        w.look(T0, s, null, null, null, 0);
        // Spent down to the ten uses that are kept.
        for (int left = 13; left >= 8; left--) {
            w.look(T0, s, null, null, new JobWatch.Held(1, "minecraft:iron_pickaxe", left), 10);
        }
        // Only changed hands.
        w.look(T0, s, null, null, new JobWatch.Held(2, "minecraft:diamond_pickaxe", 1500), 10);
        w.look(T0, s, null, null, new JobWatch.Held(3, "minecraft:diamond_shovel", 9), 10);
        w.look(T0, s, null, null, null, 10);
        assertEquals(Map.of("minecraft:stone_pickaxe", 1, "minecraft:iron_pickaxe", 1), w.running(T0).toolsWorn());
    }

    @Test
    void theModelsCostStaysWhenJellosPlanTakesOver() {
        JobWatch w = watch(Reports.goal("diamonds please"));
        AiStatus.Planner planner = new AiStatus.Planner("Model", 4, 0.12, true, false);
        w.changed(T0, status(Reports.goal("diamonds please"), AiStatus.Phase.RUNNING, run(0, 0, planner), null));
        w.changed(T0, status(Reports.goal("diamonds please"), AiStatus.Phase.RUNNING, run(0, 0, null), null));
        assertEquals(planner, w.running(T0).planner());
    }

    @Test
    void theSummaryCoversEveryJobSinceTheLastMove() {
        JobReport before = Reports.report(ReportStore.newId(T0), JobReport.End.DONE, T0, T0 + 1000);
        JobReport over = Reports.report(ReportStore.newId(T0), JobReport.End.DONE, T0 + 1500, T0 + 5000);
        JobReport failed = Reports.report(ReportStore.newId(T0), JobReport.End.FAILED, T0 + 5000, T0 + 9000);
        AwayClock clock = new AwayClock(T0);
        assertNull(clock.moved(T0 + 900, List.of()));
        assertNotNull(clock.moved(T0 + 2000, List.of(before)));
        List<JobReport> all = List.of(failed, over, before);
        AwaySummary away = AwaySummary.of(clock.window(all), all);
        assertEquals(List.of(failed, over), away.jobs());
        assertEquals(1, away.done());
        assertEquals(1, away.notDone());
        assertEquals(64, away.gained().get("minecraft:diamond"));
        assertEquals(2, away.deaths());
        assertEquals(7500, away.workedMs());
        assertEquals(2, away.toolsWorn().get("minecraft:iron_pickaxe"));

        assertNotNull(clock.moved(T0 + 10_000, all));
        assertNull(clock.moved(T0 + 11_000, all), "walking on brings nothing new");
        assertEquals(new AwayClock.Window(T0 + 2000, T0 + 10_000), clock.window(all), "still there to read");
    }
}
