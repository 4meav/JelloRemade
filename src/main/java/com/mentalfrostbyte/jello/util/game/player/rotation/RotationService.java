package com.mentalfrostbyte.jello.util.game.player.rotation;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.player.constructor.Rotation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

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
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * Rotations from {@code (x, y, z)} (feet) to the interpolated eye of {@code entity}, relative to the player's
	 * rotation. (RotationUtil.calculateEntityRotations)
	 * <p>Bug fixed: upstream declared the parameters as (x, z, y) but every caller passed (x, y, z), swapping Y and Z.
	 * This port declares and expects (x, y, z).
	 */
	public static float[] calculateEntityRotations(Entity entity, double x, double y, double z) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * {yaw, pitch} from the player (eye approximated as feet + 1.2) to a point. <b>Argument order is (x, z, y)</b>,
	 * as every upstream caller used it (upstream mislabelled the parameters). (RotationUtil.rotationToPos, .method34144)
	 */
	public static float[] rotationToPos(double x, double z, double y) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** {yaw, pitch} from {@code from} to {@code to} (pitch relative to the player's pitch). (RotationUtil.method34145, RotationUtils.getRotationsToVector) */
	public static float[] getRotationsToVector(Vec3 from, Vec3 to) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Rotation from the player's eye to {@code target}. (RotationUtil.getRotationsToVector, RotationUtils.getRotationsToPosition) */
	public static Rotation getRotationsToVector(Vec3 target) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Bow aim with movement and distance prediction. (RotationUtil.method34146) */
	public static float[] getBowRotations(LivingEntity target) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Rotation to {@code entity} from the player's position. (RotationUtil.method34147; AngleSorter, BowAngleSorter) */
	public static Rotation getEntityRotation(Entity entity) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** True when no block lies between the player's eye and {@code vec}. (RotationUtil.raytraceVector, RotationUtils.isHovering) */
	public static boolean raytraceVector(Vec3 vec) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Point in the entity's box closest to the player's eye. (RotationUtils.getEntityPosition / calculateBoundingBoxPosition) */
	public static Vec3 getEntityPosition(Entity entity) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * Multipoint hitbox aim: tries the closest point, then eye/feet/top and box corners until one is visible.
	 * Returns null when {@code raycast} is on and no point is visible. (RotationUtils.getAdvancedRotation)
	 */
	public static Rotation getAdvancedRotation(Entity target, boolean raycast) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Older variant of {@link #getAdvancedRotation} used by InteractAutoBlock. (RotationHelper.getRotations) */
	public static Rotation getRotations(Entity target, boolean throughWalls) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * Snaps a rotation to the mouse-sensitivity GCD grid relative to the last one, with slight per-step jitter.
	 * (RotationUtils.gcdFix)
	 * <p>TODO(D): upstream read a BlockFly "Mode" setting that does not exist (NPE) to pick a "bypass" grid. Drop that
	 * coupling; take the sensitivity from {@code mc.options.sensitivity()}.
	 */
	public static float[] gcdFix(float[] currentRotation, float[] lastRotation) {
		throw new UnsupportedOperationException("TODO(D)");
	}
}
