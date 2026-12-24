package com.mentalfrostbyte.jello.ai.plan;

import com.mentalfrostbyte.jello.ai.world.Nav;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.Arrays;
import java.util.List;
import java.util.function.LongPredicate;

/**
 * The moves of plan 3.2 over one {@link NavReader}: which feet positions follow from one, at what cost, and (when
 * recording) which blocks each breaks and places. Each move checks its own clearance. Hard limits are never planned:
 * lava, fire, falls past the limit, the void, blocks that hurt on touch, breaking next to lava, never-break blocks.
 * <p>One instance per planning run; not thread-safe. {@link #expand} allocates nothing.
 */
final class Moves {
    static final double INF = Double.POSITIVE_INFINITY;

    /** Receives one edge of the graph. */
    interface Sink {
        void edge(int x, int y, int z, double cost, int kind);
    }

    private static final int[] CARD_X = {1, -1, 0, 0};
    private static final int[] CARD_Z = {0, 0, 1, -1};
    private static final int[] DIAG_X = {1, 1, -1, -1};
    private static final int[] DIAG_Z = {1, -1, 1, -1};
    private static final int[] AROUND_X = {1, -1, 0, 0, 0, 0};
    private static final int[] AROUND_Y = {0, 0, 0, 0, 1, -1};
    private static final int[] AROUND_Z = {0, 0, 1, -1, 0, 0};

    private final NavReader r;
    private final PlanOptions o;
    private final double flat;
    /** A level step in water at the surface and under it (sprint-swimming when sprinting is on). */
    private final double swim;
    private final double dive;
    /**
     * Blocks of swimming from air beyond which a head under water is on a stretch longer than one bar of air: half
     * of what a bar lasts at this swimming speed.
     */
    private final int airReach;
    /** {@link #airDistance} by head block, for this plan. */
    private final Long2IntOpenHashMap airSeen = new Long2IntOpenHashMap();
    /** Steps on a stretch longer than a bar of air can't be taken at all (the planner's second look). */
    private final boolean noAirless;

    private boolean record;
    private final LongList breaks = new LongList();
    private final LongList places = new LongList();
    /** Destination Y of the last {@link #descend} (it may fall several blocks). */
    private int destY;
    /** The last {@link #descend} lands in water poured from a bucket. */
    private boolean destPoured;
    /**
     * The block under the current feet is air in the snapshot, yet we stand: the path placed it (bridge, tower).
     * Every reached node is supported by construction, so this is known without carrying state per path.
     */
    private boolean srcFloorPlaced;

    Moves(NavReader reader, PlanOptions options) {
        this(reader, options, false);
    }

    Moves(NavReader reader, PlanOptions options, boolean noAirless) {
        this.r = reader;
        this.noAirless = noAirless;
        this.o = options;
        this.flat = options.sprint() ? Costs.SPRINT : Costs.WALK;
        this.swim = options.sprint() ? Costs.SWIM_SPRINT : Costs.SWIM;
        this.dive = options.sprint() ? Costs.DIVE_SPRINT : Costs.DIVE;
        this.airReach = (int) (Costs.AIR_TICKS / 2 / this.swim);
        this.airSeen.defaultReturnValue(-1);
    }

    double flatCost() {
        return this.flat;
    }

    private void setSource(int x, int y, int z) {
        int feet = this.r.entry(x, y, z);
        this.srcFloorPlaced = !Nav.has(feet, Nav.F_WATER) && !Nav.has(feet, Nav.F_CLIMB)
                && Nav.replaceable(this.r.entry(x, y - 1, z));
    }

    private boolean srcFloor(int x, int y, int z) {
        return this.srcFloorPlaced || Nav.floor(this.r.entry(x, y - 1, z));
    }

    void expand(int x, int y, int z, Sink sink) {
        int feet = this.r.entry(x, y, z);
        boolean water = Nav.has(feet, Nav.F_WATER);
        boolean climb = Nav.has(feet, Nav.F_CLIMB);
        this.setSource(x, y, z);
        for (int d = 0; d < 4; d++) {
            int dx = CARD_X[d];
            int dz = CARD_Z[d];
            double c = this.walk(x, y, z, dx, dz);
            if (c < INF) {
                sink.edge(x + dx, y, z + dz, c, MoveKind.WALK.ordinal());
            }
            c = this.ascend(x, y, z, dx, dz);
            if (c < INF) {
                sink.edge(x + dx, y + 1, z + dz, c, MoveKind.ASCEND.ordinal());
            }
            c = this.descend(x, y, z, dx, dz);
            if (c < INF) {
                int dy = this.destY;
                sink.edge(x + dx, dy, z + dz, c, (this.destPoured ? MoveKind.BUCKET_FALL : y - dy > 1 ? MoveKind.FALL
                        : MoveKind.DESCEND).ordinal());
            }
            if (this.o.parkour() && !water && !climb) {
                for (int gap = 1; gap <= 3; gap++) {
                    c = this.parkour(x, y, z, dx, dz, gap);
                    if (c < INF) {
                        sink.edge(x + dx * (gap + 1), y, z + dz * (gap + 1), c, MoveKind.PARKOUR.ordinal());
                        break;
                    }
                }
            }
        }
        for (int d = 0; d < 4; d++) {
            double c = this.diagonal(x, y, z, DIAG_X[d], DIAG_Z[d]);
            if (c < INF) {
                sink.edge(x + DIAG_X[d], y, z + DIAG_Z[d], c, MoveKind.WALK.ordinal());
            }
        }
        if (climb) {
            double c = this.climbUp(x, y, z);
            if (c < INF) {
                sink.edge(x, y + 1, z, c, MoveKind.CLIMB_UP.ordinal());
            }
        }
        double c = this.climbDown(x, y, z);
        if (c < INF) {
            sink.edge(x, y - 1, z, c, MoveKind.CLIMB_DOWN.ordinal());
        }
        if (water) {
            c = this.swimUp(x, y, z);
            if (c < INF) {
                sink.edge(x, y + 1, z, c, MoveKind.SWIM_UP.ordinal());
            }
            c = this.swimDown(x, y, z);
            if (c < INF) {
                sink.edge(x, y - 1, z, c, MoveKind.SWIM_DOWN.ordinal());
            }
        } else if (!climb) {
            c = this.tower(x, y, z);
            if (c < INF) {
                sink.edge(x, y + 1, z, c, MoveKind.TOWER.ordinal());
            }
            c = this.digDown(x, y, z);
            if (c < INF) {
                sink.edge(x, y - 1, z, c, MoveKind.DIG_DOWN.ordinal());
            }
        }
    }

    /** Re-runs one move between two feet positions, recording what it breaks and places. */
    PathStep effects(long from, long to, MoveKind kind) {
        this.record = true;
        this.breaks.clear();
        this.places.clear();
        int x = Pos.x(from);
        int y = Pos.y(from);
        int z = Pos.z(from);
        int dx = Integer.signum(Pos.x(to) - x);
        int dz = Integer.signum(Pos.z(to) - z);
        this.setSource(x, y, z);
        double cost = switch (kind) {
            case WALK -> dx != 0 && dz != 0 ? this.diagonal(x, y, z, dx, dz) : this.walk(x, y, z, dx, dz);
            case ASCEND -> this.ascend(x, y, z, dx, dz);
            case DESCEND, FALL, BUCKET_FALL -> this.descend(x, y, z, dx, dz);
            case CLIMB_UP -> this.climbUp(x, y, z);
            case CLIMB_DOWN -> this.climbDown(x, y, z);
            case SWIM_UP -> this.swimUp(x, y, z);
            case SWIM_DOWN -> this.swimDown(x, y, z);
            case PARKOUR -> this.parkour(x, y, z, dx, dz, Math.max(Math.abs(Pos.x(to) - x), Math.abs(Pos.z(to) - z)) - 1);
            case TOWER -> this.tower(x, y, z);
            case DIG_DOWN -> this.digDown(x, y, z);
            case BOAT -> throw new IllegalArgumentException("Boats are put in after planning");
        };
        this.record = false;
        return new PathStep(from, to, kind, this.breaks.toArray(), this.places.toArray(), cost);
    }

    // ---- moves ----

    private double walk(int x, int y, int z, int dx, int dz) {
        int nx = x + dx;
        int nz = z + dz;
        if (this.blocked(nx, y, nz)) {
            return INF;
        }
        int src = this.r.entry(x, y, z);
        int head = this.r.entry(nx, y + 1, nz);
        int feet = this.r.entry(nx, y, nz);
        boolean headWater = Nav.has(head, Nav.F_WATER);
        if (headWater && !Nav.has(this.r.entry(x, y + 1, z), Nav.F_WATER)) {
            return INF;
        }
        double c = this.clear(nx, y + 1, nz);
        if (c == INF) {
            return INF;
        }
        c += this.clear(nx, y, nz);
        if (c == INF) {
            return INF;
        }
        int floor = this.r.entry(nx, y - 1, nz);
        boolean feetWater = Nav.has(feet, Nav.F_WATER);
        boolean supported = Nav.floor(floor) || Nav.has(feet, Nav.F_CLIMB) || feetWater;
        if (feetWater && !Nav.floor(floor) && !this.o.swim()) {
            return INF;
        }
        if (!supported) {
            // Bridge: place the floor against the block we stand on.
            boolean against = this.srcFloorPlaced || Nav.placeAgainst(this.r.entry(x, y - 1, z));
            if (!this.o.placing() || !Nav.replaceable(floor) || !against
                    || Nav.has(src, Nav.F_WATER) || this.noPlace(nx, y - 1, nz)) {
                return INF;
            }
            c += Costs.BRIDGE;
            if (this.record) {
                this.places.add(Pos.pack(nx, y - 1, nz));
            }
        }
        double base = headWater ? this.dive : feetWater ? this.swim : this.flat;
        if (feetWater && this.o.avoidWater()) {
            // "Keep out of water" prices water as it always has, sprinting or not: a last resort.
            base = (headWater ? Costs.DIVE : Costs.SWIM) * Costs.AVOID_WATER_FACTOR;
        }
        if (Nav.has(floor, Nav.F_SLOW) || Nav.has(feet, Nav.F_SLOW)) {
            base *= Costs.SLOW_FACTOR;
        }
        return c + base + this.hazard(nx, y, nz) + (headWater ? this.airless(nx, y + 1, nz) : 0);
    }

    private double diagonal(int x, int y, int z, int dx, int dz) {
        int nx = x + dx;
        int nz = z + dz;
        if (this.blocked(nx, y, nz)) {
            return INF;
        }
        if (!this.free(x + dx, y, z) || !this.free(x + dx, y + 1, z) || !this.free(x, y, z + dz) || !this.free(x, y + 1, z + dz)) {
            return INF;
        }
        int feet = this.r.entry(nx, y, nz);
        int head = this.r.entry(nx, y + 1, nz);
        if (!this.free(feet) || !this.free(head) || Nav.has(head, Nav.F_WATER)) {
            return INF;
        }
        int floor = this.r.entry(nx, y - 1, nz);
        boolean feetWater = Nav.has(feet, Nav.F_WATER);
        if (!Nav.floor(floor) && !(feetWater && this.o.swim()) && !Nav.has(feet, Nav.F_CLIMB)) {
            return INF;
        }
        double base = feetWater ? this.swimCost() : this.flat;
        if (Nav.has(floor, Nav.F_SLOW) || Nav.has(feet, Nav.F_SLOW)) {
            base *= Costs.SLOW_FACTOR;
        }
        return base * Costs.DIAGONAL + this.hazard(nx, y, nz);
    }

    private double ascend(int x, int y, int z, int dx, int dz) {
        int nx = x + dx;
        int nz = z + dz;
        if (this.blocked(nx, y + 1, nz)) {
            return INF;
        }
        int step = this.r.entry(nx, y, nz);
        if (!Nav.floor(step)) {
            return INF;
        }
        if (Nav.has(this.r.entry(nx, y + 1, nz), Nav.F_WATER) || Nav.has(this.r.entry(nx, y + 2, nz), Nav.F_WATER)) {
            return INF;
        }
        boolean low = Nav.has(step, Nav.F_LOW_STEP);
        double c = 0;
        if (!low) {
            c += this.clear(x, y + 2, z);
            if (c == INF) {
                return INF;
            }
        }
        c += this.clear(nx, y + 2, nz);
        if (c == INF) {
            return INF;
        }
        c += this.clear(nx, y + 1, nz);
        if (c == INF) {
            return INF;
        }
        if (Nav.has(this.r.entry(x, y, z), Nav.F_WATER) && this.soft(nx, y, nz)) {
            c += Costs.OVER_SOFT;
        }
        return c + this.flat + (low ? 0 : Costs.JUMP) + this.hazard(nx, y + 1, nz);
    }

    /** Down one (step down or staircase dig), or a fall of several without breaking. Sets {@link #destY}. */
    private double descend(int x, int y, int z, int dx, int dz) {
        this.destPoured = false;
        int nx = x + dx;
        int nz = z + dz;
        int atFeet = this.r.entry(nx, y, nz);
        if (Nav.has(atFeet, Nav.F_WATER) || Nav.has(atFeet, Nav.F_CLIMB)) {
            // Water or a ladder at our own height: that is a walk.
            return INF;
        }
        // Entering the next column at our own height.
        double c = this.clear(nx, y + 1, nz);
        if (c == INF) {
            return INF;
        }
        c += this.clear(nx, y, nz);
        if (c == INF) {
            return INF;
        }
        int below = this.r.entry(nx, y - 1, nz);
        if (Nav.floor(below)) {
            // Staircase dig: break the step too and stand one lower.
            if (!this.o.canBreak()) {
                return INF;
            }
            c += this.clear(nx, y - 1, nz);
            if (c == INF || !Nav.floor(this.r.entry(nx, y - 2, nz))) {
                return INF;
            }
            return this.land(nx, y - 1, nz, c);
        }
        if (!Nav.passable(below, false)) {
            // Something solid but not a floor below (a fence): no.
            return INF;
        }
        // A step down (1) or a fall (2+), through open space only.
        int limit = Math.max(this.o.maxDrop(), 1);
        for (int yy = y - 1; y - yy <= 64; yy--) {
            int e = this.r.entry(nx, yy, nz);
            if (Nav.unknown(e) || Nav.dangerous(e) || !Nav.passable(e, false)) {
                return INF;
            }
            int under = this.r.entry(nx, yy - 1, nz);
            int drop = y - yy;
            if (Nav.has(e, Nav.F_WATER)) {
                boolean deep = Nav.has(under, Nav.F_WATER);
                if (deep && !this.o.swim() || !deep && drop > limit) {
                    return INF;
                }
                return this.land(nx, yy, nz, c + Costs.fall(drop) + (this.soft(x, y - 1, z) ? Costs.OVER_SOFT : 0));
            }
            if (Nav.floor(under) || Nav.has(e, Nav.F_CLIMB)) {
                if (drop > limit && drop <= this.o.bucketDrop() && this.standing(x, y, z) && this.pours(nx, yy, nz)) {
                    this.destPoured = true;
                    return this.land(nx, yy, nz, c + Costs.fall(drop) + Costs.BUCKET);
                }
                if (drop > limit || this.soft(nx, yy - 1, nz)) {
                    return INF;
                }
                return this.land(nx, yy, nz, c + Costs.fall(drop) * (drop == 1 ? 0.4 : 1));
            }
        }
        return INF;
    }

    /** On firm ground, dry and off ladders: where one can sneak to the edge. */
    private boolean standing(int x, int y, int z) {
        int feet = this.r.entry(x, y, z);
        return this.srcFloor(x, y, z) && !Nav.liquid(feet) && !Nav.has(feet, Nav.F_CLIMB);
    }

    /** Water poured at (x, y, z) stays there to land in, and floods no farmland beside it. */
    private boolean pours(int x, int y, int z) {
        int cell = this.r.entry(x, y, z);
        // A plant there would take the click, and what stands beside (a torch, a rail, a carpet) would wash away.
        if (cell != Nav.AIR || !Nav.holdsWater(this.r.entry(x, y - 1, z)) || this.soft(x, y - 1, z)) {
            return false;
        }
        for (int d = 0; d < 4; d++) {
            int beside = this.r.entry(x + CARD_X[d], y, z + CARD_Z[d]);
            if (this.soft(x + CARD_X[d], y - 1, z + CARD_Z[d]) || Nav.has(beside, Nav.F_LAVA)
                    || Nav.shape(beside) == Nav.SHAPE_OPEN && !Nav.has(beside, Nav.F_REPLACEABLE)) {
                return false;
            }
        }
        return true;
    }

    /** A floor this plan must never drop onto ({@link PlanOptions#soft}: farmland). */
    private boolean soft(int x, int y, int z) {
        LongPredicate soft = this.o.soft();
        return soft != null && soft.test(Pos.pack(x, y, z));
    }

    private double land(int nx, int ny, int nz, double c) {
        if (this.blocked(nx, ny, nz)) {
            return INF;
        }
        this.destY = ny;
        int feet = this.r.entry(nx, ny, nz);
        double base = Nav.has(feet, Nav.F_WATER) ? this.swimCost() : this.flat;
        return c + base + this.hazard(nx, ny, nz) + this.underWater(nx, ny + 1, nz);
    }

    private double climbUp(int x, int y, int z) {
        if (this.blocked(x, y + 1, z)) {
            return INF;
        }
        int up = this.r.entry(x, y + 1, z);
        if (!Nav.has(up, Nav.F_CLIMB) || !Nav.passable(up, false)) {
            return INF;
        }
        if (!this.free(this.r.entry(x, y + 2, z))) {
            return INF;
        }
        return Costs.LADDER_UP + this.hazard(x, y + 1, z);
    }

    private double climbDown(int x, int y, int z) {
        if (this.blocked(x, y - 1, z)) {
            return INF;
        }
        int down = this.r.entry(x, y - 1, z);
        if (!Nav.has(down, Nav.F_CLIMB) || !Nav.passable(down, false)) {
            return INF;
        }
        return Costs.LADDER_DOWN + this.hazard(x, y - 1, z);
    }

    /** A level step at the surface: sprint-swimming when sprinting is on; "Keep out of water" as always. */
    private double swimCost() {
        return this.o.avoidWater() ? Costs.SWIM * Costs.AVOID_WATER_FACTOR : this.swim;
    }

    private double swimUp(int x, int y, int z) {
        if (this.blocked(x, y + 1, z)) {
            return INF;
        }
        int up = this.r.entry(x, y + 1, z);
        if (!Nav.has(up, Nav.F_WATER) || !Nav.passable(up, false) || !Nav.passable(this.r.entry(x, y + 2, z), false)) {
            return INF;
        }
        return Costs.SWIM + this.underWater(x, y + 2, z);
    }

    private double swimDown(int x, int y, int z) {
        if (!this.o.swim() || this.blocked(x, y - 1, z)) {
            return INF;
        }
        int down = this.r.entry(x, y - 1, z);
        if (!Nav.has(down, Nav.F_WATER) || !Nav.passable(down, false)) {
            return INF;
        }
        return Costs.DIVE * (this.o.avoidWater() ? Costs.AVOID_WATER_FACTOR : 1) + this.underWater(x, y, z);
    }

    /** {@link #airless} when the head block {@code hy} is water. */
    private double underWater(int x, int hy, int z) {
        return Nav.has(this.r.entry(x, hy, z), Nav.F_WATER) ? this.airless(x, hy, z) : 0;
    }

    /**
     * Extra for a step that leaves the head under water ({@code hy} is the head block) further from any air than half a
     * bar of swimming. However the route came in and goes out, that stretch is longer than one bar of air, so the
     * safety monitor would stop it under the ceiling. Priced like lava beside the path: a dry or open way wins unless it
     * is far longer, and with no other way the route still swims it (the runner's air breaks and the safety stop as
     * always). Shorter stretches cost nothing more: the runner comes up for air on them.
     */
    private double airless(int x, int hy, int z) {
        long key = Pos.pack(x, hy, z);
        int d = this.airSeen.get(key);
        if (d < 0) {
            d = this.airDistance(x, hy, z);
            this.airSeen.put(key, d);
        }
        return d <= this.airReach ? 0 : this.noAirless ? INF : Costs.NO_AIR;
    }

    /**
     * A step of this path leaves the head on a sealed stretch longer than one bar of air, and the start isn't on one
     * already (there, getting out comes first).
     */
    boolean airless(List<PathStep> steps, long start) {
        if (this.underWater(Pos.x(start), Pos.y(start) + 1, Pos.z(start)) > 0) {
            return false;
        }
        for (PathStep step : steps) {
            long to = step.to();
            if (this.underWater(Pos.x(to), Pos.y(to) + 1, Pos.z(to)) > 0) {
                return true;
            }
        }
        return false;
    }

    /** Water blocks one search may visit before it gives up (and counts the air as near). */
    private static final int AIR_SEARCH = 4096;

    /**
     * Blocks to swim from this head block to air (a passable block that isn't water), through water only. More than
     * {@link #airReach} when there is none that near. 0 when it can't tell: an unknown block on the way, or too much
     * water to search. Breadth first, so the count is a lower bound on any route's.
     */
    private int airDistance(int x, int hy, int z) {
        // Open water above: the common case, without a search.
        for (int k = 1; k <= this.airReach; k++) {
            int e = this.r.entry(x, hy + k, z);
            if (!Nav.has(e, Nav.F_WATER)) {
                if (Nav.unknown(e)) {
                    return 0;
                }
                if (Nav.passable(e, false)) {
                    return k;
                }
                break;
            }
        }
        // Under a ceiling: the nearest air through the water.
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayList now = new LongArrayList();
        long start = Pos.pack(x, hy, z);
        seen.add(start);
        now.add(start);
        for (int d = 1; d <= this.airReach && !now.isEmpty(); d++) {
            LongArrayList next = new LongArrayList();
            for (int i = 0; i < now.size(); i++) {
                long p = now.getLong(i);
                for (int n = 0; n < 6; n++) {
                    int nx = Pos.x(p) + AROUND_X[n];
                    int ny = Pos.y(p) + AROUND_Y[n];
                    int nz = Pos.z(p) + AROUND_Z[n];
                    int e = this.r.entry(nx, ny, nz);
                    if (Nav.has(e, Nav.F_WATER)) {
                        if (seen.add(Pos.pack(nx, ny, nz))) {
                            next.add(Pos.pack(nx, ny, nz));
                            if (seen.size() > AIR_SEARCH) {
                                return 0;
                            }
                        }
                    } else if (Nav.unknown(e)) {
                        return 0;
                    } else if (AROUND_Y[n] >= 0 && Nav.passable(e, false)) {
                        return d;
                    }
                }
            }
            now = next;
        }
        return this.airReach + 1;
    }

    private double tower(int x, int y, int z) {
        if (!this.o.placing() || this.blocked(x, y + 1, z) || this.noPlace(x, y, z)) {
            return INF;
        }
        if (!this.srcFloor(x, y, z) || !Nav.replaceable(this.r.entry(x, y, z))) {
            return INF;
        }
        double c = this.clear(x, y + 2, z);
        if (c == INF) {
            return INF;
        }
        if (this.record) {
            this.places.add(Pos.pack(x, y, z));
        }
        return c + Costs.TOWER + this.hazard(x, y + 1, z);
    }

    private double digDown(int x, int y, int z) {
        if (!this.o.digDown() || !this.o.canBreak() || this.blocked(x, y - 1, z)) {
            return INF;
        }
        int floor = this.r.entry(x, y - 2, z);
        if (!Nav.floor(floor)) {
            return INF;
        }
        double c = this.clear(x, y - 1, z);
        if (c == INF) {
            return INF;
        }
        return c + 2 + this.hazard(x, y - 1, z);
    }

    private double parkour(int x, int y, int z, int dx, int dz, int gap) {
        if (gap < 1 || gap > 3 || gap == 3 && !this.o.sprint()) {
            return INF;
        }
        if (!this.srcFloor(x, y, z) || !this.free(this.r.entry(x, y + 2, z))) {
            return INF;
        }
        for (int i = 1; i <= gap; i++) {
            int cx = x + dx * i;
            int cz = z + dz * i;
            int under = this.r.entry(cx, y - 1, cz);
            if (Nav.floor(under) || Nav.dangerous(under) || Nav.dangerous(this.r.entry(cx, y - 2, cz))) {
                return INF;
            }
            if (!this.free(this.r.entry(cx, y, cz)) || !this.free(this.r.entry(cx, y + 1, cz))
                    || !this.free(this.r.entry(cx, y + 2, cz))) {
                return INF;
            }
        }
        int lx = x + dx * (gap + 1);
        int lz = z + dz * (gap + 1);
        if (this.blocked(lx, y, lz)) {
            return INF;
        }
        int floor = this.r.entry(lx, y - 1, lz);
        if (!Nav.floor(floor) || !this.free(this.r.entry(lx, y, lz)) || !this.free(this.r.entry(lx, y + 1, lz))) {
            return INF;
        }
        return this.flat * (gap + 1) + Costs.JUMP + 2 + this.hazard(lx, y, lz);
    }

    // ---- helpers ----

    /** Ticks to make a block passable for the body (0 when it is), recording the break. */
    private double clear(int x, int y, int z) {
        int e = this.r.entry(x, y, z);
        if (Nav.passable(e, this.o.doors())) {
            if (Nav.shape(e) == Nav.SHAPE_DOOR) {
                return Costs.OPEN;
            }
            return Nav.has(e, Nav.F_SLOW) ? 6 : 0;
        }
        if (!this.o.canBreak() || !Nav.breakable(e)) {
            return INF;
        }
        long p = Pos.pack(x, y, z);
        if (this.o.noBreak() != null && this.o.noBreak().test(p)) {
            return INF;
        }
        double t = this.o.breakTime().ticks(e);
        if (t == INF) {
            return INF;
        }
        double near = this.liquidNear(x, y, z);
        if (near == INF) {
            return INF;
        }
        t += Costs.BREAK_DELAY + near + this.fallingAbove(x, y, z);
        if (this.record) {
            this.breaks.add(p);
        }
        return t;
    }

    /** Breaking here lets a liquid in: lava never, water at a price. */
    private double liquidNear(int x, int y, int z) {
        double cost = 0;
        for (int i = 0; i < 5; i++) {
            int e = switch (i) {
                case 0 -> this.r.entry(x, y + 1, z);
                case 1 -> this.r.entry(x + 1, y, z);
                case 2 -> this.r.entry(x - 1, y, z);
                case 3 -> this.r.entry(x, y, z + 1);
                default -> this.r.entry(x, y, z - 1);
            };
            if (Nav.has(e, Nav.F_LAVA)) {
                return INF;
            }
            if (Nav.has(e, Nav.F_WATER)) {
                cost = Costs.NEAR_WATER;
            }
        }
        return cost;
    }

    /** Sand or gravel above drops in after a break: count it as more breaking. */
    private double fallingAbove(int x, int y, int z) {
        double cost = 0;
        for (int yy = y + 1; yy <= y + 4; yy++) {
            int e = this.r.entry(x, yy, z);
            if (!Nav.has(e, Nav.F_FALLS)) {
                break;
            }
            cost += this.o.breakTime().ticks(e) + Costs.BREAK_DELAY;
        }
        return cost;
    }

    /** Lava or something hurtful beside the feet or head, and dangerous mobs near by. */
    private double hazard(int x, int y, int z) {
        double cost = 0;
        for (int dy = 0; dy <= 1; dy++) {
            for (int d = 0; d < 4; d++) {
                int e = this.r.entry(x + CARD_X[d], y + dy, z + CARD_Z[d]);
                if (Nav.has(e, Nav.F_LAVA | Nav.F_FIRE)) {
                    cost = Math.max(cost, Costs.NEAR_LAVA);
                } else if (Nav.has(e, Nav.F_AVOID)) {
                    cost = Math.max(cost, Costs.NEAR_AVOID);
                }
            }
        }
        int under = this.r.entry(x, y - 1, z);
        if (Nav.has(under, Nav.F_AVOID)) {
            return INF;
        }
        return this.o.mobs() == null ? cost : cost + this.o.mobs().cost(x, y, z);
    }

    /** Passable without breaking or opening anything. */
    private boolean free(int x, int y, int z) {
        return this.free(this.r.entry(x, y, z));
    }

    private boolean free(int e) {
        return Nav.passable(e, false);
    }

    private boolean blocked(int x, int y, int z) {
        return this.o.blocked() != null && this.o.blocked().test(Pos.pack(x, y, z));
    }

    private boolean noPlace(int x, int y, int z) {
        return this.o.noBreak() != null && this.o.noBreak().test(Pos.pack(x, y, z));
    }

    /** A growable list of longs. */
    static final class LongList {
        private long[] data = new long[8];
        private int size;

        void add(long v) {
            if (this.size == this.data.length) {
                this.data = Arrays.copyOf(this.data, this.size * 2);
            }
            this.data[this.size++] = v;
        }

        void clear() {
            this.size = 0;
        }

        long[] toArray() {
            return Arrays.copyOf(this.data, this.size);
        }
    }
}
