package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.RouteDetail;
import com.mentalfrostbyte.jello.ai.exec.Executor;
import com.mentalfrostbyte.jello.ai.plan.Boats;
import com.mentalfrostbyte.jello.ai.plan.CoarsePlanner;
import com.mentalfrostbyte.jello.ai.plan.Goal;
import com.mentalfrostbyte.jello.ai.plan.MobField;
import com.mentalfrostbyte.jello.ai.plan.NavReader;
import com.mentalfrostbyte.jello.ai.plan.PathResult;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.PlanOptions;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.NavWorld;
import com.mentalfrostbyte.jello.i18n.JelloText;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.LongPredicate;

/**
 * Takes the player to a goal (plan 3.3, 3.5): plans on the planner thread, in segments when the goal is past the loaded
 * chunks; walks with the executor; plans again when the world changes or the player is pushed off; climbs the
 * {@link Ladder} when there is no way or it gets stuck. With {@code guide} it only plans and draws (the player walks).
 * Client thread.
 */
final class Trip {
    enum State {
        PLANNING, WALKING, GUIDING, ARRIVED, FAILED, SAFETY
    }

    /** Makes the goal for a ladder rung: {@code radius} 0 = the job's own goal; {@code column} = any height. */
    @FunctionalInterface
    interface Goals {
        Goal goal(int radius, boolean column);
    }

    /** Fine plans reach this far; past it, segments along the coarse corridor. */
    static final int FINE_RADIUS = 112;
    /** Replans without getting anywhere before the ladder takes over. */
    static final int REPLANS = 12;

    private final JelloAiEngine ai;
    private final Goals goals;
    private final Ladder ladder;
    private final LongOpenHashSet blocked = new LongOpenHashSet();
    private final LongOpenHashSet noBreak = new LongOpenHashSet();
    private boolean walkOnly;
    private final boolean avoidWater;
    private boolean guide;
    private boolean noPlacing;
    /** A boat didn't work out on this trip: it swims, or with "Keep out of water" goes round ({@link #round}). */
    private boolean noBoat;
    private boolean boating;
    private boolean sealNext;

    private State state = State.PLANNING;
    private PlanService.@Nullable Ticket ticket;
    private @Nullable Goal planned;
    private boolean finalSegment;
    private List<PathStep> steps = List.of();
    private List<RouteDetail.Hazard> hazards = List.of();
    private long planMillis;
    private int replans;
    private long waitUntil;
    private @Nullable String failure;
    private long blockedAt = Long.MIN_VALUE;
    private int guideCheck;

    /** Ticks between two looks at the mobs ahead, and after a new plan because of one. */
    private static final int MOB_CHECK = 5;
    private static final int MOB_REPLAN = 20;
    /** The mobs the current plan knew of. */
    private MobField mobs = MobField.NONE;
    private long nextMobCheck;
    /** Why it plans again (a mob to go around, a boat that didn't work) stays on screen, not how long the plan took. */
    private boolean keepMessage;
    private boolean quiet;

    /** Floors this trip never drops onto (a farm's farmland); null for none. */
    private @Nullable LongPredicate soft;
    /** Blocks this trip never breaks (what a build put up); null for none. */
    private @Nullable LongPredicate keep;
    private boolean noBreaking;

    Trip(JelloAiEngine ai, Goals goals, boolean walkOnly, boolean avoidWater, boolean widen, boolean column) {
        this.ai = ai;
        this.goals = goals;
        this.walkOnly = walkOnly;
        this.avoidWater = avoidWater;
        this.ladder = new Ladder(widen, column);
        this.guide = ai.guiding();
    }

    /** Never drops onto a floor {@code soft} says yes to, and goes round water beside one (farmland: a fall tramples it). */
    Trip soft(LongPredicate soft) {
        this.soft = soft;
        return this;
    }

    /** Says nothing about its plans: the reason for this walk stays on screen. */
    Trip quiet() {
        this.quiet = true;
        return this;
    }

    /** Never breaks a block {@code keep} says yes to. Asked on the planner's thread. */
    Trip keep(LongPredicate keep) {
        this.keep = keep;
        return this;
    }

    /** Goes round what is in the way; it may still put blocks down. */
    Trip noBreaking() {
        this.noBreaking = true;
        return this;
    }

    private void say(@Nullable String text) {
        if (!this.quiet) {
            this.ai.message(text);
        }
    }

    State state() {
        return this.state;
    }

    Goal goal() {
        return this.goals.goal(this.ladder.radius(), this.ladder.triedColumn());
    }

    State tick() {
        switch (this.state) {
            case PLANNING -> this.planning();
            case WALKING -> this.walking();
            case GUIDING -> this.guideTick();
            default -> {
            }
        }
        return this.state;
    }

    private void planning() {
        if (this.ai.ticks() < this.waitUntil) {
            return;
        }
        long feet = this.ai.feet();
        Goal goal = this.goal();
        if (goal.isAt(Pos.x(feet), Pos.y(feet), Pos.z(feet))) {
            this.state = State.ARRIVED;
            return;
        }
        if (this.ticket == null) {
            NavWorld world = this.ai.world();
            Boats.Use boat = this.boat();
            // The boat may have left the player in the middle of the lake: to the nearest bank first.
            long shore = this.round() ? Boats.shore(new NavReader(world), feet, FINE_RADIUS) : feet;
            if (shore == Long.MIN_VALUE) {
                this.fail(noWayRound());
                return;
            }
            Goal segment = shore != feet ? at(shore) : CoarsePlanner.segmentGoal(world, this.ai.columns(), feet, goal, FINE_RADIUS,
                    boat != Boats.Use.NO ? CoarsePlanner.BOAT : this.round() ? CoarsePlanner.ROUND : CoarsePlanner.SWIM);
            this.planned = segment != null ? segment : goal;
            this.finalSegment = this.planned == goal;
            LongPredicate keep = this.keep;
            LongPredicate noBreak = this.noBreak.isEmpty() ? null : this.noBreak::contains;
            PlanOptions options = this.ai.planOptions(this.walkOnly, this.avoidWater, this.noPlacing)
                    .withBlocked(this.blocked.isEmpty() ? null : this.blocked::contains,
                            keep == null ? noBreak : noBreak == null ? keep : keep.or(noBreak));
            if (this.noBreaking) {
                options = options.withBreak(false);
            }
            if (this.soft != null) {
                options = options.withSoft(this.soft);
            }
            if (this.quiet) {
                options = options.withBucket(0); // no time to get it out with a mob behind
            }
            if (this.round() && shore == feet) {
                options = options.withoutSwimming();
            }
            this.mobs = this.ai.mobsToAvoid();
            this.ticket = this.ai.planner().plan(world, feet, this.planned, options.withMobs(this.mobs).withBoat(boat));
            return;
        }
        if (!this.ticket.done()) {
            return;
        }
        PlanService.Planned result = this.ticket.result();
        this.ticket = null;
        if (result == null) {
            this.fail(JelloText.t("ai.trip.plannerFailed", "Planning failed"));
            return;
        }
        this.planMillis = result.millis();
        this.ai.notePlan(result.millis(), result.path().length());
        PathResult path = result.path();
        if (path.status() == PathResult.Status.NO_AIR) {
            // Refused before starting: the only way swims a sealed stretch longer than a bar of air. Trying again,
            // another way or breaking won't change the water, so no ladder.
            this.fail(JelloAiEngine.noAirReason());
            return;
        }
        if (!path.usable() || path.steps().isEmpty()) {
            this.climb(path.status() == PathResult.Status.NO_PATH
                    ? this.round() ? noWayRound() : (this.walkOnly
                    ? JelloText.t("ai.trip.noWayWalking", "There is no way in without breaking blocks")
                    : JelloText.t("ai.trip.noWay", "There is no way there"))
                    : JelloText.t("ai.trip.tooFar", "No way found in time"));
            return;
        }
        this.steps = path.steps();
        this.hazards = result.hazards();
        if (this.guide) {
            this.state = State.GUIDING;
            return;
        }
        this.ai.executor().start(this.steps, this.ai.execOptions(this.sealNext));
        if (this.quiet) {
            this.ai.executor().leaveBoat();
        }
        if (this.soft != null) {
            this.ai.executor().soft(this.soft);
        }
        this.sealNext = false;
        this.state = State.WALKING;
        if (this.keepMessage) {
            this.keepMessage = false;
            return;
        }
        this.say(path.status() == PathResult.Status.PARTIAL || !this.finalSegment
                ? JelloText.t("ai.trip.planned.part", "Planned the first {0} m", Math.round(path.length()))
                : JelloText.t("ai.trip.planned", "Planned {0} m in {1} s", Math.round(path.length()),
                String.format("%.2f", result.millis() / 1000.0)));
    }

    private void walking() {
        Executor executor = this.ai.executor();
        if (this.ai.ticks() >= this.nextMobCheck) {
            this.nextMobCheck = this.ai.ticks() + MOB_CHECK;
            if (this.ai.steady() && this.ai.mobsToAvoid().worse(this.mobs, this.steps, this.index())) {
                this.nextMobCheck = this.ai.ticks() + MOB_REPLAN;
                this.say(JelloText.t("ai.trip.aroundMob", "Going around a mob"));
                this.replan();
                this.keepMessage = true;
                return;
            }
        }
        Executor.State s = executor.tick();
        if (executor.boating()) {
            this.boating = true;
            this.say(JelloText.t("ai.trip.boat", "Crossing by boat"));
        } else if (this.boating) {
            this.boating = false;
            this.say(null);
        }
        switch (s) {
            case DONE -> {
                if (this.steps.size() >= 3) {
                    this.ladder.reset();
                    this.replans = 0;
                }
                this.replan();
            }
            case CHANGED, OFF_PATH -> {
                this.say(JelloText.t("ai.trip.recalculating", "Recalculating"));
                // Only these count: a pause, a fight or a mob to go around says nothing about the way.
                if (++this.replans > REPLANS) {
                    this.blockedAt = executor.blockedAt();
                    this.climb(JelloText.t("ai.trip.keepsChanging", "The way keeps changing"));
                } else {
                    this.replan();
                }
            }
            case STUCK -> {
                if (executor.problem() == Executor.Problem.NO_BLOCKS) {
                    this.noPlacing = true;
                    this.replan();
                    return;
                }
                if (executor.problem() == Executor.Problem.BOAT) {
                    this.noBoat = true;
                    this.say(this.avoidWater
                            ? JelloText.t("ai.trip.noBoatRound", "The boat didn't work, looking for a way round")
                            : JelloText.t("ai.trip.noBoat", "The boat didn't work, swimming instead"));
                    this.replan();
                    this.keepMessage = true;
                    return;
                }
                this.blockedAt = executor.blockedAt();
                this.avoid(this.blockedAt);
                this.climb(switch (executor.problem()) {
                    case COMES_BACK -> JelloText.t("ai.trip.comesBack", "A block keeps coming back");
                    case CANT_ACT -> JelloText.t("ai.trip.cantBreak", "A block won't break");
                    case OBSTRUCTED -> JelloText.t("ai.trip.obstructed", "Something is in the way of the crosshair");
                    default -> JelloText.t("ai.trip.noProgress", "Not getting anywhere");
                });
            }
            case SAFETY -> this.state = State.SAFETY;
            case IDLE -> this.replan();
            default -> {
            }
        }
    }

    /** The boat a plan may count on. Getting away from a mob leaves no time to put one on the water. */
    private Boats.Use boat() {
        if (this.noBoat) {
            return Boats.Use.NO;
        }
        Boats.Use boat = this.ai.boat();
        return this.quiet && boat == Boats.Use.CARRIED ? Boats.Use.NO : boat;
    }

    /** "Keep out of water" and the boat failed: it goes round the water from here on, and doesn't swim. */
    private boolean round() {
        return this.noBoat && this.avoidWater;
    }

    private static Goal at(long pos) {
        return com.mentalfrostbyte.jello.ai.plan.Goals.block(Pos.x(pos), Pos.y(pos), Pos.z(pos));
    }

    private static String noWayRound() {
        return JelloText.t("ai.trip.noWayRound", "The boat didn't work and there is no way round the water");
    }

    private void guideTick() {
        long feet = this.ai.feet();
        Goal goal = this.goal();
        if (goal.isAt(Pos.x(feet), Pos.y(feet), Pos.z(feet))) {
            this.state = State.ARRIVED;
            return;
        }
        if (++this.guideCheck % 20 != 0) {
            return;
        }
        // Off the line by more than 4 blocks, or at the end of a segment: plan again from here.
        double best = Double.MAX_VALUE;
        for (PathStep step : this.steps) {
            best = Math.min(best, Pos.dist(feet, step.to()));
        }
        long end = this.steps.isEmpty() ? feet : this.steps.get(this.steps.size() - 1).to();
        if (best > 4 || Pos.dist(feet, end) < 2) {
            this.state = State.PLANNING;
        }
    }

    /** Walk again from where the player is (after a pause, a safety stop or a choice). */
    void replan() {
        this.stopWalking();
        if (this.ticket != null) {
            this.ticket.cancel();
            this.ticket = null;
        }
        if (this.state != State.FAILED || this.failure == null) {
            this.state = State.PLANNING;
        }
    }

    /** Start over: the whole ladder again (Retry). */
    void retry() {
        this.ladder.reset();
        this.replans = 0;
        this.failure = null;
        if (this.round()) {
            this.noBoat = false; // only another go with a boat can change anything
        }
        this.state = State.PLANNING;
        this.replan();
    }

    /** Never break or stand around {@code pos} on this trip (lava, a stuck spot). */
    void avoid(long pos) {
        long feet = this.ai.feet();
        if (pos == Long.MIN_VALUE || pos == feet || Pos.offset(pos, 0, -1, 0) == feet) {
            return;
        }
        this.noBreak.add(pos);
        this.blocked.add(pos);
        this.blocked.add(Pos.offset(pos, 0, -1, 0));
    }

    /** The next walk seals lava beside a block before breaking it (the player chose Seal and go on). */
    void sealNext() {
        this.sealNext = true;
    }

    void allowBreaking() {
        this.walkOnly = false;
        this.retry();
    }

    void guide(boolean on) {
        this.guide = on;
        this.stopWalking();
        this.retry();
    }

    boolean guiding() {
        return this.guide;
    }

    void stop() {
        if (this.ticket != null) {
            this.ticket.cancel();
            this.ticket = null;
        }
        this.stopWalking();
    }

    /** Lets go of the executor, if this trip is the one walking (a preview trip never is). */
    private void stopWalking() {
        if (this.state == State.WALKING) {
            this.ai.executor().stop();
        }
    }

    private void climb(String reason) {
        this.stopWalking();
        AiStatus.Stuck.Attempt rung = this.ladder.next();
        if (rung == null) {
            this.fail(reason);
            return;
        }
        if (rung.kind() == AiStatus.Stuck.Attempt.Kind.AGAIN) {
            this.waitUntil = this.ai.ticks() + rung.value() * 20L;
        }
        if (rung.kind() == AiStatus.Stuck.Attempt.Kind.OTHER_WAY) {
            this.avoid(this.blockedAt);
            for (PathStep step : this.steps) {
                if (Pos.dist(step.to(), this.blockedAt) < 2) {
                    this.blocked.add(step.to());
                }
            }
        }
        this.say(JelloText.t("ai.trip.retry", "{0}: trying again", reason));
        this.replans = 0;
        this.state = State.PLANNING;
    }

    private void fail(String reason) {
        this.failure = reason;
        this.state = State.FAILED;
    }

    /** What the player is told when the trip failed, and what it tried. */
    AiStatus.Stuck stuck(double remaining) {
        return new AiStatus.Stuck(this.failure != null ? this.failure : "", this.walkOnly, this.ladder.tried(),
                this.blockedAt != Long.MIN_VALUE ? RouteBuild.pos(this.blockedAt) : null, remaining);
    }

    /** Every way to the goal's own height failed, so any height was good enough. */
    boolean anyHeight() {
        return this.ladder.triedColumn();
    }

    @Nullable String failure() {
        return this.failure;
    }

    /** The mobs the current plan took into account. */
    MobField mobs() {
        return this.mobs;
    }

    List<PathStep> steps() {
        return this.steps;
    }

    long start() {
        return this.steps.isEmpty() ? this.ai.feet() : this.steps.get(0).from();
    }

    int index() {
        if (this.state == State.WALKING && this.ai.executor().runner() != null) {
            return this.ai.executor().runner().index();
        }
        return 0;
    }

    boolean finalSegment() {
        return this.finalSegment;
    }

    List<RouteDetail.Hazard> hazards() {
        return this.hazards;
    }

    long planMillis() {
        return this.planMillis;
    }

    boolean walkOnly() {
        return this.walkOnly;
    }
}
