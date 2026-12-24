package com.mentalfrostbyte.jello.ai.dev;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.report.AiReports;
import com.mentalfrostbyte.jello.ai.report.JobReport;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The Reports board's jobs (r11), for captures: a night of diamonds and four small ones. */
final class AiReportFakes {
    private static final long MIN = 60_000L;

    private AiReportFakes() {
    }

    static void stage(Minecraft mc) {
        AiReports reports = AiReports.get();
        if (reports == null || mc.player == null) {
            return;
        }
        List<JobReport.Picture> real = reports.reports().stream().flatMap(r -> r.pictures().stream()).toList();
        BlockPos me = mc.player.blockPosition();
        long start = LocalDate.now().minusDays(1).atTime(23, 48).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long end = start + 312 * MIN;

        Map<String, Integer> gained = new LinkedHashMap<>();
        gained.put("minecraft:coal", 412);
        gained.put("minecraft:redstone", 384);
        gained.put("minecraft:raw_iron", 236);
        gained.put("minecraft:lapis_lazuli", 161);
        gained.put("minecraft:diamond", 128);
        gained.put("minecraft:raw_gold", 58);
        gained.put("minecraft:emerald", 2);
        gained.put("minecraft:amethyst_shard", 1);
        List<JobReport.Stop> stops = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            stops.add(new JobReport.Stop(start + (60 + i * 30) * MIN, AiStatus.SafetyStop.Reason.LAVA, me, "Lava ahead",
                    JobReport.Stop.Solved.ANSWERED, AiChoice.RESUME, false, i == 2 ? 4 * MIN : 5_000L));
        }
        List<AiStatus.GoalLog> log = List.of(
                new AiStatus.GoalLog(start, AiStatus.GoalLog.Kind.STEP, "Getting wood, stone and iron tools"),
                new AiStatus.GoalLog(start + 38 * MIN, AiStatus.GoalLog.Kind.STEP, "Digging down to Y −54"),
                new AiStatus.GoalLog(start + 146 * MIN, AiStatus.GoalLog.Kind.DEATH, "Died in lava at 412 −51 −180, going back for everything"),
                new AiStatus.GoalLog(start + 232 * MIN, AiStatus.GoalLog.Kind.NOTE, "Put 74 diamonds in the chest"),
                new AiStatus.GoalLog(start + 310 * MIN, AiStatus.GoalLog.Kind.NOTE, "Put 54 diamonds in the chest"));
        JobSpec.Goal goal = new JobSpec.Goal("minecraft:diamond", 128, new JobSpec.Place("Home", me, AiFakeEngine.OVERWORLD), JobSpec.Away.DEFAULTS, "128 diamonds");
        List<JobReport> made = new ArrayList<>();
        made.add(new JobReport("night", record(goal, JobRecord.Outcome.DONE, null, start, end, 14_200, AiFakeEngine.line(me.offset(-60, 0, 20), me.offset(90, 0, -70), 14.0F, 1)),
                JobReport.End.DONE, List.of(new JobReport.StepTime("Mining", 222 * MIN), new JobReport.StepTime("Getting ready", 44 * MIN),
                new JobReport.StepTime("Walking", 34 * MIN), new JobReport.StepTime("Waiting", 12 * MIN)), gained,
                List.of(new JobReport.Death(start + 146 * MIN, "minecraft:overworld", me)), stops, Map.of("minecraft:iron_pickaxe", 2, "minecraft:diamond_pickaxe", 1), log,
                new AiStatus.Planner("Haiku 5.5", 41, 0.09, true, false), pictures(real, start, end)));
        made.add(small("sort", new JobSpec.Sort("Main storage"), JobRecord.Outcome.DONE, null, JobReport.End.DONE, start - 300 * MIN, 4 * MIN, Map.of()));
        made.add(small("debris", new JobSpec.Goal("minecraft:ancient_debris", 8, null, JobSpec.Away.DEFAULTS, "8 ancient debris"), JobRecord.Outcome.FAILED,
                "No more of it found nearby", JobReport.End.FAILED, start - 500 * MIN, 100 * MIN, Map.of("minecraft:ancient_debris", 5, "minecraft:netherrack", 1920)));
        made.add(small("pearls", new JobSpec.Trade(true, "minecraft:ender_pearl", null, 0, 16, 5, true, false, "16 ender pearls"), JobRecord.Outcome.DONE,
                "Bought 16 × ender pearl for 68 emeralds", JobReport.End.DONE, start - 3000 * MIN, 6 * MIN, Map.of("minecraft:ender_pearl", 16)));
        made.add(small("mine", AiFakeEngine.place("Old Mine", -640, 23, 410), JobRecord.Outcome.STOPPED, "You stopped it", JobReport.End.STOPPED, start - 3100 * MIN, 40_000L, Map.of()));
        reports.stage(made, start - 5 * MIN, end + 90 * MIN);
    }

    private static List<JobReport.Picture> pictures(List<JobReport.Picture> real, long start, long end) {
        if (real.isEmpty()) {
            return List.of();
        }
        JobReport.Picture.Moment[] moments = {JobReport.Picture.Moment.START, JobReport.Picture.Moment.FIRST_ITEM, JobReport.Picture.Moment.DEATH, JobReport.Picture.Moment.END};
        long[] at = {start, start + 43 * MIN, start + 146 * MIN, end};
        List<JobReport.Picture> out = new ArrayList<>();
        for (int i = 0; i < moments.length; i++) {
            out.add(new JobReport.Picture(at[i], moments[i], false, real.get(i % real.size()).file()));
        }
        return out;
    }

    private static JobReport small(String id, JobSpec spec, JobRecord.Outcome outcome, String reason, JobReport.End end, long start, long took, Map<String, Integer> gained) {
        return new JobReport(id, record(spec, outcome, reason, start, start + took, 240, List.of()), end, List.of(new JobReport.StepTime("Working", took)), gained,
                List.of(), List.of(), Map.of(), List.of(), null, List.of());
    }

    private static JobRecord record(JobSpec spec, JobRecord.Outcome outcome, String reason, long start, long end, double walked, List<BlockPos> way) {
        return new JobRecord(1, spec, outcome, reason, "Jello AI 1.0", start, end, AiFakeEngine.OVERWORLD, walked, Map.of(), null, way);
    }
}
