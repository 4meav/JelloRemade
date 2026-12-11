package com.mentalfrostbyte.jello.util.game.world;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

/**
 * Interpolated positions and camera-relative offsets for render code. C4 facade.
 * <p>26.3 notes for lane D: {@code mc.timer.renderPartialTicks} → {@code mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)};
 * {@code lastTickPosX} → {@code xOld}; {@code gameRenderer.getActiveRenderInfo().getPos()} →
 * {@code gameRenderer.getMainCamera().position()} (check the accessor name).
 */
public class PositionUtil implements MinecraftUtil {

	/** Squared distance between the interpolated player and entity positions. */
	public static double calculateDistanceSquared(Entity entity) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static double calculateDistanceSquared(BlockPos blockPos) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Position interpolated with the current partial tick. */
	public static Vector3d getEntityPosition(Entity entity) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Interpolated position minus the camera position. */
	public static Vector3d getRelativePosition(Entity entity) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static Vector3d getRelativePosition(BlockPos blockPos) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Mutable xyz holder, as upstream (kept so render ports compile unchanged). */
	public static class Vector3d {
		public double x;
		public double y;
		public double z;

		public Vector3d(double x, double y, double z) {
			this.x = x;
			this.y = y;
			this.z = z;
		}
	}
}
