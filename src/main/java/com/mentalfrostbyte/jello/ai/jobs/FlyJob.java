package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.FlightView;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Go to's "Fly there" as a job, so a flight can wait in the queue: with {@link ElytraFlight.TakeOff#HIGH_SPOT_FIRST} it
 * walks to {@link ElytraFlight#takeOffSpot} first (from here when the walk fails), then the elytra autopilot (lane
 * b5-elytra) flies and lands; the job ends on {@link ElytraFlight#lastEnding} (without one: by how near it came down). While it flies the autopilot keeps the
 * player safe, so Jello AI's safety rules stand down and the job can't pause. A flight that comes down short (landed
 * away from the place, elytra low, no place to land) leaves the rest to walk: the same job walks it, in the same
 * dimension, unless the player stopped the flight or it came down within {@link #ARRIVE} blocks.
 */
final class FlyJob extends WalkJobs.TripJob {
    /** Ticks to wait for the autopilot to say it flies, or how it ended, before judging by where the player is. */
    private static final int SETTLE_TICKS = 40;
    /** Down within this many blocks (across) of the place counts as there: nothing left to walk. */
    static final int ARRIVE = 3;
    /** Ticks to wait, once the flight lets go, for the player to be down before the walk plans from where they are. */
    private static final int DOWN_TICKS = 100;

    /** Ticks between looks for room to take off while it walks. */
    private static final int LOOK_TICKS = 10;

    private enum Stage {
        /** To a spot to take off from. */
        WALK,
        /** Toward the place, until there is room to take off. */
        WALK_ON,
        TAKE_OFF, FLY, WALK_REST
    }

    /** What a flight's ending leaves for the job. */
    enum After {
        /** Down at the place (within {@link #ARRIVE}). */
        DONE,
        /** Down short: walk the rest. */
        WALK_REST,
        /** The player took over or stopped it: the job ends stopped. */
        STOPPED
    }

    /**
     * What the job does after its flight ended with {@code outcome}, {@code left} blocks (across) from the place: a
     * flight that came down short, landed or not, leaves the rest to walk; a stopped one doesn't.
     */
    static After after(ElytraFlight.Ending.Outcome outcome, double left) {
        if (outcome == ElytraFlight.Ending.Outcome.STOPPED) {
            return After.STOPPED;
        }
        return left > ARRIVE ? After.WALK_REST : After.DONE;
    }

    private final JobSpec.Fly fly;
    private final long target;
    private Stage stage;
    private int waited;
    /** {@link ElytraFlight#flightNumber()} just after this job's take-off: its own ending carries it. */
    private long flightNo;

    FlyJob(JelloAiEngine ai, JobSpec.Fly fly) {
        super(ai, fly);
        this.fly = fly;
        this.target = Pos.pack(fly.pos().getX(), fly.pos().getY(), fly.pos().getZ());
        // Under the Nether roof there may be no room right here, wherever the take-off was asked for.
        BlockPos spot = fly.takeOff() == ElytraFlight.TakeOff.HIGH_SPOT_FIRST || Level.NETHER.equals(fly.dimension())
                ? ElytraFlight.get().takeOffSpot(fly.pos(), fly.dimension()) : null;
        if (spot != null) {
            int x = spot.getX();
            int y = spot.getY();
            int z = spot.getZ();
            this.trip = new Trip(ai, (radius, column) -> radius == 0 ? Goals.block(x, y, z) : Goals.near(x, y, z, radius),
                    false, false, true, false);
            this.stage = Stage.WALK;
        } else {
            this.stage = Stage.TAKE_OFF;
        }
    }

    @Override
    Tick tick() {
        if (this.ai.dimension() != null && !this.ai.dimension().equals(this.fly.dimension())) {
            return Tick.failed(JelloText.t("ai.goto.otherDimension", "That place is in another dimension"));
        }
        ElytraFlight flight = ElytraFlight.get();
        switch (this.stage) {
            case WALK -> {
                Tick walk = this.walk();
                if (walk == Tick.STUCK) {
                    this.ai.message(JelloText.t("ai.fly.spotFailed", "Can't reach the high spot: taking off here"));
                } else if (walk != null) {
                    return walk;
                }
                this.endWalk();
                this.stage = Stage.TAKE_OFF;
                return Tick.RUNNING;
            }
            case WALK_ON -> {
                if (++this.waited % LOOK_TICKS == 0 && down() && flight.roomToTakeOff(this.fly.pos(), this.fly.dimension())) {
                    this.endWalk();
                    this.stage = Stage.TAKE_OFF;
                    return Tick.RUNNING;
                }
                Tick walk = this.walk();
                return walk != null ? walk : Tick.DONE;
            }
            case TAKE_OFF -> {
                if (!down()) {
                    if (++this.waited <= DOWN_TICKS) {
                        return Tick.RUNNING;
                    }
                } else if (!flight.roomToTakeOff(this.fly.pos(), this.fly.dimension())) {
                    this.ai.message(JelloText.t("ai.fly.walkOn", "No room to take off here: walking until there is"));
                    this.trip = this.restTrip();
                    this.stage = Stage.WALK_ON;
                    this.waited = 0;
                    return Tick.RUNNING;
                }
                StartResult started = flight.flyTo(this.fly.pos(), this.fly.yKnown(), this.fly.dimension(), this.fly.label(), true);
                if (started.outcome() != StartResult.Outcome.STARTED) {
                    return Tick.failed(started.reason() != null ? started.reason()
                            : JelloText.t("ai.fly.refused", "The autopilot couldn't take off"));
                }
                this.stage = Stage.FLY;
                this.waited = 0;
                this.flightNo = flight.flightNumber();
                return Tick.RUNNING;
            }
            default -> {
                if (flight.flying()) {
                    this.waited = 0;
                    return Tick.RUNNING;
                }
                ElytraFlight.Ending ending = flight.lastEnding();
                if (ending != null && this.flightNo != 0 && ending.flight() != this.flightNo) {
                    ending = null;
                }
                double left;
                ElytraFlight.Ending.Outcome outcome;
                if (ending == null) {
                    if (++this.waited <= SETTLE_TICKS) {
                        return Tick.RUNNING;
                    }
                    // An autopilot that doesn't say how it ended: judge by where the player came down.
                    left = this.across();
                    outcome = ElytraFlight.Ending.Outcome.LANDED;
                } else {
                    left = Double.isFinite(ending.distanceLeft()) ? ending.distanceLeft() : this.across();
                    outcome = ending.outcome();
                }
                return switch (after(outcome, left)) {
                    case DONE -> Tick.DONE;
                    case STOPPED -> Tick.stopped(ending != null ? ending.message() : "");
                    case WALK_REST -> {
                        this.stage = Stage.WALK_REST;
                        this.waited = 0;
                        this.ai.message(JelloText.t("ai.fly.walkRest", "Walking the last {0} m", Math.round(left)));
                        yield Tick.RUNNING;
                    }
                };
            }
            case WALK_REST -> {
                if (this.trip == null) {
                    if (!down() && ++this.waited <= DOWN_TICKS) {
                        return Tick.RUNNING;
                    }
                    this.trip = this.restTrip();
                }
                Tick walk = this.walk();
                return walk != null ? walk : Tick.DONE;
            }
        }
    }

    /** Blocks across from the player to the place. */
    private double across() {
        long feet = this.ai.feet();
        return Math.hypot(Pos.x(feet) - this.fly.pos().getX(), Pos.z(feet) - this.fly.pos().getZ());
    }

    /** The walk for the rest of the way: to within {@link #ARRIVE} of the place (of its column when Y is unknown). */
    private Trip restTrip() {
        int x = this.fly.pos().getX();
        int y = this.fly.pos().getY();
        int z = this.fly.pos().getZ();
        boolean yKnown = this.fly.yKnown();
        return new Trip(this.ai, (radius, column) -> {
            int r = Math.max(ARRIVE, radius);
            return yKnown && !column ? Goals.near(x, y, z, r) : Goals.columnNear(x, z, r);
        }, false, false, true, yKnown);
    }

    /** On the ground or in water: the walk can plan from here. */
    private static boolean down() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null || player.onGround() || player.isInWater() || player.isPassenger();
    }

    private void endWalk() {
        Trip trip = this.trip;
        if (trip != null) {
            trip.stop();
        }
        this.trip = null;
        this.ai.executor().stop();
    }

    /** Taken off: the flight in the air is this job's own. */
    boolean inTheAir() {
        return this.stage == Stage.FLY;
    }

    /** True from take-off on: the autopilot flies and keeps the player safe. */
    @Override
    boolean ownSafety() {
        return !this.walking();
    }

    @Override
    boolean canPause() {
        return this.walking();
    }

    @Override
    boolean planning() {
        return this.walking() && super.planning();
    }

    @Override
    RouteView route() {
        return this.walking() ? super.route() : RouteView.NONE;
    }

    /** On foot: to the high spot before take-off, or the rest of the way after a short landing. */
    boolean walking() {
        return this.stage == Stage.WALK || this.stage == Stage.WALK_ON || this.stage == Stage.WALK_REST;
    }

    @Override
    AiStatus.StepKind stepKind() {
        return this.stage == Stage.WALK_REST ? AiStatus.StepKind.SEGMENT : AiStatus.StepKind.NONE;
    }

    @Override
    int etaTicks() {
        FlightView view = ElytraFlight.get().view();
        return this.stage == Stage.FLY && view.phase() != FlightView.Phase.IDLE ? view.etaSeconds() * 20 : -1;
    }

    @Override
    double remaining() {
        FlightView view = ElytraFlight.get().view();
        return this.stage == Stage.FLY && view.phase() != FlightView.Phase.IDLE ? view.distanceLeft() : super.remaining();
    }

    @Override
    @Nullable Long goal() {
        return this.target;
    }

    @Override
    void end() {
        super.end();
        if (this.stage == Stage.FLY && ElytraFlight.get().flying()) {
            ElytraFlight.get().stop();
        }
    }
}
