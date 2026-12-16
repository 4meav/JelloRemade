package com.mentalfrostbyte.jello.module.impl.world.workstation;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.EntityTypeListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Uses named name tags on mobs around you that have no name yet (Jello 6, lane j6-world). Name tags need a name first
 * (AutoRename does that at an anvil). Only the mobs in "Mobs" are named, or every mob when the list is empty.
 */
public class AutoNametag extends Module {
	private static final int RETRY_TICKS = 40;

	private final EntityTypeListSetting mobs;
	private final NumberSetting<Float> range;
	private final NumberSetting<Float> delay;

	private final Map<Integer, Integer> tried = new HashMap<>();
	private int ticks;
	private int cooldown;

	public AutoNametag() {
		super(ModuleCategory.WORLD, "AutoNametag", "Names mobs around you with named name tags");
		this.registerSetting(this.mobs = new EntityTypeListSetting("Mobs", "Mobs to name (empty: every mob)"));
		this.registerSetting(this.range = new NumberSetting<>("Range", "How far to reach", 3.5F, 1.0F, 6.0F, 0.5F));
		this.registerSetting(this.delay = new NumberSetting<>("Delay", "Ticks between name tags", 5.0F, 1.0F, 40.0F, 1.0F));
	}

	@Override
	public void onDisable() {
		this.tried.clear();
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (!event.isPre() || player == null || level == null || mc.gameMode == null || player.isSpectator()) {
			return;
		}
		this.ticks++;
		this.tried.values().removeIf(until -> until <= this.ticks);
		if (this.cooldown > 0) {
			this.cooldown--;
			return;
		}
		Predicate<ItemStack> namedTag = stack -> stack.is(Items.NAME_TAG) && stack.has(DataComponents.CUSTOM_NAME);
		if (!WorldActions.has(player, namedTag)) {
			return;
		}
		Mob target = this.findTarget(player, level);
		if (target == null || !WorldActions.hold(player, namedTag)) {
			return;
		}
		WorldActions.aim(event, target.getBoundingBox().getCenter());
		this.tried.put(target.getId(), this.ticks + RETRY_TICKS);
		this.cooldown = Math.round(this.delay.getCurrentValue());
		event.attackPost(() -> WorldActions.interact(player, target));
	}

	private @Nullable Mob findTarget(LocalPlayer player, ClientLevel level) {
		double reach = Math.min(this.range.getCurrentValue(), player.entityInteractionRange());
		Mob best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(reach))) {
			if (!mob.isAlive() || mob.hasCustomName() || this.tried.containsKey(mob.getId())
					|| !this.mobs.getCurrentValue().isEmpty() && !this.mobs.contains(mob.getType())
					|| !WorldActions.canReach(player, mob, reach)) {
				continue;
			}
			double distance = player.distanceToSqr(mob);
			if (distance < bestDistance) {
				best = mob;
				bestDistance = distance;
			}
		}
		return best;
	}
}
