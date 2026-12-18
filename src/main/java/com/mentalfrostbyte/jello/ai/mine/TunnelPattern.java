package com.mentalfrostbyte.jello.ai.mine;

import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Strip (1 × 2) and Tunnel (W × H) mining (plan 4.1): straight ahead from where it starts, the floor filled where it is
 * missing (the whole width for Tunnel, the middle for Strip). Blocked (bedrock, a chest, lava or water it can't seal): it
 * turns right where it got to and carries on; after four turns it is done.
 */
public final class TunnelPattern implements DigPattern {
    static final int LEG = 8;
    /** Blocks in one straight run before the pattern ends on its own. */
    static final int MAX_RUN = 1024;

    private final int width;
    private final int height;
    private final boolean fillWidth;
    /** Blocks to dig in all; 0 = until stopped (or {@link #MAX_RUN} straight on). */
    private final int length;
    private long origin;
    private int fx;
    private int fz;
    private int dug;
    private int total;
    private int turns;
    private @Nullable DigLeg last;

    /**
     * @param start     the feet block the tunnel starts from (it digs from the next block on)
     * @param fillWidth fill the floor across the whole width (Tunnel); the middle only (Strip)
     */
    public TunnelPattern(long start, int fx, int fz, int width, int height, boolean fillWidth) {
        this(start, fx, fz, width, height, fillWidth, 0);
    }

    /** @param length blocks to dig in all before it is done; 0 = until stopped */
    public TunnelPattern(long start, int fx, int fz, int width, int height, boolean fillWidth, int length) {
        if (Math.abs(fx) + Math.abs(fz) != 1) {
            throw new IllegalArgumentException("Facing must be one step on X or Z");
        }
        this.origin = start;
        this.fx = fx;
        this.fz = fz;
        this.width = Math.max(1, width);
        this.height = Math.max(2, height);
        this.fillWidth = fillWidth;
        this.length = Math.max(0, length);
    }

    public static TunnelPattern strip(long start, int fx, int fz) {
        return new TunnelPattern(start, fx, fz, 1, 2, false);
    }

    @Override
    public @Nullable DigLeg next() {
        if (this.turns >= 4 || this.dug >= MAX_RUN || this.length > 0 && this.total >= this.length) {
            this.last = null;
            return null;
        }
        List<PathStep> steps = new ArrayList<>(LEG);
        for (int i = 0; i < LEG && this.dug < MAX_RUN && (this.length == 0 || this.total < this.length); i++) {
            long from = Dig.ahead(this.origin, this.fx, this.fz, this.dug);
            long to = Dig.ahead(this.origin, this.fx, this.fz, this.dug + 1);
            steps.add(Dig.step(from, to, MoveKind.WALK,
                    Dig.crossSection(to, this.fx, this.fz, this.width, this.height), this.floor(to)));
            this.dug++;
            this.total++;
        }
        this.last = new DigLeg(steps.get(0).from(), steps);
        return this.last;
    }

    private LongArrayList floor(long cell) {
        LongArrayList out = new LongArrayList();
        int rx = -this.fz;
        int rz = this.fx;
        for (int l : this.fillWidth ? Dig.laterals(this.width) : new int[] {0}) {
            out.add(Pos.offset(cell, rx * l, -1, rz * l));
        }
        return out;
    }

    @Override
    public @Nullable DigLeg again() {
        return this.last;
    }

    @Override
    public void blocked(long at) {
        // The turn starts from the last cell dug before the blocked one: the blocked one stays as it is.
        int along = (Pos.x(at) - Pos.x(this.origin)) * this.fx + (Pos.z(at) - Pos.z(this.origin)) * this.fz;
        this.origin = Dig.ahead(this.origin, this.fx, this.fz, Math.max(0, along - 1));
        int rx = -this.fz;
        this.fz = this.fx;
        this.fx = rx;
        this.dug = 0;
        this.turns++;
        this.last = null;
    }

    @Override
    public int step() {
        return this.total;
    }

    @Override
    public int steps() {
        return this.length;
    }

    @Override
    public boolean keep(long pos) {
        return false;
    }

    @Override
    public List<Box> boxes() {
        if (this.last == null) {
            return List.of();
        }
        long a = this.last.steps().get(0).to();
        long b = this.last.steps().get(this.last.steps().size() - 1).to();
        int rx = -this.fz;
        int rz = this.fx;
        int lo = -(this.width - 1) / 2;
        int hi = this.width / 2;
        long c1 = Pos.offset(a, rx * lo, 0, rz * lo);
        long c2 = Pos.offset(b, rx * hi, this.height - 1, rz * hi);
        return List.of(new Box(Box.Kind.TUNNEL, Dig.min(c1, c2), Dig.max(c1, c2)));
    }

    public int fx() {
        return this.fx;
    }

    public int fz() {
        return this.fz;
    }
}
