package com.mentalfrostbyte.jello.module.impl.world.building;

import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.i18n.JelloText;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds a Nether portal in front of you and lights it (Jello 6, lane j6-world). The frame is the smallest one, 4 wide
 * and 5 tall with its corners (14 obsidian), standing two blocks ahead across the way you face, on the ground at your
 * feet. The inside must be empty. Lit with flint and steel or a fire charge.
 */
public class AutoPortal extends Module {
	private static final int STUCK_TICKS = 60;

	private final BooleanSetting light;
	private final NumberSetting<Float> perTick;
	private final BooleanSetting rotate;

	private final List<BlockPos> frame = new ArrayList<>();
	private final List<BlockPos> inside = new ArrayList<>();
	private int stuckTicks;
	private int lastMissing = Integer.MAX_VALUE;

	public AutoPortal() {
		super(ModuleCategory.WORLD, "AutoPortal", "Builds a Nether portal in front of you and lights it");
		this.registerSetting(this.light = new BooleanSetting("Light", "Light the portal when the frame is done", true));
		this.registerSetting(this.perTick = new NumberSetting<>("Per tick", "Obsidian placed each tick", 1.0F, 1.0F, 4.0F, 1.0F));
		this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Face each block before placing", true));
	}

	@Override
	public void onEnable() {
		this.frame.clear();
		this.inside.clear();
		this.stuckTicks = 0;
		this.lastMissing = Integer.MAX_VALUE;
		LocalPlayer player = mc.player;
		if (player == null) {
			return;
		}
		Direction facing = player.getDirection();
		Direction right = facing.getClockWise();
		BlockPos origin = player.blockPosition().relative(facing, 2);
		for (int y = 0; y <= 4; y++) {
			for (int x = -1; x <= 2; x++) {
				BlockPos pos = origin.relative(right, x).above(y);
				boolean border = x == -1 || x == 2 || y == 0 || y == 4;
				(border ? this.frame : this.inside).add(pos);
			}
		}
	}

	@Override
	public void onDisable() {
		this.frame.clear();
		this.inside.clear();
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (!event.isPre() || player == null || level == null || mc.gameMode == null || this.frame.isEmpty()) {
			return;
		}
		for (BlockPos pos : this.inside) {
			BlockState state = level.getBlockState(pos);
			if (!state.canBeReplaced() && !state.is(Blocks.NETHER_PORTAL)) {
				this.stop(JelloText.t("modtext.autoportal.notEmpty", "the inside of the frame is not empty"));
				return;
			}
		}
		for (BlockPos pos : this.frame) {
			BlockState state = level.getBlockState(pos);
			if (!state.canBeReplaced() && !state.is(Blocks.OBSIDIAN)) {
				this.stop(JelloText.t("modtext.autoportal.wrongBlock", "a block other than obsidian is in the way"));
				return;
			}
		}
		if (level.getBlockState(this.inside.getFirst()).is(Blocks.NETHER_PORTAL)) {
			this.stop(JelloText.t("modtext.autoportal.lit", "portal lit"));
			return;
		}

		int missing = WorldActions.placeSome(event, player, this.frame, stack -> stack.is(Items.OBSIDIAN),
				Math.round(this.perTick.getCurrentValue()), this.rotate.getCurrentValue());
		if (missing == WorldActions.NO_BLOCKS) {
			this.stop(JelloText.t("modtext.autoportal.needsObsidian", "needs 14 obsidian"));
			return;
		}
		if (missing < this.lastMissing) {
			this.lastMissing = missing;
			this.stuckTicks = 0;
		}
		if (missing > 0) {
			if (++this.stuckTicks > STUCK_TICKS) {
				this.stop(JelloText.t("modtext.autoportal.cannotReach", "cannot reach the frame; stand on flat ground with room in front"));
			}
			return;
		}
		if (!this.light.getCurrentValue()) {
			this.stop(JelloText.t("modtext.autoportal.built", "frame built"));
			return;
		}
		if (!WorldActions.hold(player, stack -> stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE))) {
			this.stop(JelloText.t("modtext.autoportal.noFlint", "frame built; no flint and steel to light it"));
			return;
		}
		// Click the top of the bottom frame block under the inside: the fire goes inside the frame.
		BlockPos floor = this.inside.getFirst().below();
		BlockPlacer.Target click = new BlockPlacer.Target(this.inside.getFirst(), floor, Direction.UP, BlockPlacer.faceCentre(floor, Direction.UP));
		if (this.rotate.getCurrentValue()) {
			WorldActions.aim(event, click.hit());
		}
		event.attackPost(() -> WorldActions.place(player, click));
		if (++this.stuckTicks > STUCK_TICKS * 2) {
			this.stop(JelloText.t("modtext.autoportal.couldNotLight", "could not light the portal"));
		}
	}

	private void stop(String reason) {
		WorldActions.chat(this.getName(), reason);
		this.setEnabled(false);
	}
}
