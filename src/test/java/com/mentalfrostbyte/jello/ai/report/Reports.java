package com.mentalfrostbyte.jello.ai.report;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Origin;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;

/** Reports for the tests. */
final class Reports {
    /** 2026-12-24 00:00 UTC. */
    static final long T0 = 1_798_070_400_000L;

    private Reports() {
    }

    static JobSpec.Goal goal(String task) {
        return new JobSpec.Goal("minecraft:diamond", 32, new JobSpec.Place("Home", new BlockPos(120, 64, -300), Level.OVERWORLD),
                JobSpec.Away.DEFAULTS.withStopBy(LocalTime.of(6, 30)), "32 diamonds", task);
    }

    static JobRecord record(JobSpec spec, JobRecord.Outcome outcome, String reason, long from, long to) {
        return new JobRecord(7, spec, outcome, reason, "Jello", from, to, Level.OVERWORLD, 1234.5, Map.of(), null, List.of(), Origin.PLAYER);
    }

    static JobReport report(String id, JobReport.End end, long from, long to) {
        return report(id, goal(null), end, null, null, from, to);
    }

    static JobReport report(String id, JobSpec spec, JobReport.End end, String reason, AiStatus.Planner planner, long from, long to) {
        JobRecord.Outcome outcome = end == JobReport.End.DONE ? JobRecord.Outcome.DONE
                : end == JobReport.End.FAILED ? JobRecord.Outcome.FAILED : JobRecord.Outcome.STOPPED;
        return new JobReport(id, record(spec, outcome, reason, from, to), end,
                List.of(new JobReport.StepTime("Mine", 60_000), new JobReport.StepTime("Bring it home", 9_000)),
                Map.of("minecraft:diamond", 32), List.of(new JobReport.Death(from + 5, "minecraft:overworld", new BlockPos(1, -58, 3))),
                List.of(new JobReport.Stop(from + 2, AiStatus.SafetyStop.Reason.LAVA, new BlockPos(4, -57, 6), "Lava",
                        JobReport.Stop.Solved.ANSWERED, AiChoice.values()[0], true, 900)),
                Map.of("minecraft:iron_pickaxe", 1),
                List.of(new AiStatus.GoalLog(from + 1, AiStatus.GoalLog.Kind.PROBLEM, "Steve came close: logging off", null)), planner, List.of());
    }
}
