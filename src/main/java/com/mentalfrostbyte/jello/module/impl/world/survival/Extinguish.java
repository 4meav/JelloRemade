package com.mentalfrostbyte.jello.module.impl.world.survival;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Puts you out when you are burning (Jello 6, lane j6-world): punches out fire you stand in, and pours a water bucket
 * at your feet, then picks the water back up once you are out (or after a second). Water is not used where it
 * evaporates (the Nether), while you stand in lava, or in mid-air.
 */
public class Extinguish extends Module {
	private static final int PICKUP_AFTER_TICKS = 20;

	private final BooleanSetting water;
	private final BooleanSetting fire;
	private final BooleanSetting pickUp;
	private final BooleanSetting skipFireResistance;

	private @Nullable BlockPos placedWater;
	private int placedTicks;

	public Extinguish() {
		super(ModuleCategory.PLAYER, "Extinguish", "Puts you out with water when you are burning");
		this.registerSetting(this.water = new BooleanSetting("Water bucket", "Pour water at your feet", true));
		this.registerSetting(this.fire = new BooleanSetting("Fire blocks", "Punch out fire you are standing in", true));
		this.registerSetting(this.pickUp = new BooleanSetting("Pick up", "Take the water back afterwards", true));
		this.registerSetting(this.skipFireResistance = new BooleanSetting("Skip with Fire Resistance", "Do nothing while Fire Resistance is on", true));
	}

	@Override
	public void onDisable() {
		this.placedWater = null;
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (!event.isPre() || player == null || level == null || mc.gameMode == null || player.isSpectator()) {
			return;
		}

		if (this.placedWater != null) {
			this.pickUpWater(event, player, level);
			return;
		}
		if (!player.isOnFire() || player.isInLava()
				|| this.skipFireResistance.getCurrentValue() && player.hasEffect(MobEffects.FIRE_RESISTANCE)) {
			return;
		}

		BlockPos feet = player.blockPosition();
		if (this.fire.getCurrentValue()) {
			for (BlockPos pos : new BlockPos[]{feet, feet.above()}) {
				if (level.getBlockState(pos).getBlock() instanceof BaseFireBlock && WorldActions.inReach(player, pos)) {
					event.attackPost(() -> mc.gameMode.startDestroyBlock(pos, Direction.UP));
					return;
				}
			}
		}

		if (!this.water.getCurrentValue() || player.isInWater() || !player.onGround()
				|| level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, feet)
				|| !level.getBlockState(feet).canBeReplaced()
				|| !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
				|| !WorldActions.hold(player, stack -> stack.is(Items.WATER_BUCKET))) {
			return;
		}
		WorldActions.aimPitch(event, 90.0F);
		event.attackPost(() -> {
			if (WorldActions.useItemFacing(player, player.getYRot(), 90.0F)) {
				this.placedWater = feet;
				this.placedTicks = 0;
			}
		});
	}

	private void pickUpWater(EventMotion event, LocalPlayer player, ClientLevel level) {
		BlockPos pos = this.placedWater;
		this.placedTicks++;
		if (!this.pickUp.getCurrentValue() || !level.getFluidState(pos).is(Fluids.WATER) || !level.getFluidState(pos).isSource()
				|| this.placedTicks > PICKUP_AFTER_TICKS * 3) {
			this.placedWater = null;
			return;
		}
		if (player.isOnFire() && this.placedTicks < PICKUP_AFTER_TICKS) {
			return;
		}
		if (!WorldActions.hold(player, stack -> stack.is(Items.BUCKET))) {
			this.placedWater = null;
			return;
		}
		WorldActions.aimPitch(event, 90.0F);
		event.attackPost(() -> {
			WorldActions.useItemFacing(player, player.getYRot(), 90.0F);
			this.placedWater = null;
		});
	}
}
