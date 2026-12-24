package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

/**
 * The way through a cave for {@link CavePilot}: A* over 4-block cells of loaded, open air, keeping off walls and lava
 * where it can. When the place isn't loaded yet it leads to the edge of what is, where the trip looks shortest from
 * there. Pure Java.
 */
final class CaveRoute {
    static final int CELL = 4;
    /** Cells planned each way from the player. */
    private static final int REACH = 36;
    private static final int WIDTH = REACH * 2 + 1;
    private static final int HEIGHT = 128 / CELL;
    private static final int MAX_NODES = 40_000;
    /** A blocked side of a cell makes flying through it this much dearer. */
    private static final double WALL_COST = 0.6;
    /** Cells this close over the lava sea are dear. */
    private static final int LOW_Y = 44;
    /** Going back to where the flight has been, looking for another way on, counts this many blocks extra. */
    private static final double BEEN_COST = 60;
    private static final double BEEN_NEAR = 28;

    private static final byte OPEN = 1;
    private static final byte BLOCKED = 2;
    private static final byte UNLOADED = 3;

    /**
     * @param points  every few blocks from the player on: x, y, z
     * @param arrives leads to the place itself, not only to the edge of what is loaded
     */
    record Way(List<double[]> points, boolean arrives) {
    }

    private record Node(int index, double f) {
    }

    private final CaveView view;
    /** Cells looked at, kept from plan to plan (a cell not loaded is looked at again). */
    private final Long2ByteOpenHashMap known;
    /** The same for the cells of this plan, quicker to ask. */
    private final byte[] near = new byte[WIDTH * WIDTH * HEIGHT];
    private final float[] g = new float[WIDTH * WIDTH * HEIGHT];
    private final int[] from = new int[WIDTH * WIDTH * HEIGHT];
    private int baseX;
    private int baseZ;
    private final PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.f(), b.f()));
    private boolean planning;
    private int start;
    private int edge;
    private double edgeCost;
    private int goal;
    private int nodes;
    private double x;
    private double y;
    private double z;
    private double tx;
    private double ty;
    private double tz;
    private boolean exact;
    private List<double[]> been = List.of();

    CaveRoute(CaveView view) {
        this.view = view;
        this.known = new Long2ByteOpenHashMap();
    }

    /** One that shares what {@code other} has looked at, to plan another way at the same time. */
    CaveRoute(CaveRoute other) {
        this.view = other.view;
        this.known = other.known;
    }

    /** Looks at every block again (blocks changed, or the flight hit something it didn't expect). */
    void forget() {
        this.known.clear();
    }

    /**
     * The way from (x, y, z) to (tx, ty, tz), or null when there is none in what is loaded.
     *
     * @param exact false when only the column (tx, tz) counts
     * @param been  where the flight has been: x, y, z
     */
    @Nullable Way plan(double x, double y, double z, double tx, double ty, double tz, boolean exact, List<double[]> been) {
        this.begin(x, y, z, tx, ty, tz, exact, been);
        this.step(MAX_NODES);
        return this.way();
    }

    /** Starts on {@link #plan}, to be worked out by {@link #step} a bit at a time. */
    void begin(double x, double y, double z, double tx, double ty, double tz, boolean exact, List<double[]> been) {
        if (this.known.size() > 400_000) {
            this.known.clear();
        }
        this.x = x;
        this.y = y;
        this.z = z;
        this.tx = tx;
        this.ty = ty;
        this.tz = tz;
        this.exact = exact;
        this.been = List.copyOf(been);
        this.baseX = Math.floorDiv((int) Math.floor(x), CELL) - REACH;
        this.baseZ = Math.floorDiv((int) Math.floor(z), CELL) - REACH;
        this.open.clear();
        this.edge = -1;
        this.edgeCost = Double.MAX_VALUE;
        this.goal = -1;
        this.nodes = 0;
        Arrays.fill(this.near, (byte) 0);
        this.start = this.start(x, y, z);
        this.planning = this.start >= 0;
        if (this.planning) {
            Arrays.fill(this.g, Float.MAX_VALUE);
            this.g[this.start] = 0;
            this.from[this.start] = -1;
            this.open.add(new Node(this.start, this.left(this.start)));
        }
    }

    boolean planning() {
        return this.planning;
    }

    /** Leaves what it was working out. */
    void cancel() {
        this.planning = false;
    }

    /** Looks at up to {@code most} more cells; true when the way is worked out, or there is none. */
    boolean step(int most) {
        while (this.planning && most-- > 0) {
            if (this.open.isEmpty() || this.nodes++ >= MAX_NODES) {
                this.planning = false;
                break;
            }
            Node node = this.open.poll();
            int i = node.index();
            double left = this.left(i);
            if (node.f() > this.g[i] + left + 1.0E-3) {
                continue;
            }
            if (node.f() >= this.edgeCost) {
                this.planning = false;
                break;
            }
            if (left <= CELL) {
                this.goal = i;
                this.planning = false;
                break;
            }
            this.look(i, left);
        }
        return !this.planning;
    }

    /** The cells round cell {@code i}. */
    private void look(int i, double left) {
        int cx = i % WIDTH;
        int cz = i / WIDTH % WIDTH;
        int cy = i / (WIDTH * WIDTH);
        boolean atEdge = cx == 0 || cz == 0 || cx == WIDTH - 1 || cz == WIDTH - 1;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (dx == 0 && dz == 0 && dy == 0) {
                        continue;
                    }
                    int nx = cx + dx;
                    int ny = cy + dy;
                    int nz = cz + dz;
                    if (nx < 0 || nz < 0 || nx >= WIDTH || nz >= WIDTH || ny < 0 || ny >= HEIGHT) {
                        continue;
                    }
                    byte s = this.state(nx, ny, nz);
                    if (s != OPEN) {
                        atEdge |= s == UNLOADED;
                        continue;
                    }
                    // Round a corner, never through it.
                    if (dx != 0 && this.state(cx + dx, cy, cz) != OPEN || dz != 0 && this.state(cx, cy, cz + dz) != OPEN
                            || dy != 0 && this.state(cx, cy + dy, cz) != OPEN) {
                        continue;
                    }
                    double step = CELL * Math.sqrt(dx * dx + dy * dy + dz * dz) * this.dear(nx, ny, nz);
                    if (dy > 0) {
                        step += CELL * (dx == 0 && dz == 0 ? 3 : 1);
                    }
                    int n = ny * WIDTH * WIDTH + nz * WIDTH + nx;
                    float cost = (float) (this.g[i] + step);
                    if (cost < this.g[n] - 1.0E-3) {
                        this.g[n] = cost;
                        this.from[n] = i;
                        this.open.add(new Node(n, cost + this.left(n)));
                    }
                }
            }
        }
        if (atEdge && i != this.start) {
            double cost = this.g[i] + 1.2 * left + this.been(i);
            if (cost < this.edgeCost) {
                this.edgeCost = cost;
                this.edge = i;
            }
        }
    }

    /** What {@link #step} worked out, or null when there is no way. */
    @Nullable Way way() {
        int end = this.goal >= 0 ? this.goal : this.edge;
        if (this.start < 0 || end < 0) {
            return null;
        }
        List<double[]> cells = new ArrayList<>();
        for (int i = end; i >= 0; i = this.from[i]) {
            cells.add(this.middle(i));
        }
        java.util.Collections.reverse(cells);
        cells.set(0, new double[]{this.x, this.y, this.z});
        if (this.goal >= 0 && this.exact) {
            cells.add(new double[]{this.tx, this.ty, this.tz});
        }
        return new Way(this.smooth(cells), this.goal >= 0);
    }

    private double been(int i) {
        double[] m = this.middle(i);
        double cost = 0;
        for (double[] b : this.been) {
            double d = Math.sqrt((b[0] - m[0]) * (b[0] - m[0]) + (b[1] - m[1]) * (b[1] - m[1]) + (b[2] - m[2]) * (b[2] - m[2]));
            if (d < BEEN_NEAR) {
                cost += BEEN_COST;
            }
        }
        return cost;
    }

    /** The open cell the player is in, or the nearest one beside it; -1 when shut in. */
    private int start(double x, double y, double z) {
        int cx = Math.floorDiv((int) Math.floor(x), CELL) - this.baseX;
        int cy = Math.clamp(Math.floorDiv((int) Math.floor(y), CELL), 0, HEIGHT - 1);
        int cz = Math.floorDiv((int) Math.floor(z), CELL) - this.baseZ;
        int best = -1;
        double nearest = Double.MAX_VALUE;
        for (int dy = -1; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (cy + dy < 0 || cy + dy >= HEIGHT || this.state(cx + dx, cy + dy, cz + dz) != OPEN) {
                        continue;
                    }
                    int i = (cy + dy) * WIDTH * WIDTH + (cz + dz) * WIDTH + cx + dx;
                    double[] m = this.middle(i);
                    double d = Math.hypot(Math.hypot(m[0] - x, m[2] - z), m[1] - y);
                    if (d < nearest) {
                        nearest = d;
                        best = i;
                    }
                }
            }
        }
        return best;
    }

    private double[] middle(int i) {
        return new double[]{(i % WIDTH + this.baseX) * CELL + CELL / 2.0, (i / (WIDTH * WIDTH)) * CELL + CELL / 2.0,
                (i / WIDTH % WIDTH + this.baseZ) * CELL + CELL / 2.0};
    }

    private double left(int i) {
        double dx = (i % WIDTH + this.baseX) * CELL + CELL / 2.0 - this.tx;
        double dz = (i / WIDTH % WIDTH + this.baseZ) * CELL + CELL / 2.0 - this.tz;
        double dy = this.exact ? (i / (WIDTH * WIDTH)) * CELL + CELL / 2.0 - this.ty : 0;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** How dear a block through this cell is: 1 in the open, more beside walls and low over the lava sea. */
    private double dear(int cx, int cy, int cz) {
        int walls = 0;
        walls += this.shut(cx - 1, cy, cz) ? 1 : 0;
        walls += this.shut(cx + 1, cy, cz) ? 1 : 0;
        walls += this.shut(cx, cy, cz - 1) ? 1 : 0;
        walls += this.shut(cx, cy, cz + 1) ? 1 : 0;
        walls += this.shut(cx, cy - 1, cz) ? 1 : 0;
        walls += this.shut(cx, cy + 1, cz) ? 1 : 0;
        return 1 + walls * WALL_COST + (cy * CELL < LOW_Y ? 0.5 : 0);
    }

    private boolean shut(int cx, int cy, int cz) {
        return cy < 0 || cy >= HEIGHT || this.state(cx, cy, cz) == BLOCKED;
    }

    private byte state(int cx, int cy, int cz) {
        if (cx < 0 || cz < 0 || cx >= WIDTH || cz >= WIDTH) {
            return this.lookUp(cx, cy, cz);
        }
        int i = cy * WIDTH * WIDTH + cz * WIDTH + cx;
        byte s = this.near[i];
        if (s == 0) {
            s = this.lookUp(cx, cy, cz);
            this.near[i] = s;
        }
        return s;
    }

    private byte lookUp(int cx, int cy, int cz) {
        int x0 = (cx + this.baseX) * CELL;
        int y0 = cy * CELL;
        int z0 = (cz + this.baseZ) * CELL;
        long key = (long) (cx + this.baseX) << 32 ^ (long) (cz + this.baseZ & 0xFFFFFFL) << 6 ^ cy;
        byte kept = this.known.get(key);
        if (kept != 0) {
            return kept;
        }
        byte s = OPEN;
        for (int y = y0; y < y0 + CELL && s == OPEN; y++) {
            for (int z = z0; z < z0 + CELL && s == OPEN; z++) {
                for (int x = x0; x < x0 + CELL; x++) {
                    int c = this.view.cell(x, y, z);
                    if (c != CaveView.OPEN) {
                        s = c == CaveView.UNKNOWN ? UNLOADED : BLOCKED;
                        break;
                    }
                }
            }
        }
        if (s != UNLOADED) {
            this.known.put(key, s);
        }
        return s;
    }

    /** Straightens the corners of the grid where the straight line is open too, then a point every {@link #CELL} blocks. */
    private List<double[]> smooth(List<double[]> cells) {
        List<double[]> out = new ArrayList<>();
        out.add(cells.get(0));
        int i = 0;
        while (i < cells.size() - 1) {
            int j = Math.min(cells.size() - 1, i + 14);
            while (j > i + 1 && !this.straight(cells.get(i), cells.get(j))) {
                j--;
            }
            double[] a = cells.get(i);
            double[] b = cells.get(j);
            double length = distance(a, b);
            int parts = Math.max(1, (int) Math.round(length / CELL));
            for (int k = 1; k <= parts; k++) {
                double t = k / (double) parts;
                out.add(new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t});
            }
            i = j;
        }
        return out;
    }

    /** Open all along, with a block and a half to spare each way. */
    private boolean straight(double[] a, double[] b) {
        double length = distance(a, b);
        int parts = Math.max(1, (int) Math.ceil(length / 1.5));
        for (int k = 1; k <= parts; k++) {
            double t = k / (double) parts;
            double x = a[0] + (b[0] - a[0]) * t;
            double y = a[1] + (b[1] - a[1]) * t;
            double z = a[2] + (b[2] - a[2]) * t;
            for (int c = 0; c < 8; c++) {
                if (this.view.cell((int) Math.floor(x + ((c & 1) == 0 ? -2.5 : 2.5)), (int) Math.floor(y + ((c & 2) == 0 ? -2 : 2)),
                        (int) Math.floor(z + ((c & 4) == 0 ? -2.5 : 2.5))) != CaveView.OPEN) {
                    return false;
                }
            }
        }
        return true;
    }

    static double distance(double[] a, double[] b) {
        return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
    }
}
