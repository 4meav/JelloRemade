package com.mentalfrostbyte.jello.ai.tell.build;

import com.mentalfrostbyte.jello.ai.tell.TellFailure;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What Build a module shows at one moment: the run's events folded up to {@code now} on the paced clock
 * ({@link StepPacer#schedule}). The screen draws from this alone, so a fast model and a slow one draw alike; every
 * time here is when the screen shows a thing, never when it happened.
 */
public final class BuildView {
    /** A time that never comes: animations keyed to it stay at their start. */
    public static final long NEVER = Long.MAX_VALUE;

    private final Map<BuildRun.Step, BuildRun.Status> status = new EnumMap<>(BuildRun.Step.class);
    private final Map<BuildRun.Step, String> detail = new EnumMap<>(BuildRun.Step.class);
    private final Map<BuildRun.Step, Long> activeAt = new EnumMap<>(BuildRun.Step.class);
    private final Map<BuildRun.Step, Long> endAt = new EnumMap<>(BuildRun.Step.class);
    private final Map<BuildRun.Step, Long> detailAt = new EnumMap<>(BuildRun.Step.class);

    /** When the first event shows (the build started); {@link #NEVER} before. */
    public long startedAt = NEVER;
    public @Nullable ModulePlan plan;
    public long planAt = NEVER;
    /** The latest script shown, its try, when that try started typing and when its typing ends. */
    public @Nullable String script;
    public int attempt;
    public long scriptFrom = NEVER;
    public long typeEndAt = NEVER;
    /** Characters of {@link #script} typed at {@code now}. */
    public int typed;
    public ModuleEngine.@Nullable Check check;
    public long checkAt = NEVER;
    /** What was wrong with each try's script, first try first: the check's problems, else the tests that failed. */
    public final List<Integer> tries = new ArrayList<>();
    /** The first check's time: the blocks' setting knobs land then. */
    public long firstCheckAt = NEVER;
    public ModuleEngine.@Nullable TestRun test;
    public long testAt = NEVER;
    /** Every request that went out, in order; {@link #requests} counts the ones that were answered. */
    public final List<BuildRun.Event.Sent> sent = new ArrayList<>();
    public double spent;
    public boolean spentKnown = true;
    public int requests;
    public BuildRun.@Nullable Outcome outcome;
    public long endedAt = NEVER;
    public @Nullable TellFailure failure;
    public ModuleEngine.@Nullable Installed installed;

    private BuildView() {
        for (BuildRun.Step step : BuildRun.Step.values()) {
            this.status.put(step, BuildRun.Status.PENDING);
            this.detail.put(step, "");
        }
    }

    /** The run as shown at {@code now}: events whose paced time ({@code shown}) has come. */
    public static BuildView at(List<BuildRun.Timed> events, long[] shown, long now) {
        BuildView v = new BuildView();
        int visible = StepPacer.visible(shown, now);
        for (int i = 0; i < visible; i++) {
            long at = shown[i];
            if (v.startedAt == NEVER) {
                v.startedAt = at;
            }
            switch (events.get(i).event()) {
                case BuildRun.Event.StepChanged c -> {
                    if (c.status() == BuildRun.Status.ACTIVE && v.activeAt.containsKey(c.step())) {
                        v.detail.put(c.step(), c.detail());
                        v.detailAt.put(c.step(), at);
                        continue;
                    }
                    v.status.put(c.step(), c.status());
                    v.detail.put(c.step(), c.detail());
                    v.detailAt.put(c.step(), at);
                    if (c.status() == BuildRun.Status.ACTIVE) {
                        v.activeAt.put(c.step(), at);
                    } else {
                        v.activeAt.putIfAbsent(c.step(), at);
                        v.endAt.put(c.step(), at);
                    }
                }
                case BuildRun.Event.Planned p -> {
                    v.plan = p.plan();
                    v.planAt = at;
                }
                case BuildRun.Event.Scripted s -> {
                    if (s.attempt() != v.attempt) {
                        v.attempt = s.attempt();
                        v.scriptFrom = at;
                    }
                    v.script = s.script();
                    int length = s.script().length();
                    v.typeEndAt = v.scriptFrom + Math.round(length / StepPacer.cps(length) * 1000.0);
                }
                case BuildRun.Event.Checked c -> {
                    v.check = c.check();
                    v.checkAt = at;
                    if (v.firstCheckAt == NEVER) {
                        v.firstCheckAt = at;
                    }
                    v.wrong(c.attempt(), c.check().problems().size());
                }
                case BuildRun.Event.Tested t -> {
                    v.test = t.run();
                    v.testAt = at;
                    v.wrong(v.attempt, t.run().outcomes().size() - t.run().passed());
                }
                case BuildRun.Event.Sent s -> v.sent.add(s);
                case BuildRun.Event.Spent s -> {
                    v.spent += s.dollars();
                    v.spentKnown &= s.known();
                    v.requests++;
                }
                case BuildRun.Event.Ended e -> {
                    v.outcome = e.outcome();
                    v.endedAt = at;
                    v.failure = e.failure();
                    v.installed = e.installed();
                }
            }
        }
        v.typed = StepPacer.typed(events, shown, now);
        return v;
    }

    private void wrong(int attempt, int count) {
        while (this.tries.size() < attempt) {
            this.tries.add(0);
        }
        if (attempt > 0) {
            this.tries.set(attempt - 1, count);
        }
    }

    /** True once it ended without a module. */
    public boolean failed() {
        return this.outcome != null && this.outcome != BuildRun.Outcome.READY;
    }

    public BuildRun.Status status(BuildRun.Step step) {
        return this.status.get(step);
    }

    public String detail(BuildRun.Step step) {
        return this.detail.get(step);
    }

    /** When {@code step} became the active one; {@link #NEVER} before it did. */
    public long activeAt(BuildRun.Step step) {
        return this.activeAt.getOrDefault(step, NEVER);
    }

    /** When {@code step} ended (done, failed, short or locked); {@link #NEVER} before. */
    public long endAt(BuildRun.Step step) {
        return this.endAt.getOrDefault(step, NEVER);
    }

    /** When {@code step}'s line last changed. */
    public long detailAt(BuildRun.Step step) {
        return this.detailAt.getOrDefault(step, NEVER);
    }

    public boolean active(BuildRun.Step step) {
        return this.status.get(step) == BuildRun.Status.ACTIVE;
    }

    /** The engine's summary of the latest checked script, if it read one. */
    public ModuleEngine.@Nullable Summary summary() {
        return this.check == null ? null : this.check.summary();
    }

    /** The shown script so far: what the code panel types. */
    public String typedScript() {
        return this.script == null ? "" : this.script.substring(0, Math.min(this.typed, this.script.length()));
    }

    public boolean typing() {
        return this.script != null && this.typed < this.script.length();
    }
}
