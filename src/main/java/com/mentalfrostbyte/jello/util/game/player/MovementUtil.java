package com.mentalfrostbyte.jello.util.game.player;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec2;

/**
 * Movement helpers (81 dependents upstream). C4 facade: old public signatures on Mojang 26.3 types.
 * <p>Port notes:
 * <ul>
 *   <li>{@code mc.player.movementInput.moveForward/moveStrafe} → the signs of {@code mc.player.input.getMoveVector().y/.x}.
 *       26.3 normalizes that vector (diagonals are about 0.707, not 1), so every helper here reads only its sign,
 *       which is what upstream's code assumed (keyboard input of exactly -1, 0 or 1).</li>
 *   <li>Upstream {@link #strafe(double)} also wrote the normalized values back into the player's movement input, a
 *       side effect on vanilla movement for the rest of the tick. Not ported: it works on local copies.</li>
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
		if (mc.player == null) {
			return;
		}
		mc.player.setDeltaMovement(0.0, stopY ? 0.0 : mc.player.getDeltaMovement().y, 0.0);
	}

	/** Current horizontal speed (blocks/tick); 0 when there is no player. */
	public static double getSpeed() {
		if (mc.player == null) {
			return 0.0;
		}
		double motionX = mc.player.getDeltaMovement().x;
		double motionZ = mc.player.getDeltaMovement().z;
		return Math.sqrt(motionX * motionX + motionZ * motionZ);
	}

	public static void setSpeed(double moveSpeed, float yaw, double strafe, double forward) {
		if (forward != 0.0D) {
			yaw += (strafe > 0.0D) ? (forward > 0.0D ? -45 : 45) : (strafe < 0.0D) ? (forward > 0.0D ? 45 : -45) : 0;
			strafe = 0.0D;
			forward = (forward > 0.0D) ? 1.0D : -1.0D;
		}

		if (strafe != 0.0D) {
			strafe = (strafe > 0.0D) ? 1.0D : -1.0D;
		}

		double radianYaw = Math.toRadians(yaw + 90.0F);
		double cosYaw = Math.cos(radianYaw);
		double sinYaw = Math.sin(radianYaw);

		mc.player.setDeltaMovement(
				forward * moveSpeed * cosYaw + strafe * moveSpeed * sinYaw,
				mc.player.getDeltaMovement().y,
				forward * moveSpeed * sinYaw - strafe * moveSpeed * cosYaw
		);
	}

	/** {@link #setSpeed(double, float, double, double)} with the player's yaw and current input. */
	public static void setSpeed(double moveSpeed) {
		setSpeed(moveSpeed, mc.player.getYRot(), inputStrafe(), inputForward());
	}

	public static void strafe() {
		strafe(getSpeed());
	}

	/** Re-aims current horizontal speed along the input direction (diagonals scaled by sin/cos 36.67°). */
	public static void strafe(double moveSpeed) {
		float forward = inputForward();
		float strafe = inputStrafe();

		if (forward == 0.0F && strafe == 0.0F) {
			mc.player.setDeltaMovement(0.0, mc.player.getDeltaMovement().y, 0.0);
			return;
		}

		if (forward != 0.0F && strafe != 0.0F) {
			forward *= (float) Math.sin(Math.toRadians(36.67));
			strafe *= (float) Math.cos(Math.toRadians(36.67));
		}

		double yawRadians = Math.toRadians(mc.player.getYRot());
		mc.player.setDeltaMovement(
				forward * moveSpeed * -Math.sin(yawRadians) + strafe * moveSpeed * Math.cos(yawRadians),
				mc.player.getDeltaMovement().y,
				forward * moveSpeed * Math.cos(yawRadians) - strafe * moveSpeed * -Math.sin(yawRadians)
		);
	}

	/** True when forward or strafe input is non-zero ({@code zza != 0 || xxa != 0}). */
	public static boolean isMoving() {
		return mc.player != null && (mc.player.zza != 0.0F || mc.player.xxa != 0.0F);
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
		return getDirection(mc.player.zza, mc.player.xxa, mc.player.getYRot());
	}

	/** Speed effect amplifier + 1, or 0. */
	public static int getSpeedBoost() {
		return effectLevel(MobEffects.SPEED);
	}

	/** Jump boost amplifier + 1, or 0. */
	public static int getJumpBoost() {
		return effectLevel(MobEffects.JUMP_BOOST);
	}

	/** Vanilla jump velocity incl. jump boost: {@code 0.42 + jumpBoost * 0.1}. */
	public static double getJumpValue() {
		return 0.42F + (double) getJumpBoost() * 0.1;
	}

	/** Movement yaw (+90 convention) from input; treats the back key as backwards. */
	public static float getYaw() {
		float forward = mc.player.zza;
		float strafe = mc.player.xxa;
		float movementYaw = mc.player.getYRot() + 90.0F;

		if (forward > 0.0F && mc.options.keyDown.isDown()) {
			forward = -1.0F;
		}

		if (strafe > 0.0F) {
			movementYaw -= 90.0F;
		} else if (strafe < 0.0F) {
			movementYaw += 90.0F;
		}

		if (forward != 0.0F) {
			if (strafe > 0.0F) {
				movementYaw -= (forward > 0.0F) ? -45 : 45;
			} else if (strafe < 0.0F) {
				movementYaw -= (forward > 0.0F) ? 45 : -45;
			}
		}

		if (forward < 0.0F && strafe == 0.0F) {
			movementYaw -= 180.0F;
		}

		return movementYaw;
	}

	/** Teleports the player {@code speed} blocks along the input direction ({@code setPos}). */
	public static void movePlayerInDirection(double speed) {
		double forward = inputForward();
		double strafe = inputStrafe();
		float yaw = mc.player.getYRot();

		if (forward != 0.0) {
			if (strafe > 0.0) {
				yaw += (forward > 0.0) ? -45 : 45;
			} else if (strafe < 0.0) {
				yaw += (forward > 0.0) ? 45 : -45;
			}
			strafe = 0.0;
			forward = (forward > 0.0) ? 1.0 : -1.0;
		}

		double cos = Math.cos(Math.toRadians(yaw + 90.0F));
		double sin = Math.sin(Math.toRadians(yaw + 90.0F));
		double moveX = forward * speed * cos + strafe * speed * sin;
		double moveZ = forward * speed * sin - strafe * speed * cos;

		mc.player.setPos(mc.player.getX() + moveX, mc.player.getY(), mc.player.getZ() + moveZ);
	}

	/** Sets the event's (and the player's) horizontal motion to {@code motionSpeed} along the input direction. */
	public static void setMotion(EventMove moveEvent, double motionSpeed) {
		float[] strafe = getDirectionArray();
		float yaw = strafe[0];
		float forward = strafe[1];
		float side = strafe[2];

		double cos = Math.cos(Math.toRadians(yaw));
		double sin = Math.sin(Math.toRadians(yaw));
		moveEvent.setX((forward * cos + side * sin) * motionSpeed);
		moveEvent.setZ((forward * sin - side * cos) * motionSpeed);

		mc.player.setDeltaMovement(moveEvent.getX(), mc.player.getDeltaMovement().y, moveEvent.getZ());
	}

	/** Yaw-rate-limited motion setter; returns the yaw actually used. */
	public static float setMotion(double speed, float currentYaw, float targetYaw, float maxYawChange) {
		targetYaw = limitYaw(currentYaw, targetYaw, maxYawChange);
		float yawRadians = (targetYaw - 90.0F) * Mth.DEG_TO_RAD;
		mc.player.setDeltaMovement(-Mth.sin(yawRadians) * speed, mc.player.getDeltaMovement().y, Mth.cos(yawRadians) * speed);
		return targetYaw;
	}

	/** {@link #setMotion(double, float, float, float)} that also writes the event. */
	public static float setMotion(EventMove event, double speed, float currentYaw, float targetYaw, float maxYawChange) {
		targetYaw = limitYaw(currentYaw, targetYaw, maxYawChange);
		float yawRadians = (targetYaw - 90.0F) * Mth.DEG_TO_RAD;
		event.setX(-Mth.sin(yawRadians) * speed);
		event.setZ(Mth.cos(yawRadians) * speed);
		mc.player.setDeltaMovement(event.getX(), mc.player.getDeltaMovement().y, event.getZ());
		return targetYaw;
	}

	/** Attribute-based base speed (0.2873 scaled by movement speed, sprint, speed effect, sneak, water). */
	public static double getSmartSpeed() {
		double speed = 0.2873;
		float multiplier = 1.0F;
		double movementSpeed = mc.player.getAttributeValue(Attributes.MOVEMENT_SPEED);
		multiplier = (float) ((double) multiplier * ((movementSpeed / (double) mc.player.getAbilities().getWalkingSpeed() + 1.0) / 2.0));
		if (mc.player.isSprinting()) {
			multiplier = (float) ((double) multiplier - 0.15);
		}

		int speedLevel = getSpeedBoost();
		if (speedLevel > 0 && mc.player.isSprinting()) {
			multiplier = (float) ((double) multiplier - 0.03000002 * (double) speedLevel);
		}

		if (mc.player.isShiftKeyDown()) {
			speed *= 0.25;
		}

		if (mc.player.isInWater()) {
			speed *= 0.3;
		}

		return speed * (double) multiplier;
	}

	/** {@code 0.2873 + speedBoost * 0.057}, quartered while sneaking. */
	public static double getDumberSpeed() {
		double baseSpeed = 0.2873 + (double) getSpeedBoost() * 0.057;
		if (mc.player.isShiftKeyDown()) {
			baseSpeed *= 0.25;
		}
		return baseSpeed;
	}

	/** {@code 0.3973 + speedBoost * 0.857}, quartered while sneaking. */
	public static double lowHopSpeed() {
		double baseSpeed = 0.3973 + (double) getSpeedBoost() * 0.857;
		if (mc.player.isShiftKeyDown()) {
			baseSpeed *= 0.25;
		}
		return baseSpeed;
	}

	/** Sets horizontal motion to {@code speed} along the input direction; stops when there is no input. */
	public static void moveInDirection(double speed) {
		float[] adjusted = getDirectionArray();
		float yaw = adjusted[0];
		float forward = adjusted[1];
		float side = adjusted[2];

		double cos = Math.cos(Math.toRadians(yaw));
		double sin = Math.sin(Math.toRadians(yaw));
		double x = (forward * cos + side * sin) * speed;
		double z = (forward * sin - side * cos) * speed;

		mc.player.setDeltaMovement(x, mc.player.getDeltaMovement().y, z);
	}

	/** {@code {yaw + 90, forward, strafe}} with diagonals folded into the yaw. */
	public static float[] getDirectionArray(float forward, float strafe) {
		float yaw = mc.player.getYRot() + 90.0F;

		if (forward != 0.0F) {
			if (strafe >= 1.0F) {
				yaw += (forward > 0.0F) ? -45 : 45;
				strafe = 0.0F;
			} else if (strafe <= -1.0F) {
				yaw += (forward > 0.0F) ? 45 : -45;
				strafe = 0.0F;
			}

			if (forward > 0.0F) {
				forward = 1.0F;
			} else if (forward < 0.0F) {
				forward = -1.0F;
			}
		}

		return new float[]{yaw, forward, strafe};
	}

	/** {@link #getDirectionArray(float, float)} for the current input. */
	public static float[] getDirectionArray() {
		return getDirectionArray(inputForward(), inputStrafe());
	}

	/**
	 * 1.8 self-damage trick (49 + 17*jumpBoost tiny position packets). Does nothing useful on 1.9+ servers;
	 * kept only for P2 Hypixel modes. The packets go through the normal send path (and {@code EventSendPacket}),
	 * as upstream.
	 */
	public static void sendRandomizedPlayerPositionPackets(boolean isRandomized) {
		if (mc.player == null || mc.getConnection() == null) {
			return;
		}
		double playerX = mc.player.getX();
		double playerY = mc.player.getY();
		double playerZ = mc.player.getZ();
		boolean collision = mc.player.horizontalCollision;
		int jumpBoostHeight = 49 + getJumpBoost() * 17;
		boolean hypixel = ServerUtil.isHypixel();

		for (int i = 0; i < jumpBoostHeight; i++) {
			double randomOffset = !isRandomized ? 0.0 : com.mentalfrostbyte.jello.util.system.math.MathHelper.generateRandomSmallValue();
			mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(playerX + randomOffset,
					playerY + 0.06248 + com.mentalfrostbyte.jello.util.system.math.MathHelper.generateRandomSmallValue(), playerZ + randomOffset, false, collision));
			if (hypixel) {
				mc.getConnection().send(new ServerboundMovePlayerPacket.Pos(playerX + randomOffset,
						playerY + 0.05 + com.mentalfrostbyte.jello.util.system.math.MathHelper.generateRandomSmallValue(), playerZ + randomOffset, false, collision));
			}
		}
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

	/**
	 * Rewrites the event's input to the -1/0/1 combination that, under look yaw {@code yaw}, moves closest to the
	 * direction the player is steering (movement fix for silent rotations).
	 */
	public static void silentStrafe(final EventMoveInput event, float yaw) {
		final float forward = event.forward;
		final float strafe = event.strafe;

		if (forward == 0 && strafe == 0) {
			return;
		}

		final double angle = Mth.wrapDegrees(Math.toDegrees(direction(mc.player.getYRot(), forward, strafe)));

		float closestForward = 0, closestStrafe = 0, closestDifference = Float.MAX_VALUE;

		for (float predictedForward = -1F; predictedForward <= 1F; predictedForward += 1F) {
			for (float predictedStrafe = -1F; predictedStrafe <= 1F; predictedStrafe += 1F) {
				if (predictedStrafe == 0 && predictedForward == 0) {
					continue;
				}

				final double predictedAngle = Mth.wrapDegrees(Math.toDegrees(direction(yaw, predictedForward, predictedStrafe)));
				final double difference = Math.abs(angle - predictedAngle);

				if (difference < closestDifference) {
					closestDifference = (float) difference;
					closestForward = predictedForward;
					closestStrafe = predictedStrafe;
				}
			}
		}

		event.forward = closestForward;
		event.strafe = closestStrafe;
	}

	/** Sign of the forward input: -1, 0 or 1. */
	private static float inputForward() {
		Vec2 move = mc.player.input.getMoveVector();
		return Math.signum(move.y);
	}

	/** Sign of the strafe input (positive = left): -1, 0 or 1. */
	private static float inputStrafe() {
		Vec2 move = mc.player.input.getMoveVector();
		return Math.signum(move.x);
	}

	private static int effectLevel(Holder<MobEffect> effect) {
		if (mc.player == null) {
			return 0;
		}
		MobEffectInstance instance = mc.player.getEffect(effect);
		return instance == null ? 0 : instance.getAmplifier() + 1;
	}

	private static float limitYaw(float currentYaw, float targetYaw, float maxYawChange) {
		float yawDifference = RotationService.angleDiff(targetYaw, currentYaw);
		if (!(yawDifference > maxYawChange)) {
			return currentYaw;
		}
		return targetYaw + (!(Mth.wrapDegrees(currentYaw - targetYaw) > 0.0F) ? -maxYawChange : maxYawChange);
	}
}
