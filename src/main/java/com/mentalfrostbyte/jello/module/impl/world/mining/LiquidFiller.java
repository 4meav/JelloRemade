package com.mentalfrostbyte.jello.module.impl.world.mining;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Fills water and lava around you with blocks (Jello 6, lane j6-world). Fluids are replaceable, so a fluid with no
 * solid neighbour is filled by clicking the fluid itself, as vanilla allows. The block under your feet and the two
 * blocks you stand in are never filled.
 */
public class LiquidFiller extends Module {
	private final ModeSetting liquid;
	private final BooleanSetting sourcesOnly;
	private final BlockListSetting blocks;
	private final NumberSetting<Float> range;
	private final NumberSetting<Float> perTick;
	private final BooleanSetting rotate;

	public LiquidFiller() {
		super(ModuleCategory.WORLD, "LiquidFiller", "Fills water and lava around you with blocks");
		this.registerSetting(this.liquid = new ModeSetting("Liquid", "Which liquids to fill", 0, "Both", "Lava", "Water"));
		this.registerSetting(this.sourcesOnly = new BooleanSetting("Sources only", "Leave flowing liquid alone", true));
		this.registerSetting(this.blocks = new BlockListSetting("Blocks", "Blocks to fill with (empty: any full block)",
				Blocks.COBBLESTONE, Blocks.COBBLED_DEEPSLATE, Blocks.NETHERRACK, Blocks.STONE, Blocks.DIRT));
		this.registerSetting(this.range = new NumberSetting<>("Range", "How far to fill", 4.0F, 1.0F, 6.0F, 0.5F));
		this.registerSetting(this.perTick = new NumberSetting<>("Per tick", "Blocks placed each tick", 1.0F, 1.0F, 8.0F, 1.0F));
		this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Face the block before placing", true));
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (!event.isPre() || player == null || level == null || mc.gameMode == null || player.isSpectator()) {
			return;
		}

		Predicate<ItemStack> filler = WorldActions.blockItem(this.blocks.getCurrentValue());
		if (!WorldActions.has(player, filler)) {
			return;
		}

		List<BlockPlacer.Target> targets = this.findTargets(player, level);
		if (targets.isEmpty() || !WorldActions.hold(player, filler)) {
			return;
		}
		if (this.rotate.getCurrentValue()) {
			WorldActions.aim(event, targets.getFirst().hit());
		}
		event.attackPost(() -> {
			for (BlockPlacer.Target target : targets) {
				if (!filler.test(player.getMainHandItem())) {
					break;
				}
				WorldActions.place(player, target);
			}
		});
	}

	private List<BlockPlacer.Target> findTargets(LocalPlayer player, ClientLevel level) {
		double radius = Math.min(this.range.getCurrentValue(), player.blockInteractionRange());
		int r = (int) Math.ceil(radius);
		BlockPos feet = player.blockPosition();
		Vec3 eye = player.getEyePosition();
		List<BlockPos> candidates = new ArrayList<>();
		for (BlockPos mutable : BlockPos.betweenClosed(feet.offset(-r, -r, -r), feet.offset(r, r, r))) {
			if (Vec3.atCenterOf(mutable).distanceTo(eye) > radius || !this.isTarget(level.getFluidState(mutable))) {
				continue;
			}
			BlockPos pos = mutable.immutable();
			if (pos.equals(feet) || pos.equals(feet.above()) || pos.equals(feet.below()) || !WorldActions.canPlaceAt(level, pos)) {
				continue;
			}
			candidates.add(pos);
		}
		candidates.sort(Comparator.comparingDouble(pos -> Vec3.atCenterOf(pos).distanceToSqr(eye)));

		int budget = Math.round(this.perTick.getCurrentValue());
		List<BlockPlacer.Target> targets = new ArrayList<>();
		for (BlockPos pos : candidates) {
			BlockPlacer.Target target = WorldActions.placeTarget(player, pos, true);
			if (target != null) {
				targets.add(target);
				if (targets.size() >= budget) {
					break;
				}
			}
		}
		return targets;
	}

	private boolean isTarget(FluidState fluid) {
		if (fluid.isEmpty() || this.sourcesOnly.getCurrentValue() && !fluid.isSource()) {
			return false;
		}
		return switch (this.liquid.getCurrentValue()) {
			case "Lava" -> fluid.is(FluidTags.LAVA);
			case "Water" -> fluid.is(FluidTags.WATER);
			default -> true;
		};
	}
}
