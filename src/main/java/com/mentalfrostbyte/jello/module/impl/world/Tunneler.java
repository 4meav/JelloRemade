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
import com.mentalfrostbyte.jello.module.impl.world.construct.BuildDirection;
import com.mentalfrostbyte.jello.module.impl.world.construct.BuildFrame;
import com.mentalfrostbyte.jello.module.impl.world.construct.BuildSpec;
import com.mentalfrostbyte.jello.module.impl.world.construct.ConstructEngine;
import com.mentalfrostbyte.jello.module.impl.world.construct.dev.HwyDevCheck;
import com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.List;

/**
 * New (Meteor/Baritone parity): digs a tunnel in the direction the player faces (eight directions, locked at
 * enable). Sizes 1x2, 2x2, 3x3 or custom; torches every N blocks or wherever the block light is low; lava and water
 * are sealed before they can flow in, gravel and sand that fall in are mined again (the walk waits for them to land),
 * and holes in the floor are filled. Shares the step logic with {@link HighwayBuilder} ({@link ConstructEngine}).
 * <p>"Use Baritone" hands the whole job to Baritone's {@code tunnel <height> <width> <depth>} through
 * {@link PathingService#executeCommand} (cardinal directions only; Baritone digs along the player's facing); the
 * module turns off when the tunnel is dug or Baritone stops making progress.
 */
public class Tunneler extends Module implements ConstructEngine.Host {
	private static final int BARITONE_CHECK_INTERVAL = 20;
	/** No change for this long after the tunnel reached its depth: Baritone is done. */
	private static final int BARITONE_DONE_TICKS = 40;
	/** No block dug and no movement for this long: Baritone gave up. */
	private static final int BARITONE_STALL_TICKS = 200;

	private final ModeSetting size;
	private final NumberSetting<Integer> width;
	private final NumberSetting<Integer> height;
	private final ModeSetting torches;
	private final NumberSetting<Integer> torchSpacing;
	private final NumberSetting<Integer> torchLight;
	private final BooleanSetting fillFloor;
	private final BlockListSetting fillerBlocks;
	private final BooleanSetting autoWalk;
	private final BooleanSetting useBaritone;
	private final BooleanSetting safeWalk;
	private final BooleanSetting rotate;
	private final NumberSetting<Float> range;
	private final NumberSetting<Integer> placeDelay;
	private final NumberSetting<Integer> breakDelay;
	private final NumberSetting<Float> minHealth;
	private final NumberSetting<Integer> minDurability;
	private final NumberSetting<Integer> length;

	private final ConstructEngine engine = new ConstructEngine(this);
	private boolean baritoneRun;
	private BuildFrame baritoneFrame;
	private int baritoneTicks;
	private int baritoneProgressTick;
	private int baritoneDug;
	private long baritoneMoved;
	private @Nullable String stopReason;

	public Tunneler() {
		super(ModuleCategory.WORLD, "Tunneler", "Digs a tunnel where you are facing");
		this.registerSetting(this.size = new ModeSetting("Size", "Width x height", 0, "1x2", "2x2", "3x3", "Custom"));
		this.registerSetting(this.width = new NumberSetting<>("Width", "Custom width", 3.0F, 1.0F, 7.0F, 1.0F));
		this.registerSetting(this.height = new NumberSetting<>("Height", "Custom height", 3.0F, 2.0F, 6.0F, 1.0F));
		this.registerSetting(this.torches = new ModeSetting("Torches", "When to place torches", 1, "Off", "Every N", "Light level"));
		this.registerSetting(this.torchSpacing = new NumberSetting<>("Torch spacing", "Blocks between torches", 8.0F, 2.0F, 16.0F, 1.0F));
		this.registerSetting(this.torchLight = new NumberSetting<>("Light level", "Place a torch below this block light", 8.0F, 1.0F, 14.0F, 1.0F));
		this.registerSetting(this.fillFloor = new BooleanSetting("Fill floor", "Fill holes and fluids in the floor", true));
		this.registerSetting(this.fillerBlocks = new BlockListSetting("Filler blocks", "Blocks used to fill holes and seal fluids",
				Blocks.COBBLESTONE, Blocks.COBBLED_DEEPSLATE, Blocks.STONE, Blocks.NETHERRACK, Blocks.DIRT, Blocks.BLACKSTONE,
				Blocks.ANDESITE, Blocks.DIORITE, Blocks.GRANITE, Blocks.TUFF, Blocks.BASALT, Blocks.END_STONE));
		this.registerSetting(this.autoWalk = new BooleanSetting("Auto walk", "Walk forward as the tunnel advances", true));
		this.registerSetting(this.useBaritone = new BooleanSetting("Use Baritone", "Let Baritone dig the tunnel (cardinal directions)", false));
		this.registerSetting(this.safeWalk = new BooleanSetting("Safe walk", "Never walk off an edge", true));
		this.registerSetting(this.rotate = new BooleanSetting("Rotate", "Face each block before using it", true));
		this.registerSetting(this.range = new NumberSetting<>("Range", "Reach", 4.5F, 3.0F, 5.0F, 0.1F));
		this.registerSetting(this.placeDelay = new NumberSetting<>("Place delay", "Ticks between placements", 0.0F, 0.0F, 10.0F, 1.0F));
		this.registerSetting(this.breakDelay = new NumberSetting<>("Break delay", "Ticks between broken blocks", 0.0F, 0.0F, 10.0F, 1.0F));
		this.registerSetting(this.minHealth = new NumberSetting<>("Min health", "Stop below this health (0 = off)", 8.0F, 0.0F, 20.0F, 1.0F));
		this.registerSetting(this.minDurability = new NumberSetting<>("Min durability", "Keep tools with this many uses left", 20.0F, 0.0F, 200.0F, 5.0F));
		this.registerSetting(this.length = new NumberSetting<>("Length", "Blocks to dig, 0 = no limit", 0.0F, 0.0F, 1000.0F, 1.0F));
		this.width.setHidden(() -> !this.size.getCurrentValue().equals("Custom"));
		this.height.setHidden(() -> !this.size.getCurrentValue().equals("Custom"));
		this.torchSpacing.setHidden(() -> !this.torches.getCurrentValue().equals("Every N"));
		this.torchLight.setHidden(() -> !this.torches.getCurrentValue().equals("Light level"));
		HwyDevCheck.register(); // TODO(release-remove): dev harness, inert unless SIGMA_HWY_TEST is set.
	}

	/** Tunnel width and height from {@code Size}. */
	public int[] dimensions() {
		return switch (this.size.getCurrentValue()) {
			case "2x2" -> new int[]{2, 2};
			case "3x3" -> new int[]{3, 3};
			case "Custom" -> new int[]{Math.round(this.width.getCurrentValue()), Math.round(this.height.getCurrentValue())};
			default -> new int[]{1, 2};
		};
	}

	public BuildSpec spec() {
		int[] dimensions = this.dimensions();
		List<net.minecraft.world.level.block.Block> filler = List.copyOf(this.fillerBlocks.getCurrentValue());
		return new BuildSpec(
				dimensions[0],
				dimensions[1],
				this.fillFloor.getCurrentValue() ? BuildSpec.FloorMode.FILL : BuildSpec.FloorMode.NONE,
				false,
				false,
				true,
				List.of(),
				filler,
				switch (this.torches.getCurrentValue()) {
					case "Every N" -> BuildSpec.TorchMode.SPACING;
					case "Light level" -> BuildSpec.TorchMode.LIGHT;
					default -> BuildSpec.TorchMode.OFF;
				},
				Math.round(this.torchSpacing.getCurrentValue()),
				Math.round(this.torchLight.getCurrentValue()),
				false,
				this.rotate.getCurrentValue(),
				this.range.getCurrentValue(),
				1,
				Math.round(this.placeDelay.getCurrentValue()),
				Math.round(this.breakDelay.getCurrentValue()),
				this.minHealth.getCurrentValue(),
				Math.round(this.minDurability.getCurrentValue()),
				this.autoWalk.getCurrentValue() ? BuildSpec.WalkMode.OWN : BuildSpec.WalkMode.OFF,
				this.safeWalk.getCurrentValue(),
				Math.round(this.length.getCurrentValue()));
	}

	public ConstructEngine engine() {
		return this.engine;
	}

	/** True while the job runs in Baritone instead of the built-in digger. */
	public boolean isBaritoneRun() {
		return this.baritoneRun;
	}

	public @Nullable String stopReason() {
		return this.stopReason;
	}

	@Override
	public void onEnable() {
		this.stopReason = null;
		this.baritoneRun = false;
		if (mc.player == null || mc.level == null) {
			this.setEnabled(false);
			return;
		}
		if (this.useBaritone.getCurrentValue()) {
			this.startBaritone();
			return;
		}
		this.engine.start(mc.player, this.spec());
		this.notify(JelloText.t("modtext.tunneler.tunneling", "Tunneling {0}", this.engine.frame().direction().display().toLowerCase()));
	}

	@Override
	public void onDisable() {
		if (this.baritoneRun) {
			this.baritoneRun = false;
			PathingService.get().stop();
			if (this.stopReason != null) {
				this.notify(this.stopReason);
			}
			return;
		}
		if (this.engine.frame() != null) {
			this.engine.stop();
			this.notify(this.stopReason != null ? JelloText.t("modtext.tunneler.stopped", "{0}. {1}", this.stopReason, this.engine.stats().summary()) : this.engine.stats().summary());
		}
	}

	/** Baritone's tunnel command digs along the player's facing, so the player is turned to the locked cardinal first. */
	private void startBaritone() {
		PathingService pathing = PathingService.get();
		if (!pathing.isAvailable()) {
			this.stop(pathing.unavailableReason() != null ? pathing.unavailableReason() : JelloText.t("modtext.tunneler.noBaritone", "Baritone is not available"));
			return;
		}
		BuildDirection direction = BuildDirection.fromYaw(mc.player.getYRot());
		if (direction.isDiagonal()) {
			this.stop(JelloText.t("modtext.tunneler.cardinal", "Baritone tunnels only north, south, east or west"));
			return;
		}
		mc.player.setYRot(direction.yaw());
		int[] dimensions = this.dimensions();
		int depth = Math.round(this.length.getCurrentValue());
		String command = depth <= 0 && dimensions[0] == 1 && dimensions[1] == 2
				? "tunnel"
				: "tunnel " + dimensions[1] + " " + dimensions[0] + " " + (depth > 0 ? depth : 1000);
		if (!pathing.executeCommand(command)) {
			this.stop(JelloText.t("modtext.tunneler.refused", "Baritone refused \"{0}\"", command));
			return;
		}
		this.baritoneRun = true;
		this.baritoneFrame = new BuildFrame(BlockPos.containing(mc.player.getX(), mc.player.getY() + 0.2, mc.player.getZ()), direction);
		this.baritoneTicks = 0;
		this.baritoneProgressTick = 0;
		this.baritoneDug = -1;
		this.baritoneMoved = 0;
		this.notify(JelloText.t("modtext.tunneler.baritone", "Baritone: {0}", command));
	}

	@EventTarget
	public void onMotion(EventMotion event) {
		if (this.baritoneRun) {
			if (event.isPre()) {
				this.pollBaritone();
			}
			return;
		}
		this.engine.onMotion(event, this.spec());
	}

	/**
	 * PathingService reports no status for a process started by a command, so the run is watched in the world:
	 * progress is blocks dug in the tunnel's cross-section (or the player moving along it). Done once the centre is
	 * dug to the depth and nothing changed for a moment; stopped when nothing changes for {@link #BARITONE_STALL_TICKS}.
	 */
	private void pollBaritone() {
		if (++this.baritoneTicks % BARITONE_CHECK_INTERVAL != 0 || mc.player == null || mc.level == null) {
			return;
		}
		int depth = Math.round(this.length.getCurrentValue());
		int[] dimensions = this.dimensions();
		int centreDug = 0;
		while (centreDug < (depth > 0 ? depth : 4096) && this.columnDug(centreDug + 1, 0, dimensions[1])) {
			centreDug++;
		}
		int limit = depth > 0 ? depth : centreDug + 8;
		int min = -((dimensions[0] - 1) / 2);
		int dug = 0;
		for (int a = 1; a <= limit; a++) {
			for (int b = min - 1; b <= min + dimensions[0]; b++) {
				dug += this.columnDug(a, b, dimensions[1]) ? 1 : 0;
			}
		}
		long moved = Math.round(this.baritoneFrame.along(mc.player.position()) * 2.0);
		if (dug != this.baritoneDug || moved != this.baritoneMoved) {
			this.baritoneDug = dug;
			this.baritoneMoved = moved;
			this.baritoneProgressTick = this.baritoneTicks;
		}
		int idle = this.baritoneTicks - this.baritoneProgressTick;
		if (depth > 0 && centreDug >= depth - 1 && idle >= BARITONE_DONE_TICKS) {
			this.stop(JelloText.t("modtext.tunneler.done", "Done"));
		} else if (idle >= BARITONE_STALL_TICKS) {
			this.stop(JelloText.t("modtext.tunneler.stalled", "Baritone stopped after {0} blocks", centreDug));
		}
	}

	/** Every block of column {@code (a, b)} up to {@code height} is clear (air, torch or replaceable). */
	private boolean columnDug(int a, int b, int height) {
		for (int y = 0; y < height; y++) {
			BlockState state = mc.level.getBlockState(this.baritoneFrame.pos(a, b, y));
			if (!state.isAir() && !state.canBeReplaced() && !(state.getBlock() instanceof TorchBlock)) {
				return false;
			}
		}
		return true;
	}

	@EventTarget
	public void onMoveInput(EventMoveInput event) {
		if (!this.baritoneRun) {
			this.engine.onMoveInput(event);
		}
	}

	@EventTarget
	public void onSafeWalk(EventSafeWalk event) {
		if (!this.baritoneRun) {
			this.engine.onSafeWalk(event);
		}
	}

	@EventTarget
	public void onLoadWorld(EventLoadWorld event) {
		this.stop(JelloText.t("modtext.tunneler.world", "World changed"));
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
