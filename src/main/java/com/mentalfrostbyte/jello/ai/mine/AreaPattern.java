package com.mentalfrostbyte.jello.ai.mine;

import com.mentalfrostbyte.jello.ai.exec.Aim;
import com.mentalfrostbyte.jello.ai.exec.Probe;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.LongPredicate;

/**
 * Area / quarry (plan 4.1, board 10): a box cleared from the top layer down. The job stands within reach of the next
 * block ({@link #pick}) and digs all it can hit from there ({@link #batch}), so anything can be in the box: solid
 * ground, a wall, a hollow house, one block. Never the block it stands on, nor deeper than one below its feet unless
 * the block it came for is, so there is no hole to fall into.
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
    /** Slices run along X when true, else along Z (the longer side). */
    private final boolean rowsAlongX;
    /** The first slice is the one at the high end. */
    private final boolean rowsHigh;
    /** Staircase edge: 0 = x = minX, 1 = x = maxX, 2 = z = minZ, 3 = z = maxZ. */
    private final int edge;
    /** Staircase start along the edge (the end nearest the player). */
    private final int edgeStart;

    /** The layer (its Y) and slice being cleared. */
    private int layer;
    private int slice;
    private boolean started;
    private boolean finished;

    /**
     * @param start where the player stands when the job starts (picks the near side)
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
        this.layer = this.maxY;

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
        this.rowsHigh = this.rowsAlongX
                ? Math.abs(sz - this.maxZ) < Math.abs(sz - this.minZ)
                : Math.abs(sx - this.maxX) < Math.abs(sx - this.minX);
    }

    private int sliceCount() {
        return this.rowsAlongX ? this.maxZ - this.minZ + 1 : this.maxX - this.minX + 1;
    }

    /** X or Z of slice {@code i} (across the slices). */
    private int across(int i) {
        int n = this.rowsHigh ? this.sliceCount() - 1 - i : i;
        return (this.rowsAlongX ? this.minZ : this.minX) + n;
    }

    /**
     * The next block to go for: in the highest layer with something left ({@code todo}), the nearest one to {@code feet};
     * in columns order, in the first slice with something left. {@link Long#MIN_VALUE} when nothing is left.
     */
    public long pick(long feet, LongPredicate todo) {
        this.started = true;
        long found = this.search(feet, todo);
        if (found == Long.MIN_VALUE && (this.layer < this.maxY || this.slice > 0)) {
            // Once more from the start: blocks it put down to climb on, and what fell or was built since.
            this.layer = this.maxY;
            this.slice = 0;
            found = this.search(feet, todo);
        }
        this.finished = found == Long.MIN_VALUE;
        return found;
    }

    private long search(long feet, LongPredicate todo) {
        if (!this.columns) {
            for (; this.layer >= this.minY; this.layer--) {
                long p = this.nearestInLayer(feet, this.layer, this.minX, this.minZ, this.maxX, this.maxZ, todo);
                if (p != Long.MIN_VALUE) {
                    return p;
                }
            }
            this.layer = this.minY;
            return Long.MIN_VALUE;
        }
        for (; this.slice < this.sliceCount(); this.slice++) {
            int a = this.across(this.slice);
            for (int y = this.maxY; y >= this.minY; y--) {
                long p = this.rowsAlongX ? this.nearestInLayer(feet, y, this.minX, a, this.maxX, a, todo)
                        : this.nearestInLayer(feet, y, a, this.minZ, a, this.maxZ, todo);
                if (p != Long.MIN_VALUE) {
                    this.layer = y;
                    return p;
                }
            }
        }
        this.slice = this.sliceCount() - 1;
        return Long.MIN_VALUE;
    }

    /** The nearest block left anywhere in the box, whatever its layer: for when the highest can't be got to. */
    public long nearest(long feet, LongPredicate todo) {
        long best = Long.MIN_VALUE;
        double bestD = Double.MAX_VALUE;
        for (int y = this.maxY; y >= this.minY; y--) {
            if (Math.abs(y - Pos.y(feet)) >= bestD) {
                continue;
            }
            long p = this.nearestInLayer(feet, y, this.minX, this.minZ, this.maxX, this.maxZ, todo);
            if (p != Long.MIN_VALUE && Pos.dist(feet, p) < bestD) {
                best = p;
                bestD = Pos.dist(feet, p);
            }
        }
        return best;
    }

    /** In rings around the player, so a big layer with much left is not read through each time. */
    private long nearestInLayer(long feet, int y, int x0, int z0, int x1, int z1, LongPredicate todo) {
        int cx = Math.clamp(Pos.x(feet), x0, x1);
        int cz = Math.clamp(Pos.z(feet), z0, z1);
        int rings = Math.max(Math.max(cx - x0, x1 - cx), Math.max(cz - z0, z1 - cz));
        long best = Long.MIN_VALUE;
        double bestD = Double.MAX_VALUE;
        for (int r = 0; r <= rings && r <= bestD; r++) {
            for (int z = Math.max(z0, cz - r); z <= Math.min(z1, cz + r); z++) {
                boolean end = Math.abs(z - cz) == r;
                for (int x = end ? Math.max(x0, cx - r) : cx - r; x <= Math.min(x1, cx + r); x += end || r == 0 ? 1 : 2 * r) {
                    if (x < x0) {
                        continue;
                    }
                    long p = Pos.pack(x, y, z);
                    double d = Math.hypot(x - cx, z - cz);
                    if (d < bestD && todo.test(p)) {
                        best = p;
                        bestD = d;
                    }
                }
            }
        }
        return best;
    }

    /**
     * What to dig without moving, in order: every block left that the eye can hit from here, top layer first and then
     * from one to the next, nearest first. Never what holds the player up, nor below one under the feet, unless
     * {@code target} lies deeper.
     */
    public long[] batch(double x, double feetY, double eyeY, double z, long target, LongPredicate todo, Probe live) {
        int fy = (int) Math.floor(feetY + 0.01);
        int lowest = Math.max(this.minY, Math.min(fy - 1, Pos.y(target)));
        int r = (int) Math.ceil(Aim.REACH) + 1;
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        LongArrayList found = new LongArrayList();
        for (int y = Math.min(this.maxY, (int) Math.floor(eyeY) + r); y >= lowest; y--) {
            for (int cz = Math.max(this.minZ, bz - r); cz <= Math.min(this.maxZ, bz + r); cz++) {
                for (int cx = Math.max(this.minX, bx - r); cx <= Math.min(this.maxX, bx + r); cx++) {
                    if (this.columns && (this.rowsAlongX ? cz : cx) != this.across(this.slice)) {
                        continue;
                    }
                    long p = Pos.pack(cx, y, cz);
                    if (!todo.test(p) || y < fy && holds(live, x, z, fy, cx, y, cz)) {
                        continue;
                    }
                    if (Aim.hitFace(live, x, eyeY, z, cx, y, cz, Aim.REACH) >= 0) {
                        found.add(p);
                    }
                }
            }
        }
        return chain(found, target);
    }

    /** (cx, y, cz) is what the player stands on: the block under the middle, or, over an edge, those under the body. */
    private static boolean holds(Probe live, double x, double z, int fy, int cx, int y, int cz) {
        int mx = (int) Math.floor(x);
        int mz = (int) Math.floor(z);
        if (cx == mx && cz == mz) {
            return true;
        }
        if (y != fy - 1 || com.mentalfrostbyte.jello.ai.world.Nav.shape(live.entry(mx, fy - 1, mz))
                != com.mentalfrostbyte.jello.ai.world.Nav.SHAPE_OPEN) {
            return false;
        }
        return x + 0.3 > cx && x - 0.3 < cx + 1 && z + 0.3 > cz && z - 0.3 < cz + 1;
    }

    /** Layer by layer from the top, each from the nearest to the last one: the crosshair turns little. */
    private static long[] chain(LongArrayList found, long target) {
        long[] out = new long[found.size()];
        long last = target;
        for (int n = 0; n < out.length; n++) {
            int best = 0;
            for (int i = 1; i < found.size(); i++) {
                long a = found.getLong(i);
                long b = found.getLong(best);
                if (Pos.y(a) > Pos.y(b) || Pos.y(a) == Pos.y(b) && Pos.distXZ(a, last) < Pos.distXZ(b, last)) {
                    best = i;
                }
            }
            last = found.removeLong(best);
            out[n] = last;
        }
        return out;
    }

    @Override
    public @Nullable DigLeg next() {
        return null; // no walks of its own: the job goes by pick and batch
    }

    @Override
    public @Nullable DigLeg again() {
        return null;
    }

    @Override
    public void blocked(long at) {
    }

    @Override
    public int step() {
        return !this.started ? 0 : this.columns ? this.slice + 1 : this.maxY - this.layer + 1;
    }

    @Override
    public int steps() {
        return this.columns ? this.sliceCount() : this.maxY - this.minY + 1;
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

    public boolean inside(long pos) {
        int x = Pos.x(pos);
        int y = Pos.y(pos);
        int z = Pos.z(pos);
        return x >= this.minX && x <= this.maxX && y >= this.minY && y <= this.maxY && z >= this.minZ && z <= this.maxZ;
    }

    /** How many blocks {@code todo} says yes to. */
    public int count(LongPredicate todo) {
        int n = 0;
        for (int y = this.minY; y <= this.maxY; y++) {
            for (int z = this.minZ; z <= this.maxZ; z++) {
                for (int x = this.minX; x <= this.maxX; x++) {
                    if (todo.test(Pos.pack(x, y, z))) {
                        n++;
                    }
                }
            }
        }
        return n;
    }

    /** The box down from the layer being cleared, or empty when it is done. */
    @Override
    public List<Box> boxes() {
        if (this.finished) {
            return List.of();
        }
        int top = this.columns ? this.maxY : this.layer;
        return List.of(new Box(Box.Kind.AREA, Pos.pack(this.minX, this.minY, this.minZ), Pos.pack(this.maxX, top, this.maxZ)));
    }
}
