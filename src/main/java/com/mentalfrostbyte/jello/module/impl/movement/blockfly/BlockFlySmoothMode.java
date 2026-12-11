package com.mentalfrostbyte.jello.module.impl.movement.blockfly;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2D;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventJump;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventSafeWalk;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.BlockFly;
import com.mentalfrostbyte.jello.module.impl.movement.Fly;
import com.mentalfrostbyte.jello.module.impl.movement.SafeWalk;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.GameTimer;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import com.mentalfrostbyte.jello.util.game.world.pathing.BlockCache;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HigherPriority;
import team.sdhq.eventBus.annotations.priority.LowerPriority;

/**
 * BlockFly Smooth mode: aims with {@link BlockUtil#getRotationsToBlock()} and places only where a ray along that aim
 * actually hits, so the rotation stays smooth. Cubecraft speed mode hops with a fixed tick script and pins the
 * camera height between hops.
 */
public class BlockFlySmoothMode extends Module {
	/**
	 * Upstream passed this mode's "Extend" value to the extend search, but Smooth has no such setting, so the lookup
	 * failed and returned -1. Kept: it makes the search look 0.9 blocks behind the input direction.
	 */
	private static final float MISSING_EXTEND_SETTING = -1.0F;

	private float pitch;
	private float yaw;
	private BlockCache blockCache;
	private int previousSlot = -1;
	/** Ticks since the sent rotation last differed from the camera's on both axes (AAC speed mode). */
	private int rotationStabilityCounter;
	private int offGroundTicks;
	private InteractionHand hand;
	/** Set after the Jump speed mode's own jump, so the Vanilla tower may cancel later jumps. */
	private boolean called = false;
	private double posY;

	public BlockFlySmoothMode() {
		super(ModuleCategory.MOVEMENT, "Smooth", "Places block underneath");
		this.registerSetting(new ModeSetting("Speed Mode", "Speed mode", 0, "None", "Jump", "Constant", "AAC", "Cubecraft", "Slow", "Sneak"));
		this.registerSetting(new NumberSetting<>("Constant Speed", "Constant speed", 0.0F, 0.0F, 6.0F, 0.1F));
	}

	private BlockFly parent() {
		return (BlockFly) this.access();
	}

	@Override
	public void onEnable() {
		this.previousSlot = mc.player.getInventory().getSelectedSlot();
		this.yaw = this.pitch = 999.0F;
		this.parent().lastSpoofedSlot = -1;
		this.posY = -1.0;
		this.called = false;
		if (mc.player.onGround()) {
			this.posY = mc.player.getY();
		}
		this.offGroundTicks = -1;
	}

	@Override
	public void onDisable() {
		BlockFly parent = this.parent();
		if (mc.player == null || mc.getConnection() == null) {
			// Toggled with no world loaded (ClickGUI on the main menu).
			this.previousSlot = -1;
			parent.lastSpoofedSlot = -1;
			GameTimer.reset();
			return;
		}
		if (this.previousSlot != -1 && parent.getStringSettingValueByName("ItemSpoof").equals("Switch")) {
			mc.player.getInventory().setSelectedSlot(this.previousSlot);
		}
		this.previousSlot = -1;
		if (parent.lastSpoofedSlot >= 0) {
			// Cleared before sending (upstream cleared after) so onSendPacket can't swallow the restore.
			parent.lastSpoofedSlot = -1;
			mc.getConnection().send(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot()));
		}
		MovementUtil.moveInDirection(MovementUtil.getSmartSpeed() * 0.9);
		GameTimer.reset();
		if (this.getStringSettingValueByName("Speed Mode").equals("Cubecraft") && this.offGroundTicks == 0) {
			Vec3 motion = mc.player.getDeltaMovement();
			mc.player.setDeltaMovement(motion.x, -0.0789, motion.z);
		}
	}

	@EventTarget
	public void onSafeWalk(EventSafeWalk event) {
		if (this.getStringSettingValueByName("Speed Mode").equals("Cubecraft") && !Client.getInstance().isModuleEnabled(Fly.class)) {
			if (mc.level.noCollision(mc.player, mc.player.getBoundingBox().expandTowards(0.0, -1.5, 0.0).contract(0.05, 0.0, 0.05).contract(-0.05, 0.0, -0.05))
				&& mc.player.fallDistance < 1.0F) {
				event.setSafe(true);
			}
		} else if (mc.player.onGround() && Client.getInstance().isModuleEnabled(SafeWalk.class)) {
			event.setSafe(true);
		}
	}

	@EventTarget
	@LowerPriority
	public void onUpdate(EventMotion event) {
		BlockFly parent = this.parent();
		if (!event.isPre() || parent.getValidItemCount() == 0) {
			return;
		}
		this.rotationStabilityCounter++;
		event.setMoving(true);
		this.hand = InteractionHand.MAIN_HAND;
		double x = event.getX();
		double z = event.getZ();
		double y = event.getY();
		// Upstream's isPressed() consumed a queued jump click; consumeClick() keeps that.
		if (!mc.player.horizontalCollision && !mc.options.keyJump.consumeClick()) {
			double[] extended = parent.getExtendedPosition(MISSING_EXTEND_SETTING);
			x = extended[0];
			z = extended[1];
		}
		String speedMode = this.getStringSettingValueByName("Speed Mode");
		Vec3 motion = mc.player.getDeltaMovement();
		if (motion.y < 0.0 && mc.player.fallDistance > 1.0F && BlockUtil.rayTrace(0.0F, 90.0F, 3.0F).getType() == HitResult.Type.MISS) {
			y += Math.min(motion.y * 2.0, 4.0);
		} else if ((speedMode.equals("Jump") || speedMode.equals("Cubecraft")) && !mc.options.keyJump.isDown()) {
			y = this.posY;
		}
		if (!BlockUtil.isValidBlockPosition(BlockPos.containing(mc.player.getX(), mc.player.getY() - 1.0, mc.player.getZ()))) {
			x = mc.player.getX();
			z = mc.player.getZ();
		}
		BlockPos target = BlockPos.containing(x, y - 1.0, z);
		// Upstream also gated this on a placement cooldown that nothing ever set.
		if (!BlockUtil.isValidBlockPosition(target) && parent.canPlaceItem(this.hand)) {
			BlockCache cache = BlockUtil.findValidBlockCache(target, false);
			this.blockCache = cache;
			float[] rotations = BlockUtil.getRotationsToBlock();
			if (cache != null && rotations != null) {
				this.yaw = rotations[0];
				this.pitch = rotations[1];
			}
		} else {
			this.blockCache = null;
		}
		if (this.yaw != 999.0F) {
			event.setYaw(this.yaw);
			event.setPitch(this.pitch);
		}
		if (mc.player.getYRot() != event.getYaw() && mc.player.getXRot() != event.getPitch()) {
			this.rotationStabilityCounter = 0;
		}
		if (this.yaw != 999.0F) {
			parent.pickBlocks();
			if (this.blockCache != null) {
				BlockHitResult hit = this.rayTrace(this.yaw, this.pitch, 5.0F, event);
				if (hit.getType() == HitResult.Type.MISS) {
					return;
				}
				if (hit.getDirection() == Direction.UP && (double) hit.getBlockPos().getY() <= mc.player.getY() - 1.0 && mc.player.onGround()) {
					return;
				}
				String itemSpoof = parent.getStringSettingValueByName("ItemSpoof");
				int currentSlot = mc.player.getInventory().getSelectedSlot();
				if (!itemSpoof.equals("None")) {
					parent.switchToValidHotbarItem();
				}
				parent.placeBlock(this.hand, hit);
				this.blockCache = null;
				if (itemSpoof.equals("Spoof") || itemSpoof.equals("LiteSpoof")) {
					mc.player.getInventory().setSelectedSlot(currentSlot);
				}
			}
		}
	}

	@EventTarget
	@HigherPriority
	public void onMove(EventMove event) {
		BlockFly parent = this.parent();
		if (parent.getValidItemCount() == 0) {
			return;
		}
		if (mc.player.onGround() || BlockUtil.isAboveBounds(mc.player, 0.01F)) {
			this.posY = mc.player.getY();
		}
		if (parent.getBooleanValueFromSettingName("No Sprint")) {
			mc.player.setSprinting(false);
		}
		if (mc.player.onGround()) {
			this.offGroundTicks = 0;
		} else if (this.offGroundTicks >= 0) {
			this.offGroundTicks++;
		}
		switch (this.getStringSettingValueByName("Speed Mode")) {
			case "Jump":
				if (mc.player.onGround() && MovementUtil.isMoving() && !mc.player.isShiftKeyDown()) {
					this.called = false;
					mc.player.jumpFromGround();
					// Upstream then called Speed.callHypixelSpeedMethod(), which resets the Hypixel speed mode's hop
					// counter when that mode is active. HypixelSpeed is not ported (P2), so there is nothing to reset.
					this.called = true;
					Vec3 motion = mc.player.getDeltaMovement();
					event.setY(motion.y);
					event.setX(motion.x);
					event.setZ(motion.z);
				}
				break;
			case "Constant": {
				double speed = this.getNumberValueBySettingName("Constant Speed");
				if (!MovementUtil.isMoving()) {
					speed = 0.0;
				}
				MovementUtil.setMotion(event, speed);
				break;
			}
			case "AAC":
				if (this.rotationStabilityCounter == 0 && mc.player.onGround()) {
					MovementUtil.setMotion(event, MovementUtil.getSmartSpeed() * 0.82);
				}
				break;
			case "Cubecraft": {
				double speed = 0.2;
				float newYaw = this.getCorrectedYaw(Mth.wrapDegrees(mc.player.getYRot()));
				if (mc.options.keyJump.isDown()) {
					GameTimer.reset();
				} else if (mc.player.onGround()) {
					if (MovementUtil.isMoving() && !mc.player.isShiftKeyDown()) {
						event.setY(1.00000000000001);
					}
				} else if (this.offGroundTicks == 1) {
					if (event.getY() <= 0.9) {
						this.offGroundTicks = -1;
					} else {
						event.setY(0.122);
						GameTimer.setSpeed(0.7F);
						speed = 2.4;
					}
				} else if (this.offGroundTicks == 2) {
					if (event.getY() > 0.05) {
						this.offGroundTicks = -1;
					} else {
						GameTimer.setSpeed(0.7F);
						speed = 0.28;
					}
				} else if (this.offGroundTicks == 3) {
					GameTimer.setSpeed(0.3F);
					speed = 2.4;
				} else if (this.offGroundTicks == 4) {
					speed = 0.28;
					GameTimer.reset();
				} else if (this.offGroundTicks == 6) {
					event.setY(-1.023456987345906);
				}
				if (!MovementUtil.isMoving()) {
					speed = 0.0;
				}
				if (mc.player.fallDistance < 1.0F) {
					MovementUtil.setMotion(event, speed, newYaw, newYaw, 360.0F);
				}
				Vec3 motion = mc.player.getDeltaMovement();
				mc.player.setDeltaMovement(motion.x, event.getY(), motion.z);
				break;
			}
			case "Slow":
				if (mc.player.onGround()) {
					event.setX(event.getX() * 0.75);
					event.setZ(event.getZ() * 0.75);
				} else {
					event.setX(event.getX() * 0.93);
					event.setZ(event.getZ() * 0.93);
				}
				break;
			case "Sneak":
				if (mc.player.onGround()) {
					event.setX(event.getX() * 0.65);
					event.setZ(event.getZ() * 0.65);
				} else {
					event.setX(event.getX() * 0.85);
					event.setZ(event.getZ() * 0.85);
				}
				break;
		}
		parent.onMove(event);
	}

	/** While a slot is spoofed, the client's own carried-item packets would undo it. */
	@EventTarget
	@LowerPriority
	public void onSendPacket(EventSendPacket event) {
		if (mc.player != null && event.packet instanceof ServerboundSetCarriedItemPacket && this.parent().lastSpoofedSlot >= 0) {
			event.cancelled = true;
		}
	}

	@EventTarget
	public void onJump(EventJump event) {
		BlockFly parent = this.parent();
		if (this.called
			&& parent.getStringSettingValueByName("Tower Mode").equalsIgnoreCase("Vanilla")
			&& (!MovementUtil.isMoving() || parent.getBooleanValueFromSettingName("Tower while moving"))) {
			event.cancelled = true;
		}
	}

	/**
	 * Cubecraft: between hops, pins the player (and the interpolated positions) at the last ground height every frame.
	 * Upstream also pinned the cape height and set the view bob to 0.1 while moving; both live in private fields of
	 * {@code ClientAvatarState} in 26.3, and are cosmetic, so they are skipped.
	 */
	@EventTarget
	public void on2D(EventRender2D event) {
		if (!this.getStringSettingValueByName("Speed Mode").equals("Cubecraft") || this.offGroundTicks < 0 || mc.player == null) {
			return;
		}
		if (!(mc.player.fallDistance > 1.2F)
			&& !(mc.player.avatarState().getInterpolatedCloakY(1.0F) < this.posY)
			&& !((LivingEntityAccessor) mc.player).sigma$isJumping()) {
			mc.player.setPos(mc.player.getX(), this.posY, mc.player.getZ());
			mc.player.yOld = this.posY;
			mc.player.yo = this.posY;
		}
	}

	/**
	 * Block ray from the position in {@code event} along yaw/pitch. Upstream ended the ray at the last reported
	 * position plus the look vector (a one-tick-old origin); {@code LocalPlayer.xLast/zLast} are private with no
	 * accessor yet, so the ray starts and ends from the event position.
	 */
	private BlockHitResult rayTrace(float yaw, float pitch, float range, EventMotion event) {
		double eyeY = event.getY() + (double) mc.player.getEyeHeight();
		Vec3 start = new Vec3(event.getX(), eyeY, event.getZ());
		float yawRad = (float) Math.toRadians(yaw);
		float pitchRad = (float) Math.toRadians(pitch);
		float dx = -Mth.sin(yawRad) * Mth.cos(pitchRad);
		float dy = -Mth.sin(pitchRad);
		float dz = Mth.cos(yawRad) * Mth.cos(pitchRad);
		Vec3 end = new Vec3(event.getX() + (double) (dx * range), eyeY + (double) (dy * range), event.getZ() + (double) (dz * range));
		return mc.level.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.getCameraEntity()));
	}

	/** The input direction snapped to the nearest axis (for the Cubecraft hop), as a motion yaw. */
	public float getCorrectedYaw(float yaw) {
		float snapped = 0.0F;
		float strafe = mc.player.xxa;
		float forward = mc.player.zza;
		if (!(strafe > 0.0F)) {
			if (strafe < 0.0F) {
				if (!(forward > 0.0F)) {
					if (!(forward < 0.0F)) {
						yaw += 90.0F;
					} else {
						yaw -= 45.0F;
					}
				} else {
					yaw += 45.0F;
				}
			}
		} else if (!(forward > 0.0F)) {
			if (!(forward < 0.0F)) {
				yaw -= 90.0F;
			} else {
				yaw += 45.0F;
			}
		} else {
			yaw -= 45.0F;
		}
		if (yaw >= 45.0F && yaw <= 135.0F) {
			snapped = 90.0F;
		} else if (yaw >= 135.0F || yaw <= -135.0F) {
			snapped = 180.0F;
		} else if (yaw <= -45.0F && yaw >= -135.0F) {
			snapped = -90.0F;
		} else if (yaw >= -45.0F && yaw <= 45.0F) {
			snapped = 0.0F;
		}
		if (forward < 0.0F) {
			snapped -= 180.0F;
		}
		return snapped + 90.0F;
	}
}
