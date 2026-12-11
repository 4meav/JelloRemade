package com.mentalfrostbyte.jello.util.game.player;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;

/**
 * Movement helpers (81 dependents upstream). C4 facade: old public signatures on Mojang 26.3 types.
 * <p>Phase 0: bodies that touch the game throw {@code TODO(D)}; pure math is ported.
 * The {@code EventMove}/{@code EventMoveInput} overloads ({@code setMotion(EventMove, double)},
 * {@code setMotion(EventMove, double, float, float, float)}, {@code silentStrafe(EventMoveInput, float)})
 * are added when F1's event classes land on main.
 * <p>26.3 notes for lane D:
 * <ul>
 *   <li>{@code mc.player.movementInput.moveForward/moveStrafe} → {@code mc.player.input.getMoveVector().y/.x}
 *       (protected field {@code ClientInput.moveVector}; writing it, as {@link #strafe(double)} did, needs an accessor).</li>
 *   <li>{@code mc.player.moveForward/moveStrafing} → {@code mc.player.zza/xxa}.</li>
 *   <li>{@code getMotion/setMotion} → {@code getDeltaMovement/setDeltaMovement}; {@code rotationYaw} → {@code getYRot()}.</li>
 *   <li>{@code Effects.SPEED/JUMP_BOOST} → {@code MobEffects.SPEED/JUMP_BOOST} (Holders); {@code abilities.getWalkSpeed()}
 *       → {@code getAbilities().getWalkingSpeed()}.</li>
 *   <li>Upstream {@code getDirectionArray} consulted {@code MinerTracker.getAdjustedYaw()}. MinerTracker is dropped
 *       (superseded by C5 PathingService); do not re-add that coupling.</li>
 * </ul>
 */
public class MovementUtil implements MinecraftUtil {

	public static void stop() {
		stop(false);
	}

	/** Zeroes horizontal motion; also vertical when {@code stopY}. */
	public static void stop(boolean stopY) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Current horizontal speed (blocks/tick); 0 when there is no player. */
	public static double getSpeed() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static void setSpeed(double moveSpeed, float yaw, double strafe, double forward) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** {@link #setSpeed(double, float, double, double)} with the player's yaw and current input. */
	public static void setSpeed(double moveSpeed) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	public static void strafe() {
		strafe(getSpeed());
	}

	/** Re-aims current horizontal speed along the input direction (diagonals scaled by sin/cos 36.67°). */
	public static void strafe(double moveSpeed) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** True when forward or strafe input is non-zero ({@code zza != 0 || xxa != 0}). */
	public static boolean isMoving() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Movement yaw for the given input and look yaw. Pure math. */
	public static float getDirection(float forward, float strafing, float yaw) {
		if (forward == 0.0F && strafing == 0.0F) {
			return yaw;
		}

		boolean isReversed = forward < 0.0F;
		float strafingAdjustment = 90.0F * (isReversed ? -0.5F : (forward > 0.0F ? 0.5F : 1.0F));

		if (isReversed) {
			yaw += 180.0F;
		}

		if (strafing != 0.0F) {
			yaw += (strafing > 0.0F) ? -strafingAdjustment : strafingAdjustment;
		}

		return yaw;
	}

	/** {@link #getDirection(float, float, float)} for the local player. */
	public static float getDirection() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Speed effect amplifier + 1, or 0. */
	public static int getSpeedBoost() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Jump boost amplifier + 1, or 0. */
	public static int getJumpBoost() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Vanilla jump velocity incl. jump boost: {@code 0.42 + jumpBoost * 0.1}. */
	public static double getJumpValue() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Movement yaw (+90 convention) from input; treats the back key as backwards. */
	public static float getYaw() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Teleports the player {@code speed} blocks along the input direction ({@code setPos}). */
	public static void movePlayerInDirection(double speed) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Yaw-rate-limited motion setter; returns the yaw actually used. */
	public static float setMotion(double speed, float currentYaw, float targetYaw, float maxYawChange) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Attribute-based base speed (0.2873 scaled by movement speed, sprint, speed effect, sneak, water). */
	public static double getSmartSpeed() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** {@code 0.2873 + speedBoost * 0.057}, quartered while sneaking. */
	public static double getDumberSpeed() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** {@code 0.3973 + speedBoost * 0.857}, quartered while sneaking. */
	public static double lowHopSpeed() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Sets horizontal motion to {@code speed} along the input direction; stops when there is no input. */
	public static void moveInDirection(double speed) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** {@code {yaw + 90, forward, strafe}} with diagonals folded into the yaw. */
	public static float[] getDirectionArray(float forward, float strafe) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** {@link #getDirectionArray(float, float)} for the current input. */
	public static float[] getDirectionArray() {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/**
	 * 1.8 self-damage trick (49 + 17*jumpBoost tiny position packets). Does nothing useful on 1.9+ servers;
	 * kept only for P2 Hypixel modes. TODO(D): send through the no-event path with the 26.x
	 * {@code ServerboundMovePlayerPacket.Pos(x, y, z, onGround, horizontalCollision)}.
	 */
	public static void sendRandomizedPlayerPositionPackets(boolean isRandomized) {
		throw new UnsupportedOperationException("TODO(D)");
	}

	/** Step-height offsets table used by NoFall/Step modes. */
	public static double[] getVerticalOffsets() {
		return new double[]{0.0, 0.0625, 0.125, 0.25, 0.3125, 0.5, 0.625, 0.75, 0.8125, 0.875, 0.9375, 1.0, 1.0625,
				1.125, 1.25, 1.3125, 1.375};
	}

	/** Movement direction in radians for a look yaw and input. Pure math. */
	public static double direction(float rotationYaw, final double moveForward, final double moveStrafing) {
		if (moveForward < 0F) {
			rotationYaw += 180F;
		}

		float forward = 1F;

		if (moveForward < 0F) {
			forward = -0.5F;
		} else if (moveForward > 0F) {
			forward = 0.5F;
		}

		if (moveStrafing > 0F) {
			rotationYaw -= 90F * forward;
		}
		if (moveStrafing < 0F) {
			rotationYaw += 90F * forward;
		}

		return Math.toRadians(rotationYaw);
	}
}
