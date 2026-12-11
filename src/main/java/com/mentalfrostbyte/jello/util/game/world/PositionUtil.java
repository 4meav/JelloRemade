package com.mentalfrostbyte.jello.util.game.world;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Interpolated positions and camera-relative offsets for render code. C4 facade.
 * <p>26.3 notes for lane D: {@code mc.timer.renderPartialTicks} → {@code mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)};
 * {@code lastTickPosX} → {@code xOld}; {@code gameRenderer.getActiveRenderInfo().getPos()} →
 * {@code gameRenderer.mainCamera().position()}.
 */
public class PositionUtil implements MinecraftUtil {

	/** Squared distance between the interpolated player and entity positions. */
	public static double calculateDistanceSquared(Entity entity) {
		Vector3d player = getEntityPosition(mc.player);
		Vector3d target = getEntityPosition(entity);
		double deltaX = player.x - target.x;
		double deltaY = player.y - target.y;
		double deltaZ = player.z - target.z;
		return deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ;
	}

	public static double calculateDistanceSquared(BlockPos blockPos) {
		Vector3d player = getEntityPosition(mc.player);
		double deltaX = player.x - blockPos.getX();
		double deltaY = player.y - blockPos.getY();
		double deltaZ = player.z - blockPos.getZ();
		return deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ;
	}

	/** Position interpolated with the current partial tick. */
	public static Vector3d getEntityPosition(Entity entity) {
		double partialTicks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		return new Vector3d(
				entity.xOld + (entity.getX() - entity.xOld) * partialTicks,
				entity.yOld + (entity.getY() - entity.yOld) * partialTicks,
				entity.zOld + (entity.getZ() - entity.zOld) * partialTicks);
	}

	/** Interpolated position minus the camera position. */
	public static Vector3d getRelativePosition(Entity entity) {
		Vector3d position = getEntityPosition(entity);
		Vec3 camera = mc.gameRenderer.mainCamera().position();
		return new Vector3d(position.x - camera.x, position.y - camera.y, position.z - camera.z);
	}

	public static Vector3d getRelativePosition(BlockPos blockPos) {
		Vec3 camera = mc.gameRenderer.mainCamera().position();
		return new Vector3d(blockPos.getX() - camera.x, blockPos.getY() - camera.y, blockPos.getZ() - camera.z);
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
