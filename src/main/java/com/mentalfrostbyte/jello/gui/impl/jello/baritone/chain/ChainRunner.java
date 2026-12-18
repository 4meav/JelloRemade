package com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.event.impl.player.EventRunLoop;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathListener;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.build.SchematicBuilder;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.impl.AutoWaypoints;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import com.mentalfrostbyte.compat.SoundCompat;

/**
 * Runs a chain: a Baritone job and the steps that follow it, in order. Gotos end on the pathing service's
 * {@link PathListener} end states (ARRIVED, FAILED, CANCELLED); mining, following and building end when their job
 * leaves {@link PathingService#status()}, and are then checked (enough items mined, schematic complete). Client steps run
 * from the client tick. Disconnect and commands get a 5 s countdown first (a Disconnect may skip it); moving or Cancel
 * stops the chain there. Deposit opens the nearest container and shift-clicks the backpack into it, one slot a tick.
 * <p>A goto CANCELLED by anyone (the Stop buttons, a death, another goto replacing it) cancels the rest of the chain.
 * Lane W2's own: nothing in the pathing core changes.
 */
public final class ChainRunner implements PathListener {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ChainRunner INSTANCE = new ChainRunner();
    /** Pause after a Baritone step before the next starts, so the pill can show "Arrived". */
    private static final long PATH_GAP_MS = 1100L;
    private static final long CLIENT_GAP_MS = 350L;
    private static final int BUILD_LOAD_TICKS = 200;
    /** Deposit looks for a container this far from the player's eyes. */
    public static final int DEPOSIT_RANGE = 4;
    private static final int DEPOSIT_OPEN_TICKS = 40;

    /** A step's place in a run. */
    public enum State { PENDING, RUNNING, DONE, FAILED, SKIPPED }

    /** One step of the chain being built or run; the builder edits pending slots in place. */
    public static final class Slot {
        public ChainStep step;
        public State state = State.PENDING;
        /** What happened ("Arrived at Home", "Mined 9 of 16"), or null. */
        public @Nullable String note;
        /** Non-null for the job that was already running when the chain was attached; its label. */
        public final @Nullable String adopted;

        public Slot(ChainStep step) {
            this(step, null);
        }

        private Slot(ChainStep step, @Nullable String adopted) {
            this.step = step;
            this.adopted = adopted;
        }

        public String phrase() {
            return this.adopted != null ? this.adopted : this.step.phrase();
        }

        public boolean editable() {
            return this.adopted == null && this.state == State.PENDING;
        }
    }

    private enum Phase { RUN, GAP, COUNTDOWN }

    private enum Track { NONE, GOTO, PROCESS, BUILD_LOAD, BUILD, TIMER, COUNTDOWN, DEPOSIT_OPEN, DEPOSIT_MOVE }

    private final List<Slot> slots = new ArrayList<>();
    private @Nullable String name;
    private boolean running;
    private int index = -1;
    private Phase phase = Phase.RUN;
    private Track track = Track.NONE;
    private long stepStartMs;
    private long gapUntilMs;
    private int ticks;
    private boolean lastOk = true;
    private @Nullable String lastNote;
    private @Nullable BlockPos startPos;
    private @Nullable ResourceKey<Level> startDim;
    // the current step
    private boolean starting;
    private @Nullable Boolean gotoOutcome;
    private @Nullable String gotoNote;
    private @Nullable String gotoCancel;
    private @Nullable BlockPos gotoGoal;
    private @Nullable String expectedGoal;
    private boolean seenActive;
    private @Nullable String followName;
    private boolean disconnectPending;
    private @Nullable PathingService listened;
    private boolean registered;
    // what started the chain, when a trigger did
    private @Nullable String triggerReason;
    private ChainTrigger.@Nullable Kind triggerKind;
    private long triggeredAt;
    // deposit
    private int depositMenu = -1;
    private final Set<Integer> depositTried = new HashSet<>();

    private ChainRunner() {
    }

    public static ChainRunner get() {
        return INSTANCE;
    }

    /** Puts the runner on the event bus (idempotent). */
    public void register() {
        if (!this.registered) {
            this.registered = true;
            EventBus.register(this);
        }
    }

    // =====================================================================================================
    // Reading
    // =====================================================================================================

    public boolean isRunning() {
        return this.running;
    }

    /** The slots of the running (or last) chain, live. */
    public List<Slot> slots() {
        return this.slots;
    }

    public @Nullable String name() {
        return this.name;
    }

    public @Nullable Slot current() {
        return this.running && this.index >= 0 && this.index < this.slots.size() ? this.slots.get(this.index) : null;
    }

    /** Changes when the step or its phase does (the pill's cross-fade key). */
    public String key() {
        return this.index + ":" + this.phase + ":" + this.track;
    }

    /** "Step 2 of 3". */
    public String progressLabel() {
        return "Step " + Math.max(1, this.index + 1) + " of " + this.slots.size();
    }

    /** The step that runs next if the current one succeeds, or null. */
    public @Nullable Slot next() {
        for (int i = this.index + 1; i < this.slots.size(); i++) {
            Slot slot = this.slots.get(i);
            if (slot.state == State.PENDING && slot.step.when() != ChainStep.When.FAILURE) {
                return slot;
            }
        }
        return null;
    }

    /** True while the current step is a Baritone job (the pill and the Hub show the path then). */
    public boolean onPathStep() {
        return this.running && this.phase == Phase.RUN && (this.track == Track.GOTO || this.track == Track.PROCESS || this.track == Track.BUILD);
    }

    public boolean inCountdown() {
        return this.running && this.phase == Phase.COUNTDOWN;
    }

    /** Whole seconds left in the countdown, 5 → 1. */
    public int countdownLeft() {
        long left = ChainStep.COUNTDOWN_SECONDS * 1000L - (System.currentTimeMillis() - this.stepStartMs);
        return (int) Math.max(1, Math.ceil(left / 1000.0));
    }

    /** 1 → 0 over the countdown. */
    public float countdownFraction() {
        return 1.0F - Math.min(1.0F, (System.currentTimeMillis() - this.stepStartMs) / (ChainStep.COUNTDOWN_SECONDS * 1000.0F));
    }

    /** Why a trigger started this chain ("Inventory full", "Notch nearby"), or null when it was started by hand. */
    public @Nullable String triggerReason() {
        return this.running ? this.triggerReason : null;
    }

    public ChainTrigger.@Nullable Kind triggerKind() {
        return this.triggerKind;
    }

    /** When the trigger fired (the pill shows it for a few seconds). */
    public long triggeredAt() {
        return this.triggeredAt;
    }

    /** "Disconnecting in 4...", "Running .say hi in 4...". */
    public String countdownTitle() {
        Slot slot = this.current();
        if (slot == null) {
            return "";
        }
        return (slot.step.kind() == ChainStep.Kind.DISCONNECT ? "Disconnecting" : "Running " + ChainStep.command(slot.step.target())) + " in " + this.countdownLeft() + "...";
    }

    /** What a non-path step is doing: "Waiting 25 s", "Next: Disconnect". */
    public String stepTitle() {
        Slot slot = this.current();
        if (slot == null) {
            return "";
        }
        if (this.phase == Phase.GAP) {
            // what just happened ("Arrived at Home"); the pill and the Hub show the next step beside it
            return slot.note != null ? slot.note : slot.phrase();
        }
        if (this.track == Track.TIMER) {
            return "Waiting " + ChainStep.duration(this.stepSecondsLeft());
        }
        if (this.track == Track.BUILD_LOAD) {
            return "Loading " + slot.step.phrase().substring("Build ".length());
        }
        if (this.track == Track.DEPOSIT_OPEN) {
            return "Opening the chest";
        }
        if (this.track == Track.DEPOSIT_MOVE) {
            return "Depositing";
        }
        return slot.phrase();
    }

    /** Whole seconds left in a wait (at least 1), or -1 when the step is not a wait. */
    public int stepSecondsLeft() {
        Slot slot = this.current();
        if (slot == null || this.phase != Phase.RUN || this.track != Track.TIMER) {
            return -1;
        }
        long left = slot.step.amount() * 1000L - (System.currentTimeMillis() - this.stepStartMs);
        return (int) Math.max(1, Math.ceil(left / 1000.0));
    }

    /** 0..1 for a wait, -1 when the step has no progress to show. */
    public float stepFraction() {
        Slot slot = this.current();
        if (slot == null || this.phase != Phase.RUN || this.track != Track.TIMER) {
            return -1.0F;
        }
        return Math.min(1.0F, (System.currentTimeMillis() - this.stepStartMs) / (slot.step.amount() * 1000.0F));
    }

    // =====================================================================================================
    // Control
    // =====================================================================================================

    /** Starts {@code steps} from the first; returns why it cannot, or null. Replaces a running chain. */
    public @Nullable String run(@Nullable String routineName, List<ChainStep> steps) {
        return this.run(routineName, steps, null, null);
    }

    /** Runs a routine because its trigger fired; "Go back" then returns to where that happened. */
    public @Nullable String runTriggered(Routines.Routine routine, String reason) {
        return this.run(routine.name(), routine.steps(), reason, routine.trigger().kind());
    }

    private @Nullable String run(@Nullable String routineName, List<ChainStep> steps, @Nullable String reason, ChainTrigger.@Nullable Kind kind) {
        String problem = check(steps);
        if (problem != null) {
            return problem;
        }
        this.reset(routineName);
        this.triggerReason = reason;
        this.triggerKind = kind;
        this.triggeredAt = System.currentTimeMillis();
        steps.forEach(step -> this.slots.add(new Slot(step)));
        this.running = true;
        LOGGER.info("Chain: running {}{}", Routines.sentence(steps), reason != null ? " (" + reason + ")" : "");
        this.startAt(0);
        return null;
    }

    /**
     * Adds {@code followUps} after the job that is running now (a goto from Maps, a build...), which becomes step 1.
     * Returns why it cannot, or null.
     */
    public @Nullable String attach(List<ChainStep> followUps) {
        PathStatus status = PathingService.get().status();
        if (!status.isActive()) {
            return "Nothing is running to add steps after";
        }
        String problem = check(followUps);
        if (problem != null) {
            return problem;
        }
        String label = status.goal() == null ? "Current job" : status.goal();
        boolean job = W2Services.isJob(status);
        this.reset(null);
        Slot adopted = new Slot(ChainStep.create(job ? ChainStep.Kind.MINE : ChainStep.Kind.GOTO_COORDS, ChainStep.When.SUCCESS),
                job ? label : (status.state() == PathStatus.State.GUIDING ? "Guiding to " : "Going to ") + label);
        this.slots.add(adopted);
        followUps.forEach(step -> this.slots.add(new Slot(step)));
        this.running = true;
        this.index = 0;
        adopted.state = State.RUNNING;
        this.phase = Phase.RUN;
        this.stepStartMs = System.currentTimeMillis();
        this.ticks = 0;
        if (SchematicBuilder.get().isRunning()) {
            this.track = Track.BUILD;
        } else if (job) {
            this.track = Track.PROCESS;
            this.expectedGoal = status.goal();
            this.seenActive = true;
        } else {
            this.track = Track.GOTO;
            this.gotoGoal = status.goalPos();
        }
        LOGGER.info("Chain: after {}, {}", label, Routines.sentence(followUps));
        return null;
    }

    /** Adds a step at the end of the running chain (the builder's live edits). */
    public void append(ChainStep step) {
        if (this.running) {
            this.slots.add(new Slot(step));
        }
    }

    private static @Nullable String check(List<ChainStep> steps) {
        if (steps.isEmpty()) {
            return "Add a step first";
        }
        if (!Chains.enabled()) {
            return "Chains work in Jello only";
        }
        if (!W2Services.inWorld()) {
            return "Join a world first";
        }
        for (int i = 0; i < steps.size(); i++) {
            if (!steps.get(i).complete()) {
                return steps.get(i).missing() + " for step " + (i + 1);
            }
        }
        return null;
    }

    private void reset(@Nullable String routineName) {
        if (this.running) {
            this.cancel("Replaced by a new chain", false);
        }
        this.slots.clear();
        this.name = routineName;
        this.triggerReason = null;
        this.triggerKind = null;
        this.index = -1;
        this.lastOk = true;
        this.lastNote = null;
        this.track = Track.NONE;
        this.phase = Phase.RUN;
        this.disconnectPending = false;
        this.startPos = W2Services.inWorld() ? W2Services.playerPos() : null;
        this.startDim = W2Services.inWorld() ? W2Services.playerDimension() : null;
    }

    /**
     * Ends the chain here: the current step is marked stopped and the rest never run. With {@code stopJob} a Baritone
     * step of the chain is stopped too (the Stop buttons call {@link W2Services#stopPathing()}, which stops it itself).
     */
    public void cancel(String reason, boolean stopJob) {
        if (!this.running) {
            return;
        }
        Track was = this.track;
        boolean pathStep = this.phase == Phase.RUN && (was == Track.GOTO || was == Track.PROCESS || was == Track.BUILD);
        this.running = false;
        Slot slot = this.index >= 0 && this.index < this.slots.size() ? this.slots.get(this.index) : null;
        if (slot != null && slot.state == State.RUNNING) {
            slot.state = State.FAILED;
            slot.note = reason;
        }
        for (Slot rest : this.slots) {
            if (rest.state == State.PENDING) {
                rest.state = State.SKIPPED;
            }
        }
        this.track = Track.NONE;
        if (stopJob && pathStep) {
            if (was == Track.BUILD) {
                SchematicBuilder.get().stop();
            }
            PathingService.get().stop();
        }
        LOGGER.info("Chain: stopped ({})", reason);
        notice(com.mentalfrostbyte.jello.managers.util.notifs.Notice.of(com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind.CHAIN, "Chain stopped", reason).pill(UxIcons.STOP, UxRender.mix(UxRender.WHITE, 0xFF000000, 0.35F), 2600L));
    }

    /** The countdown's Cancel. */
    public void cancelCountdown() {
        if (this.inCountdown()) {
            Slot slot = this.current();
            boolean disconnect = slot != null && slot.step.kind() == ChainStep.Kind.DISCONNECT;
            this.cancel(disconnect ? "You stayed connected" : "The command did not run", false);
        }
    }

    // =====================================================================================================
    // Stepping
    // =====================================================================================================

    private void startAt(int from) {
        for (int i = from; i < this.slots.size(); i++) {
            Slot slot = this.slots.get(i);
            ChainStep.When when = slot.step.when();
            boolean runs = i == 0 || when == ChainStep.When.ALWAYS || (when == ChainStep.When.SUCCESS) == this.lastOk;
            if (runs) {
                this.index = i;
                this.begin(slot);
                return;
            }
            slot.state = State.SKIPPED;
        }
        this.finish();
    }

    private void begin(Slot slot) {
        slot.state = State.RUNNING;
        this.phase = Phase.RUN;
        this.track = Track.NONE;
        this.stepStartMs = System.currentTimeMillis();
        this.ticks = 0;
        this.gotoOutcome = null;
        this.gotoNote = null;
        this.gotoCancel = null;
        this.seenActive = false;
        this.expectedGoal = null;
        String failure;
        this.starting = true;
        try {
            failure = this.start(slot.step);
        } catch (RuntimeException e) {
            LOGGER.warn("Chain: step {} failed to start", slot.phrase(), e);
            failure = "Could not start: " + e.getMessage();
        } finally {
            this.starting = false;
        }
        if (failure != null) {
            this.complete(false, failure);
        }
    }

    /** Starts a step; returns why it could not, or null. Instant steps complete here. */
    private @Nullable String start(ChainStep step) {
        PathingService pathing = PathingService.get();
        Minecraft mc = Minecraft.getInstance();
        if (step.kind().needsBaritone() && !pathing.isAvailable()) {
            return step.kind().tile + " needs Baritone";
        }
        switch (step.kind()) {
            case GOTO_WAYPOINT -> {
                Waypoint waypoint = step.waypoint();
                if (waypoint == null) {
                    return "The waypoint " + (step.label().isEmpty() ? "" : step.label() + " ") + "is gone";
                }
                return this.trackGoto(waypoint.type() == Waypoint.Type.DEATH ? AutoWaypoints.goBack(waypoint) : W2Services.gotoWaypoint(waypoint), waypoint.pos());
            }
            case GOTO_COORDS -> {
                int[] coords = W2Services.parseCoords(step.target());
                if (coords == null) {
                    return "\"" + step.target() + "\" are not coordinates";
                }
                boolean yKnown = coords[1] != Integer.MIN_VALUE;
                BlockPos pos = new BlockPos(coords[0], yKnown ? coords[1] : W2Services.playerPos().getY(), coords[2]);
                GotoOptions options = new GotoOptions(yKnown ? GotoOptions.Precision.NEAR : GotoOptions.Precision.XZ_ONLY, 2, false, false,
                        W2Services.formatCoords(pos, yKnown));
                return this.trackGoto(pathing.goTo(pos, W2Services.playerDimension(), options), pos);
            }
            case GO_BACK -> {
                if (step.amount() == 1) {
                    Waypoint death = AutoWaypoints.latestDeath();
                    if (death == null) {
                        return "There is no death to go back to";
                    }
                    return this.trackGoto(AutoWaypoints.goBack(death), death.pos());
                }
                if (this.startPos == null || this.startDim == null) {
                    return "The start was not recorded";
                }
                return this.trackGoto(pathing.goTo(this.startPos, this.startDim, GotoOptions.defaults("your last spot")), this.startPos);
            }
            case MINE -> {
                ChainStep.MinePreset preset = Objects.requireNonNull(ChainStep.MinePreset.byId(step.target()));
                if (!pathing.mine(preset.blocks, step.amount())) {
                    return "Baritone could not start mining";
                }
                return this.trackProcess();
            }
            case FOLLOW -> {
                String target = step.target().isEmpty() ? nearestPlayer() : step.target();
                if (target == null) {
                    return "There is no one to follow";
                }
                this.followName = target;
                Player self = mc.player;
                if (!pathing.follow(entity -> entity instanceof Player player && player != self && player.getName().getString().equalsIgnoreCase(target))) {
                    return "Baritone could not follow " + target;
                }
                return this.trackProcess();
            }
            case BUILD -> {
                if (SchematicManager.get().file(step.target()) == null) {
                    return "The schematic " + step.phrase().substring("Build ".length()) + " is gone";
                }
                SchematicManager.get().select(step.target(), null);
                this.track = Track.BUILD_LOAD;
                return null;
            }
            case DEPOSIT -> {
                return this.startDeposit(mc);
            }
            case DISCONNECT, COMMAND -> {
                if (!step.countdown()) {
                    // a Disconnect set to go right away: the next frame leaves
                    this.disconnectPending = true;
                    return null;
                }
                this.phase = Phase.COUNTDOWN;
                this.track = Track.COUNTDOWN;
                return null;
            }
            case TOGGLE -> {
                Module module = findModule(step.target());
                if (module == null) {
                    return "There is no module named " + step.target();
                }
                module.setEnabled(step.amount() == 1);
                this.complete(true, module.getName() + (step.amount() == 1 ? " on" : " off"));
                return null;
            }
            case WAIT -> {
                this.track = Track.TIMER;
                return null;
            }
            case NOTIFY -> {
                String message = step.target().isBlank() ? "Your chain is done" : step.target();
                notice(com.mentalfrostbyte.jello.managers.util.notifs.Notice.of(com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind.CHAIN, this.name != null ? this.name : "Chain", message).pill(UxIcons.INFO, UxRender.ACCENT, 3200L));
                mc.getSoundManager().play(SoundCompat.ui(SoundEvents.NOTE_BLOCK_PLING.value(), 1.2F));
                this.complete(true, "Notified");
                return null;
            }
        }
        return null;
    }

    /** Opens the nearest chest, barrel or shulker box (the menu is waited for on the next ticks). */
    private @Nullable String startDeposit(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || mc.level == null) {
            return "Join a world first";
        }
        if (player.isShiftKeyDown()) {
            return "Can't open a chest while sneaking";
        }
        BlockPos container = nearestContainer(player);
        if (container == null) {
            return "No chest, barrel or shulker box within " + DEPOSIT_RANGE + " blocks";
        }
        Vec3 center = Vec3.atCenterOf(container);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, center);
        this.depositMenu = -1;
        this.depositTried.clear();
        this.track = Track.DEPOSIT_OPEN;
        mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(center, Direction.UP, container, false));
        return null;
    }

    private @Nullable String trackGoto(GotoHandle handle, BlockPos goal) {
        if (!handle.accepted()) {
            return handle.failureReason() != null ? handle.failureReason() : "The goto was refused";
        }
        this.track = Track.GOTO;
        this.gotoGoal = goal;
        return null;
    }

    private @Nullable String trackProcess() {
        PathStatus status = PathingService.get().status();
        this.track = Track.PROCESS;
        this.expectedGoal = status.goal();
        this.seenActive = status.isActive();
        return null;
    }

    private void complete(boolean ok, @Nullable String note) {
        Slot slot = this.current();
        if (slot == null) {
            return;
        }
        boolean path = this.track == Track.GOTO || this.track == Track.PROCESS || this.track == Track.BUILD;
        slot.state = ok ? State.DONE : State.FAILED;
        slot.note = note;
        this.lastOk = ok;
        this.lastNote = note;
        this.track = Track.NONE;
        this.phase = Phase.GAP;
        this.gapUntilMs = System.currentTimeMillis() + (path ? PATH_GAP_MS : CLIENT_GAP_MS);
        LOGGER.info("Chain: {} {} ({})", slot.phrase(), ok ? "done" : "failed", note);
    }

    private void finish() {
        this.running = false;
        this.track = Track.NONE;
        String title = this.name != null ? this.name : "Chain";
        if (this.lastOk) {
            notice(com.mentalfrostbyte.jello.managers.util.notifs.Notice.of(com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind.CHAIN, title + " finished", this.slots.size() + " step" + (this.slots.size() == 1 ? "" : "s") + " done")
                    .pill(UxIcons.CHECK, UxRender.GREEN, 3200L));
        } else {
            notice(com.mentalfrostbyte.jello.managers.util.notifs.Notice.of(com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind.CHAIN, title + " ended early", this.lastNote).pill(UxIcons.ALERT, UxRender.RED, 4200L));
        }
        LOGGER.info("Chain: finished ({})", this.lastOk ? "ok" : this.lastNote);
    }

    // =====================================================================================================
    // Events
    // =====================================================================================================

    @Override
    public void onStatusChanged(PathStatus previous, PathStatus current) {
        if (!this.running || this.starting || this.phase != Phase.RUN || this.track != Track.GOTO) {
            return;
        }
        switch (current.state()) {
            case ARRIVED -> {
                this.gotoOutcome = true;
                this.gotoNote = "Arrived" + (current.goal() != null ? " at " + current.goal() : "");
            }
            case FAILED -> {
                this.gotoOutcome = false;
                this.gotoNote = current.message() != null ? current.message() : "No path";
            }
            case CANCELLED -> this.gotoCancel = current.message() != null ? current.message() : "The goto stopped";
            default -> {
            }
        }
    }

    @EventTarget
    public void onTick(EventUpdate event) {
        PathingService service = PathingService.get();
        if (service != this.listened) {
            if (this.listened != null) {
                this.listened.removeListener(this);
            }
            service.addListener(this);
            this.listened = service;
        }
        if (!this.running || this.disconnectPending) {
            return;
        }
        if (!Chains.enabled()) {
            this.cancel("Chains work in Jello only", true);
            return;
        }
        try {
            this.step();
        } catch (RuntimeException e) {
            LOGGER.error("Chain tick failed", e);
            this.cancel("Something went wrong: " + e.getMessage(), true);
        }
    }

    private void step() {
        long now = System.currentTimeMillis();
        this.ticks++;
        Slot slot = this.current();
        if (slot == null) {
            return;
        }
        if (this.phase == Phase.GAP) {
            if (now >= this.gapUntilMs) {
                this.startAt(this.index + 1);
            }
            return;
        }
        if (this.track == Track.DEPOSIT_OPEN || this.track == Track.DEPOSIT_MOVE) {
            this.stepDeposit(Minecraft.getInstance());
            return;
        }
        PathStatus status = PathingService.get().status();
        switch (this.track) {
            case GOTO -> {
                if (this.gotoCancel != null) {
                    this.cancel(this.gotoCancel, false);
                } else if (this.gotoOutcome != null) {
                    this.complete(this.gotoOutcome, this.gotoNote);
                } else if (!status.isActive() && this.ticks > 60) {
                    // the end state slipped past the listener: decide from where the player stands
                    if (this.gotoGoal != null && W2Services.playerPos().distSqr(this.gotoGoal) <= 16) {
                        this.complete(true, "Arrived");
                    } else {
                        this.cancel("The goto ended", false);
                    }
                }
            }
            case PROCESS -> this.stepProcess(slot, status, now);
            case BUILD_LOAD -> {
                PlacementView view = SchematicManager.get().activeView();
                if (view != null && view.placement().file().equals(slot.step.target())) {
                    if (SchematicBuilder.get().start(view, false)) {
                        this.track = Track.BUILD;
                    } else {
                        this.complete(false, "Baritone could not start the build");
                    }
                } else if (this.ticks > BUILD_LOAD_TICKS) {
                    this.complete(false, "Could not load the schematic");
                }
            }
            case BUILD -> {
                SchematicBuilder.State state = SchematicBuilder.get().state();
                if (state == SchematicBuilder.State.DONE) {
                    this.complete(true, "Built");
                } else if (!SchematicBuilder.get().isRunning()) {
                    BuildProgress progress = SchematicManager.get().progress();
                    this.complete(false, "Build stopped at " + progress.correct() + " of " + progress.total() + " blocks");
                }
            }
            case TIMER -> {
                if (now - this.stepStartMs >= slot.step.amount() * 1000L) {
                    this.complete(true, "Waited " + ChainStep.duration(slot.step.amount()));
                }
            }
            case COUNTDOWN -> {
                if (now - this.stepStartMs >= ChainStep.COUNTDOWN_SECONDS * 1000L) {
                    if (slot.step.kind() == ChainStep.Kind.DISCONNECT) {
                        this.disconnectPending = true;
                    } else {
                        Client client = Client.getInstance();
                        boolean handled = client.commandManager != null && client.commandManager.handleChatMessage(ChainStep.command(slot.step.target()));
                        this.complete(handled, handled ? "Ran " + ChainStep.command(slot.step.target()) : "Not a Jello command");
                    }
                }
            }
            default -> {
            }
        }
    }

    private void stepProcess(Slot slot, PathStatus status, long now) {
        boolean ours = status.isActive() && Objects.equals(status.goal(), this.expectedGoal);
        if (ours) {
            this.seenActive = true;
            if (slot.adopted == null && slot.step.kind() == ChainStep.Kind.FOLLOW && now - this.stepStartMs >= slot.step.amount() * 60_000L) {
                this.track = Track.NONE;
                PathingService.get().stop();
                this.track = Track.PROCESS;
                this.complete(true, "Followed " + this.followName + " for " + slot.step.amount() + " min");
            }
            return;
        }
        if (!this.seenActive && this.ticks < 40) {
            return;
        }
        if (status.isActive()) {
            this.cancel("Replaced by " + (status.goal() != null ? status.goal().toLowerCase(Locale.ROOT) : "another job"), false);
            return;
        }
        if (slot.adopted != null) {
            this.complete(true, "Done");
        } else if (slot.step.kind() == ChainStep.Kind.MINE) {
            ChainStep.MinePreset preset = Objects.requireNonNull(ChainStep.MinePreset.byId(slot.step.target()));
            int have = countItems(preset);
            this.complete(have >= slot.step.amount(), have >= slot.step.amount() ? "Mined " + slot.step.amount() + " " + preset.label
                    : "Mined " + have + " of " + slot.step.amount());
        } else {
            this.complete(false, "Lost " + this.followName);
        }
    }

    /** Waits for the container to open, then shift-clicks one backpack slot a tick; closes it when done. */
    private void stepDeposit(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) {
            return;
        }
        AbstractContainerMenu menu = player.containerMenu;
        if (this.track == Track.DEPOSIT_OPEN) {
            if (menu != player.inventoryMenu && (menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu)) {
                this.depositMenu = menu.containerId;
                this.track = Track.DEPOSIT_MOVE;
                this.ticks = 0;
            } else if (this.ticks > DEPOSIT_OPEN_TICKS) {
                this.complete(false, "The chest did not open");
            }
            return;
        }
        if (menu == player.inventoryMenu || menu.containerId != this.depositMenu) {
            int left = depositLeft(player.getInventory());
            this.complete(left == 0, left == 0 ? "Deposited" : "The chest was closed");
            return;
        }
        if (this.ticks < 4) {
            // let the container's contents arrive first
            return;
        }
        for (net.minecraft.world.inventory.Slot slot : menu.slots) {
            if (slot.container != player.getInventory() || slot.getContainerSlot() < Inventory.getSelectionSize()
                    || slot.getContainerSlot() >= Inventory.INVENTORY_SIZE || this.depositTried.contains(slot.index)
                    || !slot.hasItem() || keeps(slot.getItem())) {
                continue;
            }
            this.depositTried.add(slot.index);
            mc.gameMode.handleContainerInput(menu.containerId, slot.index, 0, ContainerInput.QUICK_MOVE, player);
            return;
        }
        int left = depositLeft(player.getInventory());
        int moved = Math.max(0, this.depositTried.size() - left);
        player.closeContainer();
        if (this.depositTried.isEmpty()) {
            this.complete(true, "Nothing to deposit");
        } else if (left == 0) {
            this.complete(true, "Deposited " + moved + (moved == 1 ? " stack" : " stacks"));
        } else {
            this.complete(false, "The chest is full: " + left + (left == 1 ? " stack" : " stacks") + " left");
        }
    }

    /** Movement cancels a countdown (no screen open, so the pill's Cancel cannot be clicked). */
    @EventTarget
    public void onKey(EventKeyPress event) {
        if (!this.inCountdown() || event.getBlockPos() != null || event.isPressed()) {
            return;
        }
        InputConstants.Key key = InputConstants.Type.KEYBOARD.getOrCreate(event.getKey());
        Options options = Minecraft.getInstance().options;
        for (KeyMapping movement : new KeyMapping[]{options.keyUp, options.keyDown, options.keyLeft, options.keyRight, options.keyJump, options.keyShift}) {
            if (movement.matches(key)) {
                this.cancelCountdown();
                return;
            }
        }
    }

    /** Disconnects outside the tick (as the pause screen and AutoLog do); notices leaving the world. */
    @EventTarget
    public void onFrame(EventRunLoop event) {
        Minecraft mc = Minecraft.getInstance();
        if (this.disconnectPending) {
            this.disconnectPending = false;
            Slot slot = this.current();
            if (slot != null) {
                slot.state = State.DONE;
                slot.note = "Disconnected";
            }
            this.lastOk = true;
            this.running = false;
            this.track = Track.NONE;
            LOGGER.info("Chain: disconnecting");
            boolean local = mc.isLocalServer();
            mc.disconnectFromWorld(ClientLevel.DEFAULT_QUIT_MESSAGE);
            mc.gui.setScreen(local ? new TitleScreen() : new JoinMultiplayerScreen(new TitleScreen()));
            return;
        }
        if (this.running && mc.player == null) {
            this.cancel("You left the world", false);
        }
    }

    // =====================================================================================================
    // Helpers
    // =====================================================================================================

    private static @Nullable String nearestPlayer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return null;
        }
        Player self = mc.player;
        return mc.level.players().stream().filter(player -> player != self)
                .min(Comparator.comparingDouble(player -> player.distanceToSqr(self)))
                .map(player -> player.getName().getString()).orElse(null);
    }

    /** Names of the other players in the world, nearest first. */
    public static List<String> players() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return List.of();
        }
        Player self = mc.player;
        return mc.level.players().stream().filter(player -> player != self)
                .sorted(Comparator.comparingDouble(player -> player.distanceToSqr(self)))
                .map(player -> player.getName().getString()).toList();
    }

    /** The nearest chest, barrel or shulker box within {@link #DEPOSIT_RANGE} blocks of the eyes, or null. */
    private static @Nullable BlockPos nearestContainer(LocalPlayer player) {
        Vec3 eyes = player.getEyePosition();
        BlockPos origin = BlockPos.containing(eyes);
        BlockPos best = null;
        double bestDist = (DEPOSIT_RANGE + 0.5) * (DEPOSIT_RANGE + 0.5);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-DEPOSIT_RANGE, -DEPOSIT_RANGE, -DEPOSIT_RANGE), origin.offset(DEPOSIT_RANGE, DEPOSIT_RANGE, DEPOSIT_RANGE))) {
            Block block = player.level().getBlockState(pos).getBlock();
            if (!(block instanceof ChestBlock || block instanceof BarrelBlock || block instanceof ShulkerBoxBlock)) {
                continue;
            }
            double d = Vec3.atCenterOf(pos).distanceToSqr(eyes);
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    /** What Deposit leaves in the backpack: tools, weapons, armour, food, and totems. */
    public static boolean keeps(ItemStack stack) {
        if (stack.isDamageableItem() || stack.has(DataComponents.FOOD) || stack.has(DataComponents.TOOL) || stack.has(DataComponents.WEAPON)
                || stack.has(DataComponents.DEATH_PROTECTION)) {
            return true;
        }
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
    }

    /** Stacks above the hotbar that Deposit would still move. */
    private static int depositLeft(Inventory inventory) {
        int left = 0;
        for (int i = Inventory.getSelectionSize(); i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack stack = inventory.getNonEquipmentItems().get(i);
            if (!stack.isEmpty() && !keeps(stack)) {
                left++;
            }
        }
        return left;
    }

    /** What Baritone counts for a mine quantity: the drop and the block's own item, in the whole inventory. */
    private static int countItems(ChainStep.MinePreset preset) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return 0;
        }
        Inventory inventory = mc.player.getInventory();
        int count = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(preset.drop) || preset.blocks.stream().map(Block::asItem).anyMatch(stack::is)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /** A module by name, ignoring case and spaces. */
    public static @Nullable Module findModule(String name) {
        Client client = Client.getInstance();
        if (client.moduleManager == null || name.isBlank()) {
            return null;
        }
        String wanted = name.replace(" ", "").toLowerCase(Locale.ROOT);
        for (Module module : client.moduleManager.getModules()) {
            if (module.getName().replace(" ", "").toLowerCase(Locale.ROOT).equals(wanted)) {
                return module;
            }
        }
        return null;
    }

    /**
     * A chain notice through M6's NotificationManager (kind CHAIN: toast by default, per Notifier's settings); a click
     * on the toast opens the chain screen.
     */
    private static void notice(com.mentalfrostbyte.jello.managers.util.notifs.Notice notice) {
        notice.onClick(() -> ChainScreen.open(false));
        com.mentalfrostbyte.jello.managers.NotificationManager notifications = Client.getInstance().notificationManager;
        if (notifications != null) {
            notifications.post(notice);
        } else {
            StatusPill.post(notice.pillIcon, notice.title, notice.detail.isEmpty() ? null : notice.detail, notice.pillColor, notice.pillMs);
        }
    }
}
