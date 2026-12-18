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
import net.minecraft.world.level.block.Blocks;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Builds a small shelter around you in a moment (Jello 6, lane j6-world): a hollow room, 3 by 3 and 2 tall inside,
 * with floor, walls and roof, centred on where you stand when you turn it on. Gaps that already hold a block are
 * skipped. Turns itself off when the shelter is done. For a tight shell that follows you, use BlockIn.
 */
public class InstantBunker extends Module {
	private static final int STUCK_TICKS = 40;

	private final BlockListSetting blocks;
	private final NumberSetting<Float> perTick;
	private final BooleanSetting rotate;

	private final List<BlockPos> shell = new ArrayList<>();
	private int stuckTicks;
	private int lastMissing;

	public InstantBunker() {
		super(ModuleCategory.WORLD, "InstantBunker", "Builds a small shelter around you in a moment");
		this.registerSetting(this.blocks = new BlockListSetting("Blocks", "Blocks to build with (empty: any full block)",
				Blocks.OBSIDIAN, Blocks.COBBLESTONE, Blocks.COBBLED_DEEPSLATE, Blocks.STONE, Blocks.NETHERRACK, Blocks.DIRT));
		this.registerSetting(this.perTick = new NumberSetting<>("Per tick", "Blocks placed each tick", 4.0F, 1.0F, 12.0F, 1.0F));
		this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Face each block before placing", false));
	}

	@Override
	public void onEnable() {
		this.shell.clear();
		this.stuckTicks = 0;
		this.lastMissing = Integer.MAX_VALUE;
		LocalPlayer player = mc.player;
		if (player == null) {
			return;
		}
		BlockPos centre = player.blockPosition();
		for (int dy = -1; dy <= 2; dy++) {
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					boolean wall = Math.abs(dx) == 2 || Math.abs(dz) == 2;
					if (dy == -1 || dy == 2 || wall) {
						this.shell.add(centre.offset(dx, dy, dz));
					}
				}
			}
		}
		// Floor first, then walls bottom up, then the roof from its edges inwards (each block needs a neighbour).
		this.shell.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY)
				.thenComparingInt(pos -> -Math.max(Math.abs(pos.getX() - centre.getX()), Math.abs(pos.getZ() - centre.getZ()))));
	}

	@Override
	public void onDisable() {
		this.shell.clear();
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		if (!event.isPre() || player == null || mc.level == null || mc.gameMode == null || this.shell.isEmpty()) {
			return;
		}
		int missing = WorldActions.placeSome(event, player, this.shell, WorldActions.blockItem(this.blocks.getCurrentValue()),
				Math.round(this.perTick.getCurrentValue()), this.rotate.getCurrentValue());
		if (missing == WorldActions.NO_BLOCKS) {
			this.stop(JelloText.t("modtext.instantbunker.outOfBlocks", "out of blocks"));
		} else if (missing == 0) {
			this.stop(JelloText.t("modtext.instantbunker.built", "shelter built"));
		} else if (missing < this.lastMissing) {
			this.lastMissing = missing;
			this.stuckTicks = 0;
		} else if (++this.stuckTicks > STUCK_TICKS) {
			this.stop(JelloText.t("modtext.instantbunker.unplaced", "{0} blocks could not be placed", missing));
		}
	}

	private void stop(String reason) {
		WorldActions.chat(this.getName(), reason);
		this.setEnabled(false);
	}
}
