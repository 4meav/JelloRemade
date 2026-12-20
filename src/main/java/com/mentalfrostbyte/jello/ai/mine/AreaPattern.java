package com.mentalfrostbyte.jello.ai.mine;

import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Area / quarry (plan 4.1, board 10): a box cleared two layers at a time from the top, so the player never stands over
 * a hole, walking rows back and forth. Each row (or the part of it between staircase blocks) is a leg: the job plans
 * the way to its first block, digging down inside the box when it has to, then the row is walked.
 * <p>
 * With a staircase, one edge column on the side nearest the player is left as stairs from the top down: at {@code t}
 * blocks along that edge, the blocks below {@code top - t} stay.
 * <p>
 * {@code columns} order: the box in slices (one row wide), each slice top to bottom before the next.
 */
public final class AreaPattern implements DigPattern {
    private final int minX;
    private final int minY;
    private final int minZ;
    private final int maxX;
    private final int maxY;
    private final int maxZ;
    private final boolean staircase;
    private final boolean columns;
    /** Rows run along X when true, else along Z (the longer side). */
    private final boolean rowsAlongX;
    private final int[] levels;
    /** Staircase edge: 0 = x = minX, 1 = x = maxX, 2 = z = minZ, 3 = z = maxZ. */
    private final int edge;
    /** Staircase start along the edge (the end nearest the player). */
    private final int edgeStart;
    private boolean rowsHigh;
    private long lastEnd;

    private int level;
    private int row;
    private final List<DigLeg> pending = new ArrayList<>();
    private @Nullable DigLeg last;

    /**
     * @param start where the player stands when the job starts (picks the near side and the first corner)
     * @param columns {@link com.mentalfrostbyte.jello.ai.api.JobSpec.AreaOrder#COLUMNS} order
     */
    public AreaPattern(long corner1, long corner2, long start, boolean staircase, boolean columns) {
        this.minX = Math.min(Pos.x(corner1), Pos.x(corner2));
        this.minY = Math.min(Pos.y(corner1), Pos.y(corner2));
        this.minZ = Math.min(Pos.z(corner1), Pos.z(corner2));
        this.maxX = Math.max(Pos.x(corner1), Pos.x(corner2));
        this.maxY = Math.max(Pos.y(corner1), Pos.y(corner2));
        this.maxZ = Math.max(Pos.z(corner1), Pos.z(corner2));
        this.staircase = staircase;
        this.columns = columns;
        this.rowsAlongX = this.maxX - this.minX >= this.maxZ - this.minZ;
        this.levels = levels(this.minY, this.maxY);

        int sx = Pos.x(start);
        int sz = Pos.z(start);
        // Distance to each side as a segment: the nearest side faces the player.
        int cx = Math.clamp(sx, this.minX, this.maxX);
        int cz = Math.clamp(sz, this.minZ, this.maxZ);
        double[] d = {Math.hypot(sx - this.minX, sz - cz), Math.hypot(sx - this.maxX, sz - cz),
                Math.hypot(sx - cx, sz - this.minZ), Math.hypot(sx - cx, sz - this.maxZ)};
        int e = 0;
        for (int i = 1; i < 4; i++) {
            if (d[i] < d[e]) {
                e = i;
            }
        }
        this.edge = e;
        this.edgeStart = e < 2
                ? (Math.abs(sz - this.minZ) <= Math.abs(sz - this.maxZ) ? this.minZ : this.maxZ)
                : (Math.abs(sx - this.minX) <= Math.abs(sx - this.maxX) ? this.minX : this.maxX);
        // The first row and its first block: the corner nearest the player.
        this.lastEnd = start;
        this.rowsHigh = this.rowsAlongX
                ? Math.abs(sz - this.maxZ) < Math.abs(sz - this.minZ)
                : Math.abs(sx - this.maxX) < Math.abs(sx - this.minX);
    }

    /** Feet levels of the passes, top first; each clears its level and the one above. */
    static int[] levels(int bottom, int top) {
        LongArrayList out = new LongArrayList();
        for (int b = top - 1; b > bottom; b -= 2) {
            out.add(b);
        }
        out.add(bottom);
        int[] levels = new int[out.size()];
        for (int i = 0; i < levels.length; i++) {
            levels[i] = (int) out.getLong(i);
        }
        return levels;
    }

    private int rowCount() {
        return this.rowsAlongX ? this.maxZ - this.minZ + 1 : this.maxX - this.minX + 1;
    }

    private int rowLength() {
        return this.rowsAlongX ? this.maxX - this.minX + 1 : this.maxZ - this.minZ + 1;
    }

    @Override
    public @Nullable DigLeg next() {
        while (this.pending.isEmpty()) {
            if (this.level >= this.levels.length) {
                return this.last = null;
            }
            this.buildRow(this.levels[this.level], this.row);
            // Advance: LAYERS walks every row of a level, COLUMNS every level of a row.
            if (this.columns) {
                if (++this.level >= this.levels.length && ++this.row < this.rowCount()) {
                    this.level = 0;
                }
            } else if (++this.row >= this.rowCount()) {
                this.row = 0;
                this.level++;
            }
        }
        return this.last = this.pending.remove(0);
    }

    /** Splits one row at level {@code b} into legs between staircase blocks, starting at the end nearest the last. */
    private void buildRow(int b, int r) {
        if (!this.columns && r == 0) {
            // Each level starts from the side the last one ended on.
            this.rowsHigh = this.rowsAlongX
                    ? Math.abs(Pos.z(this.lastEnd) - this.maxZ) < Math.abs(Pos.z(this.lastEnd) - this.minZ)
                    : Math.abs(Pos.x(this.lastEnd) - this.maxX) < Math.abs(Pos.x(this.lastEnd) - this.minX);
        }
        int rowIndex = this.rowsHigh ? this.rowCount() - 1 - r : r;
        int n = this.rowLength();
        boolean high = Pos.distXZ(this.cell(rowIndex, n - 1, b), this.lastEnd)
                < Pos.distXZ(this.cell(rowIndex, 0, b), this.lastEnd);
        List<PathStep> steps = new ArrayList<>();
        long stand = 0;
        long prev = 0;
        boolean open = false;
        for (int i = 0; i < n; i++) {
            long cell = this.cell(rowIndex, high ? n - 1 - i : i, b);
            if (this.keep(cell) || this.keep(Pos.offset(cell, 0, 1, 0))) {
                if (open) {
                    this.pending.add(new DigLeg(stand, steps));
                    steps = new ArrayList<>();
                    open = false;
                }
                continue;
            }
            if (open) {
                steps.add(Dig.step(prev, cell, MoveKind.WALK, this.column(cell), new LongArrayList()));
            } else {
                // A row part starts here: the job digs its way to this block.
                open = true;
                stand = cell;
            }
            prev = cell;
        }
        if (open) {
            this.pending.add(new DigLeg(stand, steps));
            this.lastEnd = prev;
        }
    }

    private long cell(int rowIndex, int along, int b) {
        return this.rowsAlongX
                ? Pos.pack(this.minX + along, b, this.minZ + rowIndex)
                : Pos.pack(this.minX + rowIndex, b, this.minZ + along);
    }

    /** The blocks of the current pass at {@code cell}, top-down, inside the box and not kept. */
    private LongArrayList column(long cell) {
        LongArrayList out = new LongArrayList(2);
        for (int dy = 1; dy >= 0; dy--) {
            long p = Pos.offset(cell, 0, dy, 0);
            if (Pos.y(p) <= this.maxY && !this.keep(p)) {
                out.add(p);
            }
        }
        return out;
    }

    @Override
    public @Nullable DigLeg again() {
        return this.last;
    }

    @Override
    public void blocked(long at) {
        // The rest of the row part is skipped; the next one starts fresh.
        this.last = null;
    }

    @Override
    public int step() {
        if (this.columns) {
            return Math.min(this.row + 1, this.rowCount());
        }
        return Math.min(this.level + (this.last != null ? 1 : 0), this.levels.length);
    }

    @Override
    public int steps() {
        return this.columns ? this.rowCount() : this.levels.length;
    }

    @Override
    public boolean keep(long pos) {
        if (!this.staircase) {
            return false;
        }
        int x = Pos.x(pos);
        int y = Pos.y(pos);
        int z = Pos.z(pos);
        if (x < this.minX || x > this.maxX || z < this.minZ || z > this.maxZ || y < this.minY || y > this.maxY) {
            return false;
        }
        int t;
        switch (this.edge) {
            case 0 -> {
                if (x != this.minX) {
                    return false;
                }
                t = Math.abs(z - this.edgeStart);
            }
            case 1 -> {
                if (x != this.maxX) {
                    return false;
                }
                t = Math.abs(z - this.edgeStart);
            }
            case 2 -> {
                if (z != this.minZ) {
                    return false;
                }
                t = Math.abs(x - this.edgeStart);
            }
            default -> {
                if (z != this.maxZ) {
                    return false;
                }
                t = Math.abs(x - this.edgeStart);
            }
        }
        return y < this.maxY - t;
    }

    /** {@code pos} lies on a kept stair, so no row digs it: the job does at the end, or nobody could walk up. */
    public boolean onStair(long pos) {
        return this.inside(pos) && !this.keep(pos) && this.keep(Pos.offset(pos, 0, -1, 0));
    }

    public boolean inside(long pos) {
        int x = Pos.x(pos);
        int y = Pos.y(pos);
        int z = Pos.z(pos);
        return x >= this.minX && x <= this.maxX && y >= this.minY && y <= this.maxY && z >= this.minZ && z <= this.maxZ;
    }

    @Override
    public List<Box> boxes() {
        if (this.last == null && this.level >= this.levels.length) {
            return List.of();
        }
        int lvl = Math.min(this.level, this.levels.length - 1);
        int top = this.columns ? this.maxY : Math.min(this.maxY, this.levels[lvl] + 1);
        return List.of(new Box(Box.Kind.AREA, Pos.pack(this.minX, this.minY, this.minZ), Pos.pack(this.maxX, top, this.maxZ)));
    }

    public long blocks() {
        return (long) (this.maxX - this.minX + 1) * (this.maxY - this.minY + 1) * (this.maxZ - this.minZ + 1);
    }
}
