package com.mentalfrostbyte.jello.pathing;

import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.Collection;
import java.util.function.Predicate;

/**
 * Sigma's pathing API (C5). Modules and screens use only this; lane W1 installs {@code BaritonePathing} (when the
 * Baritone probe succeeds) or the guide-mode fallback with {@link #install}. Until then {@link #get()} returns
 * {@link #UNAVAILABLE}. All methods are called on the client thread.
 */
public interface PathingService {
	/** A service that cannot path: every goto fails at once, everything else does nothing. */
	PathingService UNAVAILABLE = new Unavailable();

	static PathingService get() {
		PathingService service = Unavailable.installed;
		return service != null ? service : UNAVAILABLE;
	}

	/** Lane W1. {@code null} goes back to {@link #UNAVAILABLE}. */
	static void install(PathingService service) {
		Unavailable.installed = service;
	}

	/** False when nothing can path (Baritone missing and no fallback), so UIs can grey out actions. */
	boolean isAvailable();

	/** Goes to {@code waypoint}; XZ precision is used automatically when its Y is unknown. */
	GotoHandle goTo(Waypoint waypoint, GotoOptions options);

	/** Goes to {@code pos} in {@code dim}; crosses dimensions through portals when the service can. */
	GotoHandle goTo(BlockPos pos, ResourceKey<Level> dim, GotoOptions options);

	/** Mines {@code blocks} until {@code quantity} items are gained; 0 means forever. */
	void mine(Collection<Block> blocks, int quantity);

	/** Follows entities matching {@code filter}. */
	void follow(Predicate<Entity> filter);

	/** Explores outward from the player's position. */
	void explore();

	/** Harvests and replants crops within {@code range} blocks. */
	void farm(int range);

	void pause();

	void resume();

	boolean isPaused();

	/** Cancels whatever is running. */
	void stop();

	PathStatus status();

	void addListener(PathListener listener);

	void removeListener(PathListener listener);
}

/** {@link PathingService#UNAVAILABLE} and the installed-service slot. */
final class Unavailable implements PathingService {
	/** Null means {@link PathingService#UNAVAILABLE} (not referenced here, to avoid a class-init cycle). */
	static volatile PathingService installed;

	@Override
	public boolean isAvailable() {
		return false;
	}

	@Override
	public GotoHandle goTo(Waypoint waypoint, GotoOptions options) {
		return GotoHandle.failed(waypoint.pos(), "Pathing is not available");
	}

	@Override
	public GotoHandle goTo(BlockPos pos, ResourceKey<Level> dim, GotoOptions options) {
		return GotoHandle.failed(pos, "Pathing is not available");
	}

	@Override
	public void mine(Collection<Block> blocks, int quantity) {
	}

	@Override
	public void follow(Predicate<Entity> filter) {
	}

	@Override
	public void explore() {
	}

	@Override
	public void farm(int range) {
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
	public PathStatus status() {
		return PathStatus.IDLE;
	}

	@Override
	public void addListener(PathListener listener) {
	}

	@Override
	public void removeListener(PathListener listener) {
	}
}
