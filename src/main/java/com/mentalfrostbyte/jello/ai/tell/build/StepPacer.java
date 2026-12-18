package com.mentalfrostbyte.jello.ai.tell.build;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * When the screen shows each event of a {@link BuildRun}: never before it happened, in order, and never faster than
 * the board's animation needs. A step stays active at least its minimum time (blocks landing, the safety sweep, the
 * test panel); a script types at {@link #CPS} characters a second or faster for a long one, and the step after
 * waits for it. Pure: the screen calls it every frame with the clock.
 */
public final class StepPacer {
    /** Typing speed for the code panel (board mb01: 62). */
    public static final double CPS = 62.0;
    /** A long script types faster so it never takes longer than this. */
    public static final double MAX_TYPE_S = 4.5;
    /** From one step done to the next step active. */
    public static final long STEP_GAP_MS = 180L;
    /** The understood words stay on the stage this long before they fly into the blocks. */
    public static final long WORDS_MS = 1400L;
    private static final Map<BuildRun.Step, Long> MIN = new EnumMap<>(BuildRun.Step.class);

    static {
        MIN.put(BuildRun.Step.UNDERSTAND, 1600L);
        MIN.put(BuildRun.Step.HOOKS, 1800L);
        MIN.put(BuildRun.Step.RULES, 2200L);
        MIN.put(BuildRun.Step.WRITE, 900L);
        MIN.put(BuildRun.Step.CHECK, 2400L);
        MIN.put(BuildRun.Step.TEST, 3200L);
        MIN.put(BuildRun.Step.READY, 1200L);
    }

    private StepPacer() {
    }

    /** How long {@code step} stays active at least. */
    public static long minimum(BuildRun.Step step) {
        return MIN.get(step);
    }

    /** Characters a second for a script of {@code length} characters. */
    public static double cps(int length) {
        return Math.max(CPS, length / MAX_TYPE_S);
    }

    /** When each event is shown (ms, the run's clock). */
    public static long[] schedule(List<BuildRun.Timed> events) {
        long[] shown = new long[events.size()];
        long previous = Long.MIN_VALUE;
        long activeAt = Long.MIN_VALUE;
        BuildRun.Step active = null;
        long doneAt = Long.MIN_VALUE;
        long typedBy = Long.MIN_VALUE;
        int typingAttempt = -1;
        long typingFrom = 0;
        long plannedAt = Long.MIN_VALUE;
        for (int i = 0; i < events.size(); i++) {
            BuildRun.Timed timed = events.get(i);
            long at = Math.max(timed.at(), previous == Long.MIN_VALUE ? timed.at() : previous);
            if (timed.event() instanceof BuildRun.Event.StepChanged change) {
                if (change.status() == BuildRun.Status.ACTIVE && change.step() != active) {
                    if (doneAt != Long.MIN_VALUE) {
                        at = Math.max(at, doneAt + STEP_GAP_MS);
                    }
                    active = change.step();
                    activeAt = at;
                } else if (change.status() != BuildRun.Status.ACTIVE && change.step() == active) {
                    at = Math.max(at, activeAt + minimum(active));
                    at = Math.max(at, typedBy);
                    if (active == BuildRun.Step.UNDERSTAND && plannedAt != Long.MIN_VALUE) {
                        at = Math.max(at, plannedAt + WORDS_MS);
                    }
                    doneAt = at;
                    active = null;
                }
            } else if (timed.event() instanceof BuildRun.Event.Scripted scripted) {
                if (scripted.attempt() != typingAttempt) {
                    typingAttempt = scripted.attempt();
                    typingFrom = at;
                }
                int length = scripted.script().length();
                typedBy = typingFrom + Math.round(length / cps(length) * 1000.0);
            } else if (timed.event() instanceof BuildRun.Event.Planned) {
                plannedAt = at;
            } else if (timed.event() instanceof BuildRun.Event.Ended) {
                at = Math.max(at, typedBy);
            }
            shown[i] = at;
            previous = at;
        }
        return shown;
    }

    /** How many events are shown at {@code now}. */
    public static int visible(long[] shown, long now) {
        int n = 0;
        while (n < shown.length && shown[n] <= now) {
            n++;
        }
        return n;
    }

    /**
     * Characters of the latest shown script typed at {@code now}: its attempt types from when it was first shown, so a
     * fix types again from the top.
     */
    public static int typed(List<BuildRun.Timed> events, long[] shown, long now) {
        int visible = visible(shown, now);
        String latest = null;
        int attempt = -1;
        long from = 0;
        for (int i = 0; i < visible; i++) {
            if (events.get(i).event() instanceof BuildRun.Event.Scripted scripted) {
                if (scripted.attempt() != attempt) {
                    attempt = scripted.attempt();
                    from = shown[i];
                }
                latest = scripted.script();
            }
        }
        if (latest == null) {
            return 0;
        }
        double seconds = Math.max(0L, now - from) / 1000.0;
        return (int) Math.min(latest.length(), Math.floor(seconds * cps(latest.length())));
    }
}
