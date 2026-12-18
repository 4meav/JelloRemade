package com.mentalfrostbyte.jello.module.impl.world;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.world.EventLoadWorld;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMotion;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventMoveInput;
import com.mentalfrostbyte.jello.event.impl.player.movement.EventSafeWalk;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.world.construct.BuildSpec;
import com.mentalfrostbyte.jello.module.impl.world.construct.ConstructEngine;
import com.mentalfrostbyte.jello.module.impl.world.construct.dev.HwyDevCheck;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;

/**
 * New (Meteor parity): builds a highway in the direction the player faces (eight directions, diagonals included,
 * locked at enable): a {@code Width} x {@code Height} clear corridor on a floor of {@code Floor blocks} (obsidian),
 * with optional guardrails. Lava and water are sealed with filler blocks before anything next to them is opened,
 * floor holes are filled, and the player only walks onto finished slices (never off an edge). It stops below the
 * health limit, when a needed tool is at its durability limit, or when it runs out of blocks.
 * <p>The step logic is shared with {@link Tunneler} in {@code construct/} ({@link ConstructEngine}). Stats are shown
 * as a notification every {@code Stats every} seconds and when it stops.
 */
public class HighwayBuilder extends Module implements ConstructEngine.Host {
	private final NumberSetting<Integer> width;
	private final NumberSetting<Integer> height;
	private final BlockListSetting floorBlocks;
	private final BlockListSetting fillerBlocks;
	private final BooleanSetting replaceFloor;
	private final BooleanSetting rails;
	private final BooleanSetting mineAboveRails;
	private final BooleanSetting mineAhead;
	private final ModeSetting walk;
	private final BooleanSetting safeWalk;
	private final BooleanSetting airPlace;
	private final BooleanSetting rotate;
	private final NumberSetting<Float> range;
	private final NumberSetting<Integer> placesPerTick;
	private final NumberSetting<Integer> placeDelay;
	private final NumberSetting<Integer> breakDelay;
	private final NumberSetting<Float> minHealth;
	private final NumberSetting<Integer> minDurability;
	private final NumberSetting<Integer> length;
	private final NumberSetting<Integer> statsEvery;

	private final ConstructEngine engine = new ConstructEngine(this);
	private long lastStatsMillis;
	private @Nullable String stopReason;

	public HighwayBuilder() {
		super(ModuleCategory.WORLD, "HighwayBuilder", "Builds an obsidian highway where you are facing");
		this.registerSetting(this.width = new NumberSetting<>("Width", "Blocks across", 3.0F, 1.0F, 7.0F, 1.0F));
		this.registerSetting(this.height = new NumberSetting<>("Height", "Clear blocks above the floor", 3.0F, 2.0F, 5.0F, 1.0F));
		this.registerSetting(this.floorBlocks = new BlockListSetting("Floor blocks", "Floor and guardrail material", Blocks.OBSIDIAN));
		this.registerSetting(this.fillerBlocks = new BlockListSetting("Filler blocks", "Throwaway blocks that seal lava and water",
				Blocks.NETHERRACK, Blocks.COBBLESTONE, Blocks.COBBLED_DEEPSLATE, Blocks.STONE, Blocks.BLACKSTONE, Blocks.BASALT, Blocks.DIRT, Blocks.END_STONE));
		this.registerSetting(this.replaceFloor = new BooleanSetting("Replace floor", "Mine floor blocks that are not floor blocks and replace them", true));
		this.registerSetting(this.rails = new BooleanSetting("Guardrails", "A block wall on both sides", true));
		this.registerSetting(this.mineAboveRails = new BooleanSetting("Mine above rails", "Also clear the space above the guardrails", true));
		this.registerSetting(this.mineAhead = new BooleanSetting("Mine ahead", "Dig the corridor; off only paves and bridges", true));
		this.registerSetting(this.walk = new ModeSetting("Auto walk", "Who walks you forward", 1, "Off", "Own", "Baritone"));
		this.registerSetting(this.safeWalk = new BooleanSetting("Safe walk", "Never walk off an edge", true));
		this.registerSetting(this.airPlace = new BooleanSetting("Air place", "Place without a supporting block (some servers refuse it)", false));
		this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Face each block before using it", true));
		this.registerSetting(this.range = new NumberSetting<>("Range", "Reach", 4.5F, 3.0F, 5.0F, 0.1F));
		this.registerSetting(this.placesPerTick = new NumberSetting<>("Places per tick", "Placements per tick (one when rotating)", 1.0F, 1.0F, 4.0F, 1.0F));
		this.registerSetting(this.placeDelay = new NumberSetting<>("Place delay", "Ticks between placements", 0.0F, 0.0F, 10.0F, 1.0F));
		this.registerSetting(this.breakDelay = new NumberSetting<>("Break delay", "Ticks between broken blocks", 0.0F, 0.0F, 10.0F, 1.0F));
		this.registerSetting(this.minHealth = new NumberSetting<>("Min health", "Stop below this health (0 = off)", 8.0F, 0.0F, 20.0F, 1.0F));
		this.registerSetting(this.minDurability = new NumberSetting<>("Min durability", "Keep tools with this many uses left", 20.0F, 0.0F, 200.0F, 5.0F));
		this.registerSetting(this.length = new NumberSetting<>("Length", "Blocks to build, 0 = no limit", 0.0F, 0.0F, 1000.0F, 1.0F));
		this.registerSetting(this.statsEvery = new NumberSetting<>("Stats every", "Seconds between stats notifications (0 = only at the end)", 30.0F, 0.0F, 120.0F, 5.0F));
		this.mineAboveRails.setHidden(() -> !this.rails.getCurrentValue());
		HwyDevCheck.register(); // TODO(release-remove): dev harness, inert unless SIGMA_HWY_TEST is set.
	}

	public BuildSpec spec() {
		return new BuildSpec(
				Math.round(this.width.getCurrentValue()),
				Math.round(this.height.getCurrentValue()),
				this.replaceFloor.getCurrentValue() ? BuildSpec.FloorMode.REPLACE : BuildSpec.FloorMode.FILL,
				this.rails.getCurrentValue(),
				this.mineAboveRails.getCurrentValue(),
				this.mineAhead.getCurrentValue(),
				List.copyOf(this.floorBlocks.getCurrentValue()),
				List.copyOf(this.fillerBlocks.getCurrentValue()),
				BuildSpec.TorchMode.OFF, 0, 0,
				this.airPlace.getCurrentValue(),
				this.rotate.getCurrentValue(),
				this.range.getCurrentValue(),
				Math.round(this.placesPerTick.getCurrentValue()),
				Math.round(this.placeDelay.getCurrentValue()),
				Math.round(this.breakDelay.getCurrentValue()),
				this.minHealth.getCurrentValue(),
				Math.round(this.minDurability.getCurrentValue()),
				switch (this.walk.getCurrentValue()) {
					case "Own" -> BuildSpec.WalkMode.OWN;
					case "Baritone" -> BuildSpec.WalkMode.BARITONE;
					default -> BuildSpec.WalkMode.OFF;
				},
				this.safeWalk.getCurrentValue(),
				Math.round(this.length.getCurrentValue()));
	}

	public ConstructEngine engine() {
		return this.engine;
	}

	/** Why the last run stopped (dev harness and messages); null while running or after a manual toggle. */
	public @Nullable String stopReason() {
		return this.stopReason;
	}

	@Override
	public void onEnable() {
		this.stopReason = null;
		if (mc.player == null || mc.level == null) {
			this.setEnabled(false);
			return;
		}
		this.engine.start(mc.player, this.spec());
		this.lastStatsMillis = Util.getMillis();
		this.notify(JelloText.t("modtext.highway.building", "Building {0} from {1} {2}", this.engine.frame().direction().display().toLowerCase(), this.engine.frame().origin().getX(), this.engine.frame().origin().getZ()));
	}

	@Override
	public void onDisable() {
		if (this.engine.frame() != null) {
			this.engine.stop();
			this.notify(this.stopReason != null ? JelloText.t("modtext.highway.stopped", "{0}. {1}", this.stopReason, this.engine.stats().summary()) : this.engine.stats().summary());
		}
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		this.engine.onMotion(event, this.spec());
		long every = Math.round(this.statsEvery.getCurrentValue()) * 1000L;
		if (event.isPre() && every > 0 && this.engine.frame() != null && Util.getMillis() - this.lastStatsMillis >= every) {
			this.lastStatsMillis = Util.getMillis();
			this.notify(this.engine.stats().summary());
		}
	}

	@EventTarget
	public void onMoveInput(EventMoveInput event) {
		this.engine.onMoveInput(event);
	}

	@EventTarget
	public void onSafeWalk(EventSafeWalk event) {
		this.engine.onSafeWalk(event);
	}

	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		this.stop(JelloText.t("modtext.highway.world", "World changed"));
	}

	@Override
	public void stop(String reason) {
		this.stopReason = reason;
		this.setEnabled(false);
	}

	@Override
	public void notify(String text) {
		if (Client.getInstance().notificationManager != null) {
			Client.getInstance().notificationManager.send(new Notification(this.getName(), text));
		}
	}
}
