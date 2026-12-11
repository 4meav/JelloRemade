package com.mentalfrostbyte.jello.pathing;

import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * C5: Sigma's pathing facade (MIGRATION_PLAN §3.3, §8). Get it with {@link Pathing#service()}.
 * <p>
 * Backed by bundled Baritone when it loaded, else by guide mode (compass, arrow, optional straight-line auto-walk).
 * No caller ever imports {@code baritone.*}; all of that stays in {@code jello.pathing.baritone}.
 * <p>
 * Threading: call everything on the client (render) thread. Listeners are called on the client thread.
 */
public interface PathingService {

    /** What the active backend can do. Screens hide or relabel actions whose capability is missing (07 §D.1). */
    enum Capability {
        /** Real pathfinding to a position (Baritone). Without it, {@link #goTo} runs guide mode. */
        PATHFIND,
        /** Guide mode: arrow, compass strip, distance, optional straight-line auto-walk. Always present. */
        GUIDE,
        MINE, FOLLOW, EXPLORE, FARM, BUILD, ELYTRA,
        /** {@link #settings()} returns the pathfinder's own settings. */
        SETTINGS,
        /** {@link #executeCommand} and {@link #tabComplete} work. */
        COMMANDS
    }

    /** Backend name for status lines, e.g. "Baritone 1.20.0" or "Guide". */
    String name();

    /** True when a real pathfinder backs this service (Baritone loaded, right version, no conflicting copy). */
    boolean isAvailable();

    /**
     * Why the pathfinder is unavailable, as the one-line notice screens show (§8 item 7), e.g.
     * "Baritone isn't available for Minecraft 26.4". Null when {@link #isAvailable()}.
     */
    @Nullable String unavailableReason();

    Set<Capability> capabilities();

    default boolean can(Capability capability) {
        return this.capabilities().contains(capability);
    }

    // ---- Goto (the orchestrated, cross-dimension, retrying path; §8) ----

    /**
     * Starts going to {@code target}. Replaces any running goto (that one ends as CANCELLED).
     * Never throws for user-level problems: the handle ends FAILED with a {@link GotoHandle#failureReason()}.
     */
    GotoHandle goTo(GotoTarget target, GotoOptions options);

    default GotoHandle goTo(GotoTarget target) {
        return this.goTo(target, GotoOptions.DEFAULT);
    }

    /** One-click Goto for a waypoint (Maps screen, minimap, ClickGUI row, Goto key, {@code .waypoint goto}). */
    default GotoHandle goTo(Waypoint waypoint) {
        return this.goTo(new GotoTarget.ToWaypoint(waypoint), GotoOptions.DEFAULT);
    }

    default GotoHandle goTo(BlockPos pos, ResourceKey<Level> dimension) {
        return this.goTo(new GotoTarget.ToPos(pos, true, dimension), GotoOptions.DEFAULT);
    }

    /** The running goto, if any (state not yet ARRIVED, FAILED or CANCELLED). */
    Optional<GotoHandle> activeGoto();

    // ---- Processes (need their capability; return false when unsupported or not in a world) ----

    /** Walks in a direction indefinitely, re-targeting ahead (AutoWalk "Smart" mode). Needs PATHFIND. */
    boolean walkInDirection(float yaw);

    /** Mines until {@code quantity} items are gained; 0 = forever. Needs MINE. */
    boolean mine(int quantity, Block... blocks);

    /** Follows entities matching {@code filter}. Needs FOLLOW. */
    boolean follow(Predicate<Entity> filter);

    /** Picks up dropped items matching {@code filter}. Needs FOLLOW. */
    boolean pickup(Predicate<ItemStack> filter);

    /** Explores outward from the given column. Needs EXPLORE. */
    boolean explore(int centerX, int centerZ);

    /** Harvests and replants crops within {@code range} of {@code center} (null = player position). Needs FARM. */
    boolean farm(int range, @Nullable BlockPos center);

    /** Clears every block in the box between the corners, inclusive (Excavator). Needs BUILD. */
    boolean clearArea(BlockPos corner1, BlockPos corner2);

    // ---- Control (Hub buttons, HUD element, KillAura "pause pathing") ----

    /**
     * Pauses pathing on behalf of {@code owner}. Pathing stays paused while any owner holds a pause.
     * Owners: the Hub ("user"), modules (pass the module), the Goto orchestrator (manual input, damage).
     */
    void pause(Object owner);

    /** Releases {@code owner}'s pause. Resumes when no owner holds one. */
    void resume(Object owner);

    boolean isPaused();

    /** Stops whatever is running: goto, mine, follow, explore, farm, build. */
    void stop();

    /** Stop, discarding in-flight calculations even when not at a safe point (the Hub's Force-stop). */
    void forceStop();

    // ---- Status (Hub, HUD elements, renderers) ----

    /** Snapshot for this tick. Cheap; safe to call every frame. */
    PathStatus status();

    /** The current path for drawing; {@link PathSnapshot#EMPTY} when none. */
    PathSnapshot path();

    void addListener(PathListener listener);

    void removeListener(PathListener listener);

    // ---- Raw access (needs COMMANDS / SETTINGS) ----

    /**
     * Runs a pathfinder console command without its prefix, e.g. {@code "goto 100 64 200"} for {@code .b}.
     * The command's output goes to chat. Returns false when unsupported or unknown.
     */
    boolean executeCommand(String command);

    /** Completions for a partial console command (no prefix). Empty when unsupported. */
    Stream<String> tabComplete(String partialCommand);

    /** The pathfinder's own settings (Baritone Settings screen). Empty without SETTINGS. */
    Optional<PathingSettings> settings();

    /**
     * Temporarily overrides a pathfinder setting for {@code owner}, e.g. Jesus sets {@code assumeWalkOnWater=true}
     * while enabled. The user's value comes back on {@link #clearOverrides}. No-op without SETTINGS.
     */
    void setOverride(Object owner, String settingName, String value);

    void clearOverrides(Object owner);
}
