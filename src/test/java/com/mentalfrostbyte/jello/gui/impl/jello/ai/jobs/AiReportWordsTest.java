package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.report.JobReport;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiReportWordsTest {
    private static final long MIN = 60_000L;
    private static final long START = 1_700_000_000_000L;

    private static JobReport report(List<JobReport.StepTime> steps, List<JobReport.Death> deaths, List<JobReport.Stop> stops, List<AiStatus.GoalLog> log) {
        Map<String, Integer> gained = new LinkedHashMap<>();
        gained.put("minecraft:coal", 40);
        gained.put("minecraft:diamond", 5);
        JobSpec goal = new JobSpec.Goal("minecraft:diamond", 8, null, JobSpec.Away.DEFAULTS, "8 diamonds");
        return new JobReport("a", new JobRecord(1, goal, JobRecord.Outcome.FAILED, "None left", "Jello AI", START, START + 60 * MIN, null, 10, Map.of(), null, List.of()),
                JobReport.End.FAILED, steps, gained, deaths, stops, Map.of(), log, null,
                List.of(new JobReport.Picture(START + 5 * MIN, JobReport.Picture.Moment.FIRST_ITEM, false, Path.of("x.jpg"))));
    }

    private static JobReport.Stop stop(long at, JobReport.Stop.Solved solved, boolean player, long took) {
        return new JobReport.Stop(START + at, null, null, "Lava ahead", solved, solved == JobReport.Stop.Solved.ANSWERED ? AiChoice.RESUME : null, player, took);
    }

    @Test
    void whatWasAskedForIsNotAlsoBroughtBack() {
        JobReport r = report(List.of(), List.of(), List.of(), List.of());
        AiReportWords.Target t = AiReportWords.target(r);
        assertEquals(5, t.got());
        assertTrue(t.missed());
        assertEquals(Map.of("minecraft:coal", 40), AiReportWords.also(r));
    }

    @Test
    void onlyStopsWithoutThePlayerWereSolvedAlone() {
        assertEquals(2, AiReportWords.solvedAlone(report(List.of(), List.of(), List.of(stop(MIN, JobReport.Stop.Solved.ANSWERED, false, 1000),
                stop(MIN, JobReport.Stop.Solved.ANSWERED, true, 1000), stop(MIN, JobReport.Stop.Solved.NEW_PLAN, false, 1000), stop(MIN, JobReport.Stop.Solved.ENDED, false, 1000)), List.of())));
    }

    @Test
    void theLongestTimesAndTheRest() {
        List<JobReport.StepTime> t = AiReportWords.times(report(List.of(new JobReport.StepTime("A", MIN), new JobReport.StepTime("B", 9 * MIN),
                new JobReport.StepTime("A", 4 * MIN), new JobReport.StepTime("C", 2 * MIN), new JobReport.StepTime("D", 100)), List.of(), List.of(), List.of()), 2);
        assertEquals(List.of(new JobReport.StepTime("B", 9 * MIN), new JobReport.StepTime("Everything else", 7 * MIN)), t);
    }

    @Test
    void aJobWithoutALogStillSaysWhatHappened() {
        List<AiReportWords.Line> lines = AiReportWords.happened(report(List.of(), List.of(new JobReport.Death(START + 20 * MIN, null, null)),
                List.of(stop(10 * MIN, JobReport.Stop.Solved.NEW_PLAN, false, 4 * MIN)), List.of()), "diamond");
        assertEquals(List.of("Started", "First diamond", "Lava ahead, Jello AI went on another way", "You died", "Failed · None left"),
                lines.stream().map(AiReportWords.Line::text).toList());
        assertEquals("4 min lost", lines.get(2).right());
    }

    @Test
    void aDeathInTheGoalsLogIsSaidOnce() {
        List<AiReportWords.Line> lines = AiReportWords.happened(report(List.of(), List.of(new JobReport.Death(START + 20 * MIN, null, null)), List.of(),
                List.of(new AiStatus.GoalLog(START, AiStatus.GoalLog.Kind.STEP, "Tools"), new AiStatus.GoalLog(START + 20 * MIN + 1000, AiStatus.GoalLog.Kind.DEATH, "Died in lava"),
                        new AiStatus.GoalLog(START + 38 * MIN, AiStatus.GoalLog.Kind.STEP, "Diamonds"))), null);
        assertEquals(List.of("Tools", "First find", "Died in lava", "Diamonds", "Failed · None left"), lines.stream().map(AiReportWords.Line::text).toList());
        assertEquals("38 min", lines.getFirst().right());
    }

    @Test
    void whatThePlanCost() {
        assertNull(AiReportWords.planned(null));
        assertEquals("planned by Haiku 5.5 for 9 cents", AiReportWords.planned(new AiStatus.Planner("Haiku 5.5", 41, 0.09, true, false)));
        assertEquals("planned by Haiku 5.5 for less than a cent", AiReportWords.planned(new AiStatus.Planner("Haiku 5.5", 1, 0.001, true, false)));
        assertEquals("planned by Haiku 5.5", AiReportWords.planned(new AiStatus.Planner("Haiku 5.5", 1, 0, false, false)));
    }
}
