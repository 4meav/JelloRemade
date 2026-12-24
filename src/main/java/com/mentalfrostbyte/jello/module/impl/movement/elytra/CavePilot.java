package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Elytra Autopilot's pilot under a roof (the Nether, CR-B5-ELYTRA-NETHER). {@link CaveRoute} finds the way through what is
 * loaded; each tick this one flies a few dozen ways of steering along it ahead in {@link GlideModel}, for two seconds
 * each, and takes the best that meets no rock and no lava. Rockets go in where a try with one comes out ahead: low,
 * slow, or nothing else gets clear. Landing works the same way, with tries that end on safe ground near the spot, sinking
 * slowly enough to do no damage.
 *
 * <p>Pure Java, like {@link FlightPilot}: the module feeds it the game, the tests feed it made-up caves.
 */
final class CavePilot extends FlightPilot {
    static final float TURN = 10.0F;
    static final float TILT = 8.0F;
    /** Ticks each try is flown ahead. */
    private static final int AHEAD = 40;
    private static final int LAND_AHEAD = 110;
    /** The least and most ticks a rocket of one gunpowder burns; ten more for each further one. */
    static final int SHORT_BURN = 20;
    static final int LONG_BURN = 31;
    private static final int PLAN_EVERY = 20;
    /** Cells of a way looked at in a tick, so that planning never shows as a hitch: a whole one takes ten ticks at most. */
    private static final int PLAN_STEP = 4000;
    /** A bump slower than this does no damage. */
    private static final double SAFE_BUMP = 0.28;
    private static final double BUMP = 400;
    private static final double LAVA = 4000;
    /** Ticks a fired rocket may take to show up. */
    private static final int ROCKET_LAG = 5;
    /** Blocks of way left when the landing starts. */
    private static final double LAND_FROM = 44;
    /** Height over the spot the way leads to. */
    private static final int OVER_SPOT = 7;
    /** Room over a spot, and round it. */
    private static final int HEADROOM = 8;
    private static final int SPOT_ROOM = 2;
    private static final int NEAR_RADIUS = 48;
    /** Floors round the place it asks for a way to before it starts over: the nearest may all be behind rock. */
    private static final int MOST_SPOTS = 30;
    /** What a trip estimate takes as the height it cruises over the floor. */
    static final int OVER_GROUND = 16;
    /** Height, with speed counted as the height it could buy, that is comfortable to cruise at. */
    private static final double CRUISE_ENERGY = 74;
    private static final double SPEED_HEIGHT = 6.25;
    private static final double ROCKET_COST = 28;
    private static final double SPARE_COST = 90;
    private static final double CRASH = 1000;
    /** Ticks without getting nearer before it gives up and lands. */
    private static final int NO_PROGRESS = 900;
    private static final int NO_WAY = 100;

    private static final float FOLLOW = Float.NaN;
    private static final float[] SIDES = {0, -25, 25, -60, 60, -110, 110};
    private static final float[] PITCHES = {FOLLOW, -30, 0, 25, LAND_PITCH};
    private static final float[] ROCKET_PITCHES = {FOLLOW, -30, -55, 0};
    private static final float[] LAND_SIDES = {0, -40, 40, -90, 90, 180};
    private static final float[] LAND_FIRST = {-20, 0, 25, DROP_PITCH};
    private static final int[] LAND_AFTER = {10, 22, 38};

    private final Config config;
    private final CaveView view;
    private final CaveRoute route;
    /** Whether there is a way to {@link #asked}. */
    private final CaveRoute spotRoute;
    /** The landing spot it looks for a way to. */
    private LandingFinder.@Nullable Spot asked;
    private int lookedAt;
    /** The place's height, or NaN when only its column is known. */
    private final double targetY;
    private Phase phase = Phase.TAKE_OFF;
    private Note note = Note.NONE;
    private Result result = Result.NONE;
    private LandingFinder.@Nullable Spot spot;
    private boolean emergency;
    private int ticks;
    private int flightTicks;
    private int glideTicks;
    private int rocketWait;
    private int burning;
    /** Ticks left in which a rocket just fired may still show up. */
    private int coming;
    private int rocketsFired;
    private boolean lastJump;
    private int groundJumps;
    private int takeOffs;
    private int noWay;
    private int plans;
    private int noSpot;
    private double nearest = Double.MAX_VALUE;
    private int nearestAt;
    private final List<double[]> been = new ArrayList<>();
    /** Landing spots asked for a way to so far, without one: the next search goes on from there. */
    private int spotsAsked;

    private double[][] way = new double[0][];
    /** Blocks of way left at each point. */
    private double[] left = new double[0];
    private boolean arrives;
    private int at;
    private int plannedAt = -PLAN_EVERY;
    private float lastSide;
    private float lastPitch;
    /** Ticks more than one gunpowder's that the rockets at hand burn. */
    private int extraBurn;
    /** The look for each tick of the last safe way flown ahead, from {@link #keptAt} on: what to do when nothing new is safe. */
    private float[] keptYaw = new float[0];
    private float[] keptPitch = new float[0];
    private int keptAt;
    private final float[] triedYaw = new float[LAND_AHEAD];
    private final float[] triedPitch = new float[LAND_AHEAD];

    CavePilot(Config config, double targetX, double targetY, double targetZ, CaveView view) {
        super(config, targetX, targetZ);
        this.config = config;
        this.targetY = targetY;
        this.view = view;
        this.route = new CaveRoute(view);
        this.spotRoute = new CaveRoute(this.route);
    }

    private CavePilot(double targetX, double targetZ, CaveRoute looked, CaveView view) {
        super(new Config(0, true, 0, 0), targetX, targetZ);
        this.config = new Config(0, true, 0, 0);
        this.targetY = Double.NaN;
        this.view = view;
        this.route = looked;
        this.spotRoute = looked;
    }

    @Override
    public Phase phase() {
        return this.phase;
    }

    @Override
    public Note note() {
        return this.note;
    }

    @Override
    public Result result() {
        return this.result;
    }

    @Override
    public LandingFinder.@Nullable Spot spot() {
        return this.spot;
    }

    @Override
    public CruisePlanner.@Nullable Plan plan() {
        return null;
    }

    @Override
    public Course course() {
        return Course.STRAIGHT;
    }

    @Override
    public boolean spotProvisional(TerrainView terrain) {
        return false;
    }

    @Override
    public boolean emergency() {
        return this.emergency;
    }

    @Override
    public int rocketsFired() {
        return this.rocketsFired;
    }

    @Override
    public int landY(TerrainView terrain) {
        return this.spot != null ? this.spot.y() : Double.isNaN(this.targetY) ? TerrainView.UNKNOWN : (int) this.targetY;
    }

    @Override
    double destX() {
        return this.spot != null ? this.spot.x() + 0.5 : this.targetX();
    }

    @Override
    double destZ() {
        return this.spot != null ? this.spot.z() + 0.5 : this.targetZ();
    }

    /** How many gunpowder the rockets at hand have. */
    void rocketPower(int gunpowder) {
        this.extraBurn = 10 * Math.max(0, gunpowder - 1);
    }

    /** The way ahead, from the player on. */
    List<double[]> ahead() {
        return List.of(this.way).subList(Math.min(this.at, this.way.length), this.way.length);
    }

    /** There is a way on from (x, y, z), and room to open the wings there. */
    static boolean canTakeOff(CaveView view, double x, double y, double z, double tx, double tz) {
        return canTakeOff(view, new CaveRoute(view), x, y, z, tx, tz);
    }

    private static boolean canTakeOff(CaveView view, CaveRoute route, double x, double y, double z, double tx, double tz) {
        return room(view, (int) Math.floor(x), feet(y), (int) Math.floor(z))
                && new CavePilot(tx, tz, route, view).clear(x, y, z);
    }

    /** There is a way on from standing at (x, y, z), and a first rocket gets on it without hitting anything. */
    private boolean clear(double x, double y, double z) {
        Input up = new Input(x, y + 1, z, 0, -0.05, 0, 0, -50, false, true, false, false, 64, 400);
        this.planNow(up);
        if (this.way.length < 2) {
            return false;
        }
        double[] to = this.way[Math.min(3, this.way.length - 1)];
        this.best = Double.MAX_VALUE;
        this.trySides(new Input(x, y + 1, z, 0, -0.05, 0, GlideModel.yawTowards(to[0] - x, to[2] - z), -50, false, true, false, false, 64,
                400), AHEAD, true, 0);
        return this.best < BUMP;
    }

    /**
     * Where to walk to for a take-off from near (x, y, z): the nearest floor within {@code radius} with room and a way on,
     * one to walk to in the open before any behind rock; or null when there is none, or when right here will do.
     */
    static LandingFinder.@Nullable Spot takeOffSpot(CaveView view, double x, double y, double z, double tx, double tz, int radius) {
        CaveRoute route = new CaveRoute(view);
        if (canTakeOff(view, route, x, y, z, tx, tz)) {
            return null;
        }
        int bx = (int) Math.floor(x);
        int by = feet(y);
        int bz = (int) Math.floor(z);
        List<int[]> floors = walkable(view, bx, by, bz, 2 * radius);
        floors.sort((a, b) -> Boolean.compare(b[3] == 1, a[3] == 1)); // the roomy ones first, each nearest first
        LandingFinder.Spot near = firstClear(view, route, floors, tx, tz, 16);
        if (near != null) {
            return near;
        }
        floors.clear();
        for (int dx = -radius; dx <= radius; dx += 2) {
            for (int dz = -radius; dz <= radius; dz += 2) {
                for (int dy = -12; dy <= 16; dy++) {
                    if (view.cell(bx + dx, by + dy - 1, bz + dz) == CaveView.FLOOR && room(view, bx + dx, by + dy, bz + dz)) {
                        floors.add(new int[]{bx + dx, by + dy, bz + dz, dx * dx + dz * dz + 4 * dy * dy});
                    }
                }
            }
        }
        floors.sort((a, b) -> Integer.compare(a[3], b[3]));
        return firstClear(view, route, floors, tx, tz, 8);
    }

    /** The block the feet are in; on soul sand and mud they stand a little into the ground. */
    private static int feet(double y) {
        return (int) Math.floor(y + 0.2);
    }

    private static LandingFinder.@Nullable Spot firstClear(CaveView view, CaveRoute route, List<int[]> floors, double tx, double tz, int most) {
        int asked = 0;
        List<int[]> tried = new ArrayList<>();
        for (int[] f : floors) {
            if (tried.stream().anyMatch(t -> Math.abs(f[0] - t[0]) + Math.abs(f[2] - t[2]) + Math.abs(f[1] - t[1]) < 7)) {
                continue;
            }
            tried.add(f);
            if (canTakeOff(view, route, f[0] + 0.5, f[1], f[2] + 0.5, tx, tz)) {
                return new LandingFinder.Spot(f[0], f[1], f[2], TerrainView.Surface.SOLID, SPOT_ROOM, true);
            }
            if (++asked >= most) {
                break;
            }
        }
        return null;
    }

    /** The floors with {@link #room} there is an open walk to, nearest walk first: steps up one, drops of up to three. */
    private static List<int[]> walkable(CaveView view, int x, int y, int z, int radius) {
        List<int[]> found = new ArrayList<>();
        ArrayDeque<int[]> open = new ArrayDeque<>();
        LongOpenHashSet seen = new LongOpenHashSet();
        open.add(new int[]{x, y, z});
        while (!open.isEmpty() && seen.size() < 12_000) {
            int[] at = open.poll();
            if (room(view, at[0], at[1], at[2])) {
                found.add(new int[]{at[0], at[1], at[2], roomy(view, at[0], at[1], at[2]) ? 1 : 0});
            }
            for (int side = 0; side < 4; side++) {
                int nx = at[0] + (side == 0 ? 1 : side == 1 ? -1 : 0);
                int nz = at[2] + (side == 2 ? 1 : side == 3 ? -1 : 0);
                if (Math.abs(nx - x) > radius || Math.abs(nz - z) > radius || view.cell(nx, at[1] + 1, nz) != CaveView.OPEN) {
                    continue;
                }
                int ny = at[1];
                if (view.cell(nx, ny, nz) != CaveView.OPEN) {
                    ny++;
                    if (view.cell(nx, ny + 1, nz) != CaveView.OPEN || view.cell(at[0], ny + 1, at[2]) != CaveView.OPEN) {
                        continue;
                    }
                } else {
                    while (ny > at[1] - 3 && view.cell(nx, ny - 1, nz) == CaveView.OPEN) {
                        ny--;
                    }
                }
                if (view.cell(nx, ny - 1, nz) == CaveView.FLOOR && seen.add(BlockPos.asLong(nx, ny, nz))) {
                    open.add(new int[]{nx, ny, nz});
                }
            }
        }
        return found;
    }

    /** Open two blocks round over the head too, and twice as high over the middle. */
    private static boolean roomy(CaveView view, int x, int y, int z) {
        for (int dy = 2; dy < 2 * HEADROOM; dy++) {
            int r = dy < HEADROOM ? 2 : 1;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (view.cell(x + dx, y + dy, z + dz) != CaveView.OPEN) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** Open air over a spot to stand on: {@link #HEADROOM} up, a block round. */
    static boolean room(CaveView view, int x, int y, int z) {
        for (int dy = 0; dy < HEADROOM; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (view.cell(x + dx, y + dy, z + dz) != CaveView.OPEN && (dy > 1 || dx == 0 && dz == 0)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    @Override
    public void landNow(TerrainView terrain, Input in, Note why) {
        if (this.phase == Phase.DONE || this.phase == Phase.TAKE_OFF) {
            this.finish(Result.NONE);
            return;
        }
        this.emergency = true;
        this.note = why;
        this.noSpot = 0;
        this.spotsAsked = 0;
        this.asked = null;
        this.spot = null;
        this.findNear(in);
    }

    @Override
    public void stopHere(TerrainView terrain, Input in) {
        this.landNow(terrain, in, Note.STOPPED);
    }

    @Override
    public Output tick(Input in, TerrainView terrain) {
        this.ticks++;
        if (this.phase == Phase.DONE) {
            return this.release(in);
        }
        this.burning = in.rocketAttached() ? this.burning + 1 : 0;
        if (in.rocketAttached()) {
            this.rocketWait = Math.max(this.rocketWait, ROCKET_GAP);
        } else if (this.rocketWait > 0) {
            this.rocketWait--;
        }
        this.coming = in.rocketAttached() ? 0 : Math.max(0, this.coming - 1);
        this.glideTicks = in.gliding() ? this.glideTicks + 1 : 0;
        if (this.phase == Phase.TAKE_OFF) {
            this.flightTicks = 0;
            return this.takeOff(in);
        }
        this.flightTicks++;
        if (in.onGround() || in.inFluid()) {
            boolean far = this.distance(in.x(), in.z()) > SEARCH_RADIUS && !this.emergency;
            if (!in.inFluid() && far && this.rockets(in, false) && room(this.view, (int) Math.floor(in.x()), feet(in.y()),
                    (int) Math.floor(in.z())) && ++this.takeOffs <= TAKE_OFF_TRIES) {
                // Touched down on the way: up again.
                this.phase = Phase.TAKE_OFF;
                this.groundJumps = 0;
                return this.release(in);
            }
            this.finish(Result.LANDED);
            return this.release(in);
        }
        if (!this.emergency) {
            this.watch(in, terrain);
        }
        this.lookForSpot(in);
        if (this.ticks - this.plannedAt >= PLAN_EVERY || !this.route.planning() && this.way.length - this.at < 6 && !this.arrives) {
            this.plan(in);
        }
        if (this.route.planning() && this.route.step(PLAN_STEP)) {
            this.take(in, this.route.way());
        }
        if (this.phase == Phase.DONE) {
            return this.release(in);
        }
        this.follow(in.x(), in.y(), in.z());
        boolean land = this.spot != null && (this.way.length == 0 || this.arrives && this.left[this.at] < LAND_FROM);
        this.phase = land ? Phase.LAND : this.spot != null && this.arrives && this.left[this.at] < 2 * LAND_FROM ? Phase.DESCEND
                : Phase.CRUISE;
        if (!in.gliding()) {
            return this.out(in, in.yaw(), Math.min(in.pitch(), 0), !this.lastJump, false);
        }
        // Not while a rocket may push: when it burns out can't be told, and a landing has no room for that.
        return land && !this.pushed(in) ? this.land(in) : this.fly(in);
    }

    /** Reasons to land early: a worn elytra, no more rockets down low, no way on. */
    private void watch(Input in, TerrainView terrain) {
        this.note = Note.NONE;
        double d = this.distance(in.x(), in.z());
        if (d < this.nearest - 8) {
            this.nearest = d;
            this.nearestAt = this.ticks;
        }
        double under = this.floorUnder(in);
        if (in.elytraUses() <= Math.max(this.config.landBelowUses(), TripEstimate.secondsToLand(under) + 8)) {
            this.landNow(terrain, in, Note.ELYTRA_LOW);
        } else if (this.noWay > NO_WAY || this.ticks - this.nearestAt > NO_PROGRESS) {
            this.landNow(terrain, in, Note.NO_PROGRESS);
        } else if (!this.rockets(in, false) && !in.rocketAttached()) {
            this.note = Note.OUT_OF_ROCKETS;
            double glide = (in.y() + SPEED_HEIGHT * in.speed() * in.speed() - in.y() + under) * 6;
            if (glide < 60 && (this.way.length == 0 || this.left[this.at] > glide)) {
                this.landNow(terrain, in, Note.LANDING_SHORT);
            }
        }
    }

    private double floorUnder(Input in) {
        int x = (int) Math.floor(in.x());
        int z = (int) Math.floor(in.z());
        int y = (int) Math.floor(in.y());
        for (int down = 0; down < 128; down++) {
            if (this.view.cell(x, y - down, z) != CaveView.OPEN) {
                return down;
            }
        }
        return 128;
    }

    // ---- the way ---------------------------------------------------------------------------------------------------

    /** Works the way out at once: before the flight, when nothing can go on without it. */
    private void planNow(Input in) {
        this.plan(in);
        if (this.route.planning()) {
            this.route.step(Integer.MAX_VALUE);
            this.take(in, this.route.way());
        }
    }

    /** Starts on a new way from here; {@link #take} has it when it is worked out. */
    private void plan(Input in) {
        this.plannedAt = this.ticks;
        double[] here = {in.x(), in.y(), in.z()};
        if (this.been.isEmpty() || CaveRoute.distance(this.been.get(this.been.size() - 1), here) > 20) {
            this.been.add(here);
        }
        // What was just flown through is behind, not a place to keep away from.
        List<double[]> before = this.been.size() > 3 ? this.been.subList(Math.max(0, this.been.size() - 60), this.been.size() - 3) : List.of();
        LandingFinder.Spot to = this.spot;
        if (to != null) {
            this.route.begin(in.x(), in.y(), in.z(), to.x() + 0.5, to.y() + OVER_SPOT, to.z() + 0.5, true, before);
        } else {
            this.route.begin(in.x(), in.y(), in.z(), this.targetX(), 0, this.targetZ(), false, before);
        }
        if (!this.route.planning()) {
            this.take(in, null); // shut in: no way
        }
    }

    /** Flies on along the way just worked out. */
    private void take(Input in, CaveRoute.@Nullable Way found) {
        if (found == null) {
            this.noWay += PLAN_EVERY;
            this.route.forget();
            return;
        }
        if (++this.plans % 10 == 0) {
            // Blocks change: look again now and then.
            this.route.forget();
        }
        this.noWay = 0;
        this.way = found.points().toArray(new double[0][]);
        this.arrives = found.arrives();
        this.left = new double[this.way.length];
        for (int i = this.way.length - 2; i >= 0; i--) {
            this.left[i] = this.left[i + 1] + CaveRoute.distance(this.way[i], this.way[i + 1]);
        }
        this.at = 0;
        double near = Double.MAX_VALUE;
        for (int i = 0; i < Math.min(this.way.length, 12); i++) { // it flew on while this was worked out
            double d = square(this.way[i], in.x(), in.y(), in.z());
            if (d < near) {
                near = d;
                this.at = i;
            }
        }
    }

    private void follow(double x, double y, double z) {
        this.at = this.along(this.at, x, y, z);
    }

    /** The point of the way nearest (x, y, z), from point {@code i} on. */
    private int along(int i, double x, double y, double z) {
        int best = i;
        double nearest = i < this.way.length ? square(this.way[i], x, y, z) : 0;
        for (int k = i + 1; k < Math.min(this.way.length, i + 5); k++) {
            double d = square(this.way[k], x, y, z);
            if (d < nearest) {
                nearest = d;
                best = k;
            }
        }
        return best;
    }

    private static double square(double[] p, double x, double y, double z) {
        return (p[0] - x) * (p[0] - x) + (p[1] - y) * (p[1] - y) + (p[2] - z) * (p[2] - z);
    }

    // ---- where to land ---------------------------------------------------------------------------------------------

    private void lookForSpot(Input in) {
        LandingFinder.Spot found = null;
        CaveRoute.Way way = null;
        if (this.asked != null) {
            if (!this.spotRoute.step(this.emergency ? 2 * PLAN_STEP : PLAN_STEP)) {
                return;
            }
            way = this.spotRoute.way();
            if (way != null && way.arrives()) {
                found = this.asked;
                this.spotsAsked = 0;
            }
            this.asked = null;
        } else if (this.ticks % 10 != 0) {
            return;
        }
        int since = this.ticks - this.lookedAt;
        this.lookedAt = this.ticks;
        if (this.emergency) {
            if (found != null) {
                this.land(in, found, way);
            } else if (this.spot == null) {
                this.findNear(in);
                if (this.spot == null && this.asked == null && (this.noSpot += Math.min(since, 20)) > STUCK_TICKS) {
                    this.finish(Result.NO_LANDING);
                }
            }
            return;
        }
        double d = this.distance(in.x(), in.z());
        if (d > 110 || this.spot != null && (this.phase == Phase.LAND || this.miss(this.spot) < 8)) {
            return;
        }
        if (found != null) {
            if (this.spot == null || this.miss(found) < this.miss(this.spot) - 4) {
                this.land(in, found, way);
            }
            return;
        }
        boolean wide = this.noSpot > 200;
        this.ask(in, this.targetX(), Double.isNaN(this.targetY) ? in.y() : this.targetY, this.targetZ(),
                wide ? WIDE_RADIUS : SEARCH_RADIUS, Double.isNaN(this.targetY) ? 0.5 : 1.5);
        if (this.spot == null && d < NEAR_RADIUS) {
            this.noSpot += Math.min(since, 20);
            this.note = wide ? Note.NO_GOOD_SPOT : Note.FINDING_SPOT;
            if (this.noSpot > STUCK_TICKS) {
                this.landNow(new CaveGround(), in, Note.LANDING_SHORT);
            }
        }
    }

    private void land(Input in, LandingFinder.Spot spot, CaveRoute.Way way) {
        this.spot = spot;
        this.route.cancel(); // it leads elsewhere
        this.plannedAt = this.ticks;
        this.take(in, way);
    }

    /** How far off the place a spot is; a wrong floor counts more than a few blocks across. */
    private double miss(LandingFinder.Spot spot) {
        return spot.distanceTo(this.targetX(), this.targetZ()) + (Double.isNaN(this.targetY) ? 0 : 1.5 * Math.abs(spot.y() - this.targetY));
    }

    private void findNear(Input in) {
        this.ask(in, in.x(), in.y() - 12, in.z(), NEAR_RADIUS, 0.5);
    }

    /**
     * Asks for a way to the nearest flat, safe floor to (cx, cy, cz) not asked for yet; {@code up}: what a block of height
     * counts.
     */
    private void ask(Input in, double cx, double cy, double cz, int radius, double up) {
        record Try(int x, int y, int z, double far) {
        }
        List<Try> tries = new ArrayList<>();
        int bx = (int) Math.floor(cx);
        int bz = (int) Math.floor(cz);
        for (int dx = -radius; dx <= radius; dx += 2) {
            for (int dz = -radius; dz <= radius; dz += 2) {
                double flat = Math.hypot(dx, dz);
                if (flat > radius) {
                    continue;
                }
                int open = 0;
                for (int y = 124; y > 2; y--) {
                    int c = this.view.cell(bx + dx, y, bz + dz);
                    if (c == CaveView.OPEN) {
                        open++;
                        continue;
                    }
                    if (c == CaveView.FLOOR && open >= HEADROOM && this.flat(bx + dx, y + 1, bz + dz)) {
                        tries.add(new Try(bx + dx, y + 1, bz + dz, flat + up * Math.abs(y + 1 - cy)));
                    }
                    open = 0;
                }
            }
        }
        tries.sort((a, b) -> Double.compare(a.far(), b.far()));
        List<Try> asked = new ArrayList<>();
        for (Try t : tries) {
            if (asked.stream().anyMatch(a -> Math.hypot(t.x() - a.x(), t.z() - a.z()) < 6 && Math.abs(t.y() - a.y()) < 6)) {
                continue;
            }
            asked.add(t);
            if (asked.size() <= this.spotsAsked) {
                continue;
            }
            this.spotsAsked = asked.size() >= (this.emergency ? 6 : MOST_SPOTS) ? 0 : asked.size();
            this.asked = new LandingFinder.Spot(t.x(), t.y(), t.z(), TerrainView.Surface.SOLID, SPOT_ROOM, true);
            this.spotRoute.begin(in.x(), in.y(), in.z(), t.x() + 0.5, t.y() + OVER_SPOT, t.z() + 0.5, true, List.of());
            return;
        }
        this.spotsAsked = 0;
    }

    /** Level ground round (x, y, z), give or take a block, with nothing that burns near. */
    private boolean flat(int x, int y, int z) {
        for (int dx = -SPOT_ROOM; dx <= SPOT_ROOM; dx++) {
            for (int dz = -SPOT_ROOM; dz <= SPOT_ROOM; dz++) {
                if (this.view.cell(x + dx, y + 1, z + dz) != CaveView.OPEN || this.view.cell(x + dx, y + 2, z + dz) != CaveView.OPEN) {
                    return false;
                }
                int c = this.view.cell(x + dx, y - 1, z + dz);
                if (c != CaveView.FLOOR && (c != CaveView.OPEN || this.view.cell(x + dx, y - 2, z + dz) != CaveView.FLOOR)) {
                    return false;
                }
            }
        }
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                for (int dy = -3; dy <= 1; dy++) {
                    if (this.view.cell(x + dx, y + dy, z + dz) == CaveView.HAZARD) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    // ---- flying ----------------------------------------------------------------------------------------------------

    private Output takeOff(Input in) {
        if (this.way.length == 0 || this.ticks - this.plannedAt >= PLAN_EVERY) {
            Input up = new Input(in.x(), in.y() + 4, in.z(), 0, 0, 0, in.yaw(), in.pitch(), false, false, false, false, 0, 0);
            this.planNow(up);
        }
        double[] to = this.way.length == 0 ? new double[]{this.targetX(), 0, this.targetZ()} : this.way[Math.min(3, this.way.length - 1)];
        float yaw = GlideModel.yawTowards(to[0] - in.x(), to[2] - in.z());
        if (in.gliding()) {
            this.phase = Phase.CRUISE;
            this.nearestAt = this.ticks;
            return this.fly(in);
        }
        boolean jump;
        if (in.onGround()) {
            if (Math.abs(GlideModel.angleDiff(in.yaw(), yaw)) > 15 || in.pitch() > -40) {
                // Look the way out first: the first rocket goes where the player looks.
                return this.out(in, yaw, -50, false, false);
            }
            jump = !this.lastJump;
            if (jump && ++this.groundJumps > TAKE_OFF_TRIES) {
                this.finish(this.takeOffs > 0 ? Result.LANDED : Result.CANT_OPEN_WINGS);
                return this.release(in);
            }
        } else {
            jump = !this.lastJump && in.vy() < 0.25;
        }
        return this.out(in, yaw, -50, jump, false);
    }

    private Output fly(Input in) {
        this.best = Double.MAX_VALUE;
        this.bestFire = false;
        this.trySides(in, AHEAD, false, 0);
        if (this.best >= BUMP) {
            this.trySides(in, 9, false, 0);
        }
        boolean ready = in.gliding() && !in.rocketAttached() && this.coming == 0 && this.rocketWait == 0
                && this.glideTicks >= GLIDE_BEFORE_ROCKET;
        if (ready && (this.rockets(in, false) || this.best >= BUMP && this.rockets(in, true))) {
            this.trySides(in, AHEAD, true, this.rockets(in, false) ? ROCKET_COST : SPARE_COST);
        }
        if (this.best >= CRASH && this.note == Note.NONE) {
            this.note = Note.PULLING_UP;
        }
        return this.go(in);
    }

    /** Does the best try, or when that hits something, what was safe before. */
    private Output go(Input in) {
        this.keptAt++;
        if (this.best >= BUMP && this.keptAt < this.keptYaw.length && this.check(in, this.keptYaw, this.keptPitch, this.keptAt, false) < this.best) {
            return this.out(in, this.keptYaw[this.keptAt], this.keptPitch[this.keptAt], false, false);
        }
        this.lastSide = this.bestSide;
        this.lastPitch = this.bestPitch;
        this.keptYaw = this.nextYaw;
        this.keptPitch = this.nextPitch;
        this.keptAt = 0;
        return this.out(in, this.keptYaw[0], this.keptPitch[0], false, this.bestFire);
    }

    /** Flies a look worked out before with every way its rocket may burn; what the worst of them hits. */
    private double check(Input in, float[] yaws, float[] pitches, int from, boolean fire) {
        double worst = this.replay(in, yaws, pitches, from, this.burnLeft(in, fire, true), fire ? 1 : 0);
        if (fire || this.pushed(in)) {
            worst = Math.max(worst, this.replay(in, yaws, pitches, from, this.burnLeft(in, fire, false), fire ? 1 : 0));
        }
        if (fire || this.coming > 0) {
            worst = Math.max(worst, this.replay(in, yaws, pitches, from, this.burnLeft(in, fire, true), fire ? 3 : 2));
        }
        return worst;
    }

    private boolean pushed(Input in) {
        return in.rocketAttached() || this.coming > 0;
    }

    private double best;
    private float bestSide;
    private float bestPitch;
    private boolean bestFire;

    /** Tries every side and pitch, off the way for {@code until} ticks and along it from there. */
    private void trySides(Input in, int until, boolean fire, double cost) {
        for (float s : SIDES) {
            if (until < AHEAD && s == 0) {
                continue;
            }
            for (float p : fire ? ROCKET_PITCHES : PITCHES) {
                double more = cost + this.change(s, p);
                double score = more + this.tryFlying(in, s, p, until, fire);
                if (score >= this.best) {
                    continue;
                }
                float[] yaws = Arrays.copyOf(this.triedYaw, AHEAD);
                float[] pitches = Arrays.copyOf(this.triedPitch, AHEAD);
                if (fire || this.pushed(in)) {
                    // It may burn out sooner, or start pushing later: the same look has to be safe then too.
                    score = Math.max(score, this.check(in, yaws, pitches, 0, fire));
                }
                // A rocket goes in only when its whole burn is clear.
                if (score < this.best && (!fire || score - cost < BUMP || this.best >= LAVA)) {
                    this.best = score;
                    this.bestSide = s;
                    this.bestPitch = p;
                    this.bestFire = fire;
                    this.nextYaw = yaws;
                    this.nextPitch = pitches;
                }
            }
        }
    }

    private float[] nextYaw = new float[0];
    private float[] nextPitch = new float[0];

    /** A little against swinging from one try to another. */
    private double change(float side, float pitch) {
        return (side == this.lastSide ? 0 : 1) + (Float.compare(pitch, this.lastPitch) == 0 ? 0 : 1);
    }

    private double[] aim(int i) {
        return this.way.length == 0 ? new double[]{this.targetX(), 70, this.targetZ()} : this.way[Math.min(this.way.length - 1, i + 4)];
    }

    private float yaw(double[] aim, double x, double z, float side, float now) {
        double dx = aim[0] - x;
        double dz = aim[2] - z;
        return (dx * dx + dz * dz < 4 ? now : GlideModel.yawTowards(dx, dz)) + side;
    }

    private float pitch(double[] aim, double x, double y, double z, float pitch, double speed, boolean pushed) {
        if (!Float.isNaN(pitch)) {
            return pitch;
        }
        float to = (float) -Math.toDegrees(Math.atan2(aim[1] - y, Math.max(4, Math.hypot(aim[0] - x, aim[2] - z))));
        return pushed ? Math.clamp(to, -60, 35) : speed < 0.7 ? Math.clamp(to, 8, 35) : Math.clamp(to, -20, 35);
    }

    private int burnLeft(Input in, boolean fire, boolean longest) {
        int most = this.extraBurn + (longest ? LONG_BURN : SHORT_BURN);
        return fire || this.coming > 0 ? most : in.rocketAttached() ? Math.max(longest ? 2 : 0, most - this.burning) : 0;
    }

    /** Flies one try ahead; the lower the better, {@link #BUMP} and up when it hits something. */
    private double tryFlying(Input in, float side, float pitchBy, int until, boolean fire) {
        double x = in.x();
        double y = in.y();
        double z = in.z();
        GlideModel.Motion v = new GlideModel.Motion(in.vx(), in.vy(), in.vz());
        float yaw = in.yaw();
        float pitch = in.pitch();
        int burn = this.burnLeft(in, fire, true);
        int i = this.at;
        double close = 0;
        for (int t = 0; t < AHEAD; t++) {
            double[] aim = this.aim(i);
            yaw += limit(GlideModel.angleDiff(yaw, this.yaw(aim, x, z, t < until ? side : 0, yaw)), TURN);
            pitch += limit(this.pitch(aim, x, y, z, t < until ? pitchBy : FOLLOW, v.horizontal(), burn > 0) - pitch, TILT);
            this.triedYaw[t] = yaw;
            this.triedPitch[t] = pitch;
            // A fired rocket takes a tick or more to push.
            if (burn > 0 && (!fire || t >= 1)) {
                v = GlideModel.rocket(v, yaw, pitch);
                burn--;
            }
            v = GlideModel.glide(v, yaw, pitch);
            if (this.hits(x, y, z, v, spare(t))) {
                return this.hit(x, y, z, v, t);
            }
            x += v.x();
            y += v.y();
            z += v.z();
            if (t % 5 == 4) {
                i = this.along(i, x, y, z);
                close += this.closeTo(x, y, z);
            }
        }
        double leftOver;
        double wanted = CRUISE_ENERGY;
        if (this.way.length == 0) {
            leftOver = Math.hypot(this.targetX() - x, this.targetZ() - z);
        } else {
            double[] p = this.way[i];
            leftOver = this.left[i] + Math.sqrt(square(p, x, y, z));
            if (this.arrives) {
                wanted = Math.min(wanted, this.way[this.way.length - 1][1] + 8 + this.left[i] / 7);
            }
            wanted = Math.max(wanted, p[1] + 4);
        }
        double speed = v.horizontal();
        double energy = y + SPEED_HEIGHT * (speed * speed + v.y() * v.y());
        // Below BUMP whatever the way's length: how far this try got is what counts.
        double got = this.way.length == 0 ? 0 : this.left[this.at] - leftOver;
        return Math.min(BUMP - 1, 150 - got + close * 0.8 + Math.max(0, wanted - energy) * 0.8 + Math.max(0, 0.7 - speed) * 40);
    }

    /** Room asked for round the player, {@code t} ticks ahead: more where there is still time to make it. */
    private static double spare(int t) {
        return t < 3 ? 0.04 : t < 10 ? 0.25 : 0.6;
    }

    /** Flies a look worked out before from its tick {@code from} on; 0 when it meets nothing. */
    private double replay(Input in, float[] yaws, float[] pitches, int from, int burn, int wait) {
        double x = in.x();
        double y = in.y();
        double z = in.z();
        GlideModel.Motion v = new GlideModel.Motion(in.vx(), in.vy(), in.vz());
        float yaw = in.yaw();
        float pitch = in.pitch();
        for (int t = 0; t < AHEAD; t++) {
            int at = Math.min(yaws.length - 1, from + t);
            yaw += limit(GlideModel.angleDiff(yaw, yaws[at]), TURN);
            pitch += limit(pitches[at] - pitch, TILT);
            if (burn > 0 && t >= wait) {
                v = GlideModel.rocket(v, yaw, pitch);
                burn--;
            }
            v = GlideModel.glide(v, yaw, pitch);
            if (this.hits(x, y, z, v, Math.min(0.25, spare(t)))) {
                return this.hit(x, y, z, v, t);
            }
            x += v.x();
            y += v.y();
            z += v.z();
        }
        return 0;
    }

    /** Lava, or anything else that burns, at (x, y, z) or just under it. */
    private boolean lava(double x, double y, double z) {
        for (int bx = (int) Math.floor(x - 1); bx <= (int) Math.floor(x + 1); bx++) {
            for (int bz = (int) Math.floor(z - 1); bz <= (int) Math.floor(z + 1); bz++) {
                for (int by = (int) Math.floor(y - 2); by <= (int) Math.floor(y + 1); by++) {
                    if (this.view.cell(bx, by, bz) == CaveView.HAZARD) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** What hitting something after {@code t} ticks counts: little for a slow bump or a soft touchdown. */
    private double hit(double x, double y, double z, GlideModel.Motion v, int t) {
        if (this.lava(x + v.x(), y + v.y(), z + v.z())) {
            return LAVA + (AHEAD - t) * 20;
        }
        if (v.horizontal() < SAFE_BUMP && v.y() > -0.45 || this.softly(x, y, z, v)) {
            return BUMP + (AHEAD - t) * 5;
        }
        return CRASH + (AHEAD - t) * 20 + v.horizontal() * 100;
    }

    /** How crowded it is round (x, y, z): rock within three blocks, and lava not far under. */
    private double closeTo(double x, double y, double z) {
        int bx = (int) Math.floor(x);
        int by = (int) Math.floor(y);
        int bz = (int) Math.floor(z);
        double n = 0;
        n += this.view.cell(bx - 3, by, bz) != CaveView.OPEN ? 1 : 0;
        n += this.view.cell(bx + 3, by, bz) != CaveView.OPEN ? 1 : 0;
        n += this.view.cell(bx, by, bz - 3) != CaveView.OPEN ? 1 : 0;
        n += this.view.cell(bx, by, bz + 3) != CaveView.OPEN ? 1 : 0;
        n += this.view.cell(bx, by + 3, bz) != CaveView.OPEN ? 1 : 0;
        for (int d = 2; d <= 8; d += 2) {
            int c = this.view.cell(bx, by - d, bz);
            if (c != CaveView.OPEN) {
                n += c == CaveView.HAZARD ? 5 - d / 2.0 : d <= 4 ? 1 : 0;
                break;
            }
        }
        return n;
    }

    /**
     * Moving by {@code v} from (x, y, z) meets anything but air, with {@code spare} blocks round the player. The game moves
     * the player up or down first, then along the longer side and then the shorter, so corners count that way round.
     */
    private boolean hits(double x, double y, double z, GlideModel.Motion v, double spare) {
        double r = 0.3 + spare;
        double low = y - spare;
        double high = y + 0.6 + spare;
        if (this.solid(x - r, Math.min(low, low + v.y()), z - r, x + r, Math.max(high, high + v.y()), z + r)) {
            return true;
        }
        low += v.y();
        high += v.y();
        double nx = x + v.x();
        double nz = z + v.z();
        if (Math.abs(v.x()) < Math.abs(v.z())) {
            return this.solid(x - r, low, Math.min(z, nz) - r, x + r, high, Math.max(z, nz) + r)
                    || this.solid(Math.min(x, nx) - r, low, nz - r, Math.max(x, nx) + r, high, nz + r);
        }
        return this.solid(Math.min(x, nx) - r, low, z - r, Math.max(x, nx) + r, high, z + r)
                || this.solid(nx - r, low, Math.min(z, nz) - r, nx + r, high, Math.max(z, nz) + r);
    }

    private boolean solid(double x0, double y0, double z0, double x1, double y1, double z1) {
        int ex = (int) Math.floor(x1);
        int ey = (int) Math.floor(y1);
        int ez = (int) Math.floor(z1);
        for (int by = (int) Math.floor(y0); by <= ey; by++) {
            for (int bz = (int) Math.floor(z0); bz <= ez; bz++) {
                for (int bx = (int) Math.floor(x0); bx <= ex; bx++) {
                    if (this.view.cell(bx, by, bz) != CaveView.OPEN) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // ---- landing ---------------------------------------------------------------------------------------------------

    private Output land(Input in) {
        this.best = Double.MAX_VALUE;
        this.bestFire = false;
        for (float s : LAND_SIDES) {
            this.tryToLand(in, s, LAND_PITCH, 0);
            for (float p : LAND_FIRST) {
                for (int after : LAND_AFTER) {
                    this.tryToLand(in, s, p, after);
                }
            }
        }
        // Nothing comes down here from this side: fly on, and round for another go.
        return this.best >= BUMP ? this.fly(in) : this.go(in);
    }

    private void tryToLand(Input in, float side, float first, int after) {
        double score = this.tryLanding(in, side, first, after);
        if (score < this.best) {
            this.best = score;
            this.bestSide = side;
            this.bestPitch = first;
            this.nextYaw = this.triedYaw.clone();
            this.nextPitch = this.triedPitch.clone();
        }
    }

    /** Pitch {@code first} for {@code after} ticks, then the slow sink, turning {@code side} degrees off the spot meanwhile. */
    private double tryLanding(Input in, float side, float first, int after) {
        LandingFinder.Spot spot = this.spot;
        double x = in.x();
        double y = in.y();
        double z = in.z();
        GlideModel.Motion v = new GlideModel.Motion(in.vx(), in.vy(), in.vz());
        float yaw = in.yaw();
        float pitch = in.pitch();
        int burn = this.burnLeft(in, false, true);
        for (int t = 0; t < LAND_AHEAD; t++) {
            double dx = spot.x() + 0.5 - x;
            double dz = spot.z() + 0.5 - z;
            if (dx * dx + dz * dz >= 2.25) {
                yaw += limit(GlideModel.angleDiff(yaw, GlideModel.yawTowards(dx, dz) + (t < Math.max(after, 12) ? side : 0)), TURN);
            }
            float to = t < after ? first : v.y() < -0.35 ? LAND_SOFT_PITCH : LAND_PITCH;
            pitch += limit(to - pitch, TILT);
            this.triedYaw[t] = yaw;
            this.triedPitch[t] = pitch;
            if (burn > 0) {
                v = GlideModel.rocket(v, yaw, pitch);
                burn--;
            }
            v = GlideModel.glide(v, yaw, pitch);
            double flat = Math.hypot(x + v.x() - spot.x() - 0.5, z + v.z() - spot.z() - 0.5);
            if (this.hits(x, y, z, v, 0.02)) {
                Arrays.fill(this.triedYaw, t, LAND_AHEAD, yaw);
                Arrays.fill(this.triedPitch, t, LAND_AHEAD, pitch);
                double off = flat + 1.5 * Math.abs(Math.floor(y) - spot.y());
                // A ledge over the spot is no landing: the way goes on down.
                return !this.softly(x, y, z, v) ? CRASH : off > 24 ? BUMP + off : off * 4 + t * 0.05 + v.horizontal() * 5;
            }
            x += v.x();
            y += v.y();
            z += v.z();
        }
        return Math.min(BUMP - 1, 60 + Math.hypot(Math.hypot(x - spot.x(), z - spot.z()), y - spot.y() - 4));
    }

    /** What this move meets is only safe floor under the feet, slowly enough not to hurt. */
    private boolean softly(double x, double y, double z, GlideModel.Motion v) {
        if (v.y() <= -0.45 || v.y() >= 0 || v.horizontal() > 0.9) {
            return false;
        }
        int top = (int) Math.floor(y - 0.02);
        if (y + v.y() >= top) {
            return false;
        }
        for (int bx = (int) Math.floor(x + v.x() - 0.3); bx <= (int) Math.floor(x + v.x() + 0.3); bx++) {
            for (int bz = (int) Math.floor(z + v.z() - 0.3); bz <= (int) Math.floor(z + v.z() + 0.3); bz++) {
                int under = this.view.cell(bx, top - 1, bz);
                if (under == CaveView.HAZARD || under == CaveView.UNKNOWN || this.view.cell(bx, top, bz) != CaveView.OPEN) {
                    return false;
                }
            }
        }
        return this.view.cell((int) Math.floor(x + v.x()), top - 1, (int) Math.floor(z + v.z())) == CaveView.FLOOR;
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------

    private boolean rockets(Input in, boolean spare) {
        return this.config.rockets() && in.rockets() > (spare ? 0 : this.config.keepSpare());
    }

    private void finish(Result result) {
        this.phase = Phase.DONE;
        this.result = result;
    }

    private Output release(Input in) {
        this.lastJump = false;
        return new Output(in.yaw(), in.pitch(), false, false);
    }

    private Output out(Input in, float yaw, float pitch, boolean jump, boolean fire) {
        this.lastJump = jump;
        if (fire) {
            this.rocketWait = ROCKET_WAIT;
            this.coming = ROCKET_LAG;
            this.rocketsFired++;
        }
        return new Output(in.yaw() + limit(GlideModel.angleDiff(in.yaw(), yaw), TURN),
                Math.clamp(in.pitch() + limit(pitch - in.pitch(), TILT), -90.0F, 90.0F), jump, fire);
    }

    private static float limit(float value, float most) {
        return Math.clamp(value, -most, most);
    }

    /** {@link #landNow} asks for a terrain it doesn't use here. */
    private static final class CaveGround implements TerrainView {
        @Override
        public int ground(int x, int z) {
            return UNKNOWN;
        }

        @Override
        public Surface surface(int x, int z) {
            return Surface.NONE;
        }
    }
}
