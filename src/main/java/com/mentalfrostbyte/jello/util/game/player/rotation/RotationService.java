package com.mentalfrostbyte.jello.util.game.player.rotation;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.player.constructor.Rotation;
import com.mentalfrostbyte.jello.util.game.world.EntityUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * One rotation API for the port (C4). Merges upstream {@code RotationUtil}, {@code RotationUtils},
 * {@code RotationHelper} and the {@code RotationCore} statics. The old-name → new-name table is in docs/renames/F3.md.
 *
 * <h2>Server ("silent") rotation</h2>
 * Replaces {@code RotationCore.currentYaw/currentPitch}. A module that aims silently (KillAura) calls
 * {@link #setRotation(float, float)} in its Motion pre handler; CorrectMovement reads {@link #getYaw()} to rewrite
 * move-input, jump and move-flying yaw; lane A's {@code GameRenderer.pick} hook uses {@link #getYaw()}/{@link #getPitch()}
 * while {@link #isPickOverride()} is set. Lane A calls {@link #resetToPlayer(float, float)} once per tick at the point
 * upstream reset {@code RotationCore} (end of {@code Minecraft.runTick}) and {@link #onRotationSent(float, float)}
 * after each movement packet, which replaces the {@code EventMotion._yaw/_pitch/_prevYaw/_prevPitch} statics that
 * ViaManager used to render the server rotation on the local player model.
 * <p>Threading: client thread only.
 */
public final class RotationService implements MinecraftUtil {
	private static float yaw;
	private static float pitch;
	private static boolean pickOverride;

	private static float sentYaw;
	private static float sentPitch;
	private static float prevSentYaw;
	private static float prevSentPitch;

	private RotationService() {
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Server rotation state (was RotationCore)

	/** {@code RotationCore.currentYaw = y; RotationCore.currentPitch = p;} */
	public static void setRotation(float newYaw, float newPitch) {
		yaw = newYaw;
		pitch = newPitch;
	}

	public static void setRotation(Rotation rotation) {
		setRotation(rotation.yaw, rotation.pitch);
	}

	/** {@code RotationCore.currentYaw} */
	public static float getYaw() {
		return yaw;
	}

	/** {@code RotationCore.currentPitch} */
	public static float getPitch() {
		return pitch;
	}

	/** Per-tick reset to the player's own rotation (upstream: {@code Minecraft.runTick}). Also clears the pick override. */
	public static void resetToPlayer(float playerYaw, float playerPitch) {
		yaw = playerYaw;
		pitch = playerPitch;
		pickOverride = false;
	}

	/** Upstream condition: KillAura enabled, "Raytrace" on, a target exists, no screen open. KillAura sets it each tick. */
	public static void setPickOverride(boolean override) {
		pickOverride = override;
	}

	/** When true, the crosshair pick uses {@link #getYaw()}/{@link #getPitch()} instead of the camera rotation. */
	public static boolean isPickOverride() {
		return pickOverride;
	}

	/** Records the rotation the last movement packet carried (lane A, after {@code sendPosition}). */
	public static void onRotationSent(float newSentYaw, float newSentPitch) {
		prevSentYaw = sentYaw;
		prevSentPitch = sentPitch;
		sentYaw = newSentYaw;
		sentPitch = newSentPitch;
	}

	/** {@code EventMotion._yaw} */
	public static float getSentYaw() {
		return sentYaw;
	}

	/** {@code EventMotion._pitch} */
	public static float getSentPitch() {
		return sentPitch;
	}

	/** {@code EventMotion._prevYaw} */
	public static float getPrevSentYaw() {
		return prevSentYaw;
	}

	/** {@code EventMotion._prevPitch} */
	public static float getPrevSentPitch() {
		return prevSentPitch;
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Pure angle math (ported)

	/** {@code current + wrapDegrees(target - current)}; {@code max} is ignored, as upstream. (RotationUtil.calculate) */
	public static float calculate(float current, float target, float max) {
		return current + Mth.wrapDegrees(target - current);
	}

	/** Absolute angle between two yaws, in [0, 180]. (RotationUtil.angleDiff) */
	public static float angleDiff(float a, float b) {
		float diff = Math.abs(a - b) % 360.0F;
		if (diff > 180.0F) {
			diff = 360.0F - diff;
		}
		return diff;
	}

	/** Signed {@code a - b} wrapped to [-180, 180). (RotationUtils.getAngleDifference) */
	public static float getAngleDifference(float a, float b) {
		return ((a - b) % 360.0F + 540.0F) % 360.0F - 180.0F;
	}

	/**
	 * {@code wrapDegrees(target - current)}. (RotationUtil.getShortestAngleDifference, RotationUtils.wrapAngleDifference,
	 * RotationHelper.method34152)
	 */
	public static float getShortestAngleDifference(float current, float target) {
		return Mth.wrapDegrees(-(current - target));
	}

	/** {@code yaw2 - yaw1} after normalising both to [0, 360), wrapped to [-180, 180]. (also RotationUtils.getAngleDifference2) */
	public static float getShortestYawDifference(float yaw1, float yaw2) {
		yaw1 %= 360.0F;
		yaw2 %= 360.0F;

		if (yaw1 < 0.0F) {
			yaw1 += 360.0F;
		}

		if (yaw2 < 0.0F) {
			yaw2 += 360.0F;
		}

		float difference = yaw2 - yaw1;
		return difference > 180.0F ? difference - 360.0F : (difference < -180.0F ? difference + 360.0F : difference);
	}

	/** Steps {@code current} toward {@code target} by at most {@code maxDelta}. (RotationUtils.updateRotation, .smoothAngle) */
	public static float updateRotation(float current, float target, float maxDelta) {
		float delta = Mth.wrapDegrees(target - current);
		if (delta > maxDelta) {
			delta = maxDelta;
		}
		if (delta < -maxDelta) {
			delta = -maxDelta;
		}
		return current + delta;
	}

	/** Steps {@code current} toward {@code target} with separate yaw/pitch speed limits. (RotationUtils.limitAngleChange) */
	public static Rotation limitAngleChange(Rotation current, Rotation target, float horizontalSpeed, float verticalSpeed) {
		float yawDifference = getAngleDifference(target.yaw, current.yaw);
		float pitchDifference = getAngleDifference(target.pitch, current.pitch);
		return new Rotation(
				current.yaw + (yawDifference > horizontalSpeed ? horizontalSpeed : Math.max(yawDifference, -horizontalSpeed)),
				current.pitch + (pitchDifference > verticalSpeed ? verticalSpeed : Math.max(pitchDifference, -verticalSpeed)));
	}

	/** Unit look vector. Note the argument order: pitch first, as upstream. (RotationUtil.getLookVector) */
	public static Vec3 getLookVector(float pitch, float yaw) {
		float pitchRad = pitch * (float) (Math.PI / 180.0);
		float negYawRad = -yaw * (float) (Math.PI / 180.0);
		float cosYaw = Mth.cos(negYawRad);
		float sinYaw = Mth.sin(negYawRad);
		float cosPitch = Mth.cos(pitchRad);
		float sinPitch = Mth.sin(pitchRad);
		return new Vec3(sinYaw * cosPitch, -sinPitch, cosYaw * cosPitch);
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Game-dependent rotations (facade)

	/** Rotations from the partial-tick-interpolated player position to {@code target}. (RotationUtil.doBasicRotation) */
	public static float[] doBasicRotation(Entity target) {
		float pt = partialTicks();
		double x = mc.player.getX() + (mc.player.getX() - mc.player.xOld) * pt;
		double y = mc.player.getY() + (mc.player.getY() - mc.player.yOld) * pt;
		double z = mc.player.getZ() + (mc.player.getZ() - mc.player.zOld) * pt;
		return calculateEntityRotations(target, x, y, z);
	}

	/**
	 * Rotations from {@code (x, y, z)} (feet) to the interpolated eye of {@code entity}, relative to the player's
	 * rotation. (RotationUtil.calculateEntityRotations)
	 * <p>Bug fixed: upstream declared the parameters as (x, z, y) but every caller passed (x, y, z), swapping Y and Z.
	 * This port declares and expects (x, y, z).
	 */
	public static float[] calculateEntityRotations(Entity entity, double x, double y, double z) {
		float pt = partialTicks();
		double targetX = entity.getX() + (entity.getX() - entity.xOld) * pt;
		double targetY = entity.getY() + (entity.getY() - entity.yOld) * pt;
		double targetZ = entity.getZ() + (entity.getZ() - entity.zOld) * pt;

		double deltaX = targetX - x;
		double deltaY = targetY - mc.player.getEyeHeight() - 0.02F + entity.getEyeHeight() - y;
		double deltaZ = targetZ - z;

		double horizontalDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
		float yaw = calculate(mc.player.getYRot(), (float) (Math.atan2(deltaZ, deltaX) * 180.0 / Math.PI) - 90.0F, 360.0F);
		float pitch = calculate(mc.player.getXRot(), (float) (-(Math.atan2(deltaY, horizontalDistance) * 180.0 / Math.PI)), 360.0F);
		return new float[]{yaw, pitch};
	}

	/**
	 * {yaw, pitch} from the player (eye approximated as feet + 1.2) to a point. <b>Argument order is (x, z, y)</b>,
	 * as every upstream caller used it (upstream mislabelled the parameters). (RotationUtil.rotationToPos, .method34144)
	 */
	public static float[] rotationToPos(double x, double z, double y) {
		double deltaX = x - mc.player.getX();
		double deltaZ = z - mc.player.getZ();
		double deltaY = y - mc.player.getY() - 1.2;
		double horizontalDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
		float yaw = (float) (Math.atan2(deltaZ, deltaX) * 180.0 / Math.PI) - 90.0F;
		float pitch = (float) (-(Math.atan2(deltaY, horizontalDistance) * 180.0 / Math.PI));
		return new float[]{yaw, pitch};
	}

	/** {yaw, pitch} from {@code from} to {@code to} (pitch relative to the player's pitch). (RotationUtil.method34145, RotationUtils.getRotationsToVector) */
	public static float[] getRotationsToVector(Vec3 from, Vec3 to) {
		double deltaX = to.x - from.x;
		double deltaZ = to.z - from.z;
		double deltaY = to.y - from.y;
		double horizontalDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
		float yaw = calculate(0.0F, (float) (Math.atan2(deltaZ, deltaX) * 180.0 / Math.PI) - 90.0F, 360.0F);
		float pitch = calculate(mc.player.getXRot(), (float) (-(Math.atan2(deltaY, horizontalDistance) * 180.0 / Math.PI)), 360.0F);
		return new float[]{yaw, pitch};
	}

	/** Rotation from the player's eye to {@code target}. (RotationUtil.getRotationsToVector, RotationUtils.getRotationsToPosition) */
	public static Rotation getRotationsToVector(Vec3 target) {
		float[] rotations = getRotationsToVector(mc.player.position().add(0.0, mc.player.getEyeHeight(), 0.0), target);
		return new Rotation(rotations[0], rotations[1]);
	}

	/** Bow aim with movement and distance prediction. (RotationUtil.method34146) */
	public static float[] getBowRotations(LivingEntity target) {
		float pt = partialTicks();
		double playerX = mc.player.getX() + (mc.player.getX() - mc.player.xOld) * pt;
		double playerY = mc.player.getY() + (mc.player.getY() - mc.player.yOld) * pt;
		double playerZ = mc.player.getZ() + (mc.player.getZ() - mc.player.zOld) * pt;
		double targetX = target.getX() + (target.getX() - target.xOld) * pt;
		double targetY = target.getY() + (target.getY() - target.yOld) * pt;
		double targetZ = target.getZ() + (target.getZ() - target.zOld) * pt;
		double motionX = (targetX - target.xOld) * 0.4;
		double motionZ = (targetZ - target.zOld) * 0.4;
		double distance = mc.player.distanceTo(target);
		distance -= distance % 0.8;
		double sprintFactor = target.isSprinting() ? 1.25 : 1.0;
		double leadX = distance / 0.8 * motionX * sprintFactor;
		double leadZ = distance / 0.8 * motionZ * sprintFactor;
		double deltaX = targetX + leadX - playerX;
		double deltaZ = targetZ + leadZ - playerZ;
		double deltaY = playerY + mc.player.getEyeHeight() - (targetY + target.getBbHeight());
		double fullDistance = mc.player.distanceTo(target);
		float yaw = (float) Math.toDegrees(Math.atan2(deltaZ, deltaX)) - 90.0F;
		double horizontalDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
		float pitch = (float) (-(Math.atan2(deltaY, horizontalDistance) * 180.0 / Math.PI)) + (float) fullDistance * 0.14F;
		return new float[]{yaw, -pitch};
	}

	/** Rotation to {@code entity} from the player's position. (RotationUtil.method34147; AngleSorter, BowAngleSorter) */
	public static Rotation getEntityRotation(Entity entity) {
		float[] rotations = calculateEntityRotations(entity, mc.player.getX(), mc.player.getY(), mc.player.getZ());
		return new Rotation(rotations[0], rotations[1]);
	}

	/** True when no block lies between the player's eye and {@code vec}. (RotationUtil.raytraceVector, RotationUtils.isHovering) */
	public static boolean raytraceVector(Vec3 vec) {
		Vec3 eye = new Vec3(mc.player.getX(), mc.player.getY() + mc.player.getEyeHeight(), mc.player.getZ());
		BlockHitResult hit = mc.level.clip(new ClipContext(eye, vec, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
		return hit.getType() == HitResult.Type.MISS || hit.getType() == HitResult.Type.ENTITY;
	}

	/** Point in the entity's box closest to the player's eye. (RotationUtils.getEntityPosition / calculateBoundingBoxPosition) */
	public static Vec3 getEntityPosition(Entity entity) {
		return EntityUtil.getCenteredPosition(entity.getBoundingBox());
	}

	/**
	 * Multipoint hitbox aim: tries the closest point, then eye/feet/top and box corners until one is visible.
	 * Returns null when {@code raycast} is on and no point is visible. (RotationUtils.getAdvancedRotation)
	 */
	public static Rotation getAdvancedRotation(Entity target, boolean raycast) {
		Vec3 entityPosition = getEntityPosition(target);
		if (raycast && !raytraceVector(entityPosition)) {
			return findVisiblePoint(target, RotationService::smoothAngle);
		}
		return getRotationsToVector(entityPosition);
	}

	/** Older variant of {@link #getAdvancedRotation} used by InteractAutoBlock. (RotationHelper.getRotations) */
	public static Rotation getRotations(Entity target, boolean throughWalls) {
		Vec3 center = EntityUtil.getCenteredHitbox(target);
		if (throughWalls && !raytraceVector(center)) {
			return findVisiblePoint(target, RotationService::calculate);
		}
		return getRotationsToVector(center);
	}

	/**
	 * Snaps a rotation to the mouse-sensitivity GCD grid relative to the last one, with slight per-step jitter.
	 * (RotationUtils.gcdFix)
	 * <p>Upstream also read a BlockFly "Mode" setting that does not exist (NPE) to pick a "bypass" grid with mouse
	 * smoothing; dropped. The sensitivity comes from {@code mc.options.sensitivity()}.
	 */
	public static float[] gcdFix(float[] currentRotation, float[] lastRotation) {
		float currentYaw = currentRotation[0];
		float currentPitch = currentRotation[1];
		float lastYaw = lastRotation[0];
		float lastPitch = lastRotation[1];

		float sensitivity = mc.options.sensitivity().get().floatValue();
		float f = sensitivity * 0.6F + 0.2F;
		float gcd = f * f * f * 8.0F;

		float fixedYaw = lastYaw;
		float fixedPitch = lastPitch;
		int yawSteps = Math.round((currentYaw - lastYaw) / gcd);
		int pitchSteps = Math.round((currentPitch - lastPitch) / gcd);

		if (yawSteps != 0) {
			fixedYaw = lastYaw + yawSteps * gcd * (0.99F + ThreadLocalRandom.current().nextFloat() * 0.02F);
		}
		if (pitchSteps != 0) {
			fixedPitch = lastPitch + pitchSteps * gcd * (0.99F + ThreadLocalRandom.current().nextFloat() * 0.02F);
		}

		return new float[]{fixedYaw, MthCompat.clamp(fixedPitch, -90.0F, 90.0F)};
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Helpers

	private static float partialTicks() {
		return mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
	}

	/** {@code current + wrapDegrees(target - current)}, clamped to {@code ±max}. (RotationUtils.smoothAngle) */
	private static float smoothAngle(float current, float target, float max) {
		float delta = Mth.wrapDegrees(target - current);
		if (delta > max) {
			delta = max;
		}
		if (delta < -max) {
			delta = -max;
		}
		return current + delta;
	}

	@FunctionalInterface
	private interface AngleStep {
		float apply(float current, float target, float max);
	}

	/**
	 * Shared search of {@link #getAdvancedRotation} and {@link #getRotations}: eye height, feet and top, each first
	 * at the target's position and then at two box corners; returns the first visible point's rotation, or null.
	 */
	private static Rotation findVisiblePoint(Entity target, AngleStep step) {
		float pt = partialTicks();
		for (int heightLevel = -1; heightLevel < 2; heightLevel++) {
			double heightAdjustment = heightLevel != -1 ? heightLevel * target.getBoundingBox().getYsize() : target.getEyeHeight() - 0.02F;

			double x = target.getX();
			double z = target.getZ();
			double y = target.getY() + heightAdjustment + 0.05;
			Rotation rotation = aimAt(x, y, z, step, 0.02F);
			if (raytraceVector(new Vec3(x, y, z))) {
				return rotation;
			}

			for (int side = -1; side < 2; side += 2) {
				x = target.getX() + (target.getX() - target.xOld) * pt;
				z = target.getZ() + (target.getZ() - target.zOld) * pt;
				y = target.getY() + 0.05 + (target.getY() - target.yOld) * pt + heightAdjustment;
				double offsetX = target.getBoundingBox().getXsize() / 2.5 * side;
				double offsetZ = target.getBoundingBox().getZsize() / 2.5 * side;
				double playerX = mc.player.getX();
				double playerZ = mc.player.getZ();
				if (!(playerX < x + offsetX)) {
					if (playerX > x + offsetX) {
						x += !(playerZ < z - offsetZ) ? offsetX : -offsetX;
						z += !(playerX > x + offsetX) ? offsetZ : -offsetZ;
					}
				} else {
					x += !(playerZ > z + offsetZ) ? -offsetX : offsetX;
					z += !(playerX < x - offsetX) ? -offsetZ : offsetZ;
				}

				rotation = aimAt(x, y, z, step, 0.02);
				if (raytraceVector(new Vec3(x, y, z))) {
					return rotation;
				}
			}
		}
		return null;
	}

	private static Rotation aimAt(double x, double y, double z, AngleStep step, double eyeOffset) {
		double deltaX = x - mc.player.getX();
		double deltaY = y - mc.player.getEyeHeight() - eyeOffset - mc.player.getY();
		double deltaZ = z - mc.player.getZ();
		double horizontalDistance = Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
		float yaw = step.apply(mc.player.getYRot(), (float) (Math.atan2(deltaZ, deltaX) * 180.0 / Math.PI) - 90.0F, 360.0F);
		float pitch = step.apply(mc.player.getXRot(), (float) (-(Math.atan2(deltaY, horizontalDistance) * 180.0 / Math.PI)), 360.0F);
		return new Rotation(yaw, pitch);
	}
}
