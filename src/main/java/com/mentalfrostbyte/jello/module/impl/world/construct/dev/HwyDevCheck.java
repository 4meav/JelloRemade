package com.mentalfrostbyte.jello.module.impl.world.construct.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.world.HighwayBuilder;
import com.mentalfrostbyte.jello.module.impl.world.Tunneler;
import com.mentalfrostbyte.jello.module.impl.world.construct.BuildDirection;
import com.mentalfrostbyte.jello.module.impl.world.construct.BuildFrame;
import com.mentalfrostbyte.jello.module.impl.world.construct.BuildSpec;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * TODO(release-remove): development-only in-game check of HighwayBuilder and Tunneler (lane HWY).
 * <p>Inert unless the environment variable {@code SIGMA_HWY_TEST} is set in a development launch. It registers a Fabric
 * client tick listener from the modules' constructors (no mixin), so a client mode must be picked first: by hand, or
 * with C2's {@code -Dsigma.c2.shot=<file> -Dsigma.c2.shotMode=jello -Dsigma.c2.shotDelay=86400000}. Then it creates a
 * superflat peaceful survival world with cheats, builds each scenario with commands (netherrack with lava pockets,
 * water, gravel, floor holes and a gap; stone tunnels; an edge over the void), runs the module for N blocks, checks the
 * resulting blocks on the integrated server and logs {@code [HWYTEST] PASS/FAIL <step>}. Screenshots go to
 * {@code SIGMA_HWY_TEST_OUT} (default {@code D:\Projects\SigmaRemade-progress\hwy}) as {@code <HHMM>-<what>.png}, with
 * {@code hwy-test-results.txt}. The game closes when every step ran.
 */
public final class HwyDevCheck {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final boolean ENABLED = System.getenv("SIGMA_HWY_TEST") != null;
	private static final String OUT_DIR = System.getenv("SIGMA_HWY_TEST_OUT") != null
			? System.getenv("SIGMA_HWY_TEST_OUT") : "D:\\Projects\\SigmaRemade-progress\\hwy";
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");
	/** Feet level of every scenario: ten blocks above the superflat grass. */
	private static final int Y0 = -50;

	private enum Phase { START, LOADING, SETTLE, RUN, DONE }

	private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
	}

	private static boolean registered;
	private static Phase phase = Phase.START;
	private static int phaseTicks;
	private static final Deque<Step> steps = new ArrayDeque<>();
	private static @Nullable Step current;
	private static int stepTicks;
	private static final List<String> results = new ArrayList<>();
	private static int x0;
	private static int z0;
	private static double lowestY;
	private static double furthestX;

	private HwyDevCheck() {
	}

	/** From the HighwayBuilder and Tunneler constructors; registers the tick listener once. */
	public static void register() {
		if (!ENABLED || registered || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
			return;
		}
		registered = true;
		LOGGER.info("[HWYTEST] harness registered");
		ClientTickEvents.END_CLIENT_TICK.register(HwyDevCheck::tick);
	}

	private static void tick(Minecraft mc) {
		if (phase == Phase.DONE) {
			return;
		}
		try {
			switch (phase) {
				case START -> start(mc);
				case LOADING -> {
					if (mc.player != null && mc.level != null && mc.gui.screen() == null) {
						phase = Phase.SETTLE;
						phaseTicks = 0;
					}
				}
				case SETTLE -> {
					if (++phaseTicks >= 60) {
						x0 = mc.player.getBlockX();
						z0 = mc.player.getBlockZ();
						plan();
						phase = Phase.RUN;
					}
				}
				case RUN -> run(mc);
				default -> {
				}
			}
		} catch (Throwable throwable) {
			LOGGER.error("[HWYTEST] harness error", throwable);
			finish(mc);
		}
	}

	private static void start(Minecraft mc) throws IOException {
		if (mc.gui.overlay() != null || mc.gui.screen() == null) {
			return;
		}
		mc.options.pauseOnLostFocus = false;
		LevelSettings settings = new LevelSettings("HWY test", GameType.SURVIVAL,
				new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
		String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "HWY test", "");
		LOGGER.info("[HWYTEST] creating world {}", folder);
		mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("hwy".hashCode(), false, false),
				WorldPresets::createTestWorldDimensions, new TitleScreen());
		phase = Phase.LOADING;
	}

	private static void run(Minecraft mc) {
		if (mc.gui.screen() instanceof PauseScreen) {
			mc.gui.setScreen(null);
		}
		if (mc.player != null) {
			lowestY = Math.min(lowestY, mc.player.getY());
			furthestX = Math.max(furthestX, mc.player.getX());
		}
		if (current == null) {
			current = steps.poll();
			if (current == null) {
				finish(mc);
				return;
			}
			stepTicks = 0;
			try {
				current.action().run();
			} catch (Throwable throwable) {
				LOGGER.error("[HWYTEST] step {} threw", current.name(), throwable);
				record(mc, false, current.name() + " (action threw " + throwable + ")");
				current = null;
				return;
			}
		}

		stepTicks++;
		Step step = current;
		if (step.until() == null) {
			if (stepTicks >= step.ticks()) {
				current = null;
			}
			return;
		}
		boolean done;
		try {
			done = stepTicks >= 2 && step.until().getAsBoolean();
		} catch (Throwable throwable) {
			done = false;
		}
		if (done) {
			if (step.report()) {
				record(mc, true, step.name() + " (" + stepTicks + " ticks)");
			}
			current = null;
		} else if (stepTicks >= step.ticks()) {
			if (step.report()) {
				record(mc, false, step.name() + " (timed out after " + stepTicks + " ticks)");
			} else {
				LOGGER.warn("[HWYTEST] {} timed out after {} ticks", step.name(), stepTicks);
			}
			current = null;
		}
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Scenarios

	private static void plan() {
		Minecraft mc = Minecraft.getInstance();
		add("setup", () -> cmd("time set day", "weather clear", "gamemode survival", "effect give @s night_vision infinite 0 true"), null, 20, false);
		highwayEast(mc, z0);
		highwayDiagonal(mc, z0 + 24);
		tunnel1x2(mc, z0 + 56);
		tunnel3x3(mc, z0 + 72);
		edgeSafety(mc, z0 + 96);
		healthStop(mc, z0 + 112);
		durabilityStop(mc, z0 + 128);
		baritoneTunnel(mc, z0 + 144);
		add("end", () -> {
		}, null, 60, false);
	}

	/** Nether-like block of netherrack with lava in and around the corridor, water, a floor hole and a gap. */
	private static void highwayEast(Minecraft mc, int zs) {
		int len = 30;
		add("H1 build terrain", () -> {
			reset();
			cmd(fill(x0 - 3, Y0 - 4, zs - 6, x0 + len + 4, Y0 + 5, zs + 6, "netherrack"),
					fill(x0 - 2, Y0, zs - 1, x0, Y0 + 2, zs + 1, "air"),
					setblock(x0 + 6, Y0 + 1, zs, "lava"), setblock(x0 + 7, Y0, zs + 1, "lava"),
					setblock(x0 + 10, Y0 + 3, zs, "lava"), setblock(x0 + 12, Y0 + 1, zs + 3, "lava"),
					setblock(x0 + 14, Y0 - 1, zs, "lava"), setblock(x0 + 16, Y0 - 2, zs + 1, "lava"),
					setblock(x0 + 18, Y0 + 2, zs - 1, "water"),
					fill(x0 + 20, Y0 - 4, zs - 2, x0 + 22, Y0 - 1, zs + 2, "air"),
					fill(x0 + 25, Y0 - 4, zs - 6, x0 + 26, Y0 + 5, zs + 6, "air"),
					"clear @s", "give @s diamond_pickaxe 2", "give @s obsidian 256", "give @s netherrack 64",
					tp(x0 + 0.5, Y0, zs + 0.5, -90.0F, 10.0F));
		}, null, 40, false);
		add("H1 HighwayBuilder east 30 blocks", () -> enableHighway(mc, 3, 3, len), () -> !enabled(HighwayBuilder.class), 6000, true);
		add("H1 geometry", () -> {
			HighwayBuilder module = module(HighwayBuilder.class);
			String result = onServer(level -> checkHighway(level, new BuildFrame(new BlockPos(x0, Y0, zs), BuildDirection.EAST),
					module.spec(), len));
			report(mc, "H1 highway east geometry", result, module.stopReason(), module.engine().stats().summary());
		}, null, 1, false);
		add("H1 screenshot", () -> overview(mc, fill(x0 - 3, Y0 + 3, zs - 6, x0 + len + 4, Y0 + 5, zs + 6, "air"),
				x0 - 4.5, Y0 + 9, zs + 0.5, -90.0F, 40.0F), null, 30, false);
		add("H1 shot", () -> shot(mc, "highway-east"), null, 20, false);
	}

	private static void highwayDiagonal(Minecraft mc, int zs) {
		int steps = 12;
		add("H2 build terrain", () -> {
			reset();
			cmd(fill(x0 - 4, Y0 - 3, zs - 4, x0 + steps + 6, Y0 + 4, zs + steps + 6, "netherrack"),
					fill(x0 - 2, Y0, zs - 2, x0 + 1, Y0 + 2, zs + 1, "air"),
					setblock(x0 + 5, Y0 + 1, zs + 5, "lava"), setblock(x0 + 7, Y0 + 3, zs + 7, "lava"),
					fill(x0 + 8, Y0 - 3, zs + 8, x0 + 9, Y0 - 1, zs + 9, "air"),
					"clear @s", "give @s diamond_pickaxe 2", "give @s obsidian 256", "give @s netherrack 64",
					tp(x0 + 0.5, Y0, zs + 0.5, -45.0F, 10.0F));
		}, null, 40, false);
		add("H2 HighwayBuilder south-east 12 steps", () -> enableHighway(mc, 3, 3, steps), () -> !enabled(HighwayBuilder.class), 6000, true);
		add("H2 geometry", () -> {
			HighwayBuilder module = module(HighwayBuilder.class);
			String result = onServer(level -> checkHighway(level, new BuildFrame(new BlockPos(x0, Y0, zs), BuildDirection.SOUTH_EAST),
					module.spec(), steps));
			report(mc, "H2 highway diagonal geometry", result, module.stopReason(), module.engine().stats().summary());
		}, null, 1, false);
		add("H2 screenshot", () -> overview(mc, fill(x0 - 4, Y0 + 3, zs - 4, x0 + steps + 6, Y0 + 4, zs + steps + 6, "air"),
				x0 - 3.5, Y0 + 10, zs - 3.5, -45.0F, 40.0F), null, 30, false);
		add("H2 shot", () -> shot(mc, "highway-diagonal"), null, 20, false);
	}

	/** Stone with a gravel ceiling, water beside, lava above and a hole in the floor; torches every 4. */
	private static void tunnel1x2(Minecraft mc, int zs) {
		int len = 20;
		add("T1 build terrain", () -> {
			reset();
			cmd(fill(x0 - 2, Y0 - 3, zs - 3, x0 + len + 4, Y0 + 4, zs + 3, "stone"),
					fill(x0 - 1, Y0, zs, x0, Y0 + 1, zs, "air"),
					fill(x0 + 5, Y0 + 2, zs, x0 + 8, Y0 + 4, zs, "gravel"),
					setblock(x0 + 11, Y0 + 1, zs + 1, "water"), setblock(x0 + 14, Y0 + 2, zs, "lava"),
					fill(x0 + 17, Y0 - 3, zs, x0 + 17, Y0 - 1, zs, "air"),
					"clear @s", "give @s diamond_pickaxe", "give @s diamond_shovel", "give @s cobblestone 64", "give @s torch 16",
					tp(x0 + 0.5, Y0, zs + 0.5, -90.0F, 0.0F));
		}, null, 40, false);
		add("T1 Tunneler 1x2 east 20 blocks", () -> enableTunnel(mc, "1x2", "Every N", 4, len), () -> !enabled(Tunneler.class), 4000, true);
		add("T1 geometry", () -> {
			Tunneler module = module(Tunneler.class);
			String result = onServer(level -> checkTunnel(level, new BuildFrame(new BlockPos(x0, Y0, zs), BuildDirection.EAST),
					module.spec(), len, len / 4));
			report(mc, "T1 tunnel 1x2 geometry", result, module.stopReason(), module.engine().stats().summary());
		}, null, 1, false);
		add("T1 screenshot", () -> overview(mc, fill(x0 - 2, Y0 + 2, zs - 3, x0 + len + 4, Y0 + 4, zs + 3, "air"),
				x0 - 3.5, Y0 + 7, zs + 0.5, -90.0F, 40.0F), null, 30, false);
		add("T1 shot", () -> shot(mc, "tunnel-1x2"), null, 20, false);
	}

	private static void tunnel3x3(Minecraft mc, int zs) {
		int len = 16;
		add("T2 build terrain", () -> {
			reset();
			// North from (x0, zs): the tunnel runs toward -z.
			cmd(fill(x0 - 4, Y0 - 3, zs - len - 4, x0 + 4, Y0 + 5, zs + 2, "stone"),
					fill(x0 - 1, Y0, zs, x0 + 1, Y0 + 2, zs + 1, "air"),
					fill(x0 - 1, Y0 + 3, zs - 9, x0 + 1, Y0 + 4, zs - 7, "sand"),
					"clear @s", "give @s diamond_pickaxe", "give @s diamond_shovel", "give @s cobblestone 64", "give @s torch 16",
					tp(x0 + 0.5, Y0, zs + 0.5, 180.0F, 0.0F));
		}, null, 40, false);
		add("T2 Tunneler 3x3 north 16 blocks", () -> enableTunnel(mc, "3x3", "Light level", 8, len), () -> !enabled(Tunneler.class), 6000, true);
		add("T2 geometry", () -> {
			Tunneler module = module(Tunneler.class);
			String result = onServer(level -> checkTunnel(level, new BuildFrame(new BlockPos(x0, Y0, zs), BuildDirection.NORTH),
					module.spec(), len, 1));
			report(mc, "T2 tunnel 3x3 geometry", result, module.stopReason(), module.engine().stats().summary());
		}, null, 1, false);
		add("T2 screenshot", () -> overview(mc, null, x0 + 0.5, Y0, zs + 0.5, 180.0F, 5.0F), null, 30, false);
		add("T2 shot", () -> shot(mc, "tunnel-3x3"), null, 20, false);
	}

	/** A four-block platform over the void and no blocks: it must stop without walking or falling off. */
	private static void edgeSafety(Minecraft mc, int zs) {
		add("S1 build edge", () -> {
			reset();
			// The test world is solid at this height: carve a pit and leave a stone platform at its west end.
			cmd(fill(x0 - 3, Y0 - 8, zs - 5, x0 + 14, Y0 + 4, zs + 5, "air"),
					fill(x0 - 2, Y0 - 1, zs - 2, x0 + 1, Y0 - 1, zs + 2, "stone"), "clear @s", "give @s diamond_pickaxe",
					tp(x0 + 0.5, Y0, zs + 0.5, -90.0F, 10.0F));
		}, null, 40, false);
		add("S1 HighwayBuilder out of blocks at an edge", () -> {
			lowestY = mc.player.getY();
			furthestX = mc.player.getX();
			enableHighway(mc, 3, 3, 10);
		}, () -> !enabled(HighwayBuilder.class), 400, false);
		add("S1 check", () -> {
			HighwayBuilder module = module(HighwayBuilder.class);
			String failure = null;
			if (lowestY < Y0 - 0.01) {
				failure = "fell to y " + lowestY;
			} else if (furthestX > x0 + 2.31) {
				failure = "walked past the edge to x " + furthestX;
			} else if (module.stopReason() == null || !module.stopReason().startsWith("Out of")) {
				failure = "stop reason " + module.stopReason();
			}
			report(mc, "S1 edge: stops out of blocks, never falls", failure, module.stopReason(), "furthest x " + (furthestX - x0));
		}, null, 1, false);
		// Manual walking into the edge with the module on: the forced safe walk must hold the player.
		add("S1b hold W into the edge", () -> {
			cmd(tp(x0 + 0.5, Y0, zs + 0.5, -90.0F, 10.0F));
			setting(HighwayBuilder.class, "Auto walk", "Off");
			setting(HighwayBuilder.class, "Mine ahead", false);
			lowestY = Y0;
		}, null, 10, false);
		add("S1b walk", () -> {
			lowestY = mc.player.getY();
			module(HighwayBuilder.class).setEnabled(true);
			mc.options.keyUp.setDown(true);
		}, () -> !enabled(HighwayBuilder.class), 200, false);
		add("S1b check", () -> {
			mc.options.keyUp.setDown(false);
			HighwayBuilder module = module(HighwayBuilder.class);
			report(mc, "S1b edge: safe walk holds a walking player", lowestY < Y0 - 0.01 ? "fell to y " + lowestY : null,
					module.stopReason(), "lowest y " + lowestY);
			setting(HighwayBuilder.class, "Auto walk", "Own");
			setting(HighwayBuilder.class, "Mine ahead", true);
			cmd(tp(x0 + 0.5, Y0, zs + 0.5, -90.0F, 10.0F));
		}, null, 10, false);
	}

	private static void healthStop(Minecraft mc, int zs) {
		add("S2 build", () -> {
			reset();
			cmd(fill(x0 - 2, Y0 - 3, zs - 4, x0 + 30, Y0 + 4, zs + 4, "netherrack"), fill(x0 - 1, Y0, zs - 1, x0, Y0 + 2, zs + 1, "air"),
					"clear @s", "give @s diamond_pickaxe", "give @s obsidian 128", tp(x0 + 0.5, Y0, zs + 0.5, -90.0F, 10.0F));
		}, null, 40, false);
		add("S2 enable", () -> enableHighway(mc, 3, 3, 0), null, 60, false);
		add("S2 HighwayBuilder stops at low health", () -> setHealth(6.0F),
				() -> !enabled(HighwayBuilder.class) && module(HighwayBuilder.class).stopReason() != null
						&& module(HighwayBuilder.class).stopReason().startsWith("Health"), 100, true);
		add("S2 heal", () -> setHealth(20.0F), null, 10, false);
	}

	private static void durabilityStop(Minecraft mc, int zs) {
		add("S3 build", () -> {
			reset();
			cmd(fill(x0 - 2, Y0 - 3, zs - 3, x0 + 30, Y0 + 4, zs + 3, "stone"), fill(x0 - 1, Y0, zs, x0, Y0 + 1, zs, "air"),
					"clear @s", "give @s diamond_pickaxe[damage=1536]", "give @s cobblestone 32",
					tp(x0 + 0.5, Y0, zs + 0.5, -90.0F, 0.0F));
		}, null, 40, false);
		add("S3 Tunneler stops at the durability limit", () -> enableTunnel(mc, "1x2", "Off", 8, 0),
				() -> {
					Tunneler module = module(Tunneler.class);
					return !module.isEnabled() && module.stopReason() != null && module.stopReason().startsWith("No usable tool")
							&& pickaxeUsesLeft() >= 20;
				}, 1200, true);
	}

	private static void baritoneTunnel(Minecraft mc, int zs) {
		add("B1 build", () -> {
			reset();
			cmd(fill(x0 - 2, Y0 - 3, zs - 3, x0 + 16, Y0 + 4, zs + 3, "stone"), fill(x0 - 1, Y0, zs, x0, Y0 + 1, zs, "air"),
					"clear @s", "give @s diamond_pickaxe", tp(x0 + 0.5, Y0, zs + 0.5, -90.0F, 0.0F));
		}, null, 40, false);
		add("B1 Use Baritone", () -> {
			PathingService pathing = PathingService.get();
			if (!pathing.isAvailable()) {
				record(mc, true, "B1 Baritone tunnel SKIPPED (" + pathing.unavailableReason() + ")");
				return;
			}
			setting(Tunneler.class, "Use Baritone", true);
			enableTunnel(mc, "1x2", "Off", 8, 8);
		}, () -> !enabled(Tunneler.class), 2400, false);
		add("B1 check", () -> {
			Tunneler module = module(Tunneler.class);
			setting(Tunneler.class, "Use Baritone", false);
			if (!PathingService.get().isAvailable()) {
				return;
			}
			String result = onServer(level -> {
				int cleared = 0;
				for (int i = 1; i <= 6; i++) {
					if (level.getBlockState(new BlockPos(x0 + i, Y0, zs)).isAir() && level.getBlockState(new BlockPos(x0 + i, Y0 + 1, zs)).isAir()) {
						cleared++;
					}
				}
				return cleared >= 6 ? null : "only " + cleared + " of the first 6 blocks dug";
			});
			report(mc, "B1 Baritone tunnel", result, module.stopReason(), "");
		}, null, 1, false);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Checks (on the server thread)

	private static @Nullable String checkHighway(ServerLevel level, BuildFrame frame, BuildSpec spec, int steps) {
		int[] band = spec.band(frame.diagonal());
		List<String> problems = new ArrayList<>();
		int lastA = steps * frame.aPerStep();
		for (int a = 1; a <= lastA; a++) {
			for (int b = band[0] - 1; b <= band[1] + 1; b++) {
				if (!frame.valid(a, b)) {
					continue;
				}
				boolean rail = b < band[0] || b > band[1];
				expect(problems, level, frame.pos(a, b, -1), "floor", state -> spec.floorMaterial().contains(state.getBlock()));
				if (rail) {
					expect(problems, level, frame.pos(a, b, 0), "rail", state -> spec.floorMaterial().contains(state.getBlock()));
				}
				for (int y = rail ? 1 : 0; y < spec.height(); y++) {
					expect(problems, level, frame.pos(a, b, y), "clear", state -> state.isAir() && state.getFluidState().isEmpty());
				}
			}
		}
		return problems.isEmpty() ? null : problems.size() + " wrong: " + String.join("; ", problems.subList(0, Math.min(6, problems.size())));
	}

	private static @Nullable String checkTunnel(ServerLevel level, BuildFrame frame, BuildSpec spec, int steps, int minTorches) {
		int[] band = spec.band(frame.diagonal());
		List<String> problems = new ArrayList<>();
		int torches = 0;
		for (int a = 1; a <= steps * frame.aPerStep(); a++) {
			for (int b = band[0]; b <= band[1]; b++) {
				if (!frame.valid(a, b)) {
					continue;
				}
				expect(problems, level, frame.pos(a, b, -1), "floor", state -> !state.isAir() && state.getFluidState().isEmpty());
				for (int y = 0; y < spec.height(); y++) {
					BlockState state = level.getBlockState(frame.pos(a, b, y));
					if (state.getBlock() instanceof TorchBlock) {
						torches++;
					}
					expect(problems, level, frame.pos(a, b, y), "clear",
							s -> (s.isAir() || s.getBlock() instanceof TorchBlock) && s.getFluidState().isEmpty());
				}
			}
		}
		if (torches < minTorches) {
			problems.add(torches + " torches, expected at least " + minTorches);
		}
		return problems.isEmpty() ? null : problems.size() + " wrong: " + String.join("; ", problems.subList(0, Math.min(6, problems.size())));
	}

	private static void expect(List<String> problems, ServerLevel level, BlockPos pos, String what, java.util.function.Predicate<BlockState> ok) {
		BlockState state = level.getBlockState(pos);
		if (!ok.test(state)) {
			problems.add(what + " " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " is " + BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath());
		}
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Helpers

	private static void enableHighway(Minecraft mc, int width, int height, int length) {
		setting(HighwayBuilder.class, "Width", (float) width);
		setting(HighwayBuilder.class, "Height", (float) height);
		setting(HighwayBuilder.class, "Length", (float) length);
		setting(HighwayBuilder.class, "Stats every", 10.0F);
		enable(HighwayBuilder.class);
	}

	private static void enableTunnel(Minecraft mc, String size, String torches, int spacingOrLight, int length) {
		setting(Tunneler.class, "Size", size);
		setting(Tunneler.class, "Torches", torches);
		setting(Tunneler.class, "Torch spacing", (float) spacingOrLight);
		setting(Tunneler.class, "Light level", (float) spacingOrLight);
		setting(Tunneler.class, "Length", (float) length);
		enable(Tunneler.class);
	}

	/** Clears the build region's leftovers from the previous scenario state: modules off, full health, survival. */
	private static void reset() {
		Minecraft mc = Minecraft.getInstance();
		module(HighwayBuilder.class).setEnabled(false);
		module(Tunneler.class).setEnabled(false);
		hideHud(mc, false);
		mc.options.keyUp.setDown(false);
		cmd("gamemode survival");
		setHealth(20.0F);
	}

	/** Spectator camera at a viewpoint, after an optional command (e.g. removing the roof), GUI hidden. */
	private static void overview(Minecraft mc, @Nullable String before, double x, double y, double z, float yaw, float pitch) {
		module(HighwayBuilder.class).setEnabled(false);
		module(Tunneler.class).setEnabled(false);
		if (before != null) {
			cmd(before);
		}
		cmd("gamemode spectator", tp(x, y, z, yaw, pitch));
		hideHud(mc, true);
	}

	private static void hideHud(Minecraft mc, boolean hidden) {
		if (mc.gui.hud.isHidden() != hidden) {
			mc.gui.hud.toggle();
		}
	}

	private static void shot(Minecraft mc, String what) {
		File file = new File(OUT_DIR, LocalTime.now().format(TIME) + "-" + what + ".png");
		Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
		LOGGER.info("[HWYTEST] screenshot {}", file);
	}

	private static void report(Minecraft mc, String name, @Nullable String failure, @Nullable String stopReason, String stats) {
		String detail = " [stop: " + stopReason + "; " + stats + "]";
		record(mc, failure == null, name + (failure == null ? "" : ": " + failure) + detail);
	}

	private static <T extends Module> T module(Class<T> type) {
		return Client.getInstance().getModule(type);
	}

	private static boolean enabled(Class<? extends Module> type) {
		return Client.getInstance().getModule(type).isEnabled();
	}

	private static void enable(Class<? extends Module> type) {
		Module module = Client.getInstance().getModule(type);
		module.setEnabled(true);
		if (!module.isEnabled()) {
			LOGGER.warn("[HWYTEST] {} could not be enabled", module.getName());
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void setting(Class<? extends Module> type, String name, Object value) {
		Setting setting = Client.getInstance().getModule(type).getSettingMap().get(name);
		setting.setCurrentValue(value);
	}

	private static int pickaxeUsesLeft() {
		LocalPlayer player = Minecraft.getInstance().player;
		for (int i = 0; i < 36; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(Items.DIAMOND_PICKAXE)) {
				return stack.getMaxDamage() - stack.getDamageValue();
			}
		}
		return -1;
	}

	private static void setHealth(float health) {
		Minecraft mc = Minecraft.getInstance();
		IntegratedServer server = mc.getSingleplayerServer();
		UUID id = mc.player.getUUID();
		server.execute(() -> {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player != null) {
				player.setHealth(health);
			}
		});
	}

	private static @Nullable String onServer(Function<ServerLevel, @Nullable String> check) {
		IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
		return server.submit(() -> check.apply(server.overworld())).join();
	}

	private static String fill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
		return "fill " + x1 + " " + y1 + " " + z1 + " " + x2 + " " + y2 + " " + z2 + " " + block;
	}

	private static String setblock(int x, int y, int z, String block) {
		return "setblock " + x + " " + y + " " + z + " " + block;
	}

	private static String tp(double x, double y, double z, float yaw, float pitch) {
		return "tp @s " + x + " " + y + " " + z + " " + yaw + " " + pitch;
	}

	private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
		steps.add(new Step(name, action, until, ticks, report));
	}

	private static void cmd(String... commands) {
		LocalPlayer player = Minecraft.getInstance().player;
		for (String command : commands) {
			player.connection.sendCommand(command);
		}
	}

	private static void record(Minecraft mc, boolean pass, String what) {
		String line = (pass ? "PASS " : "FAIL ") + what;
		results.add(line);
		LOGGER.info("[HWYTEST] {}", line);
	}

	private static void save(NativeImage image, File file) {
		try (image) {
			Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
			image.writeToFile(file);
		} catch (IOException e) {
			LOGGER.error("[HWYTEST] could not save {}", file, e);
		}
	}

	private static void finish(Minecraft mc) {
		phase = Phase.DONE;
		mc.options.keyUp.setDown(false);
		long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
		String summary = "HWY in-game check: " + passed + "/" + results.size() + " passed";
		LOGGER.info("[HWYTEST] {}", summary);
		try {
			List<String> lines = new ArrayList<>(results);
			lines.add(summary);
			Files.createDirectories(new File(OUT_DIR).toPath());
			Files.write(new File(OUT_DIR, "hwy-test-results.txt").toPath(), lines);
		} catch (IOException e) {
			LOGGER.error("[HWYTEST] could not write results", e);
		}
		mc.stop();
	}
}
