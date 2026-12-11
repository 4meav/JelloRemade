package com.mentalfrostbyte.jello.pathing;

import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * C5 as lane W2's screens need it (proposal for F3, implemented by W1).
 * Additions to the plan's sketch are marked NEW. Every method is called on the client thread.
 * No method may throw when Baritone is absent: the Guide implementation answers instead.
 */
public interface PathingService {

    /** True when Baritone is loaded and usable (probe passed, no baritone-meteor conflict). */
    boolean isAvailable();

    /** NEW. "Baritone 1.20.0" or "Guide". Shown in the Hub header. */
    String backendName();

    /** NEW. One line for the user when {@link #isAvailable()} is false, e.g. "Baritone is not available for Minecraft 26.4". Null when available. */
    @Nullable String unavailableReason();

    /** One-click Goto (plan section 8): portal routing, retry, stuck handling, notifications. Guide mode without Baritone. */
    GotoHandle goTo(Waypoint waypoint, GotoOptions options);

    GotoHandle goTo(BlockPos pos, ResourceKey<Level> dimension, GotoOptions options);

    /** NEW. Goto screen "Block" tab: nearest block of this type (Baritone GetToBlockProcess). Unsupported without Baritone. */
    GotoHandle goToBlock(Block block, GotoOptions options);

    /** Mine screen. qty 0 = forever. No-op (returns false) without Baritone. */
    boolean mine(List<Block> blocks, int quantity);

    /** Goto screen "Player" tab (follow mode) and the P1 Follow screen. */
    boolean follow(Predicate<Entity> target);

    void pause();

    void resume();

    /** Cancels the active goto/process (cancelEverything). */
    void stop();

    /** NEW. Hub "Force stop" (forceCancel). May equal stop() in Guide mode. */
    void forceStop();

    /** Snapshot of the current state; never null (IDLE when nothing runs). Cheap enough to call every frame. */
    PathStatus status();

    /** NEW. Last few goals, most recent first, for the Hub's "Recent" list and the Goto screen. */
    List<PathStatus.RecentGoal> recentGoals();

    void addListener(PathListener listener);

    void removeListener(PathListener listener);

    /** NEW. Baritone's settings wrapped so screens never import baritone.*; null when unavailable. */
    @Nullable PathingSettings settings();
}
