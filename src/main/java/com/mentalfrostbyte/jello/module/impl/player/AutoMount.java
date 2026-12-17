package com.mentalfrostbyte.jello.module.impl.player;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.construct.ConstructInventory;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ItemSteerable;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.Minecart;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Gets on the nearest mount when you are not riding (Jello 6, lane j6-world): horses and other tamed equines, boats,
 * minecarts, saddled pigs and striders, and harnessed happy ghasts. It waits a second after you get off, and does
 * nothing while you sneak, so you can still dismount. An empty hotbar slot is selected first when there is one, so
 * horses are not fed by accident.
 */
public class AutoMount extends Module {
	private static final int AFTER_DISMOUNT_TICKS = 20;

	private final BooleanSetting horses;
	private final BooleanSetting boats;
	private final BooleanSetting minecarts;
	private final BooleanSetting steerable;
	private final BooleanSetting ghasts;
	private final NumberSetting<Float> range;

	private int ticks;
	private int lastRidingTick = Integer.MIN_VALUE / 2;

	public AutoMount() {
		super(ModuleCategory.PLAYER, "AutoMount", "Gets on the nearest mount when you are not riding");
		this.registerSetting(this.horses = new BooleanSetting("Horses", "Tamed horses, donkeys, mules, llamas and camels", true));
		this.registerSetting(this.boats = new BooleanSetting("Boats", "Empty boats and rafts", true));
		this.registerSetting(this.minecarts = new BooleanSetting("Minecarts", "Empty minecarts", false));
		this.registerSetting(this.steerable = new BooleanSetting("Pigs and striders", "Saddled pigs and striders", true));
		this.registerSetting(this.ghasts = new BooleanSetting("Happy ghasts", "Happy ghasts with a harness", true));
		this.registerSetting(this.range = new NumberSetting<>("Range", "How far to reach", 3.5F, 1.0F, 6.0F, 0.5F));
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (!event.isPre() || player == null || level == null || mc.gameMode == null || player.isSpectator()) {
			return;
		}
		this.ticks++;
		if (player.isPassenger()) {
			this.lastRidingTick = this.ticks;
			return;
		}
		if (player.isShiftKeyDown() || this.ticks - this.lastRidingTick < AFTER_DISMOUNT_TICKS || mc.gui.screen() != null) {
			return;
		}
		Entity mount = this.findMount(player, level);
		if (mount == null) {
			return;
		}
		if (!player.getMainHandItem().isEmpty()) {
			for (int slot = 0; slot < ConstructInventory.HOTBAR_SIZE; slot++) {
				if (player.getInventory().getItem(slot).isEmpty()) {
					ConstructInventory.select(player, slot);
					break;
				}
			}
		}
		WorldActions.aim(event, mount.getBoundingBox().getCenter());
		this.lastRidingTick = this.ticks - AFTER_DISMOUNT_TICKS + 5;
		event.attackPost(() -> WorldActions.interact(player, mount));
	}

	private @Nullable Entity findMount(LocalPlayer player, ClientLevel level) {
		double reach = Math.min(this.range.getCurrentValue(), player.entityInteractionRange());
		Entity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Entity entity : level.getEntities(player, player.getBoundingBox().inflate(reach))) {
			if (!entity.isAlive() || entity.isVehicle() || !this.rideable(entity) || !WorldActions.canReach(player, entity, reach)) {
				continue;
			}
			double distance = player.distanceToSqr(entity);
			if (distance < bestDistance) {
				best = entity;
				bestDistance = distance;
			}
		}
		return best;
	}

	private boolean rideable(Entity entity) {
		if (entity instanceof AbstractHorse horse) {
			return this.horses.getCurrentValue() && horse.isTamed() && !horse.isBaby();
		}
		if (entity instanceof AbstractBoat) {
			return this.boats.getCurrentValue();
		}
		if (entity instanceof Minecart) {
			return this.minecarts.getCurrentValue();
		}
		if (entity instanceof HappyGhast ghast) {
			return this.ghasts.getCurrentValue() && ghast.isWearingBodyArmor() && !ghast.isBaby();
		}
		if (entity instanceof ItemSteerable && entity instanceof Mob mob) {
			return this.steerable.getCurrentValue() && mob.isSaddled() && !mob.isBaby();
		}
		return false;
	}
}
