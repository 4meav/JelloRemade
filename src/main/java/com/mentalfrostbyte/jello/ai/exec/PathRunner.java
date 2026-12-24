package com.mentalfrostbyte.jello.ai.exec;

import com.mentalfrostbyte.jello.ai.plan.MoveKind;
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
    /** Coming up for air (see {@link #airBreak}), in this column. */
    private boolean breathing;
    private long breathAt;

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
        this.skipAhead(b, live);
        if (this.index >= this.steps.size()) {
            return State.DONE;
        }
        int changed = this.firstChanged(view);
        if (changed >= 0) {
            this.changedAt = changed;
            this.why = Why.CHANGED;
            return State.CHANGED;
        }
        if (this.airBreak(b, live, out)) {
            return State.RUNNING;
        }
        for (int guard = 0; guard < 2; guard++) {
            PathStep step = this.steps.get(this.index);
            PathStep next = this.index + 1 < this.steps.size() ? this.steps.get(this.index + 1) : null;
            MoveSteer.Result result = this.steer.steer(b, step, next, live, out, this.waterAhead(live));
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
        // Swimmers sink and rise further than walkers step: a dive in from a bank goes two blocks under.
        int slack = b.inWater() ? MoveSteer.SWIM_SLACK + 1 : 2;
        return Math.abs(b.by() - Pos.y(step.to())) > slack && Math.abs(b.by() - Pos.y(step.from())) > slack;
    }

    /**
     * Standing at the end of a later step (walked faster, fell further): those steps are done. Never past a step that
     * stands still to break or place (mining), since being at its spot says nothing about its blocks.
     */
    private void skipAhead(Body b, Probe live) {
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
            if (MoveSteer.reached(b, this.steps.get(i), live)) {
                this.advance(i + 1);
                return;
            }
        }
    }

    /** How many steps from the current one end in water. */
    private int waterAhead(Probe live) {
        int n = 0;
        for (int i = this.index; i < this.steps.size() && n < 64; i++, n++) {
            if (!MoveSteer.water(live, this.steps.get(i).to())) {
                break;
            }
        }
        return n;
    }

    /** Ticks of air vanilla takes to drain one block of water climbed up through, rounded up, plus a second to spare. */
    static final int AIR_PER_BLOCK = 8;
    static final int AIR_SPARE = 20;
    /** How deep open water above the head may be for a breath: deeper, carry on and leave it to the safety stop. */
    static final int BREATH_DEPTH = 12;

    /**
     * Comes up for air before the bar runs out (the safety monitor stops a third of the way down: that is the
     * backstop). Under water, with open water above the head, when what is left won't last to the next place on the
     * path to breathe (where the path comes up, or the next column with open water above it) and a breath here would
     * help: swim straight up, breathe to a full bar, and go on from where the path was. Under a ceiling, push on.
     */
    private boolean airBreak(Body b, Probe live, Intent out) {
        if (this.breathing) {
            if (b.underWater() || b.air() < b.maxAir() - AIR_SPARE / 2) {
                this.breathe(b, out);
                return true;
            }
            this.breathing = false;
            this.idle = 0;
            this.best = Double.MAX_VALUE;
            return false;
        }
        if (!b.underWater()) {
            return false;
        }
        if (openWaterAbove(live, b.bx(), (int) Math.floor(b.eyeY()), b.bz()) < 0) {
            return false;
        }
        // Arrive above where the safety monitor stops; a breath with the bar nearly full gains nothing.
        int line = b.maxAir() / 3 + AIR_SPARE;
        if (b.air() - this.ticksToNextBreath(b, live) >= line || b.air() >= b.maxAir() - 3 * AIR_SPARE) {
            return false;
        }
        this.breathing = true;
        this.breathAt = b.feet();
        this.breathe(b, out);
        return true;
    }

    /** Straight up in the column the break started in (a fast swimmer drifts on under the ceiling). */
    private void breathe(Body b, Intent out) {
        double dx = Pos.x(this.breathAt) + 0.5 - b.x();
        double dz = Pos.z(this.breathAt) + 0.5 - b.z();
        if (dx * dx + dz * dz > 0.3 * 0.3) {
            out.moveYaw = Aim.yaw(dx, dz);
        }
        out.jump = true;
        out.lookPitch = -30f;
    }

    /**
     * The planned ticks from here to the next place on the path to breathe: a step whose head block is out of the
     * water, or one in another column with open water above it (counting the swim up). Past the end of the path:
     * a breath there.
     */
    private int ticksToNextBreath(Body b, Probe live) {
        double ticks = 0;
        for (int i = this.index; i < this.steps.size(); i++) {
            PathStep step = this.steps.get(i);
            long to = step.to();
            ticks += step.cost();
            if (!MoveSteer.water(live, Pos.offset(to, 0, 1, 0))) {
                break;
            }
            if (Pos.x(to) != b.bx() || Pos.z(to) != b.bz()) {
                int depth = openWaterAbove(live, Pos.x(to), Pos.y(to) + 1, Pos.z(to));
                if (depth >= 0) {
                    ticks += depth * AIR_PER_BLOCK;
                    break;
                }
            }
        }
        return (int) Math.min(10_000, Math.ceil(ticks));
    }

    /** Blocks of water from {@code y0} up to the open air in this column, or -1 when something solid closes it first. */
    static int openWaterAbove(Probe live, int x, int y0, int z) {
        for (int y = y0; y <= y0 + BREATH_DEPTH; y++) {
            int e = live.entry(x, y, z);
            if (Nav.has(e, Nav.F_WATER)) {
                continue;
            }
            return Nav.passable(e, false) && !Nav.dangerous(e) ? y - y0 : -1;
        }
        return -1;
    }

    /** Steps before and after the current one that count to one drop: stairs taken at a run aren't touched one by one. */
    static final int DROP_STEPS = 4;

    /** How far the path goes down here on purpose: the current step's drop, with the drops right before and after it. */
    int plannedDrop() {
        PathStep step = this.current();
        if (step == null || !drops(step)) {
            // Just past the last drop, and still in the air.
            return this.index > 0 && this.index <= this.steps.size() && drops(this.steps.get(this.index - 1)) ? this.dropAround(this.index - 1) : 0;
        }
        return this.dropAround(this.index);
    }

    private int dropAround(int at) {
        int first = at;
        while (first > 0 && at - first < DROP_STEPS && drops(this.steps.get(first - 1))) {
            first--;
        }
        int last = at;
        while (last < this.steps.size() - 1 && last - at < DROP_STEPS && drops(this.steps.get(last + 1))) {
            last++;
        }
        return Math.max(0, Pos.y(this.steps.get(first).from()) - Pos.y(this.steps.get(last).to()));
    }

    private static boolean drops(PathStep step) {
        MoveKind kind = step.kind();
        return kind == MoveKind.FALL || kind == MoveKind.BUCKET_FALL || kind == MoveKind.DESCEND || kind == MoveKind.DIG_DOWN;
    }

    static boolean standsToAct(PathStep step) {
        return step.from() == step.to() && (step.breaksAny() || step.placesAny());
    }

    /** The steps before {@code to} were done another way (by boat). */
    void skipTo(int to) {
        if (to > this.index) {
            this.advance(to);
        }
    }

    private void advance(int to) {
        this.index = to;
        this.breathing = false;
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
