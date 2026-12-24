package com.mentalfrostbyte.jello.pathing;

import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * Sigma's pathing API (C5). Modules and screens use only this, never {@code baritone.*} (plan D10). Lane W1 installs
 * {@code BaritonePathing} (when the Baritone probe passes) or the guide-mode fallback with {@link #install}; until
 * then {@link #get()} returns {@link #UNAVAILABLE}.
 * <p>The shape merges the plan's sketch with lane W2's proposal ({@code backendName}, {@code unavailableReason},
 * {@code goToBlock}, {@code forceStop}, {@code recentGoals}, {@code settings}). Every method runs on the client thread
 * and none may throw when Baritone is absent: the guide implementation answers instead.
 */
public interface PathingService {
	/** Nothing installed: gotos are refused, processes return false, status is IDLE. */
	PathingService UNAVAILABLE = new Unavailable();

	static PathingService get() {
		PathingService service = Unavailable.installed;
		return service != null ? service : UNAVAILABLE;
	}

	/** Lane W1. {@code null} goes back to {@link #UNAVAILABLE}. */
	static void install(@Nullable PathingService service) {
		Unavailable.installed = service;
	}

	/**
	 * True when the service can move the player (CR-1): Jello AI is built in, so this no longer means "Baritone is
	 * there". False in guide mode (Jello Legit where the server's rules ban bots, or no engine).
	 */
	boolean isAvailable();

	/** The engine of the current job, else the one a goto would use: "Jello AI 1.0", "Baritone 1.20.0" or "Guide" (CR-1). */
	String backendName();

	/** One line for the user when {@link #isAvailable()} is false; null when available. */
	@Nullable String unavailableReason();

	/** One-click goto: portal routing, retry, stuck handling, notifications; guide mode without Baritone. */
	GotoHandle goTo(Waypoint waypoint, GotoOptions options);

	GotoHandle goTo(BlockPos pos, ResourceKey<Level> dimension, GotoOptions options);

	/** The nearest block of this type (Jello AI, or Baritone's GetToBlockProcess); refused in guide mode (CR-1). */
	GotoHandle goToBlock(Block block, GotoOptions options);

	/**
	 * Mines {@code blocks} until {@code quantity} items are gained, 0 meaning forever. False if it cannot. Jello AI mines
	 * the nearest known ones (Jello Legit: the ones the player has seen) (CR-1).
	 */
	boolean mine(List<Block> blocks, int quantity);

	/** Follows entities matching {@code target}. False if it cannot. */
	boolean follow(Predicate<Entity> target);

	/** Explores outward from the player. False if it cannot. */
	boolean explore();

	/** Harvests and replants crops within {@code range} blocks. False if it cannot: farming needs the Baritone add-on (CR-1). */
	boolean farm(int range);

	/** Clears every block between the corners, inclusive (M7 Excavator; Baritone BuilderProcess.clearArea). CR-W1-3. */
	default boolean clearArea(BlockPos corner1, BlockPos corner2) {
		return false;
	}

	void pause();

	void resume();

	/** Pause held per owner: pathing stays paused while any owner holds one (KillAura "pause pathing" vs the Hub button). CR-W1-3. */
	default void pause(Object owner) {
		this.pause();
	}

	default void resume(Object owner) {
		this.resume();
	}

	boolean isPaused();

	/**
	 * Runs a console command without its prefix, e.g. "goto 100 64 200" (D's {@code .b}). Output goes to chat. CR-W1-3.
	 * CR-1: Jello AI's words ({@code goto, mine, tunnel, follow, explore, area, stop} and the rest of {@code .ai}) go to
	 * Jello AI unless Baritone is the chosen engine; other commands go to Baritone when it is installed.
	 */
	default boolean executeCommand(String command) {
		return false;
	}

	/** Completions for a partial console command (no prefix), for {@code .b} suggestions. CR-W1-3. */
	default List<String> tabComplete(String partialCommand) {
		return List.of();
	}

	/**
	 * Builds {@code spec} with {@link #buildEngine()}; air cells are dug out only when {@code clearAir}. Replaces any running
	 * goto, process or build. Pause, resume and stop use {@link #pause(Object)}, {@link #resume(Object)} and
	 * {@link #stop()}. False when unavailable. CR-SCHEM-1.
	 */
	default boolean buildSchematic(String name, BuildSpec spec, boolean clearAir) {
		return false;
	}

	/**
	 * The same, but gets what the build needs first (chests, mining, crafting, smelting). Jello AI only; false when it
	 * can't run here. CR-B6-SCHEM-HELPER.
	 */
	default boolean gatherAndBuild(String name) {
		return false;
	}

	/** The engine the player picked for schematics. CR-B5-AI-BUILD. */
	default BuildEngine buildEngine() {
		return BuildEngine.AUTO;
	}

	/** Picks and saves the engine for schematics; a running build keeps its own. CR-B5-AI-BUILD. */
	default void setBuildEngine(BuildEngine engine) {
	}

	/** Whether {@code engine} is there to be picked (Baritone: installed, and not Jello Legit). CR-B5-AI-BUILD. */
	default boolean canBuildWith(BuildEngine engine) {
		return engine != BuildEngine.BARITONE;
	}

	/** The engine of the running build, else the one the next build would use, by name. CR-B5-AI-BUILD. */
	default String buildEngineName() {
		return this.backendName();
	}

	/** True while a build runs, paused included. CR-SCHEM-1. */
	default boolean isBuilding() {
		return false;
	}

	/**
	 * The remaining nodes of the planned path, in order from the player (the current segment, then the next one if
	 * Baritone has planned it); empty when nothing is planned or in guide mode. CR-W1-4.
	 */
	default List<BlockPos> currentPath() {
		return List.of();
	}

	/** Cancels the active goto or process (Baritone {@code cancelEverything}). */
	void stop();

	/** Hub "Force stop" (Baritone {@code forceCancel}); may equal {@link #stop()} in guide mode. */
	void forceStop();

	/** Current snapshot, never null ({@link PathStatus#IDLE} when nothing runs). */
	PathStatus status();

	/** The last few goals, most recent first. */
	List<PathStatus.RecentGoal> recentGoals();

	void addListener(PathListener listener);

	void removeListener(PathListener listener);

	/** Baritone's settings, wrapped, when Baritone is installed; null otherwise. Jello AI's are in {@code JelloAi.settings()} (CR-1). */
	@Nullable PathingSettings settings();
}

/** {@link PathingService#UNAVAILABLE} and the installed-service slot. */
final class Unavailable implements PathingService {
	/** Null means {@link PathingService#UNAVAILABLE} (not referenced here, to avoid a class-init cycle). */
	static volatile PathingService installed;

	private static final String REASON = "Pathing is not available";

	@Override
	public boolean isAvailable() {
		return false;
	}

	@Override
	public String backendName() {
		return "None";
	}

	@Override
	public String unavailableReason() {
		return REASON;
	}

	@Override
	public GotoHandle goTo(Waypoint waypoint, GotoOptions options) {
		return GotoHandle.refused(REASON);
	}

	@Override
	public GotoHandle goTo(BlockPos pos, ResourceKey<Level> dimension, GotoOptions options) {
		return GotoHandle.refused(REASON);
	}

	@Override
	public GotoHandle goToBlock(Block block, GotoOptions options) {
		return GotoHandle.refused(REASON);
	}

	@Override
	public boolean mine(List<Block> blocks, int quantity) {
		return false;
	}

	@Override
	public boolean follow(Predicate<Entity> target) {
		return false;
	}

	@Override
	public boolean explore() {
		return false;
	}

	@Override
	public boolean farm(int range) {
		return false;
	}

	@Override
	public void pause() {
	}

	@Override
	public void resume() {
	}

	@Override
	public boolean isPaused() {
		return false;
	}

	@Override
	public void stop() {
	}

	@Override
	public void forceStop() {
	}

	@Override
	public PathStatus status() {
		return PathStatus.IDLE;
	}

	@Override
	public List<PathStatus.RecentGoal> recentGoals() {
		return List.of();
	}

	@Override
	public void addListener(PathListener listener) {
	}

	@Override
	public void removeListener(PathListener listener) {
	}

	@Override
	public PathingSettings settings() {
		return null;
	}
}
