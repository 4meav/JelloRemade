package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.Nav;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Walks a planned path step by step (plan 3.3, 3.5): steers each step with {@link MoveSteer}, skips ahead when the
 * body got further than planned, watches the next 8 steps for changes, and gives up on a step that makes no progress
 * for 3 seconds (or 20 seconds on one break). Says what happened; the job decides what to do (replan, blacklist, safety stop). No game classes.
 */
public final class PathRunner {

    public enum State {
        RUNNING,
        /** Past the last step. */
        DONE,
        /** No progress: {@link #why()}, at {@link #blockedAt()}. */
        STUCK,
        /** The world changed on the next steps (from {@link #changedAt()}): replan from here. */
        CHANGED,
        /** The body is far from the path (pushed, fell): replan from here. */
        OFF_PATH
    }

    /** Why a run stopped. */
    public enum Why {
        NONE, CHANGED, NO_PROGRESS, CANT_ACT, OFF_PATH
    }

    /** Ticks without getting closer before a step is stuck (3 s). */
    static final int STUCK_TICKS = 60;
    /** Ticks one break or place may take before it is stuck (20 s; slow tools are planned for). */
    static final int ACT_TICKS = 400;
    static final int CHECK_AHEAD = 8;

    private final List<PathStep> steps;
    private final MoveSteer steer;
    private final boolean doors;
    /** Per step: the planner's view of its lower body, upper body and floor blocks when the run started. */
    private int @Nullable [] snapshot;
    private int index;
    private int idle;
    private int acting;
    private long actingOn;
    private double best = Double.MAX_VALUE;
    private int changedAt = -1;
    private long blockedAt;
    private Why why = Why.NONE;

    public PathRunner(List<PathStep> steps, MoveSteer steer, boolean doors) {
        this.steps = List.copyOf(steps);
        this.steer = steer;
        this.doors = doors;
    }

    /**
     * One tick.
     *
     * @param live the world now (has a block been broken yet)
     * @param view what the planner plans with (Jello Legit: unseen blocks are stone), for changes on the way
     */
    public State tick(Body b, Probe live, Probe view, Intent out) {
        out.clear();
        if (this.snapshot == null) {
            this.snapshot = this.snapshot(view);
        }
        this.skipAhead(b);
        if (this.index >= this.steps.size()) {
            return State.DONE;
        }
        int changed = this.firstChanged(view);
        if (changed >= 0) {
            this.changedAt = changed;
            this.why = Why.CHANGED;
            return State.CHANGED;
        }
        for (int guard = 0; guard < 2; guard++) {
            PathStep step = this.steps.get(this.index);
            PathStep next = this.index + 1 < this.steps.size() ? this.steps.get(this.index + 1) : null;
            MoveSteer.Result result = this.steer.steer(b, step, next, live, out);
            if (result == MoveSteer.Result.ARRIVED) {
                this.advance(this.index + 1);
                if (this.index >= this.steps.size()) {
                    out.clear();
                    return State.DONE;
                }
                continue;
            }
            return this.progress(b, step, result, out);
        }
        return State.RUNNING;
    }

    private State progress(Body b, PathStep step, MoveSteer.Result result, Intent out) {
        if (result == MoveSteer.Result.ACTING) {
            this.idle = 0;
            if (out.actPos != this.actingOn) {
                // The limit is per block: a stand step may break many.
                this.actingOn = out.actPos;
                this.acting = 0;
            }
            if (++this.acting > ACT_TICKS) {
                this.why = Why.CANT_ACT;
                this.blockedAt = out.actPos;
                return State.STUCK;
            }
            return State.RUNNING;
        }
        this.acting = 0;
        double dx = Pos.x(step.to()) + 0.5 - b.x();
        double dy = Pos.y(step.to()) - b.y();
        double dz = Pos.z(step.to()) + 0.5 - b.z();
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d < this.best - 0.05) {
            this.best = d;
            this.idle = 0;
        } else if (++this.idle > STUCK_TICKS) {
            this.why = Why.NO_PROGRESS;
            this.blockedAt = step.to();
            return State.STUCK;
        }
        if (b.settled() && offPath(b, step)) {
            this.why = Why.OFF_PATH;
            this.blockedAt = b.feet();
            return State.OFF_PATH;
        }
        return State.RUNNING;
    }

    static boolean offPath(Body b, PathStep step) {
        if (Math.min(b.flatDistance(step.from()), b.flatDistance(step.to())) > 3) {
            return true;
        }
        return Math.abs(b.by() - Pos.y(step.to())) > 2 && Math.abs(b.by() - Pos.y(step.from())) > 2;
    }

    /**
     * Standing at the end of a later step (walked faster, fell further): those steps are done. Never past a step that
     * stands still to break or place (mining), since being at its spot says nothing about its blocks.
     */
    private void skipAhead(Body b) {
        if (!b.settled()) {
            return;
        }
        int last = Math.min(this.steps.size() - 1, this.index + 3);
        for (int j = this.index + 1; j <= last; j++) {
            if (standsToAct(this.steps.get(j))) {
                last = j - 1;
                break;
            }
        }
        for (int i = last; i > this.index; i--) {
            if (b.at(this.steps.get(i).to())) {
                this.advance(i + 1);
                return;
            }
        }
    }

    static boolean standsToAct(PathStep step) {
        return step.from() == step.to() && (step.breaksAny() || step.placesAny());
    }

    private void advance(int to) {
        this.index = to;
        this.idle = 0;
        this.acting = 0;
        this.best = Double.MAX_VALUE;
    }

    private int[] snapshot(Probe view) {
        int[] out = new int[this.steps.size() * 3];
        for (int i = 0; i < this.steps.size(); i++) {
            long to = this.steps.get(i).to();
            out[i * 3] = view.entry(to);
            out[i * 3 + 1] = view.entry(Pos.offset(to, 0, 1, 0));
            out[i * 3 + 2] = view.entry(Pos.offset(to, 0, -1, 0));
        }
        return out;
    }

    /**
     * The first of the next steps whose blocks got worse since the run started: a body block that was passable or
     * planned to be broken is now solid or dangerous, or a floor block is gone or dangerous. Planned breaks and places
     * are the runner's own changes. -1 when none.
     */
    private int firstChanged(Probe view) {
        int end = Math.min(this.steps.size(), this.index + CHECK_AHEAD);
        for (int i = this.index; i < end; i++) {
            long to = this.steps.get(i).to();
            for (int dy = 0; dy <= 1; dy++) {
                long cell = Pos.offset(to, 0, dy, 0);
                int now = view.entry(cell);
                if (now == this.snapshot[i * 3 + dy] || Nav.unknown(now) || this.breaksBy(i, cell)) {
                    continue;
                }
                if (!Nav.passable(now, this.doors)) {
                    return i;
                }
            }
            long floor = Pos.offset(to, 0, -1, 0);
            int now = view.entry(floor);
            int was = this.snapshot[i * 3 + 2];
            if (now == was || Nav.unknown(now) || this.placesBy(i, floor)) {
                continue;
            }
            boolean removed = Nav.shape(now) == Nav.SHAPE_OPEN && !Nav.liquid(now) && Nav.shape(was) != Nav.SHAPE_OPEN;
            if (removed || Nav.dangerous(now) && !Nav.dangerous(was)) {
                return i;
            }
        }
        return -1;
    }

    private boolean breaksBy(int stepIndex, long pos) {
        for (int i = this.index; i <= stepIndex; i++) {
            for (long p : this.steps.get(i).breaks()) {
                if (p == pos) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean placesBy(int stepIndex, long pos) {
        for (int i = this.index; i <= stepIndex; i++) {
            for (long p : this.steps.get(i).places()) {
                if (p == pos) {
                    return true;
                }
            }
        }
        return false;
    }

    public int index() {
        return this.index;
    }

    public int size() {
        return this.steps.size();
    }

    public List<PathStep> steps() {
        return this.steps;
    }

    /** The step being walked, or null when done. */
    public @Nullable PathStep current() {
        return this.index < this.steps.size() ? this.steps.get(this.index) : null;
    }

    /** For CHANGED: the first changed step's index. */
    public int changedAt() {
        return this.changedAt;
    }

    /** For STUCK and OFF_PATH: where. */
    public long blockedAt() {
        return this.blockedAt;
    }

    /** For STUCK, CHANGED and OFF_PATH: why. */
    public Why why() {
        return this.why;
    }
}
