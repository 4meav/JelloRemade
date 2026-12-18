package com.mentalfrostbyte.jello.module.impl.world.building;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.util.WorldActions;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Closes you in with blocks on every side (Jello 6, lane j6-world): the four sides at your feet and head, above your
 * head and under your feet. It stays on and puts back any block that gets broken, around wherever you stand. Stand in
 * the middle of a block; blocks your own hitbox overlaps cannot be placed. InstantBunker builds a roomier shelter once.
 */
public class BlockIn extends Module {
	private final BlockListSetting blocks;
	private final BooleanSetting roof;
	private final BooleanSetting floor;
	private final NumberSetting<Float> perTick;
	private final BooleanSetting disableWhenDone;
	private final BooleanSetting rotate;

	public BlockIn() {
		super(ModuleCategory.WORLD, "BlockIn", "Closes you in with blocks on every side");
		this.registerSetting(this.blocks = new BlockListSetting("Blocks", "Blocks to build with (empty: any full block)",
				Blocks.OBSIDIAN, Blocks.COBBLESTONE, Blocks.COBBLED_DEEPSLATE, Blocks.STONE, Blocks.NETHERRACK));
		this.registerSetting(this.roof = new BooleanSetting("Roof", "Also cover your head", true));
		this.registerSetting(this.floor = new BooleanSetting("Floor", "Also fill the block under your feet", true));
		this.registerSetting(this.perTick = new NumberSetting<>("Per tick", "Blocks placed each tick", 4.0F, 1.0F, 10.0F, 1.0F));
		this.registerSetting(this.disableWhenDone = new BooleanSetting("Disable when done", "Turn off once you are closed in", false));
		this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Face each block before placing", false));
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		if (!event.isPre() || player == null || mc.level == null || mc.gameMode == null || player.isSpectator()) {
			return;
		}
		BlockPos feet = player.blockPosition();
		List<BlockPos> positions = new ArrayList<>();
		if (this.floor.getCurrentValue()) {
			positions.add(feet.below());
		}
		for (Direction side : Direction.Plane.HORIZONTAL) {
			positions.add(feet.relative(side));
		}
		for (Direction side : Direction.Plane.HORIZONTAL) {
			positions.add(feet.above().relative(side));
		}
		if (this.roof.getCurrentValue()) {
			// The roof touches nothing solid by itself: one block beside it, on top of a head-level wall, holds it.
			positions.add(feet.above(2).relative(player.getDirection()));
			positions.add(feet.above(2));
		}

		int missing = WorldActions.placeSome(event, player, positions, WorldActions.blockItem(this.blocks.getCurrentValue()),
				Math.round(this.perTick.getCurrentValue()), this.rotate.getCurrentValue());
		if (missing == WorldActions.NO_BLOCKS) {
			WorldActions.chat(this.getName(), JelloText.t("modtext.blockin.outOfBlocks", "out of blocks"));
			this.setEnabled(false);
		} else if (missing == 0 && this.disableWhenDone.getCurrentValue()) {
			this.setEnabled(false);
		}
	}
}
