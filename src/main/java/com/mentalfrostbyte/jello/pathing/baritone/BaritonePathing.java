package com.mentalfrostbyte.jello.pathing.baritone;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.api.event.events.ChatEvent;
import baritone.api.event.events.PathEvent;
import baritone.api.event.listener.AbstractGameEventListener;
import baritone.api.pathing.calc.IPath;
import baritone.api.pathing.goals.Goal;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalNear;
import baritone.api.pathing.goals.GoalXZ;
import baritone.api.pathing.path.IPathExecutor;
import baritone.api.process.IBaritoneProcess;
import baritone.api.process.PathingCommand;
import baritone.api.process.PathingCommandType;
import baritone.api.utils.BetterBlockPos;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.pathing.PathingSettings;
import com.mentalfrostbyte.jello.pathing.impl.GoalSpec;
import com.mentalfrostbyte.jello.pathing.impl.PathingBackend;
import com.mentalfrostbyte.jello.pathing.impl.PathingConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

/**
 * C5 backend on the official Baritone API (W1). Every {@code baritone.*} import in Sigma lives in this package
 * (plan D10); this class is created only after {@code BaritoneProbe} passed, through {@link BaritoneFactory}.
 * <p>
 * API facts used here were read from libs/baritone-api-fabric-1.20.0.jar with javap (research 07 §C.3):
 * no public pause API (we register a REQUEST_PAUSE process), GoalNear/GoalBlock are swapped for GoalXZ while the
 * target column is unloaded ({@code simplifyUnloadedYCoord}), and {@code CustomGoalProcess} clears itself on
 * CALC_FAILED.
 */
public final class BaritonePathing implements PathingBackend {
    private final String version;
    private final IBaritone baritone;
    private final Settings settings;
    private final PauseProcess pauseProcess = new PauseProcess();
    private final BaritoneChatRouter chatRouter;
    private final BaritoneSettingsView settingsView;
    private Events events = NO_EVENTS;
    /** True while Sigma itself is starting or cancelling, so our own CANCELED events are not "external". */
    private boolean selfCancel;
    private boolean walkOnlyApplied;
    private boolean savedAllowBreak;
    private boolean savedAllowPlace;
    private boolean ownRendering;

    BaritonePathing(String version, PathingConfig config) {
        this.version = version;
        this.baritone = BaritoneAPI.getProvider().getPrimaryBaritone();
        this.settings = BaritoneAPI.getSettings();
        this.chatRouter = new BaritoneChatRouter(this.settings);
        this.settingsView = new BaritoneSettingsView(this.settings, config);
        BaritoneDefaults.applyFirstRun(this.settings, config);
        this.chatRouter.install();
        this.baritone.getPathingControlManager().registerProcess(this.pauseProcess);
        this.baritone.getGameEventHandler().registerEventListener(new Listener());
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public String name() {
        return "Baritone " + this.version;
    }

    @Override
    public @Nullable String unavailableReason() {
        return null;
    }

    @Override
    public void setEvents(Events events) {
        this.events = events == null ? NO_EVENTS : events;
    }

    @Override
    public void tick() {
        // logger/toaster/notifier are @JavaOnly and reset by `#reloadall`/settings reloads; keep ours in place.
        this.chatRouter.ensureInstalled();
    }

    @Override
    public void pathTo(GoalSpec goal, boolean walkOnly) {
        this.applyWalkOnly(walkOnly);
        this.selfCancel = true;
        try {
            this.baritone.getCustomGoalProcess().setGoalAndPath(toGoal(goal));
        } finally {
            this.selfCancel = false;
        }
    }

    @Override
    public boolean pathToBlock(Block block) {
        this.applyWalkOnly(false);
        this.selfCancel = true;
        try {
            this.baritone.getGetToBlockProcess().getToBlock(block);
        } finally {
            this.selfCancel = false;
        }
        return true;
    }

    static Goal toGoal(GoalSpec goal) {
        BlockPos pos = goal.pos();
        return switch (goal.kind()) {
            case BLOCK, PORTAL -> new GoalBlock(pos);
            case NEAR -> new GoalNear(pos, goal.radius());
            case XZ -> new GoalXZ(pos.getX(), pos.getZ());
        };
    }

    @Override
    public boolean isBusy() {
        return this.baritone.getPathingBehavior().isPathing()
                || this.baritone.getPathingControlManager().mostRecentInControl().map(p -> p != this.pauseProcess && p.isActive()).orElse(false);
    }

    @Override
    public boolean isCalculating() {
        return this.baritone.getPathingBehavior().getInProgress().isPresent() && !this.baritone.getPathingBehavior().hasPath();
    }

    @Override
    public void cancel() {
        this.selfCancel = true;
        try {
            this.baritone.getPathingBehavior().cancelEverything();
        } finally {
            this.selfCancel = false;
        }
        this.applyWalkOnly(false);
    }

    @Override
    public void forceCancel() {
        this.selfCancel = true;
        try {
            this.baritone.getPathingBehavior().cancelEverything();
            this.baritone.getPathingBehavior().forceCancel();
        } finally {
            this.selfCancel = false;
        }
        this.applyWalkOnly(false);
    }

    @Override
    public void setPaused(boolean paused) {
        this.pauseProcess.paused = paused;
    }

    @Override
    public String processName() {
        return this.baritone.getPathingControlManager().mostRecentInControl()
                .filter(p -> p != this.pauseProcess)
                .map(IBaritoneProcess::displayName0)
                .orElse("");
    }

    @Override
    public double etaTicks() {
        return this.baritone.getPathingBehavior().estimatedTicksToGoal().orElse(-1.0);
    }

    @Override
    public double segmentTicks() {
        return this.baritone.getPathingBehavior().ticksRemainingInSegment().orElse(-1.0);
    }

    @Override
    public int pathLength() {
        return this.baritone.getPathingBehavior().getPath().map(IPath::length).orElse(0);
    }

    @Override
    public int pathIndex() {
        IPathExecutor current = this.baritone.getPathingBehavior().getCurrent();
        return current == null ? 0 : current.getPosition();
    }

    @Override
    public List<BlockPos> currentPath() {
        IPathExecutor current = this.baritone.getPathingBehavior().getCurrent();
        IPath path = current != null ? current.getPath() : this.baritone.getPathingBehavior().getInProgress()
                .flatMap(finder -> finder.bestPathSoFar()).orElse(null);
        if (path == null) {
            return List.of();
        }
        List<BetterBlockPos> positions = path.positions();
        return Collections.unmodifiableList(new ArrayList<BlockPos>(positions));
    }

    @Override
    public List<BlockPos> knownPortals(BlockPos center, int radius) {
        try {
            var world = this.baritone.getWorldProvider().getCurrentWorld();
            if (world == null) {
                return List.of();
            }
            return world.getCachedWorld().getLocationsOf("nether_portal", 64, center.getX(), center.getZ(), Math.max(1, radius / 16));
        } catch (RuntimeException e) {
            Client.logger.warn("Baritone cache lookup for portals failed", e);
            return List.of();
        }
    }

    @Override
    public boolean mine(List<Block> blocks, int quantity) {
        if (blocks.isEmpty()) {
            return false;
        }
        this.baritone.getMineProcess().mine(Math.max(0, quantity), blocks.toArray(Block[]::new));
        return true;
    }

    @Override
    public boolean follow(Predicate<Entity> target) {
        this.baritone.getFollowProcess().follow(target);
        return true;
    }

    @Override
    public boolean explore() {
        BlockPos feet = this.baritone.getPlayerContext().playerFeet();
        this.baritone.getExploreProcess().explore(feet.getX(), feet.getZ());
        return true;
    }

    @Override
    public boolean farm(int range) {
        this.baritone.getFarmProcess().farm(range);
        return true;
    }

    @Override
    public boolean clearArea(BlockPos a, BlockPos b) {
        this.baritone.getBuilderProcess().clearArea(a, b);
        return true;
    }

    @Override
    public boolean executeCommand(String command) {
        this.chatRouter.openCommandWindow();
        return this.baritone.getCommandManager().execute(command);
    }

    @Override
    public List<String> tabComplete(String partialCommand) {
        return this.baritone.getCommandManager().tabComplete(partialCommand).limit(50).toList();
    }

    @Override
    public PathingSettings settings() {
        return this.settingsView;
    }

    @Override
    public void setOwnRendering(boolean ownRendering) {
        if (this.ownRendering == ownRendering) {
            return;
        }
        this.ownRendering = ownRendering;
        // Runtime only: put the user's values back before anything saves (BaritoneSettingsView.save()).
        this.settingsView.setRenderOverride(ownRendering);
    }

    /** "Walk only" for one goto: allowBreak/allowPlace off, the user's values restored afterwards (07 §D.1 screen 2). */
    private void applyWalkOnly(boolean walkOnly) {
        if (walkOnly == this.walkOnlyApplied) {
            return;
        }
        if (walkOnly) {
            this.savedAllowBreak = this.settings.allowBreak.value;
            this.savedAllowPlace = this.settings.allowPlace.value;
            this.settings.allowBreak.value = false;
            this.settings.allowPlace.value = false;
        } else {
            this.settings.allowBreak.value = this.savedAllowBreak;
            this.settings.allowPlace.value = this.savedAllowPlace;
        }
        this.walkOnlyApplied = walkOnly;
    }

    /** Holds Baritone still while {@link #paused}; the documented way to pause (07 §C.3 "Pause, resume and cancel"). */
    private final class PauseProcess implements IBaritoneProcess {
        volatile boolean paused;

        @Override
        public boolean isActive() {
            return this.paused;
        }

        @Override
        public PathingCommand onTick(boolean calcFailed, boolean isSafeToCancel) {
            BaritonePathing.this.baritone.getInputOverrideHandler().clearAllKeys();
            return new PathingCommand(null, PathingCommandType.REQUEST_PAUSE);
        }

        @Override
        public boolean isTemporary() {
            return true;
        }

        @Override
        public void onLostControl() {
        }

        @Override
        public double priority() {
            return 0.0;
        }

        @Override
        public String displayName0() {
            return "Sigma pause";
        }
    }

    private final class Listener implements AbstractGameEventListener {
        @Override
        public void onPathEvent(PathEvent event) {
            switch (event) {
                case CALC_FINISHED_NOW_EXECUTING, CONTINUING_ONTO_PLANNED_NEXT, SPLICING_ONTO_NEXT_EARLY -> BaritonePathing.this.events.onPathStarted();
                case CALC_FAILED, NEXT_CALC_FAILED -> BaritonePathing.this.events.onCalcFailed();
                case AT_GOAL -> BaritonePathing.this.events.onAtGoal();
                case CANCELED -> {
                    if (!BaritonePathing.this.selfCancel) {
                        BaritonePathing.this.events.onCancelledExternally();
                    }
                }
                default -> {
                }
            }
        }

        @Override
        public void onSendChatMessage(ChatEvent event) {
            // A typed `#command` (prefixControl): let its output reach chat instead of notifications.
            if (BaritonePathing.this.settings.prefixControl.value
                    && event.getMessage().startsWith(BaritonePathing.this.settings.prefix.value)) {
                BaritonePathing.this.chatRouter.openCommandWindow();
            }
        }
    }

    private static final Events NO_EVENTS = new Events() {
        @Override
        public void onPathStarted() {
        }

        @Override
        public void onCalcFailed() {
        }

        @Override
        public void onAtGoal() {
        }

        @Override
        public void onCancelledExternally() {
        }
    };
}
