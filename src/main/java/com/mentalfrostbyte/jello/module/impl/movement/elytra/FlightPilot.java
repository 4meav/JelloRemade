package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import org.jspecify.annotations.Nullable;

/**
 * Elytra Autopilot's pilot: each tick it reads where the player is and what the loaded terrain looks like, and answers
 * with where to look, whether to hold jump and whether to fire a rocket. Those are the only controls: the elytra flies
 * where you look (vanilla {@code updateFallFlyingMovement}), jump opens the wings, and a rocket is the use key.
 *
 * <p>Phases: take off (jump, jump again to open the wings), climb on rockets, cruise at the planner's height towards the
 * landing spot, circle when the chunks ahead aren't loaded, spiral up when a cliff is too steep to climb straight,
 * descend along a slope, then land: a nose-up "parachute" glide at {@link #LAND_PITCH} that sinks about 0.23 blocks a
 * tick, circling the spot slowly and closer as it comes down. Vanilla clamps the fall distance while the sink stays
 * under {@link GlideModel#SAFE_SINK}, so that touchdown does no damage. High above the spot (an emergency landing) it
 * first drops at {@link #DROP_PITCH}, about 0.8 blocks a tick, and eases off {@link #DROP_HEIGHT} blocks up.
 *
 * <p>Pure Java: the module feeds it the game, the tests feed it made-up terrain and {@link GlideModel}.
 */
public final class FlightPilot {
    public static final float YAW_RATE = 8.0F;
    public static final float PITCH_RATE = 6.0F;
    public static final float CLIMB_PITCH = -40.0F;
    /** Straight up: the take-off climb while trees or walls are close, so the rocket pushes nothing sideways. */
    public static final float VERTICAL_PITCH = -85.0F;
    /** Ground within this many blocks of the climb counts as close. */
    public static final int CLOSE = 6;
    public static final float LAND_PITCH = -45.0F;
    /** Used instead of {@link #LAND_PITCH} when the sink gets near {@link GlideModel#SAFE_SINK}. */
    public static final float LAND_SOFT_PITCH = -40.0F;
    /** Steeper still: sinks about 0.8 blocks a tick at walking speed, and settles back to the slow sink within 10 blocks. */
    public static final float DROP_PITCH = -65.0F;
    /** Above this height over the spot the landing drops at {@link #DROP_PITCH}. */
    public static final int DROP_HEIGHT = 20;
    /** Ticks after a rocket ends before the next. */
    public static final int ROCKET_GAP = 4;
    /** Ticks after firing before another may go: the rocket entity takes a moment to show up. */
    public static final int ROCKET_WAIT = 15;
    /** Gliding ticks before the first rocket (the server must see the glide first). */
    public static final int GLIDE_BEFORE_ROCKET = 3;
    public static final int GUARD_TICKS = 40;
    public static final int GUARD_MARGIN = 3;
    /** Look for a landing spot once the target is this close. */
    public static final int SEARCH_START = 192;
    public static final int SEARCH_RADIUS = 32;
    public static final int WIDE_RADIUS = 64;
    /** How far round a flight stopped mid-air looks for land before it settles for water: from the air the glide reaches it. */
    public static final int STOP_RADIUS = 128;
    public static final double DESCENT_SLOPE = 7.0;
    /** Height above the landing spot at which the descent slope meets the landing. */
    public static final int APPROACH_HEIGHT = 12;
    /** Circle radius while waiting: for chunks, or for a landing spot. */
    public static final int HOLD_RADIUS = 40;
    public static final int STUCK_TICKS = 600;
    public static final int TAKE_OFF_TRIES = 4;
    /** The slow circle over the landing spot: wide enough that the view turns gently (about 60° a second). */
    public static final double LAND_CIRCLE = 6.0;
    /** The last leg starts when going straight in would reach the spot lower than this over it. */
    public static final double FINAL_HEIGHT = 1.0;
    /** A climb steeper than this (blocks up per block ahead) is more than a rocket climb manages: spiral up instead. */
    public static final double SPIRAL_SLOPE = 0.8;
    public static final double SPIRAL_EXIT = 0.4;
    public static final int SPIRAL_RADIUS = 24;

    public enum Phase {
        TAKE_OFF,
        CLIMB,
        CRUISE,
        HOLD,
        DESCEND,
        LAND,
        DONE
    }

    /** Why it is doing something unusual, for the card and the chat. */
    public enum Note {
        NONE,
        CHUNKS_NOT_LOADED,
        WAITING_FOR_CHUNKS,
        PULLING_UP,
        CLIMBING,
        OUT_OF_ROCKETS,
        FINDING_SPOT,
        NO_GOOD_SPOT,
        ELYTRA_LOW,
        NO_PROGRESS,
        LANDING_SHORT,
        STOPPED
    }

    public enum Result {
        NONE,
        LANDED,
        CANT_OPEN_WINGS,
        NO_LANDING
    }

    /**
     * @param cruiseHeight  blocks above the highest ground ahead
     * @param rockets       may it fire rockets at all
     * @param keepSpare     rockets kept for the terrain guard and emergencies
     * @param landBelowUses land when the elytra has this many uses (seconds) left
     */
    public record Config(int cruiseHeight, boolean rockets, int keepSpare, int landBelowUses) {
    }

    /**
     * One tick of the player.
     *
     * @param rockets    safe rockets (no stars) in the offhand and hotbar
     * @param elytraUses gliding seconds the worn elytra has left
     */
    public record Input(double x, double y, double z, double vx, double vy, double vz, float yaw, float pitch,
                        boolean onGround, boolean gliding, boolean inFluid, boolean rocketAttached, int rockets,
                        int elytraUses) {
        public double speed() {
            return Math.sqrt(this.vx * this.vx + this.vz * this.vz);
        }
    }

    /** What to do this tick. */
    /**
     * Which way it is going this tick: straight to {@link #destX()}/{@link #destZ()}, or round a circle (a spiral climb
     * beside a cliff, holding for chunks, circling the target or the spot).
     */
    public record Course(Shape shape, double centreX, double centreZ, double radius) {
        static final Course STRAIGHT = new Course(Shape.STRAIGHT, 0.0, 0.0, 0.0);

        public enum Shape {
            STRAIGHT,
            SPIRAL,
            CIRCLE
        }
    }

    public record Output(float yaw, float pitch, boolean jump, boolean fireRocket) {
    }

    private final Config config;
    private final double targetX;
    private final double targetZ;
    private Phase phase = Phase.TAKE_OFF;
    private Note note = Note.NONE;
    private Result result = Result.NONE;
    private LandingFinder.@Nullable Spot spot;
    private boolean emergency;
    private boolean wideSearch;
    private int noSpotTicks;
    private CruisePlanner.@Nullable Plan plan;
    private int ticks;
    private boolean lastJump;
    private int groundJumps;
    private int glideTicks;
    private int rocketWait;
    private int guardTicks;
    private double bestDistance = Double.MAX_VALUE;
    private int lastProgress;
    private double holdX;
    private double holdZ;
    private int rocketsFired;
    private int flightTicks;
    /** Ticks left of a go-around, during which the landing isn't started again. */
    private int goAround;
    private boolean spiral;
    /** The landing's last leg: straight in to the spot, no more circling. */
    private boolean finalLeg;
    private double spiralX;
    private double spiralZ;
    private Course course = Course.STRAIGHT;

    public FlightPilot(Config config, double targetX, double targetZ) {
        this.config = config;
        this.targetX = targetX;
        this.targetZ = targetZ;
    }

    public Phase phase() {
        return this.phase;
    }

    public Note note() {
        return this.note;
    }

    public Result result() {
        return this.result;
    }

    public LandingFinder.@Nullable Spot spot() {
        return this.spot;
    }

    public CruisePlanner.@Nullable Plan plan() {
        return this.plan;
    }

    public Course course() {
        return this.course;
    }

    /** While true, the spot was picked before the ground round the target loaded: a better one may replace it. */
    public boolean spotProvisional(TerrainView terrain) {
        return this.spot != null && this.provisional(terrain);
    }

    public boolean emergency() {
        return this.emergency;
    }

    public int rocketsFired() {
        return this.rocketsFired;
    }

    public double targetX() {
        return this.targetX;
    }

    public double targetZ() {
        return this.targetZ;
    }

    /** Horizontal blocks from {@code (x, z)} to the target. */
    public double distance(double x, double z) {
        return Math.hypot(this.targetX - x, this.targetZ - z);
    }

    /** Ends the trip now and lands at the nearest safe spot (elytra low, the user asked, no progress). */
    public void landNow(TerrainView terrain, Input in, Note why) {
        if (this.phase == Phase.DONE || this.phase == Phase.TAKE_OFF) {
            this.finish(Result.NONE);
            return;
        }
        this.emergency = true;
        this.note = why;
        int x = (int) Math.floor(in.x());
        int z = (int) Math.floor(in.z());
        LandingFinder.Spot near = LandingFinder.find(terrain, x, z, SEARCH_RADIUS);
        if (near == null) {
            near = LandingFinder.findAny(terrain, x, z, WIDE_RADIUS);
        }
        if (near == null) {
            this.finish(Result.NO_LANDING);
            return;
        }
        this.spot = near;
        this.phase = near.distanceTo(in.x(), in.z()) < landDistance(in.speed()) ? Phase.LAND : Phase.DESCEND;
    }

    /**
     * The flight was stopped mid-air: lands now at the nearest safe spot, as {@link #landNow} does, but on dry land when
     * any is loaded within {@link #STOP_RADIUS} (no slide off ice or a beach into the water: nobody is at the keys to
     * swim), else on any land there, and in water only when there is none.
     */
    public void stopHere(TerrainView terrain, Input in) {
        this.landNow(terrain, in, Note.STOPPED);
        LandingFinder.Spot spot = this.spot;
        if (this.phase == Phase.DONE || spot != null && spot.dry()) {
            return;
        }
        int x = (int) Math.floor(in.x());
        int z = (int) Math.floor(in.z());
        LandingFinder.Spot better = LandingFinder.findDry(terrain, x, z, STOP_RADIUS);
        if (better == null && (spot == null || spot.surface() != TerrainView.Surface.SOLID)) {
            LandingFinder.Spot land = LandingFinder.find(terrain, x, z, STOP_RADIUS);
            better = land != null && land.surface() == TerrainView.Surface.SOLID ? land : null;
        }
        if (better != null) {
            this.spot = better;
            this.phase = better.distanceTo(in.x(), in.z()) < landDistance(in.speed()) ? Phase.LAND : Phase.DESCEND;
        }
    }

    public Output tick(Input in, TerrainView terrain) {
        this.ticks++;
        this.course = Course.STRAIGHT;
        if (this.phase == Phase.DONE) {
            return this.release(in);
        }
        if (in.rocketAttached()) {
            this.rocketWait = Math.max(this.rocketWait, ROCKET_GAP);
        } else if (this.rocketWait > 0) {
            this.rocketWait--;
        }
        this.glideTicks = in.gliding() ? this.glideTicks + 1 : 0;

        if (this.phase == Phase.TAKE_OFF) {
            this.flightTicks = 0;
        } else {
            this.flightTicks++;
        }
        if (this.phase != Phase.TAKE_OFF && (in.onGround() || in.inFluid())) {
            if (this.flightTicks < 40 && !in.inFluid()) {
                // the take-off glide didn't hold: jump again
                this.phase = Phase.TAKE_OFF;
            } else {
                this.finish(Result.LANDED);
                return this.release(in);
            }
        }

        if (this.phase != Phase.TAKE_OFF && !this.emergency) {
            int below = terrain.ground((int) Math.floor(in.x()), (int) Math.floor(in.z()));
            double above = TerrainView.known(below) ? in.y() - below : in.y() - (this.spot != null ? this.spot.y() : in.y());
            if (in.elytraUses() <= Math.max(this.config.landBelowUses(), TripEstimate.secondsToLand(above) + 3)) {
                this.landNow(terrain, in, Note.ELYTRA_LOW);
                if (this.phase == Phase.DONE) {
                    return this.release(in);
                }
            }
        }

        // while landing too, until the last leg: chunks that load late can still show a spot nearer the target
        if (this.phase != Phase.TAKE_OFF && !this.finalLeg) {
            this.searchSpot(in, terrain);
            if (this.phase == Phase.DONE) {
                return this.release(in);
            }
        }

        return switch (this.phase) {
            case TAKE_OFF -> this.takeOff(in, terrain);
            case LAND -> this.land(in, terrain);
            default -> this.fly(in, terrain);
        };
    }

    // ---- take-off ----------------------------------------------------------------------------------------------

    private Output takeOff(Input in, TerrainView terrain) {
        float yaw = GlideModel.yawTowards(this.destX() - in.x(), this.destZ() - in.z());
        boolean clear = clearAround(in, terrain);
        float pitch = clear ? -20.0F : VERTICAL_PITCH;
        if (in.gliding()) {
            this.phase = Phase.CLIMB;
            return this.out(in, yaw, clear ? CLIMB_PITCH : VERTICAL_PITCH, false, false);
        }
        boolean jump;
        if (in.onGround()) {
            if (!clear && Math.abs(in.pitch() - pitch) > 10.0F) {
                // look up first: the first rocket goes where the player looks
                return this.out(in, yaw, pitch, false, false);
            }
            jump = !this.lastJump;
            if (jump && ++this.groundJumps > TAKE_OFF_TRIES) {
                this.finish(Result.CANT_OPEN_WINGS);
                return this.release(in);
            }
        } else {
            // the second press, once the jump has slowed: vanilla opens the wings on a fresh press in the air
            jump = !this.lastJump && in.vy() < 0.25;
        }
        return this.out(in, yaw, pitch, jump, false);
    }

    // ---- climb, cruise, hold, descend ----------------------------------------------------------------------------

    private Output fly(Input in, TerrainView terrain) {
        if (this.plan == null || this.ticks % 5 == 0) {
            this.plan = CruisePlanner.plan(terrain, in.x(), in.y(), in.z(), this.destX(), this.destZ(), this.config.cruiseHeight());
        }
        CruisePlanner.Plan plan = this.plan;
        double dest = Math.hypot(this.destX() - in.x(), this.destZ() - in.z());
        double speed = in.speed();
        this.note = this.emergency ? this.note : Note.NONE;

        // transitions
        if (this.phase == Phase.CLIMB && (in.y() >= plan.targetY() - 4
                || !this.hasRockets(in, false) && !in.rocketAttached() && this.rocketWait == 0)) {
            this.phase = Phase.CRUISE;
        }
        if (this.phase == Phase.HOLD && !plan.hold()) {
            this.phase = Phase.CRUISE;
        }
        if (this.phase == Phase.CRUISE && plan.hold() && dest > HOLD_RADIUS * 1.5) {
            this.phase = Phase.HOLD;
            this.holdX = in.x();
            this.holdZ = in.z();
        }
        if ((this.phase == Phase.CRUISE || this.phase == Phase.CLIMB) && this.descentY(terrain, dest, speed) < plan.targetY()) {
            this.phase = Phase.DESCEND;
        }
        boolean waiting = this.spot == null || this.provisional(terrain);
        if (this.goAround > 0) {
            this.goAround--;
        } else if (!waiting && (this.phase == Phase.CRUISE || this.phase == Phase.DESCEND) && dest < landDistance(speed)) {
            this.phase = Phase.LAND;
            return this.land(in, terrain);
        }

        // out of every rocket and too low to clear what is ahead: land short rather than fly into it
        // (the spares are for the terrain guard, not for the trip)
        if (!this.emergency && this.phase != Phase.CLIMB && !this.hasRockets(in, false) && !in.rocketAttached()
                && plan.highest() != TerrainView.UNKNOWN && in.y() - plan.highest() < 12 && dest > landDistance(speed)) {
            this.landNow(terrain, in, Note.LANDING_SHORT);
            return this.afterLandNow(in, terrain);
        }

        // progress
        double target = this.distance(in.x(), in.z());
        if (target < this.bestDistance - 1.0) {
            this.bestDistance = target;
            this.lastProgress = this.ticks;
        }
        boolean circlingForSpot = waiting && target < HOLD_RADIUS * 1.2;
        if (this.phase == Phase.HOLD || circlingForSpot) {
            this.lastProgress = this.ticks;
        } else if (this.ticks - this.lastProgress > STUCK_TICKS && !this.emergency) {
            this.landNow(terrain, in, Note.NO_PROGRESS);
            return this.afterLandNow(in, terrain);
        }

        // a cliff too steep for a straight climb: spiral up beside it, behind where the climb started
        boolean canClimb = this.hasRockets(in, false) || in.rocketAttached();
        if (!this.spiral && canClimb && this.phase != Phase.DESCEND && plan.climbNeeded() > SPIRAL_SLOPE) {
            this.spiral = true;
            double toward = Math.max(1.0E-3, dest);
            this.spiralX = in.x() - (this.destX() - in.x()) / toward * SPIRAL_RADIUS;
            this.spiralZ = in.z() - (this.destZ() - in.z()) / toward * SPIRAL_RADIUS;
        } else if (this.spiral && (plan.climbNeeded() < SPIRAL_EXIT || !canClimb)) {
            this.spiral = false;
        }

        // where to head
        float yaw;
        if (this.spiral) {
            yaw = this.circle(Course.Shape.SPIRAL, in, this.spiralX, this.spiralZ, SPIRAL_RADIUS);
            this.lastProgress = this.ticks;
            this.note = Note.CLIMBING;
        } else if (this.phase == Phase.HOLD) {
            yaw = this.circle(Course.Shape.CIRCLE, in, this.holdX, this.holdZ, HOLD_RADIUS);
            this.note = Note.WAITING_FOR_CHUNKS;
        } else if (circlingForSpot) {
            yaw = this.circle(Course.Shape.CIRCLE, in, this.targetX, this.targetZ, HOLD_RADIUS);
            this.note = this.wideSearch ? Note.NO_GOOD_SPOT : Note.FINDING_SPOT;
        } else {
            yaw = GlideModel.yawTowards(this.destX() - in.x(), this.destZ() - in.z());
        }
        if (plan.slow() && this.note == Note.NONE) {
            this.note = Note.CHUNKS_NOT_LOADED;
        }

        // how high
        int targetY = plan.targetY();
        if (this.phase == Phase.DESCEND) {
            int floor = plan.highest() == TerrainView.UNKNOWN ? Integer.MIN_VALUE : plan.highest() + APPROACH_HEIGHT;
            targetY = (int) Math.max(this.descentY(terrain, dest, speed), floor);
        }
        boolean fire = false;
        float pitch;
        if (this.phase == Phase.CLIMB || this.spiral) {
            pitch = clearAround(in, terrain) ? CLIMB_PITCH : VERTICAL_PITCH;
            fire = this.mayFire(in, false);
        } else {
            double err = targetY - in.y();
            boolean attached = in.rocketAttached();
            boolean canFire = this.mayFire(in, false);
            if (err > 6.0) {
                if (attached || canFire) {
                    pitch = -35.0F;
                    fire = canFire;
                } else {
                    pitch = speed < 1.0 ? 10.0F : 0.0F;
                    // not between two rockets (the one just fired reaches the client a tick or two later): only when
                    // the rockets above the spares are gone
                    if (this.note == Note.NONE && this.config.rockets() && !this.hasRockets(in, false)) {
                        this.note = Note.OUT_OF_ROCKETS;
                    }
                }
            } else if (attached) {
                pitch = clamp((float) (-err * 2.0), -20.0F, 10.0F);
            } else if (err < -15.0) {
                pitch = clamp((float) (10.0 + (-err - 15.0) * 0.5), 10.0F, this.phase == Phase.DESCEND ? 25.0F : 30.0F);
            } else {
                pitch = clamp((float) (-err * 0.8), -5.0F, 10.0F);
                if (speed < 0.9) {
                    pitch = Math.max(pitch, 12.0F);
                }
                if (plan.slow()) {
                    pitch = speed > 1.1 ? -6.0F : speed < 0.8 ? 8.0F : 0.0F;
                }
            }
            if (!attached && !fire && speed < 0.6 && err > -20.0 && canFire) {
                fire = true;
                pitch = Math.min(pitch, 0.0F);
            }
        }

        // terrain guard: the next two seconds at this pitch must clear the ground
        if (this.phase != Phase.CLIMB && !this.spiral && this.wouldHit(in, terrain, yaw, pitch)) {
            this.guardTicks = 20;
        }
        if (this.guardTicks > 0) {
            this.guardTicks--;
            pitch = -30.0F;
            if (!in.rocketAttached() && this.mayFire(in, true)) {
                fire = true;
            }
            this.note = Note.PULLING_UP;
        }

        if (!in.gliding()) {
            // the wings closed in the air (a hit, the server): a fresh jump press opens them again
            return this.out(in, yaw, pitch, !this.lastJump, false);
        }
        return this.out(in, yaw, pitch, false, fire);
    }

    // ---- land --------------------------------------------------------------------------------------------------

    private Output land(Input in, TerrainView terrain) {
        LandingFinder.Spot spot = this.spot;
        if (spot == null) {
            this.finish(Result.NO_LANDING);
            return this.release(in);
        }
        double d = spot.distanceTo(in.x(), in.z());
        double above = in.y() - spot.y();
        if (!this.emergency && d > landDistance(in.speed()) + 16.0 && above > 15.0) {
            // overshot (a fast flare carried on): go round
            this.phase = Phase.DESCEND;
            this.goAround = 60;
            this.finalLeg = false;
            return this.fly(in, terrain);
        }
        // circle the spot inside its room until going straight in would come down on it, then go straight in
        double circle = spot.room() > 0 ? Math.min(LAND_CIRCLE, Math.max(1.5, spot.room() - 1.0)) : LAND_CIRCLE;
        if (!this.finalLeg && above <= DROP_HEIGHT && !in.rocketAttached() && in.gliding() && straightInIsLowEnough(in, spot)) {
            this.finalLeg = true;
        }
        float yaw;
        if (this.finalLeg && (above < 1.0 || d < 2.0)) {
            // touching down: no more turning (below the spot's height a turn towards it would meet its edge)
            yaw = in.yaw();
        } else if (this.finalLeg || d > circle * 1.5 + 2.0 || in.rocketAttached()) {
            yaw = GlideModel.yawTowards(spot.x() + 0.5 - in.x(), spot.z() + 0.5 - in.z());
        } else {
            yaw = this.circle(Course.Shape.CIRCLE, in, spot.x() + 0.5, spot.z() + 0.5, circle);
        }
        float pitch;
        if (in.rocketAttached()) {
            // a rocket still burning would climb at the landing pitch: fly it out level
            pitch = 0.0F;
        } else if (in.y() - Math.max(spot.y(), highestNear(in, terrain, CLOSE)) > DROP_HEIGHT) {
            // high over the spot and over everything the drop could drift across before it eases off
            pitch = DROP_PITCH;
        } else {
            pitch = in.vy() < -0.3 ? LAND_SOFT_PITCH : LAND_PITCH;
        }
        if (!in.gliding()) {
            return this.out(in, yaw, pitch, !this.lastJump, false);
        }
        return this.out(in, yaw, pitch, false, false);
    }

    // ---- helpers -----------------------------------------------------------------------------------------------

    private void searchSpot(Input in, TerrainView terrain) {
        double d = this.distance(in.x(), in.z());
        if (this.emergency || d > SEARCH_START) {
            return;
        }
        boolean due = this.spot == null ? this.ticks % 10 == 0 : this.ticks % 40 == 0;
        if (due) {
            LandingFinder.Spot found = LandingFinder.find(terrain, (int) Math.floor(this.targetX), (int) Math.floor(this.targetZ),
                    this.wideSearch ? WIDE_RADIUS : SEARCH_RADIUS);
            // as closer chunks load, a spot nearer the target may show up; a small gain isn't worth a new course. A dry
            // spot (away from water) replaces a wet one: the finder only offers one within its detour
            if (found != null && (this.spot == null || found.dry() && !this.spot.dry()
                    || found.dry() == this.spot.dry()
                    && found.distanceTo(this.targetX, this.targetZ) < this.spot.distanceTo(this.targetX, this.targetZ) - 4.0)) {
                this.spot = found;
            }
        }
        if ((this.spot == null || this.provisional(terrain)) && d < HOLD_RADIUS * 1.2) {
            this.noSpotTicks++;
            if (this.noSpotTicks > 200) {
                this.wideSearch = true;
            }
            if (this.noSpotTicks > STUCK_TICKS && this.spot == null) {
                this.spot = LandingFinder.findAny(terrain, (int) Math.floor(this.targetX), (int) Math.floor(this.targetZ), WIDE_RADIUS);
                if (this.spot == null) {
                    this.finish(Result.NO_LANDING);
                }
            }
        }
    }

    /**
     * The spot is only the best of what has loaded: it is well off the target, and the ground around the target hasn't
     * all loaded yet, so a nearer spot may still turn up. It circles for one, at most {@link #STUCK_TICKS}.
     */
    private boolean provisional(TerrainView terrain) {
        // an emergency spot is picked round the player, not the target: nothing near the target can replace it
        if (this.spot == null || this.emergency || this.noSpotTicks > STUCK_TICKS
                || this.spot.distanceTo(this.targetX, this.targetZ) <= SEARCH_RADIUS / 4.0) {
            return false;
        }
        int tx = (int) Math.floor(this.targetX);
        int tz = (int) Math.floor(this.targetZ);
        int r = SEARCH_RADIUS / 2;
        for (int dx = -r; dx <= r; dx += r) {
            for (int dz = -r; dz <= r; dz += r) {
                if (terrain.ground(tx + dx, tz + dz) == TerrainView.UNKNOWN) {
                    return true;
                }
            }
        }
        return false;
    }

    /** May a rocket go now? {@code spare}: the terrain guard may use the spares too. */
    private boolean mayFire(Input in, boolean spare) {
        return this.hasRockets(in, spare) && in.gliding() && !in.rocketAttached() && this.rocketWait == 0
                && this.glideTicks >= GLIDE_BEFORE_ROCKET;
    }

    private boolean hasRockets(Input in, boolean spare) {
        return this.config.rockets() && in.rockets() > (spare ? 0 : this.config.keepSpare());
    }

    private Output afterLandNow(Input in, TerrainView terrain) {
        return switch (this.phase) {
            case DONE -> this.release(in);
            case LAND -> this.land(in, terrain);
            default -> this.fly(in, terrain);
        };
    }

    /**
     * Predicts turning straight in to the spot now, at the landing pitch: true unless it would still be
     * {@link #FINAL_HEIGHT} or more over the spot on reaching it (then circling on loses height first). Coming down short
     * of the spot also says go: waiting longer only comes down shorter.
     */
    static boolean straightInIsLowEnough(Input in, LandingFinder.Spot spot) {
        double cx = spot.x() + 0.5;
        double cz = spot.z() + 0.5;
        GlideModel.Motion v = new GlideModel.Motion(in.vx(), in.vy(), in.vz());
        double x = in.x();
        double y = in.y();
        double z = in.z();
        float yaw = in.yaw();
        float pitch = in.pitch();
        for (int i = 0; i < 100; i++) {
            yaw += clamp(GlideModel.angleDiff(yaw, GlideModel.yawTowards(cx - x, cz - z)), -YAW_RATE, YAW_RATE);
            pitch += clamp(LAND_PITCH - pitch, -PITCH_RATE, PITCH_RATE);
            v = GlideModel.glide(v, yaw, pitch);
            x += v.x();
            y += v.y();
            z += v.z();
            if (y <= spot.y()) {
                return true;
            }
            if (Math.hypot(cx - x, cz - z) < 1.5) {
                return y - spot.y() < FINAL_HEIGHT;
            }
        }
        return false;
    }

    /** True when no loaded ground within {@link #CLOSE} blocks comes within 3 blocks of the player's height. */
    static boolean clearAround(Input in, TerrainView terrain) {
        return highestNear(in, terrain, CLOSE) <= in.y() - 3.0;
    }

    /** The highest loaded ground within {@code radius} blocks (every other column), or {@link TerrainView#UNKNOWN}. */
    static int highestNear(Input in, TerrainView terrain, int radius) {
        int px = (int) Math.floor(in.x());
        int pz = (int) Math.floor(in.z());
        int highest = TerrainView.UNKNOWN;
        for (int dx = -radius; dx <= radius; dx += 2) {
            for (int dz = -radius; dz <= radius; dz += 2) {
                int ground = terrain.ground(px + dx, pz + dz);
                if (TerrainView.known(ground)) {
                    highest = Math.max(highest, ground);
                }
            }
        }
        return highest;
    }

    /** True when gliding on at {@code yaw}/{@code pitch} for {@link #GUARD_TICKS} ticks meets loaded ground. */
    private boolean wouldHit(Input in, TerrainView terrain, float yaw, float pitch) {
        GlideModel.Motion v = new GlideModel.Motion(in.vx(), in.vy(), in.vz());
        double x = in.x();
        double y = in.y();
        double z = in.z();
        for (int i = 1; i <= GUARD_TICKS; i++) {
            v = GlideModel.glide(v, yaw, pitch);
            x += v.x();
            y += v.y();
            z += v.z();
            if (i % 2 == 0) {
                int ground = terrain.ground((int) Math.floor(x), (int) Math.floor(z));
                if (TerrainView.known(ground) && y < ground + GUARD_MARGIN) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The height to be at {@code dest} blocks from the spot while descending. Before a spot is found, the target's own
     * ground stands in for it (when loaded), so the descent starts in time.
     */
    private double descentY(TerrainView terrain, double dest, double speed) {
        int land = this.landY(terrain);
        if (!TerrainView.known(land)) {
            return Double.MAX_VALUE;
        }
        return land + APPROACH_HEIGHT + Math.max(0.0, dest - landDistance(speed)) / DESCENT_SLOPE;
    }

    /** The landing ground's height: the spot's, else the target column's; unknown until either is loaded. */
    public int landY(TerrainView terrain) {
        return this.spot != null ? this.spot.y() : terrain.ground((int) Math.floor(this.targetX), (int) Math.floor(this.targetZ));
    }

    /** How far out the landing flare starts: the flare carries the glide on for a while as it slows. */
    static double landDistance(double speed) {
        return Math.max(20.0, 10.0 + 22.0 * speed);
    }

    /** Circles {@code (cx, cz)} (see {@link #orbitYaw}) and says so in {@link #course()}. */
    private float circle(Course.Shape shape, Input in, double cx, double cz, double radius) {
        this.course = new Course(shape, cx, cz, radius);
        return orbitYaw(in, cx, cz, radius);
    }

    /** Where it heads after any circling: the landing spot once chosen, else the target. */
    double destX() {
        return this.spot != null ? this.spot.x() + 0.5 : this.targetX;
    }

    double destZ() {
        return this.spot != null ? this.spot.z() + 0.5 : this.targetZ;
    }

    /** The yaw that circles {@code (cx, cz)} anticlockwise at {@code radius}, steering in or out towards the circle. */
    static float orbitYaw(Input in, double cx, double cz, double radius) {
        double rx = in.x() - cx;
        double rz = in.z() - cz;
        double r = Math.sqrt(rx * rx + rz * rz);
        if (r < 0.01) {
            return in.yaw();
        }
        double ux = rx / r;
        double uz = rz / r;
        double correction = clamp((float) ((radius - r) / radius), -1.0F, 1.0F) * 1.5;
        return GlideModel.yawTowards(-uz + ux * correction, ux + uz * correction);
    }

    private void finish(Result result) {
        this.phase = Phase.DONE;
        this.result = result;
    }

    private Output release(Input in) {
        this.lastJump = false;
        return new Output(in.yaw(), in.pitch(), false, false);
    }

    /** Turns towards the wanted look at most {@link #YAW_RATE}/{@link #PITCH_RATE} a tick. */
    private Output out(Input in, float yaw, float pitch, boolean jump, boolean fire) {
        float dy = clamp(GlideModel.angleDiff(in.yaw(), yaw), -YAW_RATE, YAW_RATE);
        float dp = clamp(pitch - in.pitch(), -PITCH_RATE, PITCH_RATE);
        this.lastJump = jump;
        if (fire) {
            this.rocketWait = ROCKET_WAIT;
            this.rocketsFired++;
        }
        return new Output(in.yaw() + dy, clamp(in.pitch() + dp, -90.0F, 90.0F), jump, fire);
    }

    private static float clamp(float value, float min, float max) {
        return value < min ? min : Math.min(value, max);
    }
}
