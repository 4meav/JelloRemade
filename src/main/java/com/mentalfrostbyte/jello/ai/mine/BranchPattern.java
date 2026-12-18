package com.mentalfrostbyte.jello.ai.mine;

import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Branch mining (plan 4.1): a 1 × 2 staircase to the Y level, a main tunnel, and every {@code every} blocks a side
 * branch of {@code length} blocks to the left and one to the right, walking back to the main tunnel after each.
 * A blocked branch is left and the next one starts; a blocked main tunnel or staircase turns right.
 */
public final class BranchPattern implements DigPattern {
    static final int LEG = 8;

    enum Phase {
        STAIRS, MAIN, LEFT, LEFT_BACK, RIGHT, RIGHT_BACK
    }

    private final int targetY;
    private final int every;
    private final int length;
    private Phase phase = Phase.STAIRS;
    /** The phase the last leg was planned in. */
    private Phase legPhase = Phase.STAIRS;
    private long pos;
    private int fx;
    private int fz;
    private long root;
    private int sinceBranch;
    private int along;
    private int branches;
    private int turns;
    private boolean lost;
    private @Nullable DigLeg last;

    public BranchPattern(long start, int fx, int fz, int targetY, int every, int length) {
        if (Math.abs(fx) + Math.abs(fz) != 1) {
            throw new IllegalArgumentException("Facing must be one step on X or Z");
        }
        this.pos = start;
        this.fx = fx;
        this.fz = fz;
        this.targetY = targetY;
        this.every = Math.max(2, every);
        this.length = Math.max(1, length);
    }

    @Override
    public @Nullable DigLeg next() {
        if (this.turns >= 4) {
            return this.last = null;
        }
        if (this.lost) {
            // A branch was blocked: back to its root by any way, then the next part.
            this.lost = false;
            this.pos = this.root;
            this.phase = this.phase == Phase.LEFT || this.phase == Phase.LEFT_BACK ? Phase.RIGHT : Phase.MAIN;
            this.along = 0;
            if (this.phase == Phase.MAIN) {
                this.sinceBranch = 0;
            }
            return this.last = new DigLeg(this.root, List.of());
        }
        List<PathStep> steps = new ArrayList<>(LEG);
        this.legPhase = this.phase;
        switch (this.phase) {
            case STAIRS -> this.stairs(steps);
            case MAIN -> this.main(steps);
            case LEFT, RIGHT -> this.branch(steps);
            case LEFT_BACK, RIGHT_BACK -> this.back(steps);
        }
        if (steps.isEmpty()) {
            return this.next();
        }
        return this.last = new DigLeg(steps.get(0).from(), steps);
    }

    private void stairs(List<PathStep> steps) {
        while (steps.size() < LEG && Pos.y(this.pos) != this.targetY) {
            long ahead = Dig.ahead(this.pos, this.fx, this.fz, 1);
            LongArrayList breaks = new LongArrayList(3);
            LongArrayList places = new LongArrayList(1);
            long to;
            MoveKind kind;
            if (Pos.y(this.pos) > this.targetY) {
                to = Pos.offset(ahead, 0, -1, 0);
                kind = MoveKind.DESCEND;
                breaks.add(Pos.offset(ahead, 0, 1, 0));
                breaks.add(ahead);
                breaks.add(to);
                places.add(Pos.offset(to, 0, -1, 0));
            } else {
                to = Pos.offset(ahead, 0, 1, 0);
                kind = MoveKind.ASCEND;
                breaks.add(Pos.offset(this.pos, 0, 2, 0));
                breaks.add(Pos.offset(to, 0, 1, 0));
                breaks.add(to);
                places.add(ahead);
            }
            steps.add(Dig.step(this.pos, to, kind, breaks, places));
            this.pos = to;
        }
        if (Pos.y(this.pos) == this.targetY) {
            this.phase = Phase.MAIN;
            this.sinceBranch = 0;
        }
    }

    private void main(List<PathStep> steps) {
        while (steps.size() < LEG && this.sinceBranch < this.every) {
            this.dig(steps, this.fx, this.fz);
            this.sinceBranch++;
        }
        if (this.sinceBranch >= this.every) {
            this.phase = Phase.LEFT;
            this.root = this.pos;
            this.along = 0;
        }
    }

    private void branch(List<PathStep> steps) {
        int dx = this.phase == Phase.LEFT ? this.fz : -this.fz;
        int dz = this.phase == Phase.LEFT ? -this.fx : this.fx;
        if (this.along == 0) {
            this.branches++;
        }
        while (steps.size() < LEG && this.along < this.length) {
            this.dig(steps, dx, dz);
            this.along++;
        }
        if (this.along >= this.length) {
            this.phase = this.phase == Phase.LEFT ? Phase.LEFT_BACK : Phase.RIGHT_BACK;
        }
    }

    private void back(List<PathStep> steps) {
        while (steps.size() < LEG && this.along > 0) {
            long to = Pos.offset(this.pos, Integer.signum(Pos.x(this.root) - Pos.x(this.pos)), 0,
                    Integer.signum(Pos.z(this.root) - Pos.z(this.pos)));
            steps.add(Dig.walk(this.pos, to));
            this.pos = to;
            this.along--;
        }
        if (this.along == 0) {
            if (this.phase == Phase.LEFT_BACK) {
                this.phase = Phase.RIGHT;
            } else {
                this.phase = Phase.MAIN;
                this.sinceBranch = 0;
            }
        }
    }

    private void dig(List<PathStep> steps, int dx, int dz) {
        long to = Dig.ahead(this.pos, dx, dz, 1);
        LongArrayList places = new LongArrayList(1);
        places.add(Pos.offset(to, 0, -1, 0));
        steps.add(Dig.step(this.pos, to, MoveKind.WALK, Dig.crossSection(to, dx, dz, 1, 2), places));
        this.pos = to;
    }

    /** Where the last leg got to before {@code at}: the start of the step that enters or breaks it. */
    private long reached(long at) {
        DigLeg leg = this.last;
        if (leg == null) {
            return this.pos;
        }
        for (PathStep step : leg.steps()) {
            if (step.to() == at || java.util.Arrays.stream(step.breaks()).anyMatch(b -> b == at)) {
                return step.from();
            }
        }
        return leg.stand();
    }

    @Override
    public @Nullable DigLeg again() {
        return this.last;
    }

    @Override
    public void blocked(long at) {
        long reached = this.reached(at);
        // Phases move on when a leg is planned: what counts is the part the blocked leg was digging.
        Phase was = this.last != null ? this.legPhase : this.phase;
        this.last = null;
        this.phase = was;
        switch (was) {
            case LEFT, RIGHT, LEFT_BACK, RIGHT_BACK -> this.lost = true;
            default -> {
                int rx = -this.fz;
                this.fz = this.fx;
                this.fx = rx;
                // On from where the dig got to: the blocked block stays as it is.
                this.pos = reached;
                this.phase = Pos.y(reached) == this.targetY ? Phase.MAIN : Phase.STAIRS;
                this.sinceBranch = 0;
                this.turns++;
            }
        }
    }

    @Override
    public int step() {
        return this.branches;
    }

    @Override
    public int steps() {
        return 0;
    }

    @Override
    public boolean keep(long pos) {
        return false;
    }

    @Override
    public List<Box> boxes() {
        if (this.last == null || this.last.steps().isEmpty()) {
            return List.of();
        }
        long a = this.last.steps().get(0).to();
        long b = Pos.offset(this.last.steps().get(this.last.steps().size() - 1).to(), 0, 1, 0);
        return List.of(new Box(Box.Kind.TUNNEL, Dig.min(a, b), Dig.max(a, b)));
    }

    Phase phase() {
        return this.phase;
    }
}
