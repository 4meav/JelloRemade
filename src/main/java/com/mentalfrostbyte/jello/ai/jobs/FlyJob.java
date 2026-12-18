package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.ElytraFlight;
import com.mentalfrostbyte.jello.ai.api.FlightView;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.api.StartResult;
import com.mentalfrostbyte.jello.ai.plan.Goals;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.i18n.JelloText;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * Go to's "Fly there" as a job, so a flight can wait in the queue: with {@link ElytraFlight.TakeOff#HIGH_SPOT_FIRST} it
 * walks to {@link ElytraFlight#takeOffSpot} first (from here when the walk fails), then the elytra autopilot (lane
 * b5-elytra) flies and lands; the job ends on {@link ElytraFlight#lastEnding} (without one: by how near it came down). While it flies the autopilot keeps the
 * player safe, so Jello AI's safety rules stand down and the job can't pause.
 */
final class FlyJob extends WalkJobs.TripJob {
    /** Ticks to wait for the autopilot to say it flies, or how it ended, before judging by where the player is. */
    private static final int SETTLE_TICKS = 40;
    /** With no word from the autopilot: down within this many blocks (across) of the place counts as landed. */
    private static final int LANDED_WITHIN = 48;

    private enum Stage {
        WALK, TAKE_OFF, FLY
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
        BlockPos spot = fly.takeOff() == ElytraFlight.TakeOff.HIGH_SPOT_FIRST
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
            case TAKE_OFF -> {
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
                if (ending == null) {
                    if (++this.waited <= SETTLE_TICKS) {
                        return Tick.RUNNING;
                    }
                    // An autopilot that doesn't say how it ended: judge by where the player came down.
                    long feet = this.ai.feet();
                    int across = (int) Math.round(Math.hypot(Pos.x(feet) - this.fly.pos().getX(), Pos.z(feet) - this.fly.pos().getZ()));
                    return across <= LANDED_WITHIN ? Tick.DONE
                            : Tick.failed(JelloText.t("ai.fly.short", "Came down {0} blocks short", across));
                }
                return switch (ending.outcome()) {
                    case LANDED -> Tick.DONE;
                    case STOPPED -> Tick.stopped(ending.message());
                    case FAILED -> Tick.failed(ending.message());
                };
            }
        }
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
        return this.stage != Stage.WALK;
    }

    @Override
    boolean canPause() {
        return this.stage == Stage.WALK;
    }

    @Override
    boolean planning() {
        return this.stage == Stage.WALK && super.planning();
    }

    @Override
    RouteView route() {
        return this.stage == Stage.WALK ? super.route() : RouteView.NONE;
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
