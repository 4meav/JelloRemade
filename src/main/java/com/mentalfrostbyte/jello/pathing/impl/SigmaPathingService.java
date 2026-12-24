package com.mentalfrostbyte.jello.pathing.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.pathing.BuildEngine;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathListener;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.BuildSpec;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.pathing.PathingSettings;
import com.mentalfrostbyte.jello.pathing.ai.JelloAiBackend;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Predicate;
import com.mentalfrostbyte.compat.SoundCompat;

/**
 * The installed C5 {@link PathingService} (W1). Its {@link EngineRouter} picks the engine for each call (Jello AI,
 * Baritone when installed and chosen, or guide mode, plan 5); it owns the active {@link GotoSession} and watches manual
 * input, damage, death and world changes.
 * <p>
 * Backends are created lazily, on a player tick or a call: Baritone's primary instance must exist before its API is
 * touched, and {@code Client.start()} runs while Minecraft is still constructing.
 */
public final class SigmaPathingService implements PathingService {
    /** Pause owners used by Sigma itself. */
    public static final Object USER = "user";
    static final Object INPUT = "manual input";
    static final Object DAMAGE = "damage";
    private static final int MAX_RECENT = 8;

    private final PathingConfig config;
    private final BaritoneProbe.Result probe;
    private final EngineRouter router;
    /** The backend of the current goto or process (or of the last one); null before the first. */
    private @Nullable PathingBackend backend;
    /** True while the client mode is Jello Legit: Baritone off and its # commands off, Jello AI with Legit limits. */
    private boolean backendLegit;
    private @Nullable GotoSession session;
    /** Label of a non-goto process (mine, follow...) started through this service; null when none. */
    private @Nullable String processLabel;
    /** Ticks the labelled process has looked idle; Baritone takes a tick or two to put a new process in control. */
    private int processIdleTicks;
    /** Whether Baritone has run the labelled process yet: before, it gets a start grace; after, idle means done. */
    private boolean processSeenBusy;
    private static final int PROCESS_START_GRACE = 20;
    private static final int PROCESS_END_GRACE = 2;
    private final Set<Object> pauseOwners = new LinkedHashSet<>();
    private final List<PathListener> listeners = new CopyOnWriteArrayList<>();
    private final Deque<PathStatus.RecentGoal> recent = new ArrayDeque<>();
    private PathStatus lastPublished = PathStatus.IDLE;
    private @Nullable String lastWorldKey;
    private float lastHealth = -1;

    public SigmaPathingService(Path configFile) {
        this.config = PathingConfig.load(configFile);
        this.probe = BaritoneProbe.check();
        this.router = new EngineRouter(this.config, this.probe, BackendEvents::new);
        Client.logger.info("Pathing: {}", this.probe.usable() ? "Baritone " + this.probe.version() : "guide mode (" + this.probe.reason() + ")");
    }

    /** Registers on the event bus and installs itself as {@link PathingService#get()}. */
    public void init() {
        EventBus.register(this);
        PathingService.install(this);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> this.router.shutdown());
    }

    public PathingConfig config() {
        return this.config;
    }

    WaypointStore store() {
        return WaypointStore.current();
    }

    // ---- PathingService ----

    /** CR-1: true when the router can move the player (Jello AI is built in), not only when Baritone is there. */
    @Override
    public boolean isAvailable() {
        this.syncFlavour();
        if (this.session != null) {
            return this.session.backend().isAvailable();
        }
        return this.router.canMove(this.backendLegit);
    }

    /** CR-1: the engine of the current job ("Jello AI 1.0", "Baritone 1.20.0", "Guide"), else the one a walk would use. */
    @Override
    public String backendName() {
        this.syncFlavour();
        if (this.session != null) {
            return this.session.backend().name();
        }
        if (this.processLabel != null && this.backend != null) {
            return this.backend.name();
        }
        return this.router.nameForWalk(this.backendLegit);
    }

    @Override
    public @Nullable String unavailableReason() {
        this.syncFlavour();
        if (this.session != null) {
            return this.session.backend().unavailableReason();
        }
        return this.router.whyNot(this.backendLegit);
    }

    /**
     * Follows the client mode: Jello Legit ({@link ClientMode#LEGIT}, picked on the mode-select screen, so never
     * mid-world) gets Jello AI with Legit limits or guide mode, never Baritone, and Baritone's own {@code #} chat
     * commands are switched off in memory (restored on the way back, never saved).
     */
    private void syncFlavour() {
        Client client = Client.getInstance();
        boolean legit = client != null && client.clientMode == ClientMode.LEGIT;
        if (legit == this.backendLegit) {
            return;
        }

        this.backendLegit = legit;
        if (this.session != null) {
            this.cancelSession(this.session, JelloText.t("pathing.goto.modeChanged", "Client mode changed"));
        }
        if (this.backend != null) {
            this.backend.forceCancel();
        }
        this.processLabel = null;

        if (this.probe.usable()) {
            try {
                Class.forName("com.mentalfrostbyte.jello.pathing.baritone.BaritoneFactory")
                        .getMethod("lockChatCommands", boolean.class)
                        .invoke(null, legit);
            } catch (ReflectiveOperationException | LinkageError e) {
                Client.logger.warn("Could not switch Baritone's # commands for Jello Legit", e);
            }
        }
        this.publish(true);
    }

    @Override
    public GotoHandle goTo(Waypoint waypoint, GotoOptions options) {
        return this.startSession(GotoSession.forWaypoint(waypoint, withLabel(options, waypoint.name())), waypoint.pos(), waypoint.dim(), waypoint.yKnown());
    }

    @Override
    public GotoHandle goTo(BlockPos pos, ResourceKey<Level> dimension, GotoOptions options) {
        GotoSession.Request request = GotoSession.forPos(pos, dimension, options);
        return this.startSession(request, pos, dimension, request.destination().yKnown());
    }

    @Override
    public GotoHandle goToBlock(Block block, GotoOptions options) {
        return this.startSession(GotoSession.forBlock(block, options), null, null, true);
    }

    private static GotoOptions withLabel(GotoOptions options, String label) {
        return options.label() == null || options.label().isBlank()
                ? new GotoOptions(options.precision(), options.nearRadius(), options.walkOnly(), options.elytra(), label)
                : options;
    }

    private GotoHandle startSession(GotoSession.Request request, @Nullable BlockPos pos, @Nullable ResourceKey<Level> dim, boolean yKnown) {
        if (Minecraft.getInstance().player == null) {
            return GotoHandle.refused(JelloText.t("pathing.goto.notInWorld", "Not in a world"));
        }
        this.syncFlavour();
        EngineRouter.Pick pick = this.router.pick(EngineRouter.Work.WALK, this.backendLegit);
        PathingBackend backend = pick.backend();
        if (request.options().elytra() && this.router.baritoneUsable(this.backendLegit) && this.router.baritone() != null) {
            backend = this.router.baritone(); // elytra: Baritone, else walk (plan 5)
        }
        if (backend == null) {
            return GotoHandle.refused(Objects.requireNonNullElse(pick.refusal(), JelloText.t("pathing.goto.noEngine", "No engine can go there")));
        }
        if (request.block() != null && backend instanceof FallbackPathing) {
            return GotoHandle.refused(JelloText.t("pathing.nearestBlockNeeds", "Going to the nearest block needs Jello AI or Baritone. {0}", Objects.requireNonNullElse(backend.unavailableReason(), "")));
        }
        if (pick.notice() != null) {
            PathingNotifier.send("Jello AI", pick.notice());
        }
        if (this.session != null) {
            this.cancelSession(this.session, JelloText.t("pathing.goto.replacedByGoto", "Replaced by a new goto"));
        }
        if (this.backend != null && this.backend != backend) {
            this.backend.cancel();
        }
        this.backend = backend;
        this.processLabel = null;
        this.pauseOwners.clear();
        backend.setPaused(false);
        GotoSession created = new GotoSession(this, backend, request);
        this.session = created;
        if (!created.start()) {
            this.session = null;
            PathingNotifier.send(JelloText.t("pathing.notice.goto", "Goto"), created.failureReason());
            this.publishEnd(created.status());
            return created;
        }
        if (pos != null && dim != null) {
            this.remember(new PathStatus.RecentGoal(request.label(), pos, dim, yKnown, System.currentTimeMillis()));
        }
        if (!backend.isAvailable()) {
            PathingNotifier.send(JelloText.t("pathing.notice.guideMode", "Guide mode"), JelloText.t("pathing.notice.followArrow", "Follow the arrow to {0}. {1}", request.label(), backend.unavailableReason()));
        }
        this.publish(false);
        return created;
    }

    private void remember(PathStatus.RecentGoal goal) {
        this.recent.removeIf(existing -> existing.pos().equals(goal.pos()) && existing.dimension().equals(goal.dimension()));
        this.recent.addFirst(goal);
        while (this.recent.size() > MAX_RECENT) {
            this.recent.removeLast();
        }
    }

    @Override
    public boolean mine(List<Block> blocks, int quantity) {
        return this.startProcess(blocks.size() == 1 ? JelloText.t("pathing.process.mining.one", "Mining {0} block type", blocks.size()) : JelloText.t("pathing.process.mining.many", "Mining {0} block types", blocks.size()), EngineRouter.Work.DIG,
                b -> b.mine(blocks, quantity));
    }

    @Override
    public boolean follow(Predicate<Entity> target) {
        return this.startProcess(JelloText.t("pathing.process.following", "Following"), EngineRouter.Work.WALK, b -> b.follow(target));
    }

    @Override
    public boolean explore() {
        return this.startProcess(JelloText.t("pathing.process.exploring", "Exploring"), EngineRouter.Work.WALK, PathingBackend::explore);
    }

    @Override
    public boolean farm(int range) {
        return this.startProcess(JelloText.t("pathing.process.farming", "Farming ({0} blocks)", range), EngineRouter.Work.FARM, b -> b.farm(range));
    }

    /** CR-W1-3. */
    @Override
    public boolean clearArea(BlockPos a, BlockPos b) {
        return this.startProcess(JelloText.t("pathing.process.clearing", "Clearing area"), EngineRouter.Work.DIG, backend -> backend.clearArea(a, b));
    }

    /** CR-SCHEM-1: builds the placed schematic with the engine picked for those. */
    @Override
    public boolean buildSchematic(String name, BuildSpec spec, boolean clearAir) {
        return this.startProcess(JelloText.t("pathing.process.building", "Building {0}", name), legit -> this.router.pickBuild(legit), backend -> backend.buildSchematic(name, spec, clearAir));
    }

    /** CR-B6-SCHEM-HELPER. */
    @Override
    public boolean gatherAndBuild(String name) {
        return this.startProcess(JelloText.t("pathing.process.building", "Building {0}", name), legit -> this.router.pickGather(legit), backend -> backend.gatherAndBuild(name));
    }

    @Override
    public BuildEngine buildEngine() {
        return this.config.buildEngine();
    }

    @Override
    public void setBuildEngine(BuildEngine engine) {
        this.config.setBuildEngine(engine);
    }

    @Override
    public boolean canBuildWith(BuildEngine engine) {
        this.syncFlavour();
        return engine != BuildEngine.BARITONE || this.router.baritoneUsable(this.backendLegit);
    }

    @Override
    public String buildEngineName() {
        this.syncFlavour();
        return this.isBuilding() ? this.backend.name() : this.router.nameForBuild(this.backendLegit);
    }

    @Override
    public boolean isBuilding() {
        return this.backend != null && this.backend.isBuilding();
    }

    private boolean startProcess(String label, EngineRouter.Work work, Predicate<PathingBackend> start) {
        return this.startProcess(label, legit -> this.router.pick(work, legit), start);
    }

    private boolean startProcess(String label, Function<Boolean, EngineRouter.Pick> engine, Predicate<PathingBackend> start) {
        if (Minecraft.getInstance().player == null) {
            return false;
        }
        this.syncFlavour();
        EngineRouter.Pick pick = engine.apply(this.backendLegit);
        PathingBackend chosen = pick.backend();
        if (chosen == null || chosen instanceof FallbackPathing) {
            return false;
        }
        if (this.session != null) {
            this.cancelSession(this.session, JelloText.t("pathing.goto.replacedBy", "Replaced by {0}", label.toLowerCase()));
        }
        if (this.backend != null && this.backend != chosen) {
            this.backend.cancel();
        }
        if (!start.test(chosen)) {
            return false;
        }
        if (pick.notice() != null) {
            PathingNotifier.send("Jello AI", pick.notice());
        }
        this.backend = chosen;
        this.processLabel = label;
        this.processIdleTicks = 0;
        this.processSeenBusy = false;
        this.publish(false);
        return true;
    }

    /** CR-W1-3: D's {@code .b}. CR-1: Jello AI's grammar words go to Jello AI, the rest to Baritone when installed. */
    @Override
    public boolean executeCommand(String command) {
        this.syncFlavour();
        PathingBackend chosen = this.router.forCommand(command, this.backendLegit);
        if (chosen == null) {
            return false;
        }
        if (this.session != null && chosen == this.session.backend() && chosen instanceof JelloAiBackend) {
            this.cancelSession(this.session, JelloText.t("pathing.goto.replacedByCommand", "Replaced by a command"));
        }
        boolean ran = chosen.executeCommand(command);
        if (ran && this.session == null && this.processLabel == null) {
            this.backend = chosen; // what the command started shows in status()
        }
        return ran;
    }

    /** CR-W1-3: {@code .b} suggestions; Jello AI's for its own words, Baritone's for the rest. */
    @Override
    public List<String> tabComplete(String partialCommand) {
        this.syncFlavour();
        boolean typingFirst = !partialCommand.contains(" ");
        List<String> out = new ArrayList<>();
        PathingBackend baritone = this.router.baritoneUsable(this.backendLegit) ? this.router.baritone() : null;
        if (baritone != null && this.router.baritoneChosen(this.backendLegit)) {
            return baritone.tabComplete(partialCommand);
        }
        if ((typingFirst || JelloAiBackend.understands(partialCommand)) && com.mentalfrostbyte.jello.ai.api.JelloAi.get().available()) {
            out.addAll(this.router.jello().tabComplete(partialCommand));
        }
        if (baritone != null && (typingFirst || !JelloAiBackend.understands(partialCommand))) {
            for (String s : baritone.tabComplete(partialCommand)) {
                if (!out.contains(s)) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    @Override
    public void pause() {
        this.pause(USER);
    }

    @Override
    public void resume() {
        this.resume(USER);
    }

    /** CR-W1-3: per-owner pause. */
    @Override
    public void pause(Object owner) {
        if (this.pauseOwners.add(owner) && this.pauseOwners.size() == 1 && this.backend != null) {
            this.backend.setPaused(true);
            this.publish(false);
        }
    }

    /** CR-W1-3: releases {@code owner}'s pause; resumes when no owner is left. The Hub's Resume releases all. */
    @Override
    public void resume(Object owner) {
        boolean changed = owner == USER ? !this.pauseOwners.isEmpty() : this.pauseOwners.remove(owner);
        if (owner == USER) {
            this.pauseOwners.clear();
        }
        if (changed && this.pauseOwners.isEmpty() && this.backend != null) {
            this.backend.setPaused(false);
            this.publish(false);
        }
    }

    @Override
    public boolean isPaused() {
        return !this.pauseOwners.isEmpty();
    }

    @Override
    public void stop() {
        if (this.session != null) {
            this.cancelSession(this.session, JelloText.t("pathing.goto.stopped", "Stopped"));
        } else if (this.backend != null) {
            this.backend.cancel();
        }
        this.processLabel = null;
        this.pauseOwners.clear();
        if (this.backend != null) {
            this.backend.setPaused(false);
        }
        this.publish(false);
    }

    @Override
    public void forceStop() {
        this.stop();
        if (this.backend != null) {
            this.backend.forceCancel();
        }
    }

    @Override
    public PathStatus status() {
        if (this.session != null) {
            return withSafetyStop(this.session.status(), this.session.backend());
        }
        if (this.backend == null) {
            return PathStatus.IDLE;
        }
        // A process we started (mine, follow, clearArea...) or one started some other way: .b commands, Baritone's chat.
        // A build counts while paused too: the pause process is in control then, not the builder.
        boolean external = this.processLabel == null && this.backend.isAvailable() && (this.backend.isBusy() || this.backend.isBuilding());
        if (this.processLabel != null || external) {
            String process = this.backend.processName();
            return withSafetyStop(new PathStatus(this.isPaused() ? PathStatus.State.PAUSED : PathStatus.State.PATHING,
                    process, this.processLabel != null ? this.processLabel : process, null, null, this.backend.etaTicks(),
                    this.backend.segmentTicks(), -1, -1, this.backend.pathLength(), this.backend.pathIndex(), 0, 0, null, 0L),
                    this.backend);
        }
        return PathStatus.IDLE;
    }

    /** Plan 3.6: a Jello AI safety stop shows as PAUSED with a "Safety stop: …" message; there are no new states. */
    private static PathStatus withSafetyStop(PathStatus s, PathingBackend backend) {
        if (!(backend instanceof JelloAiBackend jello) || !s.isActive() || s.state() == PathStatus.State.PAUSED) {
            return s;
        }
        String stop = jello.safetyStop();
        return stop == null ? s : new PathStatus(PathStatus.State.PAUSED, s.process(), s.goal(), s.goalPos(), s.goalDimension(),
                s.etaTicks(), s.segmentTicks(), s.distance(), s.progress(), s.pathLength(), s.pathIndex(), s.leg(), s.legs(), stop,
                s.startedAtMs());
    }

    @Override
    public List<PathStatus.RecentGoal> recentGoals() {
        return List.copyOf(this.recent);
    }

    @Override
    public void addListener(PathListener listener) {
        this.listeners.add(listener);
    }

    @Override
    public void removeListener(PathListener listener) {
        this.listeners.remove(listener);
    }

    /** CR-1: the active engine's settings. Only Baritone has {@link PathingSettings} groups; Jello AI's are in JelloAi. */
    @Override
    public @Nullable PathingSettings settings() {
        this.syncFlavour();
        PathingBackend baritone = this.router.baritoneUsable(this.backendLegit) ? this.router.baritone() : null;
        return baritone != null ? baritone.settings() : null;
    }

    /** Path nodes for the in-world renderer; empty when none. */
    @Override
    public List<BlockPos> currentPath() {
        return this.backend == null ? List.of() : this.backend.currentPath();
    }

    public void setOwnRendering(boolean ownRendering) {
        this.router.setOwnRendering(ownRendering);
    }

    // ---- session plumbing ----

    void cancelSession(GotoSession target, String reason) {
        if (this.session != target) {
            return;
        }
        target.markCancelled(reason);
        PathStatus last = target.status();
        this.session = null;
        this.pauseOwners.clear();
        if (this.backend != null) {
            this.backend.setPaused(false);
        }
        this.publishEnd(last);
    }

    void onSessionFinished(GotoSession finished) {
        if (this.session != finished) {
            return;
        }
        PathStatus last = finished.status();
        this.session = null;
        this.pauseOwners.clear();
        if (finished.state() == PathStatus.State.ARRIVED) {
            PathingNotifier.send(PathingNotifier.arrivedTitle(), JelloText.t("pathing.notice.arrivedAt", "Arrived at {0} ({1})", finished.request().label(), finished.elapsed()));
            if (this.config.arrivalSound()) {
                Minecraft.getInstance().getSoundManager().play(SoundCompat.ui(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F));
            }
        } else if (finished.state() == PathStatus.State.FAILED) {
            PathingNotifier.send(PathingNotifier.gotoFailedTitle(), Objects.requireNonNullElse(finished.failureReason(), JelloText.t("pathing.notice.unknownReason", "Unknown reason")));
        }
        this.publishEnd(last);
    }

    /** Listeners see the end state (ARRIVED, FAILED or CANCELLED with its message), then IDLE. */
    private void publishEnd(PathStatus last) {
        this.fire(this.lastPublished, last);
        this.lastPublished = PathStatus.IDLE;
        this.fire(last, PathStatus.IDLE);
    }

    void onPortalUsed() {
        // AutoWaypoints records the portal pair from the dimension-change event itself.
    }

    // ---- events ----

    @EventTarget
    public void onUpdate(EventUpdate event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        this.syncFlavour();
        if (this.router.baritoneUsable(this.backendLegit)) {
            this.router.baritone(); // made early, so its own # commands show in status() (as before)
        }
        this.router.tick(this.backendLegit);
        this.watchDamage(mc.player);
        if (this.session == null && this.processLabel == null && (this.backend == null || !this.backend.isBusy())) {
            // A process started outside Sigma (Baritone's own # commands) shows in status(), as before.
            PathingBackend baritone = this.router.baritoneUsable(this.backendLegit) ? this.router.baritone() : null;
            if (baritone != null && (baritone.isBusy() || baritone.isBuilding())) {
                this.backend = baritone;
            }
        }
        PathingBackend backend = this.backend;
        if (this.session != null) {
            this.session.tick(this.isPaused());
        } else if (this.processLabel != null && backend != null) {
            // isBuilding: Baritone's builder can leave control for a while mid-build (waiting, replanning).
            if (backend.isBusy() || backend.isBuilding() || this.isPaused()) {
                this.processSeenBusy |= backend.isBusy();
                this.processIdleTicks = 0;
            } else if (++this.processIdleTicks > (this.processSeenBusy ? PROCESS_END_GRACE : PROCESS_START_GRACE)) {
                // Done ("Done building", nothing left to mine...): straight to IDLE, so the HUD clears at once.
                this.processLabel = null;
                this.processIdleTicks = 0;
            }
        }
        this.publish(false);
    }

    @EventTarget
    public void onLoadWorld(EventLoadWorld event) {
        String key = Client.getInstance().waypointsManager == null ? null : Client.getInstance().waypointsManager.getWorldKey();
        if (this.session != null && key != null && this.lastWorldKey != null && !key.equals(this.lastWorldKey)) {
            this.cancelSession(this.session, JelloText.t("pathing.goto.worldChanged", "World changed"));
        }
        this.lastWorldKey = key;
        this.lastHealth = -1;
    }

    /** Physical movement keys pause a goto (§8 item 4). Baritone drives movement without key events. */
    @EventTarget
    public void onKey(EventKeyPress event) {
        if (this.session == null || !this.config.pauseOnInput() || event.getBlockPos() != null || this.pauseOwners.contains(INPUT)) {
            return;
        }
        InputConstants.Key key = InputConstants.Type.KEYBOARD.getOrCreate(event.getKey());
        Options options = Minecraft.getInstance().options;
        for (KeyMapping movement : new KeyMapping[]{options.keyUp, options.keyDown, options.keyLeft, options.keyRight, options.keyJump, options.keyShift}) {
            if (movement.matches(key)) {
                this.pause(INPUT);
                PathingNotifier.send(JelloText.t("pathing.notice.gotoPaused", "Goto paused"), JelloText.t("pathing.notice.pausedMoved", "You moved. Resume from the Baritone Hub."));
                return;
            }
        }
    }

    /** Damage pauses the goto, except fall damage on landing (07 §D.2 (4)). */
    private void watchDamage(LocalPlayer player) {
        float health = player.getHealth();
        boolean hurtNow = player.hurtTime > 0 && player.hurtTime == player.hurtDuration && health < this.lastHealth;
        this.lastHealth = health;
        if (!hurtNow || this.session == null || !this.config.pauseOnInput() || player.isDeadOrDying()) {
            return;
        }
        DamageSource source = player.getLastDamageSource();
        if (source != null && source.is(DamageTypeTags.IS_FALL)) {
            return;
        }
        if (!this.pauseOwners.contains(DAMAGE)) {
            this.pause(DAMAGE);
            PathingNotifier.send(JelloText.t("pathing.notice.gotoPaused", "Goto paused"), JelloText.t("pathing.notice.pausedDamage", "You took damage. Resume from the Baritone Hub."));
        }
    }

    /** Called by AutoWaypoints when the player dies: a death ends the goto. */
    public void onPlayerDeath() {
        if (this.session != null) {
            this.cancelSession(this.session, JelloText.t("pathing.goto.died", "You died"));
        }
    }

    private void publish(boolean availabilityChanged) {
        PathStatus current = this.status();
        PathStatus previous = this.lastPublished;
        if (availabilityChanged || previous.state() != current.state() || !Objects.equals(previous.goal(), current.goal())
                || !Objects.equals(previous.message(), current.message()) || previous.leg() != current.leg()) {
            this.lastPublished = current;
            this.fire(previous, current);
        }
    }

    private void fire(PathStatus previous, PathStatus current) {
        for (PathListener listener : new ArrayList<>(this.listeners)) {
            try {
                listener.onStatusChanged(previous, current);
            } catch (RuntimeException e) {
                Client.logger.error("Path listener {} failed", listener, e);
            }
        }
    }

    /** One backend's events; only the session or process that backend runs hears them. */
    private final class BackendEvents implements PathingBackend.Events {
        private final PathingBackend source;

        BackendEvents(PathingBackend source) {
            this.source = source;
        }

        private @Nullable GotoSession session() {
            GotoSession session = SigmaPathingService.this.session;
            return session != null && session.backend() == this.source ? session : null;
        }

        @Override
        public void onPathStarted() {
            GotoSession session = this.session();
            if (session != null) {
                session.onPathStarted();
            }
        }

        @Override
        public void onCalcFailed() {
            GotoSession session = this.session();
            if (session != null) {
                session.onCalcFailed();
            }
        }

        @Override
        public void onAtGoal() {
            GotoSession session = this.session();
            if (session != null) {
                session.onAtGoal();
            }
        }

        @Override
        public void onCancelledExternally() {
            GotoSession session = this.session();
            if (session != null) {
                session.onCancelledExternally();
            }
            if (SigmaPathingService.this.backend == this.source) {
                SigmaPathingService.this.processLabel = null;
            }
        }
    }
}
