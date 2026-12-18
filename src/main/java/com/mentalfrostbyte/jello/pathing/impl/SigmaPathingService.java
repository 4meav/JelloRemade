package com.mentalfrostbyte.jello.pathing.impl;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathListener;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.BuildSpec;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.pathing.PathingSettings;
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
import java.util.function.Predicate;
import com.mentalfrostbyte.compat.SoundCompat;

/**
 * The installed C5 {@link PathingService} (W1). Owns the backend (Baritone or guide mode) and the active
 * {@link GotoSession}; watches manual input, damage, death and world changes.
 * <p>
 * The backend is created lazily on the first player tick: Baritone's primary instance must exist before its API is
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
    private @Nullable PathingBackend backend;
    /** The other flavour's backend, kept while Jello Legit is on (Baritone cannot be restarted once shut down). */
    private @Nullable PathingBackend otherBackend;
    /** True while {@link #backend} is Jello Legit's: guide mode, no auto-walk, Baritone's # commands off. */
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
        Client.logger.info("Pathing: {}", this.probe.usable() ? "Baritone " + this.probe.version() : "guide mode (" + this.probe.reason() + ")");
    }

    /** Registers on the event bus and installs itself as {@link PathingService#get()}. */
    public void init() {
        EventBus.register(this);
        PathingService.install(this);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            if (this.backend != null) {
                this.backend.shutdown();
            }
            if (this.otherBackend != null) {
                this.otherBackend.shutdown();
            }
        });
    }

    public PathingConfig config() {
        return this.config;
    }

    WaypointStore store() {
        return WaypointStore.current();
    }

    /** Creates the backend on first use. */
    PathingBackend backend() {
        this.syncFlavour();
        if (this.backend == null) {
            PathingBackend created = null;
            if (!this.backendLegit && this.probe.usable()) {
                try {
                    // Reflective, so this always-loaded class never links against baritone.* (plan D10).
                    created = (PathingBackend) Class.forName("com.mentalfrostbyte.jello.pathing.baritone.BaritoneFactory")
                            .getMethod("create", String.class, PathingConfig.class)
                            .invoke(null, this.probe.version(), this.config);
                } catch (ReflectiveOperationException | LinkageError e) {
                    Client.logger.error("Baritone is loaded but Sigma could not start it; using guide mode", e);
                }
            }
            if (created == null) {
                String reason = this.backendLegit ? LEGIT_REASON
                        : this.probe.usable() ? "Baritone failed to start; see the log. Goto uses guide mode." : this.probe.reason();
                created = new FallbackPathing(reason, this.config, !this.backendLegit);
            }
            created.setEvents(new BackendEvents());
            this.backend = created;
            boolean available = created.isAvailable();
            if (available != this.probe.usable()) {
                this.publish(true);
            }
        }
        return this.backend;
    }

    // ---- PathingService ----

    @Override
    public boolean isAvailable() {
        this.syncFlavour();
        return this.backend != null ? this.backend.isAvailable() : !this.backendLegit && this.probe.usable();
    }

    @Override
    public String backendName() {
        if (this.backend != null) {
            return this.backend.name();
        }
        return !this.backendLegit && this.probe.usable() ? "Baritone " + this.probe.version() : "Guide";
    }

    @Override
    public @Nullable String unavailableReason() {
        if (this.backend != null) {
            return this.backend.unavailableReason();
        }
        return this.backendLegit ? LEGIT_REASON : this.probe.reason();
    }

    private static final String LEGIT_REASON = "Jello Legit keeps Baritone off: follow the arrow.";

    /**
     * Follows the client mode: Jello Legit ({@link ClientMode#LEGIT}, picked on the mode-select screen, so never
     * mid-world) gets guide mode without auto-walk, and Baritone's own {@code #} chat commands are switched off in
     * memory (restored on the way back, never saved). The other flavour's backend is kept for when it comes back.
     */
    private void syncFlavour() {
        Client client = Client.getInstance();
        boolean legit = client != null && client.clientMode == ClientMode.LEGIT;
        if (legit == this.backendLegit) {
            return;
        }

        this.backendLegit = legit;
        if (this.session != null) {
            this.cancelSession(this.session, "Client mode changed");
        }
        if (this.backend != null) {
            this.backend.forceCancel();
        }
        PathingBackend previous = this.backend;
        this.backend = this.otherBackend;
        this.otherBackend = previous;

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
        if (!this.isAvailable()) {
            return GotoHandle.refused("Going to the nearest block needs Baritone. " + Objects.requireNonNullElse(this.unavailableReason(), ""));
        }
        return this.startSession(GotoSession.forBlock(block, options), null, null, true);
    }

    private static GotoOptions withLabel(GotoOptions options, String label) {
        return options.label() == null || options.label().isBlank()
                ? new GotoOptions(options.precision(), options.nearRadius(), options.walkOnly(), options.elytra(), label)
                : options;
    }

    private GotoHandle startSession(GotoSession.Request request, @Nullable BlockPos pos, @Nullable ResourceKey<Level> dim, boolean yKnown) {
        if (Minecraft.getInstance().player == null) {
            return GotoHandle.refused("Not in a world");
        }
        PathingBackend backend = this.backend();
        if (this.session != null) {
            this.cancelSession(this.session, "Replaced by a new goto");
        }
        this.processLabel = null;
        this.pauseOwners.clear();
        backend.setPaused(false);
        GotoSession created = new GotoSession(this, backend, request);
        this.session = created;
        if (!created.start()) {
            this.session = null;
            PathingNotifier.send("Goto", created.failureReason());
            this.publishEnd(created.status());
            return created;
        }
        if (pos != null && dim != null) {
            this.remember(new PathStatus.RecentGoal(request.label(), pos, dim, yKnown, System.currentTimeMillis()));
        }
        if (!backend.isAvailable()) {
            PathingNotifier.send("Guide mode", "Follow the arrow to " + request.label() + ". " + backend.unavailableReason());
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
        return this.startProcess("Mining " + blocks.size() + " block type" + (blocks.size() == 1 ? "" : "s"), b -> b.mine(blocks, quantity));
    }

    @Override
    public boolean follow(Predicate<Entity> target) {
        return this.startProcess("Following", b -> b.follow(target));
    }

    @Override
    public boolean explore() {
        return this.startProcess("Exploring", PathingBackend::explore);
    }

    @Override
    public boolean farm(int range) {
        return this.startProcess("Farming (" + range + " blocks)", b -> b.farm(range));
    }

    /** CR-W1-3. */
    @Override
    public boolean clearArea(BlockPos a, BlockPos b) {
        return this.startProcess("Clearing area", backend -> backend.clearArea(a, b));
    }

    /** CR-SCHEM-1: lane SCHEM's "Build with Baritone". */
    @Override
    public boolean buildSchematic(String name, BuildSpec spec, boolean clearAir) {
        return this.startProcess("Building " + name, backend -> backend.buildSchematic(name, spec, clearAir));
    }

    @Override
    public boolean isBuilding() {
        return this.backend != null && this.backend.isBuilding();
    }

    private boolean startProcess(String label, Predicate<PathingBackend> start) {
        if (Minecraft.getInstance().player == null || !this.isAvailable()) {
            return false;
        }
        if (this.session != null) {
            this.cancelSession(this.session, "Replaced by " + label.toLowerCase());
        }
        if (!start.test(this.backend())) {
            return false;
        }
        this.processLabel = label;
        this.processIdleTicks = 0;
        this.processSeenBusy = false;
        this.publish(false);
        return true;
    }

    /** CR-W1-3: D's {@code .b}. */
    @Override
    public boolean executeCommand(String command) {
        return this.isAvailable() && this.backend().executeCommand(command);
    }

    /** CR-W1-3: {@code .b} suggestions. */
    @Override
    public List<String> tabComplete(String partialCommand) {
        return this.isAvailable() ? this.backend().tabComplete(partialCommand) : List.of();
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
            this.cancelSession(this.session, "Stopped");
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
            return this.session.status();
        }
        if (this.backend == null) {
            return PathStatus.IDLE;
        }
        // A process we started (mine, follow, clearArea...) or one started some other way: .b commands, Baritone's chat.
        // A build counts while paused too: the pause process is in control then, not the builder.
        boolean external = this.processLabel == null && this.backend.isAvailable() && (this.backend.isBusy() || this.backend.isBuilding());
        if (this.processLabel != null || external) {
            String process = this.backend.processName();
            return new PathStatus(this.isPaused() ? PathStatus.State.PAUSED : PathStatus.State.PATHING,
                    process, this.processLabel != null ? this.processLabel : process, null, null, this.backend.etaTicks(),
                    this.backend.segmentTicks(), -1, -1, this.backend.pathLength(), this.backend.pathIndex(), 0, 0, null, 0L);
        }
        return PathStatus.IDLE;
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

    @Override
    public @Nullable PathingSettings settings() {
        return this.isAvailable() ? this.backend().settings() : null;
    }

    /** Path nodes for the in-world renderer; empty when none. */
    @Override
    public List<BlockPos> currentPath() {
        return this.backend == null ? List.of() : this.backend.currentPath();
    }

    public void setOwnRendering(boolean ownRendering) {
        if (this.backend != null) {
            this.backend.setOwnRendering(ownRendering);
        }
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
            PathingNotifier.send("Arrived", "Arrived at " + finished.request().label() + " (" + finished.elapsed() + ")");
            if (this.config.arrivalSound()) {
                Minecraft.getInstance().getSoundManager().play(SoundCompat.ui(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F));
            }
        } else if (finished.state() == PathStatus.State.FAILED) {
            PathingNotifier.send("Goto failed", Objects.requireNonNullElse(finished.failureReason(), "Unknown reason"));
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
        PathingBackend backend = this.backend();
        backend.tick();
        this.watchDamage(mc.player);
        if (this.session != null) {
            this.session.tick(this.isPaused());
        } else if (this.processLabel != null) {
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
            this.cancelSession(this.session, "World changed");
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
                PathingNotifier.send("Goto paused", "You moved. Resume from the Baritone Hub.");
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
            PathingNotifier.send("Goto paused", "You took damage. Resume from the Baritone Hub.");
        }
    }

    /** Called by AutoWaypoints when the player dies: a death ends the goto. */
    public void onPlayerDeath() {
        if (this.session != null) {
            this.cancelSession(this.session, "You died");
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

    private final class BackendEvents implements PathingBackend.Events {
        @Override
        public void onPathStarted() {
            if (SigmaPathingService.this.session != null) {
                SigmaPathingService.this.session.onPathStarted();
            }
        }

        @Override
        public void onCalcFailed() {
            if (SigmaPathingService.this.session != null) {
                SigmaPathingService.this.session.onCalcFailed();
            }
        }

        @Override
        public void onAtGoal() {
            if (SigmaPathingService.this.session != null) {
                SigmaPathingService.this.session.onAtGoal();
            }
        }

        @Override
        public void onCancelledExternally() {
            if (SigmaPathingService.this.session != null) {
                SigmaPathingService.this.session.onCancelledExternally();
            }
            SigmaPathingService.this.processLabel = null;
        }
    }
}
