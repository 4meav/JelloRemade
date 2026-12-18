package com.mentalfrostbyte.jello.pathing.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.waypoint.impl.DimensionMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * One goto (MIGRATION_PLAN §8, research 07 §D.2 (4)): Planning → Pathing ⇄ Paused → PortalTransit → Arrived |
 * Failed | Cancelled; Guiding when there is no Baritone. Driven by {@link SigmaPathingService} on the client thread.
 * <ul>
 *   <li>Arrival: inside the goal by our own check, or Baritone's AT_GOAL. DEATH waypoints are removed on arrival.</li>
 *   <li>Calc failure ladder: same goal after 2 s, then GoalNear r=4, then GoalXZ, then Failed with a reason.</li>
 *   <li>Stuck: under 1 block of net movement in 15 s while pathing: force-cancel and re-issue, at most 3 times.</li>
 *   <li>Portal leg: walk into the portal, wait for the dimension change (15 s timeout, then re-enter, 3 tries).</li>
 *   <li>A dimension change during a normal leg (player used a portal by hand) re-plans from the new dimension.</li>
 * </ul>
 */
final class GotoSession implements GotoHandle {
    static final int RETRY_DELAY_TICKS = 40;
    static final int STUCK_TICKS = 300;
    static final int MAX_STUCK_RETRIES = 3;
    static final int PORTAL_TIMEOUT_TICKS = 300;
    static final int MAX_PORTAL_TRIES = 3;
    /** Ticks Baritone may sit idle, outside the goal and without an event, before that counts as a failed calc. */
    static final int IDLE_GRACE_TICKS = 40;

    /** What the user asked for. Exactly one of {@code destination} and {@code block} is set. */
    record Request(WaypointRouter.@Nullable Destination destination, @Nullable Block block, @Nullable UUID waypointId,
                   boolean deathWaypoint, GotoOptions options) {
        String label() {
            if (this.options.label() != null && !this.options.label().isBlank()) {
                return this.options.label();
            }
            return this.destination != null ? this.destination.label() : JelloText.t("pathing.goto.nearest", "nearest {0}", this.block.getName().getString());
        }
    }

    private final SigmaPathingService service;
    private final PathingBackend backend;
    private final Request request;
    private final long startedAtMs = Util.getMillis();
    private List<WaypointRouter.Leg> legs = List.of();
    private int legIndex;
    private PathStatus.State state = PathStatus.State.PLANNING;
    private @Nullable String message;
    private @Nullable String failureReason;
    private boolean accepted = true;
    private GoalSpec activeGoal;
    private int calcRetries;
    private int retryAtTick = -1;
    private int stuckRetries;
    private @Nullable Vec3 stuckAnchor;
    private int stuckAnchorTick;
    private int portalTries;
    private int portalEnteredTick = -1;
    private int idleTicks;
    private int ticks;
    private double startDistance = -1;

    GotoSession(SigmaPathingService service, PathingBackend backend, Request request) {
        this.service = service;
        this.backend = backend;
        this.request = request;
    }

    // ---- GotoHandle ----

    @Override
    public boolean accepted() {
        return this.accepted;
    }

    @Override
    public @Nullable String failureReason() {
        return this.failureReason;
    }

    @Override
    public void cancel() {
        this.service.cancelSession(this, JelloText.t("pathing.goto.cancelled", "Cancelled"));
    }

    // ---- lifecycle ----

    /** Plans the route and starts the first leg. False (and FAILED, not accepted) when it cannot start at all. */
    boolean start() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return this.refuse(JelloText.t("pathing.goto.notInWorld", "Not in a world"));
        }
        if (this.request.block() != null) {
            if (!this.backend.pathToBlock(this.request.block())) {
                return this.refuse(JelloText.t("pathing.goto.blockNeedsBaritone", "Going to a block type needs Baritone"));
            }
            this.legs = List.of();
            this.state = PathStatus.State.PLANNING;
            return true;
        }
        WaypointRouter.Plan plan = WaypointRouter.plan(player.level().dimension(), player.blockPosition(),
                this.request.destination(), this.request.options(), this.service.store(), this.backend);
        if (plan.failure() != null) {
            return this.refuse(plan.failure());
        }
        this.legs = plan.legs();
        this.legIndex = 0;
        this.beginLeg(this.currentLeg().goal());
        return true;
    }

    private boolean refuse(String reason) {
        this.accepted = false;
        this.failureReason = reason;
        this.state = PathStatus.State.FAILED;
        return false;
    }

    private WaypointRouter.Leg currentLeg() {
        return this.legs.get(this.legIndex);
    }

    private void beginLeg(GoalSpec goal) {
        this.activeGoal = goal;
        this.idleTicks = 0;
        this.resetStuck();
        this.backend.pathTo(goal, this.request.options().walkOnly());
        this.state = this.backend.isAvailable() ? PathStatus.State.PLANNING : PathStatus.State.GUIDING;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && this.startDistance < 0) {
            this.startDistance = goal.distanceFrom(player.position());
        }
    }

    /** Called every client tick by the service while this session is active. */
    void tick(boolean paused) {
        this.ticks++;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            this.service.cancelSession(this, JelloText.t("pathing.goto.disconnected", "Disconnected"));
            return;
        }
        if (paused) {
            if (this.state != PathStatus.State.PAUSED) {
                this.state = PathStatus.State.PAUSED;
            }
            this.resetStuck();
            return;
        }
        if (this.state == PathStatus.State.PAUSED) {
            this.state = this.backend.isAvailable() ? PathStatus.State.PATHING : PathStatus.State.GUIDING;
            this.message = null;
        }
        if (this.request.block() != null) {
            this.tickBlockGoto();
            return;
        }
        ResourceKey<Level> dimension = mc.level.dimension();
        WaypointRouter.Leg leg = this.currentLeg();
        if (!dimension.equals(leg.dimension())) {
            this.onDimensionChanged(dimension, leg);
            return;
        }
        if (this.retryAtTick >= 0) {
            if (this.ticks >= this.retryAtTick) {
                this.retryAtTick = -1;
                this.beginLeg(this.activeGoal);
            }
            return;
        }
        BlockPos feet = player.blockPosition();
        if (leg.kind() == WaypointRouter.LegKind.FINAL && this.activeGoal.isReached(feet)) {
            this.arrive();
            return;
        }
        if (leg.kind() == WaypointRouter.LegKind.PORTAL) {
            this.tickPortalLeg(player);
        }
        if (this.backend.isAvailable()) {
            this.tickStuckAndIdle(player);
        }
    }

    private void tickBlockGoto() {
        // GetToBlockProcess ends itself on arrival; Baritone reports AT_GOAL first.
        if (!this.backend.isBusy() && this.ticks > IDLE_GRACE_TICKS) {
            this.arrive();
        }
    }

    private void tickPortalLeg(LocalPlayer player) {
        boolean inPortal = player.portalProcess != null && player.portalProcess.isInsidePortalThisTick();
        if (inPortal && this.state != PathStatus.State.PORTAL_TRANSIT) {
            this.state = PathStatus.State.PORTAL_TRANSIT;
            this.message = JelloText.t("pathing.goto.enteringPortal", "Entering portal");
            this.portalEnteredTick = this.ticks;
        } else if (this.state == PathStatus.State.PORTAL_TRANSIT && this.ticks - this.portalEnteredTick > PORTAL_TIMEOUT_TICKS) {
            if (++this.portalTries >= MAX_PORTAL_TRIES) {
                this.fail(JelloText.t("pathing.goto.portalFailed", "The portal didn't take you through"));
                return;
            }
            this.message = JelloText.t("pathing.goto.reenteringPortal", "Re-entering portal ({0}/{1})", this.portalTries + 1, MAX_PORTAL_TRIES);
            this.beginLeg(this.currentLeg().goal());
        }
    }

    private void onDimensionChanged(ResourceKey<Level> dimension, WaypointRouter.Leg leg) {
        boolean expected = leg.kind() == WaypointRouter.LegKind.PORTAL && this.legIndex + 1 < this.legs.size()
                && this.legs.get(this.legIndex + 1).dimension().equals(dimension);
        if (expected) {
            this.legIndex++;
            this.message = null;
            this.startDistance = -1;
            this.service.onPortalUsed();
            this.beginLeg(this.currentLeg().goal());
            return;
        }
        // The player changed dimension some other way: plan again from here.
        LocalPlayer player = Minecraft.getInstance().player;
        WaypointRouter.Plan plan = WaypointRouter.plan(dimension, player.blockPosition(), this.request.destination(),
                this.request.options(), this.service.store(), this.backend);
        if (plan.failure() != null) {
            this.fail(plan.failure());
            return;
        }
        this.legs = plan.legs();
        this.legIndex = 0;
        this.startDistance = -1;
        this.message = JelloText.t("pathing.goto.replanned", "Re-planned from the {0}", DimensionMath.displayName(dimension));
        this.beginLeg(this.currentLeg().goal());
    }

    private void tickStuckAndIdle(LocalPlayer player) {
        if (this.backend.isCalculating()) {
            this.resetStuck();
            return;
        }
        if (!this.backend.isBusy()) {
            // CustomGoalProcess gives up silently in some cases; treat a long idle as a failed calc.
            if (++this.idleTicks > IDLE_GRACE_TICKS && this.state != PathStatus.State.PORTAL_TRANSIT) {
                this.onCalcFailed();
            }
            return;
        }
        this.idleTicks = 0;
        Vec3 position = player.position();
        if (this.stuckAnchor == null || position.distanceToSqr(this.stuckAnchor) > 1.0) {
            this.stuckAnchor = position;
            this.stuckAnchorTick = this.ticks;
            return;
        }
        if (this.ticks - this.stuckAnchorTick > STUCK_TICKS) {
            if (++this.stuckRetries > MAX_STUCK_RETRIES) {
                this.fail(JelloText.t("pathing.goto.stuck", "Stuck: no progress for 15 seconds"));
                return;
            }
            this.message = JelloText.t("pathing.goto.stuckRetrying", "Stuck, retrying ({0}/{1})", this.stuckRetries, MAX_STUCK_RETRIES);
            this.backend.forceCancel();
            this.beginLeg(this.activeGoal);
        }
    }

    private void resetStuck() {
        this.stuckAnchor = null;
        this.stuckAnchorTick = this.ticks;
    }

    // ---- backend events ----

    void onPathStarted() {
        if (this.state == PathStatus.State.PLANNING) {
            this.state = PathStatus.State.PATHING;
        }
        this.idleTicks = 0;
    }

    void onAtGoal() {
        if (this.request.block() != null) {
            this.arrive();
            return;
        }
        if (!this.legs.isEmpty() && this.currentLeg().kind() == WaypointRouter.LegKind.FINAL) {
            this.arrive();
        }
        // On a portal leg AT_GOAL just means "standing in the portal": wait for the dimension change.
    }

    void onCalcFailed() {
        if (this.state == PathStatus.State.ARRIVED || this.state == PathStatus.State.FAILED
                || this.state == PathStatus.State.CANCELLED) {
            return;
        }
        if (!this.backend.isAvailable()) {
            String why = this.backend instanceof FallbackPathing fallback ? fallback.stopReason() : null;
            this.message = why == null ? JelloText.t("pathing.goto.autoWalkStopped", "Auto-walk stopped") : JelloText.t("pathing.goto.autoWalkStoppedWhy", "Auto-walk stopped: {0}", why);
            return; // guide mode keeps guiding; the arrow still points at the target
        }
        String refused = this.backend.stopIsFinal() ? this.backend.stopReason() : null;
        if (refused != null) {
            // Refused before starting (Jello AI: no way there with air to breathe): wider goals swim the same water.
            this.fail(refused);
            return;
        }
        this.idleTicks = 0;
        this.calcRetries++;
        boolean portalLeg = !this.legs.isEmpty() && this.currentLeg().kind() == WaypointRouter.LegKind.PORTAL;
        if (portalLeg) {
            if (this.calcRetries > MAX_PORTAL_TRIES) {
                this.fail(JelloText.t("pathing.goto.noPortalPath", "Couldn't find a path to the portal"));
                return;
            }
            this.scheduleRetry(this.activeGoal, JelloText.t("pathing.goto.retryN", "Retry {0}/{1}", this.calcRetries, MAX_PORTAL_TRIES));
            return;
        }
        switch (this.calcRetries) {
            case 1 -> this.scheduleRetry(this.activeGoal, JelloText.t("pathing.goto.retry1", "Retry 1/3"));
            case 2 -> this.scheduleRetry(this.activeGoal.widened(4), JelloText.t("pathing.goto.retry2", "Retry 2/3 (within 4 blocks)"));
            case 3 -> this.scheduleRetry(this.activeGoal.asXz(), JelloText.t("pathing.goto.retry3", "Retry 3/3 (any height)"));
            default -> this.fail(this.request.options().walkOnly()
                    ? JelloText.t("pathing.goto.noWalkPath", "No walking path found. Try again without Walk only.")
                    : JelloText.t("pathing.goto.noPath", "No path found to {0}", this.request.label()));
        }
    }

    /**
     * Baritone cancelled its path without us asking. Its goal processes also cancel themselves on arrival, and
     * everything is cancelled on a dimension change, so only a cancel away from the goal is a real stop.
     */
    void onCancelledExternally() {
        if (this.state == PathStatus.State.ARRIVED || this.state == PathStatus.State.FAILED
                || this.state == PathStatus.State.CANCELLED) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            if (this.request.block() != null) {
                if (this.isNextTo(player.blockPosition(), this.request.block())) {
                    this.arrive();
                    return;
                }
            } else if (!this.legs.isEmpty()) {
                WaypointRouter.Leg leg = this.currentLeg();
                if (!player.level().dimension().equals(leg.dimension())) {
                    return; // the next tick advances the portal leg or re-plans
                }
                if (leg.kind() == WaypointRouter.LegKind.PORTAL) {
                    boolean inPortal = player.portalProcess != null && player.portalProcess.isInsidePortalThisTick();
                    if (inPortal || this.state == PathStatus.State.PORTAL_TRANSIT) {
                        return; // waiting for the dimension change
                    }
                } else if (this.activeGoal.isReached(player.blockPosition())) {
                    this.arrive();
                    return;
                }
            }
        }
        this.service.cancelSession(this, Objects.requireNonNullElse(this.backend.stopReason(), JelloText.t("pathing.goto.stoppedBaritone", "Stopped from Baritone")));
    }

    /** GetToBlockProcess stops within reach of the block. */
    private boolean isNextTo(BlockPos feet, Block block) {
        net.minecraft.world.level.Level level = Minecraft.getInstance().level;
        if (level == null) {
            return false;
        }
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, -3, -3), feet.offset(3, 4, 3))) {
            if (level.getBlockState(pos).is(block)) {
                return true;
            }
        }
        return false;
    }

    private void scheduleRetry(GoalSpec goal, String note) {
        this.activeGoal = goal;
        this.message = note;
        this.retryAtTick = this.ticks + RETRY_DELAY_TICKS;
        this.state = PathStatus.State.PLANNING;
    }

    private void arrive() {
        this.state = PathStatus.State.ARRIVED;
        this.message = null;
        this.backend.cancel();
        if (this.request.deathWaypoint() && this.request.waypointId() != null) {
            this.service.store().remove(this.request.waypointId());
        }
        this.service.onSessionFinished(this);
    }

    void fail(String reason) {
        this.state = PathStatus.State.FAILED;
        this.failureReason = reason;
        this.message = reason;
        this.backend.cancel();
        this.service.onSessionFinished(this);
    }

    void markCancelled(String reason) {
        this.state = PathStatus.State.CANCELLED;
        this.message = reason;
        this.backend.cancel();
    }

    // ---- status ----

    PathingBackend backend() {
        return this.backend;
    }

    PathStatus.State state() {
        return this.state;
    }

    Request request() {
        return this.request;
    }

    long startedAtMs() {
        return this.startedAtMs;
    }

    PathStatus status() {
        LocalPlayer player = Minecraft.getInstance().player;
        boolean routed = this.legs.size() > 1;
        BlockPos goalPos = this.activeGoal == null ? null : this.activeGoal.pos();
        ResourceKey<Level> goalDim = this.legs.isEmpty() ? null : this.currentLeg().dimension();
        double distance = player == null || this.activeGoal == null ? -1 : this.activeGoal.distanceFrom(player.position());
        float progress = this.startDistance > 0 && distance >= 0
                ? (float) Math.max(0, Math.min(1, 1 - distance / this.startDistance)) : -1;
        if (this.state == PathStatus.State.ARRIVED) {
            progress = 1;
        }
        String goalText = this.request.label();
        if (routed && this.legIndex == 0) {
            goalText = JelloText.t("pathing.goto.viaPortal", "{0} ({1}, via portal)", goalText, DimensionMath.displayName(this.request.destination().dimension()));
        }
        return new PathStatus(
                this.state,
                this.backend.isAvailable() ? this.backend.processName() : "Guide",
                goalText,
                goalPos,
                goalDim,
                this.backend.etaTicks(),
                this.backend.segmentTicks(),
                distance,
                progress,
                this.backend.pathLength(),
                this.backend.pathIndex(),
                routed ? this.legIndex + 1 : 0,
                routed ? this.legs.size() : 0,
                this.message,
                this.startedAtMs);
    }

    /** For notifications: "3m 12s". */
    String elapsed() {
        long seconds = Math.max(0, (Util.getMillis() - this.startedAtMs) / 1000);
        return seconds >= 60 ? seconds / 60 + "m " + seconds % 60 + "s" : seconds + "s";
    }

    static Request forWaypoint(Waypoint waypoint, GotoOptions options) {
        return new Request(new WaypointRouter.Destination(waypoint.pos(), waypoint.yKnown(), waypoint.dim(), waypoint.name()),
                null, waypoint.id(), waypoint.type() == Waypoint.Type.DEATH, options);
    }

    static Request forPos(BlockPos pos, ResourceKey<Level> dimension, GotoOptions options) {
        String label = pos.getX() + " " + pos.getY() + " " + pos.getZ();
        boolean yKnown = options.precision() != GotoOptions.Precision.XZ_ONLY;
        return new Request(new WaypointRouter.Destination(pos, yKnown, dimension, label), null, null, false, options);
    }

    static Request forBlock(Block block, GotoOptions options) {
        return new Request(null, block, null, false, options);
    }

    WaypointStore store() {
        return this.service.store();
    }
}
