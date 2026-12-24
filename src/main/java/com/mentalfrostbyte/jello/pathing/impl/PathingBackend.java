package com.mentalfrostbyte.jello.pathing.impl;

import com.mentalfrostbyte.jello.pathing.BuildSpec;
import com.mentalfrostbyte.jello.pathing.PathingSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * What {@link SigmaPathingService} drives (W1 internal, not a contract): {@code BaritonePathing} or
 * {@link FallbackPathing}. Single dimension only; {@link GotoSession} does routing, retries and pausing on input.
 * Client thread only.
 */
public interface PathingBackend {

    /** Callbacks from the backend to the goto orchestrator. */
    interface Events {
        /** A path (or the next segment) started executing. */
        void onPathStarted();

        /** The calculation failed; Baritone gives up on the goal (CALC_FAILED / NEXT_CALC_FAILED). */
        void onCalcFailed();

        /** The backend believes the goal is reached (Baritone AT_GOAL). */
        void onAtGoal();

        /** Something other than Sigma cancelled pathing (e.g. the user typed {@code #stop}). */
        void onCancelledExternally();
    }

    boolean isAvailable();

    /** "Baritone 1.20.0" or "Guide". */
    String name();

    @Nullable String unavailableReason();

    void setEvents(Events events);

    /** Called every client tick while a world is loaded. */
    void tick();

    /** Starts pathing to {@code goal}, replacing whatever ran. {@code walkOnly} forbids breaking and placing. */
    void pathTo(GoalSpec goal, boolean walkOnly);

    /** Nearest block of a type. False when unsupported (guide mode). */
    boolean pathToBlock(Block block);

    /** Calculating or walking a path (or, in guide mode, guiding). */
    boolean isBusy();

    /** Still calculating, nothing to walk yet. */
    boolean isCalculating();

    void cancel();

    void forceCancel();

    void setPaused(boolean paused);

    /** Name of what is in control ("Custom Goal", "Mine", "Guide"), "" when idle. */
    String processName();

    double etaTicks();

    double segmentTicks();

    int pathLength();

    int pathIndex();

    /** Current path nodes for drawing; empty when none. */
    List<BlockPos> currentPath();

    /** Known portal blocks within {@code radius} of {@code center} from the pathfinder's chunk cache; may be empty. */
    List<BlockPos> knownPortals(BlockPos center, int radius);

    // Processes; false when unsupported.
    boolean mine(List<Block> blocks, int quantity);

    boolean follow(Predicate<Entity> target);

    boolean explore();

    boolean farm(int range);

    boolean clearArea(BlockPos a, BlockPos b);

    /** CR-SCHEM-1: Baritone's builder on the spec. False when the backend cannot build. */
    default boolean buildSchematic(String name, BuildSpec spec, boolean clearAir) {
        return false;
    }

    /** CR-B6-SCHEM-HELPER: gets the placed schematic's materials, then builds it. False when the backend can't. */
    default boolean gatherAndBuild(String name) {
        return false;
    }

    default boolean isBuilding() {
        return false;
    }

    boolean executeCommand(String command);

    List<String> tabComplete(String partialCommand);

    @Nullable PathingSettings settings();

    /** Applies or releases the "draw paths ourselves" settings while Sigma's renderer is on. */
    void setOwnRendering(boolean ownRendering);

    /** Why the last goto stopped on its own, for the goto's message; null when there is nothing to say. */
    default @Nullable String stopReason() {
        return null;
    }

    /** The last stop is one no retry changes ({@link #stopReason()} says why): the goto fails at once with it. */
    default boolean stopIsFinal() {
        return false;
    }

    /** The client is stopping: release anything that would keep the JVM alive. */
    default void shutdown() {
    }
}
