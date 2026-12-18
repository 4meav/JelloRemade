package com.mentalfrostbyte.jello.ai.render;

import com.mentalfrostbyte.jello.ai.api.RouteDetail;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.t;

/**
 * A route worked out once for the round 2 path looks (Waymarks and Ribbon in the world, the HUD card, the Atlas route):
 * the path's points and the distance walked to each, its moves in order (turns worked out from the path's corners, jobs
 * from the engine's parts) with the numbers the world signs, the Atlas and Go to share, and the smoothed line the Ribbon
 * is drawn along.
 *
 * <p>Built once per {@link RouteView} (the engine makes a new one per plan) and kept for the two routes on screen, the
 * job's and the preview's, so a frame only reads arrays.
 */
public final class AiRoute {
    /** What a move is. Turns come from the path's corners; the rest are jobs on the way. */
    public enum Kind {
        BEAR, TURN, U_TURN,
        /** Placing blocks to get across (mint). */
        BRIDGE,
        /** Breaking blocks to get through (coral). */
        BREAK,
        /** Swimming (amber). */
        SWIM,
        /** A ladder, vine or scaffolding (violet). */
        CLIMB,
        /** A long way up on foot (violet). */
        HILL;

        public boolean job() {
            return this.ordinal() >= BRIDGE.ordinal();
        }

        /** Work on the way (bridge, break, swim, climb): what the world's job signs and the map's diamonds show. */
        public boolean work() {
            return this.job() && this != HILL;
        }
    }

    /**
     * One move.
     *
     * @param node   the path node it starts at (a turn: its corner)
     * @param end    the node a job ends at (a turn: {@code node})
     * @param angle  a turn's signed angle in degrees, positive to the right; 0 for a job
     * @param size   a job's blocks: placed, broken, swum or climbed
     * @param number 1-based, in route order
     */
    public record Move(Kind kind, int node, int end, float angle, int size, int number) {
        public boolean right() {
            return this.angle > 0;
        }

        public AiIcon icon() {
            return switch (this.kind) {
                case BEAR, TURN, U_TURN -> AiIcon.turn(this.angle);
                case BRIDGE -> AiIcon.BRIDGE;
                case BREAK -> AiIcon.BREAK;
                case SWIM -> AiIcon.SWIM;
                case CLIMB -> AiIcon.CLIMB;
                case HILL -> AiIcon.LEDGE;
            };
        }

        /** The colour of a job (mint, coral, amber, violet); the accent blue for a turn. */
        public int color() {
            return AiRoute.color(this.kind);
        }

        /** "Bear left", "Bridge · 7 blocks", "Up the hill". */
        public String words() {
            return switch (this.kind) {
                case BEAR -> this.right() ? t("ai.move.bear_right", "Bear right") : t("ai.move.bear_left", "Bear left");
                case TURN -> this.right() ? t("ai.move.turn_right", "Turn right") : t("ai.move.turn_left", "Turn left");
                case U_TURN -> t("ai.move.around", "Turn around");
                case BRIDGE -> t("ai.move.bridge", "Bridge · {0} blocks", this.size);
                case BREAK -> this.size == 1 ? t("ai.move.break_one", "Break a block") : t("ai.move.break", "Break {0} blocks", this.size);
                case SWIM -> t("ai.move.swim", "Swim {0}", com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.distance(this.size));
                case CLIMB -> t("ai.move.climb", "Climb {0} blocks", this.size);
                case HILL -> t("ai.move.hill", "Up the hill");
            };
        }

        /** The job's name alone, for a signpost's first line ("Bridge"), or the turn's words. */
        public String name() {
            return switch (this.kind) {
                case BRIDGE -> t("ai.move.bridge_name", "Bridge");
                case BREAK -> t("ai.move.break_name", "Break");
                case SWIM -> t("ai.move.swim_name", "Swim");
                case CLIMB -> t("ai.move.climb_name", "Climb");
                case HILL -> t("ai.move.hill", "Up the hill");
                default -> this.words();
            };
        }

        /** A job's size for a signpost's second line ("7 blocks", "30 blocks up"); "" for a turn. */
        public String sizeWords() {
            return switch (this.kind) {
                case BRIDGE, BREAK -> t("ai.move.blocks", "{0} blocks", this.size);
                case SWIM -> com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords.distance(this.size);
                case CLIMB, HILL -> t("ai.move.up", "{0} blocks up", this.size);
                default -> "";
            };
        }
    }

    static final int ACCENT = 0xFF3B99FD;
    static final int MINT = 0xFF72C95C;
    static final int CORAL = 0xFFFF5D5D;
    static final int AMBER = 0xFFFFAA55;
    static final int VIOLET = 0xFFA889F5;

    public static int color(Kind kind) {
        return switch (kind) {
            case BRIDGE -> MINT;
            case BREAK -> CORAL;
            case SWIM -> AMBER;
            case CLIMB, HILL -> VIOLET;
            default -> ACCENT;
        };
    }

    /** Blocks of path each side of a corner whose heading it compares. */
    static final double ARM = 4.0;
    /** Smaller changes of heading are not turns. */
    static final float MIN_TURN = 28.0F;
    /** Corners closer than this are one turn. */
    static final double MERGE = 6.0;
    /** A climb on foot this high within {@link #HILL_RUN} blocks of path is "Up the hill". */
    static final int HILL_RISE = 8;
    static final double HILL_RUN = 32.0;
    /** Points of the smoothed line per path step. */
    private static final int SUB = 3;

    private static @Nullable AiRoute lastA;
    private static @Nullable AiRoute lastB;

    public final RouteView view;
    public final int n;
    final double[] x;
    final double[] y;
    final double[] z;
    final double[] along;
    /**
     * Where the marks lie at each node: the top of what is at the player's feet (a snow layer, a slab, the water's
     * surface), set by {@link AiWorld} from the level the first time the route is drawn; null until then.
     */
    double @Nullable [] top;
    public final List<Move> moves;
    /** The smoothed line: points, distance along it, and the path node each point is nearest. */
    final int sn;
    final double[] sx;
    final double[] sy;
    final double[] sz;
    final double[] salong;
    private final int[] snode;

    private AiRoute(RouteView view, List<BlockPos> path) {
        this.view = view;
        this.n = path.size();
        this.x = new double[this.n];
        this.y = new double[this.n];
        this.z = new double[this.n];
        this.along = new double[this.n];
        for (int i = 0; i < this.n; i++) {
            BlockPos p = path.get(i);
            this.x[i] = p.getX() + 0.5;
            this.y[i] = p.getY();
            this.z[i] = p.getZ() + 0.5;
            if (i > 0) {
                this.along[i] = this.along[i - 1] + Math.sqrt(sq(this.x[i] - this.x[i - 1]) + sq(this.y[i] - this.y[i - 1]) + sq(this.z[i] - this.z[i - 1]));
            }
        }

        List<Move> found = new ArrayList<>(this.turns());
        found.addAll(this.jobs(view, path));
        found.sort(Comparator.comparingInt(Move::node).thenComparing(m -> m.kind().job()));
        List<Move> numbered = new ArrayList<>(found.size());
        for (int i = 0; i < found.size(); i++) {
            Move m = found.get(i);
            numbered.add(new Move(m.kind(), m.node(), m.end(), m.angle(), m.size(), i + 1));
        }

        this.moves = List.copyOf(numbered);

        // the Ribbon's line: corners rounded (two passes of 1-2-1), then Catmull-Rom through the result
        double[] rx = this.x.clone();
        double[] rz = this.z.clone();
        for (int pass = 0; pass < 2; pass++) {
            double[] ax = rx.clone();
            double[] az = rz.clone();
            for (int i = 1; i < this.n - 1; i++) {
                rx[i] = (ax[i - 1] + 2 * ax[i] + ax[i + 1]) / 4.0;
                rz[i] = (az[i - 1] + 2 * az[i] + az[i + 1]) / 4.0;
            }
        }

        this.sn = this.n < 2 ? this.n : (this.n - 1) * SUB + 1;
        this.sx = new double[this.sn];
        this.sy = new double[this.sn];
        this.sz = new double[this.sn];
        this.salong = new double[this.sn];
        this.snode = new int[this.sn];
        for (int i = 0; i < this.sn; i++) {
            int seg = Math.min(this.n - 2, i / SUB);
            double t = this.n < 2 ? 0 : (i - seg * SUB) / (double) SUB;
            if (this.n < 2) {
                this.sx[i] = rx[0];
                this.sy[i] = this.y[0];
                this.sz[i] = rz[0];
                continue;
            }

            int a = Math.max(0, seg - 1);
            int d = Math.min(this.n - 1, seg + 2);
            this.sx[i] = catmull(rx[a], rx[seg], rx[seg + 1], rx[d], t);
            this.sz[i] = catmull(rz[a], rz[seg], rz[seg + 1], rz[d], t);
            this.sy[i] = catmull(this.y[a], this.y[seg], this.y[seg + 1], this.y[d], t);
            this.snode[i] = t < 0.5 ? seg : seg + 1;
            if (i > 0) {
                this.salong[i] = this.salong[i - 1] + Math.sqrt(sq(this.sx[i] - this.sx[i - 1]) + sq(this.sy[i] - this.sy[i - 1])
                        + sq(this.sz[i] - this.sz[i - 1]));
            }
        }
    }

    /** The route worked out for {@code view}; the last two are kept, so asking every frame costs nothing. */
    public static AiRoute of(RouteView view) {
        AiRoute a = lastA;
        if (a != null && a.view == view) {
            return a;
        }

        AiRoute b = lastB;
        if (b != null && b.view == view) {
            return b;
        }

        AiRoute made = new AiRoute(view, view.path());
        lastB = lastA;
        lastA = made;
        return made;
    }

    /** For tests: a route over {@code path} with no engine detail. */
    static AiRoute of(List<BlockPos> path) {
        return new AiRoute(new RouteView(RouteView.State.READY, null, path, List.of(), 0, List.of(), List.of(), null, List.of(),
                List.of(), null, List.of(), -1, -1, 0, 0, false, false, 0, null, null), path);
    }

    // ------------------------------------------------------------------------------------------------ queries

    public double x(int i) {
        return this.x[i];
    }

    public double z(int i) {
        return this.z[i];
    }

    public double length() {
        return this.n == 0 ? 0 : this.along[this.n - 1];
    }

    /** Blocks walked from the start to node {@code i} (clamped to the path). */
    public double along(int i) {
        return this.n == 0 ? 0 : this.along[Math.max(0, Math.min(this.n - 1, i))];
    }

    /** The first move still ahead of node {@code index}: a job the player is in counts until its end. */
    public @Nullable Move next(int index) {
        for (Move m : this.moves) {
            if (m.kind().job() ? m.end() > index : m.node() > index) {
                return m;
            }
        }

        return null;
    }

    /** The {@code k}-th move after {@code move} (k = 1: the one after), or null. */
    public @Nullable Move after(Move move, int k) {
        int i = move.number() - 1 + k;
        return i < this.moves.size() ? this.moves.get(i) : null;
    }

    /** The job the player is in at node {@code index}, or null. */
    public @Nullable Move jobAt(int index) {
        for (Move m : this.moves) {
            if (m.kind().job() && m.node() <= index && index < m.end()) {
                return m;
            }
        }

        return null;
    }

    /** Blocks along the path from node {@code index} to where {@code move} starts (0 once there). */
    public double distanceTo(int index, Move move) {
        return Math.max(0.0, this.along(move.node()) - this.along(index));
    }

    /** Index of the last path node at or before {@code distance} along the path. */
    int nodeAt(double distance) {
        int lo = 0;
        int hi = this.n - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (this.along[mid] <= distance) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }

        return lo;
    }

    /** Index of the last smoothed point at or before {@code distance} along the smoothed line. */
    int smoothAt(double distance) {
        int lo = 0;
        int hi = this.sn - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (this.salong[mid] <= distance) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }

        return lo;
    }

    /** Distance along the smoothed line where path node {@code node} is. */
    double smoothAlong(int node) {
        int i = Math.max(0, Math.min(this.sn - 1, node * SUB));
        return this.sn == 0 ? 0 : this.salong[i];
    }

    int smoothNode(int k) {
        return this.snode[k];
    }

    /** The surface the marks lie on at node {@code i}. */
    double top(int i) {
        return this.top != null ? this.top[i] : this.y[i];
    }

    /**
     * The point {@code distance} along the path: {@code out} gets x, the height of the block under it (its nearest
     * node's), z, and the heading there (unit x, z, over a block each way).
     */
    void pointAt(double distance, double[] out) {
        if (this.n == 0) {
            return;
        }

        int i = this.nodeAt(distance);
        int j = Math.min(this.n - 1, i + 1);
        double seg = this.along[j] - this.along[i];
        double t = seg <= 0 ? 0 : Math.max(0.0, Math.min(1.0, (distance - this.along[i]) / seg));
        out[0] = this.x[i] + (this.x[j] - this.x[i]) * t;
        int k = t < 0.5 ? i : j;
        out[1] = this.top != null ? this.top[k] : this.y[k];
        out[2] = this.z[i] + (this.z[j] - this.z[i]) * t;
        double hx = this.xAt(distance + 1.5) - this.xAt(distance - 1.5);
        double hz = this.zAt(distance + 1.5) - this.zAt(distance - 1.5);
        double len = Math.sqrt(hx * hx + hz * hz);
        out[3] = len < 1.0E-6 ? 0.0 : hx / len;
        out[4] = len < 1.0E-6 ? 1.0 : hz / len;
    }

    private double xAt(double distance) {
        int i = this.nodeAt(distance);
        int j = Math.min(this.n - 1, i + 1);
        double seg = this.along[j] - this.along[i];
        double t = seg <= 0 ? 0 : Math.max(0.0, Math.min(1.0, (distance - this.along[i]) / seg));
        return this.x[i] + (this.x[j] - this.x[i]) * t;
    }

    private double zAt(double distance) {
        int i = this.nodeAt(distance);
        int j = Math.min(this.n - 1, i + 1);
        double seg = this.along[j] - this.along[i];
        double t = seg <= 0 ? 0 : Math.max(0.0, Math.min(1.0, (distance - this.along[i]) / seg));
        return this.z[i] + (this.z[j] - this.z[i]) * t;
    }

    // ------------------------------------------------------------------------------------------------ building

    /** Signed change of heading at {@code d} along the path, over {@code arm} blocks each way; positive turns right. */
    float bend(double d, double arm) {
        double ax = this.xAt(d) - this.xAt(d - arm);
        double az = this.zAt(d) - this.zAt(d - arm);
        double bx = this.xAt(d + arm) - this.xAt(d);
        double bz = this.zAt(d + arm) - this.zAt(d);
        if (ax * ax + az * az < 1.0E-6 || bx * bx + bz * bz < 1.0E-6) {
            return 0.0F;
        }

        // x east, z south: a right turn (clockwise from above) has a positive cross product
        double cross = ax * bz - az * bx;
        double dot = ax * bx + az * bz;
        return (float) Math.toDegrees(Math.atan2(cross, dot));
    }

    /** Corners where the heading changes by {@link #MIN_TURN} or more; a staircase of steps is a straight line. */
    private List<Move> turns() {
        List<Move> out = new ArrayList<>();
        if (this.n < 3) {
            return out;
        }

        double total = this.length();
        int best = -1;
        float bestBend = 0.0F;
        for (int i = 1; i < this.n - 1; i++) {
            double d = this.along[i];
            // a full arm each way: at the path's ends there is no way in (or out) to turn from
            boolean inside = d >= ARM && d <= total - ARM;
            float b = inside ? this.bend(d, ARM) : 0.0F;
            if (Math.abs(b) >= MIN_TURN) {
                if (best < 0 || Math.abs(b) > Math.abs(bestBend)) {
                    best = i;
                    bestBend = b;
                }

                continue;
            }

            if (best >= 0) {
                this.addTurn(out, best);
                best = -1;
            }
        }

        if (best >= 0) {
            this.addTurn(out, best);
        }

        return out;
    }

    private void addTurn(List<Move> out, int node) {
        // the whole turn, over longer arms, says what kind it is
        float angle = this.bend(this.along[node], ARM * 1.5);
        if (Math.abs(angle) < MIN_TURN) {
            angle = this.bend(this.along[node], ARM);
        }

        if (!out.isEmpty()) {
            Move last = out.getLast();
            if (this.along[node] - this.along[last.node()] < MERGE) {
                float sum = last.angle() + angle;
                out.removeLast();
                if (Math.abs(sum) >= MIN_TURN) {
                    out.add(new Move(kind(sum), last.node(), last.node(), sum, 0, 0));
                }

                return;
            }
        }

        out.add(new Move(kind(angle), node, node, angle, 0, 0));
    }

    static Kind kind(float angle) {
        float a = Math.abs(angle);
        return a < 65.0F ? Kind.BEAR : a < 140.0F ? Kind.TURN : Kind.U_TURN;
    }

    /** Jobs on the way: the engine's parts when it gives them, else the blocks to place and break along the path. */
    private List<Move> jobs(RouteView view, List<BlockPos> path) {
        List<Move> out = new ArrayList<>();
        RouteDetail detail = view.detail();
        if (!detail.isEmpty() && detail.size() == this.n) {
            for (RouteDetail.Part p : detail.parts()) {
                int from = p.from();
                int to = Math.min(this.n - 1, p.to());
                switch (p.move()) {
                    case PLACE -> out.add(new Move(Kind.BRIDGE, from, to, 0.0F, Math.max(1, near(view.toPlace(), from, to)), 0));
                    case DIG -> out.add(new Move(Kind.BREAK, from, to, 0.0F, Math.max(1, near(view.toBreak(), from, to)), 0));
                    case SWIM -> out.add(new Move(Kind.SWIM, from, to, 0.0F, (int) Math.round(this.along[to] - this.along[from]), 0));
                    case CLIMB -> out.add(new Move(Kind.CLIMB, from, to, 0.0F, (int) Math.abs(this.y[to] - this.y[from]), 0));
                    default -> {
                    }
                }
            }
        } else {
            this.clusters(out, view.toPlace(), Kind.BRIDGE);
            this.clusters(out, view.toBreak(), Kind.BREAK);
        }

        this.hills(out);
        return out;
    }

    /** How many of {@code blocks} sit by path nodes {@code from} to {@code to}. */
    private int near(List<BlockPos> blocks, int from, int to) {
        int count = 0;
        for (BlockPos b : blocks) {
            int node = this.nearestNode(b, from, to);
            if (node >= 0) {
                count++;
            }
        }

        return count;
    }

    /** The node of {@code from..to} within 2 blocks of {@code b}, or -1. */
    private int nearestNode(BlockPos b, int from, int to) {
        int best = -1;
        double bestD = 2.5 * 2.5 + 4.0;
        for (int i = Math.max(0, from); i <= Math.min(this.n - 1, to); i++) {
            double d = sq(this.x[i] - (b.getX() + 0.5)) + sq(this.y[i] - b.getY()) + sq(this.z[i] - (b.getZ() + 0.5));
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }

        return best;
    }

    /** Blocks grouped by the stretch of path they sit by: one job per group (nodes 3 or more apart start a new one). */
    private void clusters(List<Move> out, List<BlockPos> blocks, Kind kind) {
        if (blocks.isEmpty() || this.n == 0) {
            return;
        }

        int[] nodes = new int[blocks.size()];
        int count = 0;
        for (BlockPos b : blocks) {
            int node = this.nearestNode(b, 0, this.n - 1);
            if (node >= 0) {
                nodes[count++] = node;
            }
        }

        java.util.Arrays.sort(nodes, 0, count);
        int i = 0;
        while (i < count) {
            int start = nodes[i];
            int end = start;
            int size = 1;
            while (i + 1 < count && nodes[i + 1] - end <= 3) {
                end = nodes[++i];
                size++;
            }

            out.add(new Move(kind, start, Math.min(this.n - 1, Math.max(end, start + 1)), 0.0F, size, 0));
            i++;
        }
    }

    /** Long climbs on foot: {@link #HILL_RISE} up within {@link #HILL_RUN} blocks, outside the jobs already found. */
    private void hills(List<Move> out) {
        int i = 0;
        while (i < this.n - 1) {
            int j = i;
            int top = i;
            while (j + 1 < this.n && this.along[j + 1] - this.along[i] <= HILL_RUN) {
                j++;
                if (this.y[j] > this.y[top]) {
                    top = j;
                }
            }

            int rise = (int) Math.round(this.y[top] - this.y[i]);
            if (rise >= HILL_RISE) {
                // on to the top: while the path rises again within a few blocks
                boolean higher = true;
                while (higher) {
                    higher = false;
                    for (int k = top + 1; k < this.n && this.along[k] - this.along[top] <= 6.0; k++) {
                        if (this.y[k] > this.y[top]) {
                            top = k;
                            higher = true;
                            break;
                        }
                    }
                }

                rise = (int) Math.round(this.y[top] - this.y[i]);
            }

            if (rise >= HILL_RISE && !overlaps(out, i, top)) {
                out.add(new Move(Kind.HILL, i, top, 0.0F, rise, 0));
                i = top + 1;
            } else {
                i++;
            }
        }
    }

    private static boolean overlaps(List<Move> moves, int from, int to) {
        for (Move m : moves) {
            if (m.kind().job() && m.node() <= to && from <= m.end()) {
                return true;
            }
        }

        return false;
    }

    private static double catmull(double p0, double p1, double p2, double p3, double t) {
        double t2 = t * t;
        double t3 = t2 * t;
        return 0.5 * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
    }

    private static double sq(double v) {
        return v * v;
    }
}
