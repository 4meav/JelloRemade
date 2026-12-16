package com.mentalfrostbyte.jello.module.impl.world.farming;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.construct.BlockPlacer;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

/**
 * Uses bone meal on plants around you (Jello 6, lane j6-world). AutoFarm can bonemeal the crops it farms; this one
 * covers saplings, stems and other plants too, without harvesting. Grass blocks and other plants that only spread
 * flowers are off by default.
 */
public class BonemealAura extends Module {
	private final NumberSetting<Float> range;
	private final NumberSetting<Float> delay;
	private final BooleanSetting saplings;
	private final BooleanSetting crops;
	private final BooleanSetting stems;
	private final BooleanSetting other;
	private final BooleanSetting rotate;

	private int cooldown;

	public BonemealAura() {
		super(ModuleCategory.WORLD, "BonemealAura", "Uses bone meal on plants around you");
		this.registerSetting(this.range = new NumberSetting<>("Range", "How far to reach", 4.0F, 1.0F, 6.0F, 0.5F));
		this.registerSetting(this.delay = new NumberSetting<>("Delay", "Ticks between uses", 2.0F, 0.0F, 20.0F, 1.0F));
		this.registerSetting(this.saplings = new BooleanSetting("Saplings", "Grow saplings and other tree plants", true));
		this.registerSetting(this.crops = new BooleanSetting("Crops", "Grow wheat, carrots, potatoes, beetroot, cocoa and berries", true));
		this.registerSetting(this.stems = new BooleanSetting("Stems", "Grow melon and pumpkin stems", true));
		this.registerSetting(this.other = new BooleanSetting("Other", "Grass blocks, moss, mushrooms and the like", false));
		this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Face the plant before using bone meal", true));
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (!event.isPre() || player == null || level == null || mc.gameMode == null || player.isSpectator()) {
			return;
		}
		if (this.cooldown > 0) {
			this.cooldown--;
			return;
		}
		if (!WorldActions.has(player, stack -> stack.is(Items.BONE_MEAL))) {
			return;
		}

		BlockPos target = this.findTarget(player, level);
		if (target == null || !WorldActions.hold(player, stack -> stack.is(Items.BONE_MEAL))) {
			return;
		}
		Direction face = WorldActions.faceToward(player, target);
		BlockPlacer.Target click = new BlockPlacer.Target(target, target, face, BlockPlacer.faceCentre(target, face));
		if (this.rotate.getCurrentValue()) {
			WorldActions.aim(event, click.hit());
		}
		this.cooldown = Math.round(this.delay.getCurrentValue());
		event.attackPost(() -> WorldActions.place(player, click));
	}

	private @Nullable BlockPos findTarget(LocalPlayer player, ClientLevel level) {
		double radius = Math.min(this.range.getCurrentValue(), player.blockInteractionRange());
		int r = (int) Math.ceil(radius);
		Vec3 eye = player.getEyePosition();
		BlockPos feet = player.blockPosition();
		BlockPos best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos mutable : BlockPos.betweenClosed(feet.offset(-r, -r, -r), feet.offset(r, r, r))) {
			double distance = Vec3.atCenterOf(mutable).distanceTo(eye);
			if (distance > radius || distance >= bestDistance) {
				continue;
			}
			BlockState state = level.getBlockState(mutable);
			if (state.getBlock() instanceof BonemealableBlock plant && this.wanted(state)
					&& plant.isValidBonemealTarget(level, mutable, state, BonemealSource.INTERACTION)) {
				best = mutable.immutable();
				bestDistance = distance;
			}
		}
		return best;
	}

	private boolean wanted(BlockState state) {
		var block = state.getBlock();
		if (block instanceof SaplingBlock || state.is(net.minecraft.tags.BlockTags.SAPLINGS)) {
			return this.saplings.getCurrentValue();
		}
		if (block instanceof CropBlock || block instanceof CocoaBlock || block instanceof SweetBerryBushBlock) {
			return this.crops.getCurrentValue();
		}
		if (block instanceof StemBlock) {
			return this.stems.getCurrentValue();
		}
		return this.other.getCurrentValue();
	}
}
