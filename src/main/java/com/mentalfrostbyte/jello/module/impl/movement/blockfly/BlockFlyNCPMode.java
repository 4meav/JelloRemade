package com.mentalfrostbyte.jello.module.impl.movement.blockfly;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventJump;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventSafeWalk;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.movement.BlockFly;
import com.mentalfrostbyte.jello.module.impl.movement.SafeWalk;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.GameTimer;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import com.mentalfrostbyte.jello.util.game.world.pathing.BlockCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;
import team.sdhq.eventBus.annotations.priority.HigherPriority;
import team.sdhq.eventBus.annotations.priority.LowerPriority;

/**
 * BlockFly NCP mode: places against the neighbour found by {@link BlockUtil#findValidBlockCache} with a randomised
 * hit vector, extending ahead of the player by "Extend". "Downwards" captures sneak so that holding it places one
 * level lower instead of sneaking.
 * <p>
 * Upstream's Cubecraft speed branch, its Render2D bob handler and its off-ground tick counter are not ported: "Speed
 * Mode" here has no Cubecraft option, so they could never run.
 */
public class BlockFlyNCPMode extends Module {
	private float pitch;
	private float yaw;
	private BlockCache blockCache;
	private int previousSlot = -1;
	private InteractionHand hand;
	/** Sneak held while "Downwards" captures it. */
	private boolean sneakHeld;
	/** Set after the Jump speed mode's own jump, so the Vanilla tower may cancel later jumps. */
	private boolean jumped = false;
	private double groundY;

	public BlockFlyNCPMode() {
		super(ModuleCategory.MOVEMENT, "NCP", "Places block underneath");
		this.registerSetting(new ModeSetting("Speed Mode", "Speed mode", 0, "None", "Jump", "AAC", "Slow", "Sneak"));
		this.registerSetting(new BooleanSetting("KeepRotations", "Keeps your rotations.", true));
		this.registerSetting(new NumberSetting<>("Extend", "Extend value", 0.0F, 0.0F, 6.0F, 0.1F));
		this.registerSetting(new BooleanSetting("Downwards", "Allows you to go down when sneaking.", true));
	}

	/** A random point within 0.2 of the centre of {@code face} of {@code pos}. */
	public static Vec3 getRandomHitVec(BlockPos pos, Direction face) {
		double x = (double) pos.getX() + 0.5;
		double y = (double) pos.getY() + 0.5;
		double z = (double) pos.getZ() + 0.5;
		x += (double) face.getStepX() / 2.0;
		z += (double) face.getStepZ() / 2.0;
		y += (double) face.getStepY() / 2.0;
		double spread = 0.2;
		if (face != Direction.UP && face != Direction.DOWN) {
			y += randomBetween(spread, -spread);
		} else {
			x += randomBetween(spread, -spread);
			z += randomBetween(spread, -spread);
		}
		if (face == Direction.WEST || face == Direction.EAST) {
			z += randomBetween(spread, -spread);
		}
		if (face == Direction.SOUTH || face == Direction.NORTH) {
			x += randomBetween(spread, -spread);
		}
		return new Vec3(x, y, z);
	}

	public static double randomBetween(double max, double min) {
		return Math.random() * (max - min) + min;
	}

	private BlockFly parent() {
		return (BlockFly) this.access();
	}

	@Override
	public void onEnable() {
		this.previousSlot = mc.player.getInventory().getSelectedSlot();
		this.yaw = this.pitch = 999.0F;
		this.parent().lastSpoofedSlot = -1;
		// Upstream released a held sneak key here; onMoveInput now drops sneak from the input every tick instead.
		this.sneakHeld = false;
		this.groundY = -1.0;
		this.jumped = false;
		if (mc.player.onGround()) {
			this.groundY = mc.player.getY();
		}
	}

	@Override
	public void onDisable() {
		if (mc.player == null) {
			// Toggled with no world loaded (ClickGUI on the main menu).
			this.previousSlot = -1;
			GameTimer.reset();
			return;
		}
		if (this.previousSlot != -1 && this.parent().getStringSettingValueByName("ItemSpoof").equals("Switch")) {
			mc.player.getInventory().setSelectedSlot(this.previousSlot);
		}
		this.previousSlot = -1;
		MovementUtil.moveInDirection(MovementUtil.getSmartSpeed() * 0.9);
		GameTimer.reset();
	}

	@EventTarget
	public void onSafeWalk(EventSafeWalk event) {
		if (mc.player.onGround()
			&& Client.getInstance().isModuleEnabled(SafeWalk.class)
			&& (!this.sneakHeld || !this.getBooleanValueFromSettingName("Downwards"))) {
			event.setSafe(true);
		}
	}

	/** "Downwards": remember the sneak key and keep the player from sneaking (upstream cancelled the key events). */
	@EventTarget
	public void onMoveInput(EventMoveInput event) {
		if (!this.getBooleanValueFromSettingName("Downwards")) {
			this.sneakHeld = false;
			return;
		}
		this.sneakHeld = event.sneaking;
		event.sneaking = false;
	}

	@EventTarget
	@LowerPriority
	public void onUpdate(EventMotion event) {
		BlockFly parent = this.parent();
		if (!event.isPre() || parent.getValidItemCount() == 0) {
			return;
		}
		event.setMoving(true);
		this.hand = InteractionHand.MAIN_HAND;
		double x = event.getX();
		double z = event.getZ();
		double y = event.getY();
		// Upstream's isPressed() consumed a queued jump click; consumeClick() keeps that.
		if (!mc.player.horizontalCollision && !mc.options.keyJump.consumeClick()) {
			double[] extended = parent.getExtendedPosition(this.getNumberValueBySettingName("Extend"));
			x = extended[0];
			z = extended[1];
		}
		Vec3 motion = mc.player.getDeltaMovement();
		if (motion.y < 0.0 && mc.player.fallDistance > 1.0F && BlockUtil.rayTrace(0.0F, 90.0F, 3.0F).getType() == HitResult.Type.MISS) {
			y += Math.min(motion.y * 2.0, 4.0);
		} else if (this.getStringSettingValueByName("Speed Mode").equals("Jump") && !mc.options.keyJump.isDown()) {
			y = this.groundY;
		}
		if (!BlockUtil.isValidBlockPosition(BlockPos.containing(mc.player.getX(), mc.player.getY() - 1.0, mc.player.getZ()))) {
			x = mc.player.getX();
			z = mc.player.getZ();
		}
		BlockPos target = BlockPos.containing(x, y - 1.0, z);
		if (!BlockUtil.isValidBlockPosition(target) && parent.canPlaceItem(this.hand)) {
			BlockCache cache = BlockUtil.findValidBlockCache(target, !this.sneakHeld && this.getBooleanValueFromSettingName("Downwards"));
			this.blockCache = cache;
			if (cache != null) {
				float[] rotations = BlockUtil.getRotationsToFace(cache.position, cache.direction);
				if (rotations != null) {
					this.yaw = rotations[0];
					this.pitch = rotations[1];
					event.setYaw(this.yaw);
					event.setPitch(this.pitch);
				}
			}
		} else {
			this.blockCache = null;
		}
		if (this.yaw != 999.0F) {
			event.setYaw(this.yaw);
			event.setPitch(this.pitch);
		}
		if (this.yaw != 999.0F) {
			parent.pickBlocks();
			if (this.blockCache != null) {
				BlockHitResult hit = new BlockHitResult(
					getRandomHitVec(this.blockCache.position, this.blockCache.direction), this.blockCache.direction, this.blockCache.position, false);
				String itemSpoof = parent.getStringSettingValueByName("ItemSpoof");
				int currentSlot = mc.player.getInventory().getSelectedSlot();
				int spoofSlot = -1;
				if (!itemSpoof.equals("None")) {
					spoofSlot = parent.getValidHotbarItemSlot();
					if (spoofSlot != -1 && spoofSlot != currentSlot) {
						mc.getConnection().send(new ServerboundSetCarriedItemPacket(spoofSlot));
						mc.player.getInventory().setSelectedSlot(spoofSlot);
						parent.lastSpoofedSlot = spoofSlot;
					}
				}
				parent.placeBlock(this.hand, hit);
				this.blockCache = null;
				if ((itemSpoof.equals("Spoof") || itemSpoof.equals("LiteSpoof")) && spoofSlot != -1 && spoofSlot != currentSlot) {
					mc.getConnection().send(new ServerboundSetCarriedItemPacket(currentSlot));
					mc.player.getInventory().setSelectedSlot(currentSlot);
					parent.lastSpoofedSlot = -1;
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
			this.groundY = mc.player.getY();
		}
		if (parent.getBooleanValueFromSettingName("No Sprint")) {
			mc.player.setSprinting(false);
		}
		switch (this.getStringSettingValueByName("Speed Mode")) {
			case "Jump":
				if (mc.player.onGround() && MovementUtil.isMoving() && !mc.player.isShiftKeyDown() && !this.sneakHeld) {
					this.jumped = false;
					mc.player.jumpFromGround();
					// Upstream then called Speed.callHypixelSpeedMethod(), which resets the Hypixel speed mode's hop
					// counter when that mode is active. HypixelSpeed is not ported (P2), so there is nothing to reset.
					this.jumped = true;
					Vec3 motion = mc.player.getDeltaMovement();
					event.setY(motion.y);
					event.setX(motion.x);
					event.setZ(motion.z);
				}
				break;
			case "AAC":
				// Upstream also required a rotation counter that the NCP mode never changes from 0.
				if (mc.player.onGround()) {
					MovementUtil.setMotion(event, MovementUtil.getSmartSpeed() * 0.82);
				}
				break;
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
		if (this.jumped
			&& parent.getStringSettingValueByName("Tower Mode").equalsIgnoreCase("Vanilla")
			&& (!MovementUtil.isMoving() || parent.getBooleanValueFromSettingName("Tower while moving"))) {
			event.cancelled = true;
		}
	}
}
