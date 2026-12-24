package com.mentalfrostbyte.jello.ai.report;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Origin;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Follows one job from its start and writes down what the report needs. Client thread; no game access of its own. */
final class JobWatch {
    /** Between two looks longer than this the game stood still (paused, or the computer slept): not time worked. */
    private static final long GAP_MS = 5_000;
    private static final int MAX_STEPS = 60;
    private static final int MAX_STOPS = 200;
    private static final int MAX_DEATHS = 50;

    /** The tool in hand; {@code usesLeft} -1 for one that doesn't wear. */
    record Held(int slot, String item, int usesLeft) {
    }

    final String id;
    private final long jobId;
    private final JobSpec spec;
    private final Origin origin;
    private final long startedAtMs;
    private final @Nullable ResourceKey<Level> dimension;
    private final Map<String, Long> steps = new LinkedHashMap<>();
    private final List<JobReport.Death> deaths = new ArrayList<>();
    private final List<JobReport.Stop> stops = new ArrayList<>();
    private final Map<String, Integer> toolsWorn = new LinkedHashMap<>();
    private @Nullable Map<String, Integer> bagBefore;
    private Map<String, Integer> bag = Map.of();
    private AiStatus status = AiStatus.IDLE;
    private AiStatus.@Nullable GoalRun goal;
    private AiStatus.@Nullable Mining mining;
    /** Kept when Jello's own plan takes over from the model: it was paid for. */
    private AiStatus.@Nullable Planner planner;
    private long lastLook;
    private @Nullable Held held;
    private boolean stopOpen;
    private int goalBefore = -1;
    private boolean gotFirst;
    private double walked;
    private @Nullable BlockPos lastAt;

    JobWatch(String id, long jobId, JobSpec spec, Origin origin, long now, @Nullable ResourceKey<Level> dimension) {
        this.id = id;
        this.jobId = jobId;
        this.spec = spec;
        this.origin = origin;
        this.startedAtMs = now;
        this.lastLook = now;
        this.dimension = dimension;
    }

    long jobId() {
        return this.jobId;
    }

    // ---- what it sees ------------------------------------------------------------------------------------------

    /** Once a tick; {@code bag} only when it was counted this time. */
    void look(long now, AiStatus status, @Nullable BlockPos at, @Nullable Map<String, Integer> bag, @Nullable Held held, int toolFloor) {
        long passed = now - this.lastLook;
        this.lastLook = now;
        if (passed > 0 && passed <= GAP_MS && status.jobId() == this.jobId) {
            String step = step(status);
            if (this.steps.containsKey(step) || this.steps.size() < MAX_STEPS) {
                this.steps.merge(step, passed, Long::sum);
            }
        }
        if (at != null) {
            if (this.lastAt != null) {
                double d = Math.sqrt(at.distSqr(this.lastAt));
                this.walked += d < 8 ? d : 0;
            }
            this.lastAt = at;
        }
        if (bag != null) {
            if (this.bagBefore == null) {
                this.bagBefore = Map.copyOf(bag);
            }
            this.bag = Map.copyOf(bag);
        }
        this.wear(held, toolFloor);
        this.held = held;
    }

    /** A tool that broke, or went down to the uses that are kept. Once for each tool. */
    private void wear(@Nullable Held now, int floor) {
        Held before = this.held;
        if (before == null || before.usesLeft() < 0) {
            return;
        }
        int least = Math.max(0, floor);
        boolean spent = now != null && now.slot() == before.slot() && now.item().equals(before.item())
                && now.usesLeft() <= least && before.usesLeft() > least && before.usesLeft() - now.usesLeft() <= 3;
        boolean broke = floor <= 0 && before.usesLeft() <= 1 && (now == null || now.slot() == before.slot() && now.usesLeft() != before.usesLeft());
        if (spent || broke) {
            this.toolsWorn.merge(before.item(), 1, Integer::sum);
        }
    }

    /** What the time goes to: the goal's step, a farm's or build's stage, else what the job is at. */
    private static String step(AiStatus s) {
        switch (s.phase()) {
            case PAUSED -> {
                return JelloText.t("ai.report.step.paused", "Paused");
            }
            case SAFETY_STOP -> {
                return JelloText.t("ai.report.step.safety", "Safety stops");
            }
            case STUCK -> {
                return JelloText.t("ai.report.step.stuck", "Stuck");
            }
            default -> {
            }
        }
        AiStatus.GoalRun goal = s.goal();
        if (goal != null && goal.current() >= 0 && goal.current() < goal.steps().size()) {
            return goal.steps().get(goal.current()).label();
        }
        if (s.farming() != null) {
            return switch (s.farming().stage()) {
                case HARVESTING -> JelloText.t("ai.report.step.harvesting", "Harvesting");
                case REPLANTING -> JelloText.t("ai.report.step.replanting", "Replanting");
                case STORING -> JelloText.t("ai.report.step.storing", "Taking the harvest to a chest");
                case WAITING -> JelloText.t("ai.report.step.waiting", "Waiting for crops to grow");
            };
        }
        if (s.building() != null) {
            return switch (s.building().stage()) {
                case CLEARING -> JelloText.t("ai.report.step.clearing", "Clearing");
                case PLACING -> JelloText.t("ai.report.step.placing", "Placing blocks");
                case FETCHING -> JelloText.t("ai.report.step.fetching", "Getting blocks");
                case TIDYING -> JelloText.t("ai.report.step.tidying", "Tidying up");
            };
        }
        return s.phase() == AiStatus.Phase.PLANNING ? JelloText.t("ai.report.step.planning", "Planning")
                : JelloText.t("ai.report.step.working", "Working");
    }

    /** The status changed. Returns the moment worth a picture, or null. */
    JobReport.Picture.@Nullable Moment changed(long now, AiStatus next) {
        if (next.jobId() != this.jobId) {
            return null;
        }
        AiStatus before = this.status;
        this.status = next;
        this.goal = next.goal() != null ? next.goal() : this.goal;
        this.planner = this.goal != null && this.goal.planner() != null ? this.goal.planner() : this.planner;
        this.mining = next.mining() != null ? next.mining() : this.mining;
        if (before.asking() && before.phase() != next.phase()) {
            this.closeStop(now, next.active() ? JobReport.Stop.Solved.NEW_PLAN : JobReport.Stop.Solved.ENDED, null, false);
        }
        if (next.asking() && before.phase() != next.phase()) {
            this.openStop(now, next);
            return JobReport.Picture.Moment.STOP;
        }
        return this.first(next) ? JobReport.Picture.Moment.FIRST_ITEM : null;
    }

    /** The first of what was wanted came in. */
    private boolean first(AiStatus s) {
        boolean got = false;
        if (s.goal() != null) {
            if (this.goalBefore < 0) {
                this.goalBefore = s.goal().have();
            }
            got = !s.goal().item().isEmpty() && s.goal().have() > this.goalBefore;
        } else if (s.mining() != null) {
            got = s.mining().target() != null && s.mining().gained() > 0;
        }
        if (!got || this.gotFirst) {
            return false;
        }
        this.gotFirst = true;
        return true;
    }

    private void openStop(long now, AiStatus s) {
        AiStatus.SafetyStop safety = s.safetyStop();
        AiStatus.Stuck stuck = s.stuck();
        if (this.stops.size() >= MAX_STOPS) {
            return;
        }
        this.stopOpen = true;
        this.stops.add(new JobReport.Stop(now, safety != null ? safety.reason() : null,
                safety != null ? safety.at() : stuck != null ? stuck.at() : null,
                safety != null ? AiWords.safetyTitle(safety.reason()) : stuck != null ? stuck.reason() : "",
                JobReport.Stop.Solved.OPEN, null, false, 0));
    }

    private void closeStop(long now, JobReport.Stop.Solved how, @Nullable AiChoice answer, boolean byPlayer) {
        if (!this.stopOpen) {
            return;
        }
        this.stopOpen = false;
        int i = this.stops.size() - 1;
        JobReport.Stop s = this.stops.get(i);
        this.stops.set(i, new JobReport.Stop(s.atMs(), s.reason(), s.at(), s.text(), how, answer, byPlayer, Math.max(0, now - s.atMs())));
    }

    /** {@code choice} was picked for the stop that waits. */
    void answered(long now, AiChoice choice, boolean byPlayer) {
        this.closeStop(now, JobReport.Stop.Solved.ANSWERED, choice, byPlayer);
    }

    void died(long now, @Nullable String dimension, @Nullable BlockPos at) {
        this.closeStop(now, JobReport.Stop.Solved.DIED, null, false);
        if (this.deaths.size() < MAX_DEATHS) {
            this.deaths.add(new JobReport.Death(now, dimension, at));
        }
        this.held = null;
        this.lastAt = null;
    }

    /** The goal counts down to its log off, and not much is left of it. */
    boolean leaving() {
        return this.goal != null && this.goal.leavingInMs() >= 0 && this.goal.leavingInMs() < 3_000;
    }

    /** How long the stop that waits has waited, -1 when none does. */
    long waiting(long now) {
        return this.stopOpen ? now - this.stops.get(this.stops.size() - 1).atMs() : -1;
    }

    // ---- the report --------------------------------------------------------------------------------------------

    /** The job so far. */
    JobReport running(long now) {
        return this.report(new JobRecord(this.jobId, this.spec, JobRecord.Outcome.STOPPED, null, this.status.engine(), this.startedAtMs,
                now, this.dimension, this.walked, Map.of(), this.mining, List.of(), this.origin), JobReport.End.RUNNING);
    }

    JobReport ended(JobRecord record, JobReport.End end) {
        this.closeStop(record.endedAtMs(), JobReport.Stop.Solved.ENDED, null, false);
        return this.report(record, end);
    }

    private JobReport report(JobRecord record, JobReport.End end) {
        AiStatus.GoalRun goal = this.goal;
        return new JobReport(this.id, record, end,
                this.steps.entrySet().stream().map(e -> new JobReport.StepTime(e.getKey(), e.getValue())).toList(),
                this.gained(record), this.deaths, this.stops, this.toolsWorn, goal == null ? List.of() : goal.log(),
                this.planner, List.of());
    }

    /** The job's own count where it has one, else what the bag has more of than at the start. */
    private Map<String, Integer> gained(JobRecord record) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (this.spec instanceof JobSpec.Goal || record.loot().isEmpty()) {
            Map<String, Integer> before = this.bagBefore == null ? this.bag : this.bagBefore;
            this.bag.forEach((item, n) -> out.put(item, n - before.getOrDefault(item, 0)));
            if (this.spec instanceof JobSpec.Goal g && !g.item().isEmpty()) {
                // With what went into the chest.
                int have = Math.max(record.loot().getOrDefault(g.item(), 0), this.goal == null ? 0 : this.goal.have());
                out.merge(g.item(), have - before.getOrDefault(g.item(), 0), Math::max);
            }
        } else {
            out.putAll(record.loot());
        }
        Map<String, Integer> sorted = new LinkedHashMap<>();
        out.entrySet().stream().filter(e -> e.getValue() > 0 && !e.getKey().isEmpty())
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> sorted.put(e.getKey(), e.getValue()));
        return sorted;
    }
}
