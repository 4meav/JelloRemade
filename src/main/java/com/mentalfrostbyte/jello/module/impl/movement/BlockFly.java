package com.mentalfrostbyte.jello.module.impl.movement;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMove;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.movement.blockfly.BlockFlyAACMode;
import com.mentalfrostbyte.jello.module.impl.movement.blockfly.BlockFlyHypixelMode;
import com.mentalfrostbyte.jello.module.impl.movement.blockfly.BlockFlyNCPMode;
import com.mentalfrostbyte.jello.module.impl.movement.blockfly.BlockFlySmoothMode;
import com.mentalfrostbyte.jello.module.impl.movement.util.MovementVersions;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.GameTimer;
import com.mentalfrostbyte.jello.util.game.player.InvManagerUtil;
import com.mentalfrostbyte.jello.util.game.player.MovementUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.world.blocks.BlockUtil;
import com.mentalfrostbyte.jello.util.system.math.MathHelper;
import com.mentalfrostbyte.mixin.movement.LivingEntityAccessor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Scaffold. The container holds the shared settings, the hotbar and inventory block picking, the tower modes (run from
 * each mode's {@code EventMove} handler through {@link #onMove}) and the block counter. Container slot numbers are the
 * player inventory menu's: 9-35 main inventory, 36-44 hotbar.
 */
public class BlockFly extends ModuleWithModuleSettings {
	/** Timer speed the Vanilla tower sets for one tick; {@link #onMove} resets it when it sees this exact value. */
	private static final float VANILLA_TOWER_TIMER = 0.8038576F;

	public int lastSpoofedSlot;
	public Animation animation = new Animation(114, 114, Animation.Direction.BACKWARDS);
	public int blockCount = 0;

	public BlockFly() {
		super(ModuleCategory.MOVEMENT, "BlockFly", "Allows you to automatically bridge", new BlockFlyNCPMode(), new BlockFlyAACMode(), new BlockFlySmoothMode(), new BlockFlyHypixelMode());
		this.registerSetting(new ModeSetting("ItemSpoof", "Item spoofing mode", 2, "None", "Switch", "Spoof", "LiteSpoof"));
		this.registerSetting(new ModeSetting("Tower Mode", "Tower mode", 1, "None", "NCP", "AAC", "Vanilla"));
		this.registerSetting(new ModeSetting("Picking mode", "The way it will move blocks in your inventory.", 0,
			"Basic", "FakeInv", "OpenInv"));
		this.registerSetting(new BooleanSetting("Tower while moving", "Allows you to tower while moving.", false));
		this.registerSetting(new BooleanSetting("Show Block Amount", "Shows the amount of blocks in your inventory.", true));
		this.registerSetting(new BooleanSetting("NoSwing", "Removes the swing animation.", true));
		this.registerSetting(new BooleanSetting("Intelligent Block Picker", "Always get the biggest blocks stack.", true));
		this.registerSetting(new BooleanSetting("No Sprint", "Disable sprint.", false));
	}

	/** True while enabled with "No Sprint" on (read by the sprint modules). */
	@Override
	public boolean isEnabled2() {
		return this.getBooleanValueFromSettingName("No Sprint") && this.isEnabled();
	}

	private static Slot slot(int containerSlot) {
		return mc.player.inventoryMenu.getSlot(containerSlot);
	}

	private static boolean isPlaceable(Slot slot) {
		return slot.hasItem() && InvManagerUtil.shouldPlaceItem(slot.getItem().getItem());
	}

	/** Selects the first hotbar slot holding blocks; LiteSpoof also tells the server, once per slot. */
	public void switchToValidHotbarItem() {
		for (int containerSlot = 36; containerSlot < 45; containerSlot++) {
			int hotbarSlot = containerSlot - 36;
			Slot slot = slot(containerSlot);
			if (isPlaceable(slot) && slot.getItem().getCount() != 0) {
				if (mc.player.getInventory().getSelectedSlot() == hotbarSlot) {
					return;
				}
				mc.player.getInventory().setSelectedSlot(hotbarSlot);
				if (this.getStringSettingValueByName("ItemSpoof").equals("LiteSpoof")
					&& (this.lastSpoofedSlot < 0 || this.lastSpoofedSlot != hotbarSlot)) {
					mc.getConnection().send(new ServerboundSetCarriedItemPacket(hotbarSlot));
					this.lastSpoofedSlot = hotbarSlot;
				}
				break;
			}
		}
	}

	/** Number of placeable blocks in the whole inventory menu (armor and crafting slots included, as upstream). */
	public int getValidItemCount() {
		int total = 0;
		for (int containerSlot = 0; containerSlot < 45; containerSlot++) {
			Slot slot = slot(containerSlot);
			if (slot.hasItem()) {
				ItemStack stack = slot.getItem();
				Item item = stack.getItem();
				if (InvManagerUtil.shouldPlaceItem(item)) {
					total += stack.getCount();
				}
			}
		}
		return total;
	}

	/**
	 * Moves blocks into the hotbar per "Picking mode": the biggest stack with "Intelligent Block Picker", otherwise
	 * the first stack from the main inventory when the hotbar has none. OpenInv only works with the inventory open.
	 */
	public void pickBlocks() {
		String mode = this.getStringSettingValueByName("Picking mode");
		if ((!mode.equals("OpenInv") || mc.gui.screen() instanceof InventoryScreen) && this.getValidItemCount() != 0) {
			int target = 43;
			if (!this.getBooleanValueFromSettingName("Intelligent Block Picker")) {
				if (!this.hasPlaceableItem()) {
					int source = -1;
					for (int containerSlot = 9; containerSlot < 36; containerSlot++) {
						if (isPlaceable(slot(containerSlot))) {
							source = containerSlot;
							break;
						}
					}
					for (int containerSlot = 36; containerSlot < 45; containerSlot++) {
						if (!slot(containerSlot).hasItem()) {
							target = containerSlot;
							break;
						}
					}
					if (source >= 0) {
						// Upstream also sent CClientStatusPacket OPEN_INVENTORY here first: that action only exists
						// through ViaVersion for <=1.11 servers, and 26.3 has no such packet.
						this.windowClick(source, target - 36);
						if (!(mc.gui.screen() instanceof InventoryScreen) && mode.equals("FakeInv")) {
							mc.getConnection().send(new ServerboundContainerClosePacket(-1));
						}
					}
				}
			} else {
				int biggest = this.getBiggestSlot();
				if (biggest < 0) {
					// Blocks only in the armor or crafting slots: upstream threw on getSlot(-1) here.
					return;
				}
				if (!this.hasPlaceableItem()) {
					for (int containerSlot = 36; containerSlot < 45; containerSlot++) {
						if (!slot(containerSlot).hasItem()) {
							target = containerSlot;
							break;
						}
					}
				} else {
					for (int containerSlot = 36; containerSlot < 45; containerSlot++) {
						if (isPlaceable(slot(containerSlot))) {
							target = containerSlot;
							if (slot(containerSlot).getItem().getCount() == slot(biggest).getItem().getCount()) {
								target = -1;
							}
							break;
						}
					}
				}
				if (target >= 0 && slot(target).index != biggest) {
					// Upstream's OPEN_INVENTORY packet was gated to <=1.11.1 servers (ViaVersion); dropped.
					this.windowClick(biggest, target - 36);
					if (!(mc.gui.screen() instanceof InventoryScreen) && mode.equals("FakeInv")) {
						mc.getConnection().send(new ServerboundContainerClosePacket(-1));
					}
				}
			}
		}
	}

	/** Container slot (9-44) of the biggest block stack, or -1 when there are no blocks. */
	public int getBiggestSlot() {
		int biggestSlot = -1;
		int biggestCount = 0;
		if (this.getValidItemCount() == 0) {
			return -1;
		}
		for (int containerSlot = 9; containerSlot < 45; containerSlot++) {
			Slot slot = slot(containerSlot);
			if (isPlaceable(slot) && slot.getItem().getCount() > biggestCount) {
				biggestCount = slot.getItem().getCount();
				biggestSlot = containerSlot;
			}
		}
		return biggestSlot;
	}

	public boolean hasPlaceableItem() {
		for (int containerSlot = 36; containerSlot < 45; containerSlot++) {
			if (isPlaceable(slot(containerSlot))) {
				return true;
			}
		}
		return false;
	}

	public boolean canPlaceItem(InteractionHand hand) {
		if (!this.getStringSettingValueByName("ItemSpoof").equals("None")) {
			return this.getValidItemCount() != 0;
		}
		return InvManagerUtil.shouldPlaceItem(mc.player.getItemInHand(hand).getItem());
	}

	/** SWAP click: container {@code slot} with hotbar slot {@code hotbarSlot}. */
	public void windowClick(int slot, int hotbarSlot) {
		InvManagerUtil.clickSlot(slot, hotbarSlot);
	}

	/** Hotbar index (0-8) of the first block stack, or -1. */
	public int getValidHotbarItemSlot() {
		for (int containerSlot = 36; containerSlot < 45; containerSlot++) {
			Slot slot = slot(containerSlot);
			if (isPlaceable(slot) && slot.getItem().getCount() != 0) {
				return containerSlot - 36;
			}
		}
		return -1;
	}

	/**
	 * Places against {@code hit} with {@code hand}, then swings unless "NoSwing" is on. Upstream's NoSwing sent the
	 * swing packet without animating. A 26.3 server swings from the use packet, so there NoSwing sends nothing; older
	 * servers (ViaFabricPlus, up to 26.2) expect the swing packet, so NoSwing sends a punch, which Via turns into it.
	 * With the animation, ViaFabricPlus sends the swing packet itself on those servers.
	 */
	public void placeBlock(InteractionHand hand, BlockHitResult hit) {
		SwingAnimation swing = mc.player.getItemInHand(hand).getInteractAnimation();
		mc.gameMode.useItemOn(mc.player, hand, hit);
		if (!this.getBooleanValueFromSettingName("NoSwing")) {
			mc.player.swing(hand, swing, false);
		} else if (MovementVersions.placementNeedsSwingPacket(ViaCompat.targetVersion())) {
			mc.getConnection().send(ServerboundPunchPacket.INSTANCE);
		}
	}

	/**
	 * Scaffold "Extend": walks the target column forward along the movement input in 0.45-block steps from the
	 * player while the block under it is solid, up to {@code extend * 2} steps. Returns {x, z}.
	 */
	public double[] getExtendedPosition(float extend) {
		double x = mc.player.getX();
		double z = mc.player.getZ();
		double forward = mc.player.input.getMoveVector().y;
		double strafe = mc.player.input.getMoveVector().x;
		float yaw = mc.player.getYRot();
		BlockPos pos = BlockPos.containing(x, mc.player.getY() - 1.0, z);
		double newX = x;
		double newZ = z;
		double steps = 0.0;
		for (double maxSteps = extend * 2.0F; BlockUtil.isValidBlockPosition(pos); pos = BlockPos.containing(newX, mc.player.getY() - 1.0, newZ)) {
			if (++steps > maxSteps) {
				steps = maxSteps;
			}
			double cos = Math.cos(Math.toRadians(yaw + 90.0F));
			double sin = Math.sin(Math.toRadians(yaw + 90.0F));
			newX = x + (forward * 0.45 * cos + strafe * 0.45 * sin) * steps;
			newZ = z + (forward * 0.45 * sin - strafe * 0.45 * cos) * steps;
			if (steps == maxSteps) {
				break;
			}
		}
		return new double[]{newX, newZ};
	}

	/** Tower modes. Called at the end of the active mode's {@code EventMove} handler. */
	public void onMove(EventMove event) {
		if (GameTimer.getSpeed() == VANILLA_TOWER_TIMER) {
			GameTimer.reset();
		}
		String tower = this.getStringSettingValueByName("Tower Mode");
		// Upstream's KeyBinding.isPressed() consumed one queued click per call; consumeClick() keeps that (and its
		// short-circuit order below).
		if (this.getValidItemCount() != 0 && (!mc.player.verticalCollision || tower.equalsIgnoreCase("Vanilla"))) {
			if (!MovementUtil.isMoving() || this.getBooleanValueFromSettingName("Tower while moving")) {
				switch (tower) {
					case "NCP":
						if (event.getY() > 0.0) {
							if (MovementUtil.getJumpBoost() == 0) {
								if (event.getY() > 0.247 && event.getY() < 0.249) {
									event.setY((double) ((int) (mc.player.getY() + event.getY())) - mc.player.getY());
								}
							} else {
								double floored = (int) (mc.player.getY() + event.getY());
								if (floored != (double) ((int) mc.player.getY()) && mc.player.getY() + event.getY() - floored < 0.15) {
									event.setY(floored - mc.player.getY());
								}
							}
						}
						if (mc.player.getY() == (double) ((int) mc.player.getY()) && BlockUtil.isAboveBounds(mc.player, 0.001F)) {
							if (mc.options.keyJump.consumeClick()) {
								if (!MovementUtil.isMoving()) {
									MovementUtil.moveInDirection(0.0);
									MovementUtil.setMotion(event, 0.0);
								}
								event.setY(MovementUtil.getJumpValue());
							} else {
								event.setY(-1.0E-5);
							}
						}
						break;
					case "AAC":
						if (event.getY() > 0.247 && event.getY() < 0.249) {
							event.setY((double) ((int) (mc.player.getY() + event.getY())) - mc.player.getY());
							if (mc.options.keyJump.consumeClick() && !MovementUtil.isMoving()) {
								MovementUtil.moveInDirection(0.0);
								MovementUtil.setMotion(event, 0.0);
							}
						} else if (mc.player.getY() == (double) ((int) mc.player.getY()) && BlockUtil.isAboveBounds(mc.player, 0.001F)) {
							event.setY(-1.0E-10);
						}
						break;
					case "Vanilla":
						if (mc.options.keyJump.consumeClick()
							&& BlockUtil.isAboveBounds(mc.player, 0.001F)
							&& mc.level.noCollision(mc.player, mc.player.getBoundingBox().move(0.0, 1.0, 0.0))) {
							mc.player.setPos(mc.player.getX(), mc.player.getY() + 1.0, mc.player.getZ());
							event.setY(0.0);
							MovementUtil.setMotion(event, 0.0);
							GameTimer.setSpeed(VANILLA_TOWER_TIMER);
						}
						break;
				}
			}
		} else if (!tower.equals("AAC") || !BlockUtil.isAboveBounds(mc.player, 0.001F) || !mc.options.keyJump.consumeClick()) {
			if (!tower.equals("NCP") && !tower.equals("Vanilla") && BlockUtil.isAboveBounds(mc.player, 0.001F) && mc.options.keyJump.consumeClick()) {
				((LivingEntityAccessor) mc.player).sigma$setNoJumpDelay(20);
				event.setY(MovementUtil.getJumpValue());
			}
		} else if (!MovementUtil.isMoving() || this.getBooleanValueFromSettingName("Tower while moving")) {
			((LivingEntityAccessor) mc.player).sigma$setNoJumpDelay(0);
			mc.player.jumpFromGround();
			MovementUtil.setMotion(event, MovementUtil.getSmartSpeed());
			MovementUtil.moveInDirection(MovementUtil.getSmartSpeed());
		}
		if (!tower.equalsIgnoreCase("Vanilla")) {
			Vec3 motion = mc.player.getDeltaMovement();
			mc.player.setDeltaMovement(motion.x, event.getY(), motion.z);
		}
	}

	@Override
	public String getFormattedName() {
		return Client.getInstance().clientMode != ClientMode.CLASSIC ? super.getFormattedName() : "Scaffold";
	}

	@EventTarget
	public void onTick(EventUpdate event) {
		if (this.isEnabled() && this.getBooleanValueFromSettingName("Show Block Amount")) {
			this.blockCount = this.getValidItemCount();
		}
	}

	@Override
	public void onDisable() {
		this.animation.changeDirection(Animation.Direction.BACKWARDS);
		super.onDisable();
	}

	@EventTarget
	public void onRender(EventRender2DOffset event) {
		this.animation.changeDirection(Animation.Direction.FORWARDS);
		if (this.animation.calcPercent() != 0.0F && this.getBooleanValueFromSettingName("Show Block Amount")) {
			int width = SigmaFrame.getWindowWidth();
			int height = SigmaFrame.getWindowHeight();
			if (Client.getInstance().clientMode != ClientMode.JELLO) {
				this.renderClassicBlockCount(width / 2, height / 2 + 15 - (int) (10.0F * this.animation.calcPercent()), this.animation.calcPercent());
			} else {
				this.renderJelloBlockCount(width / 2,
					height - 138 - (int) (25.0F * MathHelper.calculateTransition(this.animation.calcPercent(), 0.0F, 1.0F, 1.0F)),
					this.animation.calcPercent());
			}
		}
	}

	public void renderClassicBlockCount(int x, int y, float alpha) {
		alpha = (float) (0.5 + 0.5 * (double) alpha);
		GL11.glAlphaFunc(518, 0.1F);
		RenderUtil.drawString(Resources.medium17, (float) (x + 10), (float) (y + 5), this.blockCount + " Blocks",
			RenderUtil.applyAlpha(ClientColors.DEEP_TEAL.getColor(), alpha * 0.3F));
		RenderUtil.drawString(Resources.medium17, (float) (x + 10), (float) (y + 4), this.blockCount + " Blocks",
			RenderUtil.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), alpha * 0.8F));
		GL11.glAlphaFunc(519, 0.0F);
	}

	public void renderJelloBlockCount(int x, int y, float alpha) {
		int countWidth = ResourceRegistry.JelloLightFont18.getWidth(this.blockCount + "") + 3;
		int width = countWidth + ResourceRegistry.JelloLightFont14.getWidth("Blocks") + 20;
		int height = 32;
		x -= width / 2;
		GL11.glPushMatrix();
		RenderUtil.method11465(x, y, width, height, RenderUtil.applyAlpha(-15461356, 0.8F * alpha));
		RenderUtil.drawString(ResourceRegistry.JelloLightFont18, (float) (x + 10), (float) (y + 4), this.blockCount + "",
			RenderUtil.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), alpha));
		RenderUtil.drawString(ResourceRegistry.JelloLightFont14, (float) (x + 10 + countWidth), (float) (y + 8), "Blocks",
			RenderUtil.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.6F * alpha));
		x += 11 + width / 2;
		y += height;
		GL11.glPushMatrix();
		GL11.glTranslatef((float) x, (float) y, 0.0F);
		GL11.glRotatef(90.0F, 0.0F, 0.0F, 1.0F);
		GL11.glTranslatef((float) (-x), (float) (-y), 0.0F);
		RenderUtil.drawImage((float) x, (float) y, 9.0F, 23.0F, Resources.selectPNG, RenderUtil.applyAlpha(-15461356, 0.8F * alpha));
		GL11.glPopMatrix();
		GL11.glPopMatrix();
	}
}
