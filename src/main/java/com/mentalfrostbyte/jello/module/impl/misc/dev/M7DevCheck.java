package com.mentalfrostbyte.jello.module.impl.misc.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.misc.AutoReconnect;
import com.mentalfrostbyte.jello.module.impl.misc.ChatCleaner;
import com.mentalfrostbyte.jello.module.impl.misc.FakeForge;
import com.mentalfrostbyte.jello.module.impl.misc.NickNameDetector;
import com.mentalfrostbyte.jello.module.impl.misc.Notifier;
import com.mentalfrostbyte.jello.module.impl.misc.PacketDumper;
import com.mentalfrostbyte.jello.module.impl.world.AntiVanish;
import com.mentalfrostbyte.jello.module.impl.world.Excavator;
import com.mentalfrostbyte.jello.module.impl.world.FastBreak;
import com.mentalfrostbyte.jello.module.impl.world.InfinityMiner;
import com.mentalfrostbyte.jello.module.impl.world.Nuker;
import com.mentalfrostbyte.jello.module.impl.world.StashFinder;
import com.mentalfrostbyte.jello.module.impl.world.Timer;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.game.GameTimer;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FileUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * TODO(release-remove): development-only in-game check of lane M7's modules (pattern: lane M3's {@code M3DevCheck}).
 * <p>With the environment variable {@code SIGMA_M7_TEST} set in a development launch, it picks the Jello mode, enables
 * ServerSpoof (the brand goes out at login), creates a superflat survival world with cheats and runs one scenario per
 * module, measuring what the module actually did (blocks gone, ticks per second, chat lines, notifications,
 * waypoints, screens). It logs {@code [M7TEST] PASS/FAIL <step>}; with {@code SIGMA_M7_TEST_OUT} set to a directory it
 * saves a screenshot per reported step and writes {@code m7-test-results.txt}. {@code SIGMA_M7_TEST_ONLY}
 * (comma-separated step-name prefixes) limits the run. AutoReconnect runs last: it leaves the world and connects to a
 * closed local port. The game closes when all steps ran. Inert in a normal launch.
 * <p>Packet-driven modules (AntiVanish, Notifier) get synthetic packets through {@link EventBus}; the packets are never
 * applied to the game. DiscordPresence is not run: it would change the user's real Discord status.
 */
public final class M7DevCheck {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final boolean ENABLED = System.getenv("SIGMA_M7_TEST") != null;
	private static final @Nullable String OUT_DIR = System.getenv("SIGMA_M7_TEST_OUT");
	private static final @Nullable List<String> ONLY = System.getenv("SIGMA_M7_TEST_ONLY") == null ? null
		: Arrays.asList(System.getenv("SIGMA_M7_TEST_ONLY").split(","));
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");
	private static final String BAD_SERVER = "127.0.0.1:1";

	private enum Phase { START, LOADING, SETTLE, RUN, DONE }

	/** One step: {@code action} once, then wait until {@code until} holds (PASS) or {@code ticks} ran out (FAIL). */
	private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
	}

	private static Phase phase = Phase.START;
	private static int phaseTicks;
	private static final Deque<Step> steps = new ArrayDeque<>();
	private static @Nullable Step current;
	private static int stepTicks;
	private static final List<String> results = new ArrayList<>();

	private static BlockPos base = BlockPos.ZERO;
	private static long markMs;
	private static int baselineTicks;
	private static int miningTicks;
	private static final List<String> chat = Collections.synchronizedList(new ArrayList<>());
	private static volatile @Nullable String sentBrand;
	private static final Set<Screen> disconnectedScreens = Collections.newSetFromMap(new IdentityHashMap<>());

	private M7DevCheck() {
	}

	/** From the client tick (mixin {@code misc.dev.MinecraftM7DevMixin}). */
	public static void tick(Minecraft mc) {
		if (!ENABLED || phase == Phase.DONE || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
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
						base = mc.player.blockPosition();
						plan();
						phase = Phase.RUN;
					}
				}
				case RUN -> run(mc);
				default -> {
				}
			}
		} catch (Throwable throwable) {
			LOGGER.error("[M7TEST] harness error", throwable);
			finish(mc);
		}
	}

	private static void start(Minecraft mc) throws IOException {
		if (mc.gui.overlay() != null || mc.gui.screen() == null) {
			return;
		}

		mc.options.pauseOnLostFocus = false;
		if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
			Client.getInstance().setupClient(ClientMode.JELLO);
		}

		// Observers for the whole run.
		EventBus.register(new SendProbe());
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) {
				chat.add(message.getString());
			}
		});
		// The brand is sent while logging in, so ServerSpoof must be on before the world exists.
		enable(FakeForge.class);

		LevelSettings settings = new LevelSettings("M7 test", GameType.SURVIVAL,
			new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
		String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "M7 test", "");
		LOGGER.info("[M7TEST] creating world {}", folder);
		mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("m7".hashCode(), false, false),
			WorldPresets::createTestWorldDimensions, new TitleScreen());
		phase = Phase.LOADING;
	}

	private static void run(Minecraft mc) {
		if (mc.gui.screen() instanceof PauseScreen) {
			mc.gui.setScreen(null);
		}
		if (mc.gui.screen() instanceof DisconnectedScreen screen) {
			disconnectedScreens.add(screen);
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
				LOGGER.error("[M7TEST] step {} threw", current.name(), throwable);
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
			record(mc, false, step.name() + " (timed out after " + stepTicks + " ticks)");
			current = null;
		}
	}

	// -------------------------------------------------------------------------------------------------------------
	// Scenarios

	private static void plan() {
		Minecraft mc = Minecraft.getInstance();
		add("setup", () -> cmd("time set day", "weather clear", "kill @e[type=!player]", "clear @s"), null, 20, false);

		// ServerSpoof: the brand sent at login was the spoofed one (enabled before the world was created).
		add("ServerSpoof brand", () -> {
		}, () -> "fml,forge".equals(sentBrand), 10, true);
		add("ServerSpoof off", () -> disable(FakeForge.class), null, 2, false);

		if (wanted("Timer")) {
			// Timer: default 2.0 doubles the client tick rate: 40 ticks take about one second instead of two.
			add("Timer on", () -> enable(Timer.class), () -> GameTimer.getSpeed() == 2.0F, 10, false);
			add("Timer doubles tick rate", () -> markMs = System.currentTimeMillis(),
				() -> stepTicks >= 40 && System.currentTimeMillis() - markMs < 1500L, 60, true);
			add("Timer resets on disable", () -> disable(Timer.class), () -> GameTimer.getSpeed() == 1.0F, 10, true);
		}

		if (wanted("SpeedMine")) {
			// SpeedMine: stone by hand (about 150 ticks), held attack, timed without and then with the module ("Break
			// at" 0.8 saves about 20%). The second stone is elsewhere: re-mining the same position takes vanilla's
			// "continue" path, which is checked separately below.
			BlockPos target = base.offset(2, 1, 0);
			BlockPos target2 = base.offset(2, 1, 1);
			add("SpeedMine setup", () -> cmd("clear @s", "setblock " + pos(target) + " stone"), null, 10, false);
			add("SpeedMine baseline", () -> holdAttackOn(target), () -> {
				if (isAir(target)) {
					baselineTicks = stepTicks;
					return true;
				}
				return false;
			}, 250, true);
			add("SpeedMine release", () -> releaseAttack(), null, 10, false);
			add("SpeedMine reset", () -> {
				cmd("setblock " + pos(target2) + " stone");
				enable(FastBreak.class);
			}, null, 10, false);
			add("SpeedMine breaks faster", () -> holdAttackOn(target2), () -> {
				if (miningTicks == 0 && isAir(target2)) {
					miningTicks = stepTicks;
					LOGGER.info("[M7TEST] SpeedMine: {} ticks vs {} without", miningTicks, baselineTicks);
				}
				// Still air 20 ticks later: the server accepted the early break instead of putting the block back.
				return miningTicks > 0 && miningTicks < baselineTicks * 0.9 && stepTicks >= miningTicks + 20 && isAir(target2);
			}, 250, true);
			add("SpeedMine release 2", () -> releaseAttack(), null, 10, false);
			add("SpeedMine same spot", () -> {
				miningTicks = 0;
				cmd("setblock " + pos(target2) + " stone");
			}, null, 10, false);
			add("SpeedMine faster on the same spot", () -> holdAttackOn(target2), () -> {
				if (miningTicks == 0 && isAir(target2)) {
					miningTicks = stepTicks;
					LOGGER.info("[M7TEST] SpeedMine same spot: {} ticks vs {} without", miningTicks, baselineTicks);
				}
				return miningTicks > 0 && miningTicks < baselineTicks * 0.9 && stepTicks >= miningTicks + 20 && isAir(target2);
			}, 250, true);
			add("SpeedMine off", () -> {
				releaseAttack();
				disable(FastBreak.class);
			}, null, 10, false);
		}

		if (wanted("Nuker")) {
			// Nuker (survival, whitelist glass): six glass blocks in front go; the floor stays. The attack key is not
			// held, so vanilla's continueAttack(false) runs every tick: this also checks misc.MinecraftMixin.
			BlockPos from = base.offset(2, 0, -1);
			BlockPos to = base.offset(3, 0, 1);
			add("Nuker setup", () -> {
				cmd("fill " + pos(from) + " " + pos(to) + " glass");
				setting(Nuker.class, "Filter", "Whitelist");
				setting(Nuker.class, "Blocks", new ArrayList<>(List.of(Blocks.GLASS)));
			}, null, 10, false);
			add("Nuker survival clears glass", () -> enable(Nuker.class), () -> allAir(from, to), 400, true);
			add("Nuker floor intact", () -> disable(Nuker.class), () -> !isAir(base.below()), 5, true);
			add("Nuker creative setup", () -> cmd("gamemode creative", "fill " + pos(from) + " " + pos(to) + " glass"), null, 10, false);
			add("Nuker creative clears glass", () -> enable(Nuker.class), () -> allAir(from, to), 100, true);
			add("Nuker creative off", () -> {
				disable(Nuker.class);
				cmd("gamemode survival");
			}, null, 10, false);
		}

		if (wanted("PacketLogger")) {
			Path file = Client.getInstance().file.toPath().resolve("latest_packets.txt");
			add("PacketLogger on", () -> enable(PacketDumper.class), null, 40, false);
			add("PacketLogger writes packets", () -> {
			}, () -> fileContains(file, "	-->	") && fileContains(file, "	<--	"), 100, true);
			add("PacketLogger off", () -> disable(PacketDumper.class), null, 5, false);
		}

		if (wanted("BetterChat")) {
			// BetterChat: an invite link is hidden, an ordinary line is not.
			add("BetterChat on", () -> {
				enable(ChatCleaner.class);
				chat.clear();
			}, null, 5, false);
			add("BetterChat hides spam", () -> cmd("tellraw @s \"<Bob> join discord.gg/m7test now\"",
					"tellraw @s \"<Bob> m7 control line\""),
				() -> chatHas("m7 control line") && !chatHas("discord.gg/m7test"), 60, true);
			add("BetterChat off", () -> disable(ChatCleaner.class), null, 5, false);
		}

		if (wanted("AntiVanish")) {
			// AntiVanish: a latency update for a UUID that is not in the tab list.
			add("AntiVanish on", () -> enable(AntiVanish.class), null, 5, false);
			add("AntiVanish warns", () -> {
				UUID ghost = UUID.randomUUID();
				receive(playerInfo(EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY), ghost, null));
			}, () -> hasNotification("Vanished Warning", null), 40, true);
			add("AntiVanish off", () -> disable(AntiVanish.class), null, 5, false);
		}

		if (wanted("Notifier")) {
			add("Notifier on", () -> enable(Notifier.class), null, 5, false);
			add("Notifier join", () -> {
				UUID joiner = UUID.randomUUID();
				receive(playerInfo(EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER), joiner,
					new GameProfile(joiner, "M7Joiner")));
			}, () -> hasNotification("M7Joiner", "Joined the server"), 40, true);
			add("Notifier leave", () -> receive(new ClientboundPlayerInfoRemovePacket(List.of(mc.player.getUUID()))),
				() -> hasNotification(mc.player.getGameProfile().name(), "Left the server"), 40, true);
			add("Notifier off", () -> disable(Notifier.class), null, 5, false);
		}

		if (wanted("NickNameDetector")) {
			add("NickNameDetector on", () -> {
				enable(NickNameDetector.class);
				chat.clear();
				mc.player.setCustomName(Component.literal("M7Nick"));
			}, null, 5, false);
			add("NickNameDetector flags custom name", () -> {
			}, () -> chatHasClient("might have a custom nametag"), 80, true);
			add("NickNameDetector off", () -> {
				disable(NickNameDetector.class);
				mc.player.setCustomName(null);
			}, null, 5, false);
		}

		if (wanted("StashFinder")) {
			// StashFinder: nine chests in a far chunk; the waypoint appears when that chunk loads on the client.
			int x = 1600;
			int z = 1600;
			int y = base.getY();
			add("StashFinder on", () -> {
				enable(StashFinder.class);
				cmd("forceload add " + x + " " + z);
			}, null, 40, false);
			add("StashFinder chests", () -> cmd("fill " + x + " " + y + " " + z + " " + (x + 2) + " " + y + " " + (z + 2) + " chest"), null, 20, false);
			add("StashFinder waypoint", () -> cmd("tp @s " + (x + 1) + " " + (y + 1) + " " + (z + 6)),
				() -> stashNear(x + 1, z + 1), 300, true);
			add("StashFinder off", () -> {
				disable(StashFinder.class);
				cmd("tp @s " + pos(base), "forceload remove " + x + " " + z);
			}, null, 60, false);
		}

		if (wanted("Excavator")) {
			// Excavator: left-click one corner, right-click the other; Baritone clears the 1x2x3 dirt wall.
			BlockPos c1 = base.offset(3, 0, -1);
			BlockPos c2 = base.offset(3, 1, 1);
			add("Excavator setup", () -> cmd("tp @s " + pos(base), "fill " + pos(c1) + " " + pos(c2) + " dirt"), null, 20, false);
			add("Excavator on", () -> enable(Excavator.class), () -> isEnabled(Excavator.class), 10, false);
			add("Excavator corner 1", () -> {
				lookAt(Vec3.atCenterOf(c1));
				click(mc.options.keyAttack);
			}, null, 5, false);
			add("Excavator corner 2", () -> {
				lookAt(Vec3.atCenterOf(c2));
				click(mc.options.keyUse);
			}, null, 5, false);
			add("Excavator clears area", () -> {
			}, () -> {
				if (stepTicks % 100 == 0) {
					LOGGER.info("[M7TEST] Excavator: enabled={} status={} notifications={}", isEnabled(Excavator.class),
						com.mentalfrostbyte.jello.pathing.PathingService.get().status().state(), notifications("Excavator"));
				}
				return allAir(c1, c2);
			}, 1200, true);
			add("Excavator off", () -> {
				disable(Excavator.class);
				cmd("tp @s " + pos(base));
			}, null, 20, false);
		}

		if (wanted("InfinityMiner")) {
			// InfinityMiner: three diamond ores in the floor nearby are mined through Baritone.
			BlockPos from = base.offset(-4, -1, 3);
			BlockPos to = base.offset(-2, -1, 3);
			add("InfinityMiner setup", () -> cmd("item replace entity @s weapon.mainhand with iron_pickaxe",
				"fill " + pos(from) + " " + pos(to) + " diamond_ore"), null, 20, false);
			add("InfinityMiner mines ores", () -> enable(InfinityMiner.class),
				() -> !anyBlock(from, to, Blocks.DIAMOND_ORE), 1200, true);
			add("InfinityMiner off", () -> {
				disable(InfinityMiner.class);
				cmd("clear @s", "tp @s " + pos(base));
			}, null, 20, false);
		}

		if (wanted("AutoReconnect")) {
			// AutoReconnect (last: leaves the world): a refused connection is retried after the delay, so a second
			// disconnected screen appears without input.
			add("AutoReconnect on", () -> {
				setting(AutoReconnect.class, "Delay", 1.0F);
				enable(AutoReconnect.class);
			}, null, 5, false);
			add("AutoReconnect leave world", () -> mc.disconnectFromWorld(Component.literal("M7 test")),
				() -> mc.level == null && mc.getSingleplayerServer() == null, 400, false);
			add("AutoReconnect connect", () -> ConnectScreen.startConnecting(new TitleScreen(), mc,
					ServerAddress.parseString(BAD_SERVER), new ServerData("M7 test", BAD_SERVER, ServerData.Type.OTHER), false, null),
				() -> !disconnectedScreens.isEmpty(), 400, true);
			add("AutoReconnect retries", () -> {
			}, () -> disconnectedScreens.size() >= 2, 400, true);
			add("AutoReconnect off", () -> disable(AutoReconnect.class), null, 5, false);
		}
	}

	// -------------------------------------------------------------------------------------------------------------
	// Helpers

	private static boolean wanted(String scenario) {
		return ONLY == null || ONLY.stream().anyMatch(scenario::startsWith);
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

	private static String pos(BlockPos pos) {
		return pos.getX() + " " + pos.getY() + " " + pos.getZ();
	}

	private static void enable(Class<? extends Module> type) {
		Module module = Client.getInstance().getModule(type);
		module.setEnabled(true);
		if (!module.isEnabled()) {
			LOGGER.warn("[M7TEST] {} could not be enabled (still @InDevelopment?)", module.getName());
		}
	}

	private static boolean isEnabled(Class<? extends Module> type) {
		return Client.getInstance().getModule(type).isEnabled();
	}

	private static void disable(Class<? extends Module> type) {
		Client.getInstance().getModule(type).setEnabled(false);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void setting(Class<? extends Module> type, String name, Object value) {
		Setting setting = Client.getInstance().getModule(type).getSettingMap().get(name);
		setting.setCurrentValue(value);
	}

	private static boolean isAir(BlockPos pos) {
		return Minecraft.getInstance().level.getBlockState(pos).isAir();
	}

	private static boolean allAir(BlockPos from, BlockPos to) {
		for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
			if (!isAir(pos)) {
				return false;
			}
		}
		return true;
	}

	private static boolean anyBlock(BlockPos from, BlockPos to, net.minecraft.world.level.block.Block block) {
		for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
			if (Minecraft.getInstance().level.getBlockState(pos).is(block)) {
				return true;
			}
		}
		return false;
	}

	private static void lookAt(Vec3 target) {
		LocalPlayer player = Minecraft.getInstance().player;
		Vec3 delta = target.subtract(player.getEyePosition());
		float yaw = (float) (Mth.atan2(delta.z, delta.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float) -(Mth.atan2(delta.y, Math.sqrt(delta.x * delta.x + delta.z * delta.z)) * Mth.RAD_TO_DEG);
		player.setYRot(yaw);
		player.setXRot(pitch);
		player.yRotO = yaw;
		player.xRotO = pitch;
	}

	private static void click(KeyMapping mapping) {
		KeyMapping.click(InputConstants.getKey(mapping.saveString()));
	}

	/** Holds attack on {@code pos} the way a player does; vanilla only mines while the mouse is grabbed. */
	private static void holdAttackOn(BlockPos pos) {
		Minecraft mc = Minecraft.getInstance();
		lookAt(Vec3.atCenterOf(pos));
		setMouseGrabbed(mc.mouseHandler, true);
		mc.options.keyAttack.setDown(true);
	}

	private static void releaseAttack() {
		Minecraft mc = Minecraft.getInstance();
		mc.options.keyAttack.setDown(false);
		setMouseGrabbed(mc.mouseHandler, mc.isWindowActive());
	}

	private static void setMouseGrabbed(MouseHandler handler, boolean grabbed) {
		try {
			Field field = MouseHandler.class.getDeclaredField("mouseGrabbed");
			field.setAccessible(true);
			field.setBoolean(handler, grabbed);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static boolean fileContains(Path file, String text) {
		try {
			return Files.exists(file) && Files.readString(file).contains(text);
		} catch (IOException e) {
			return false;
		}
	}

	private static boolean chatHas(String text) {
		synchronized (chat) {
			return chat.stream().anyMatch(line -> line.contains(text));
		}
	}

	/** Lines added by the client itself (they skip the receive events), read from the chat history. */
	@SuppressWarnings("unchecked")
	private static boolean chatHasClient(String text) {
		try {
			Object component = Minecraft.getInstance().gui.hud.getChat();
			Field field = component.getClass().getDeclaredField("allMessages");
			field.setAccessible(true);
			for (Object message : (List<Object>) field.get(component)) {
				Object content = message.getClass().getMethod("content").invoke(message);
				if (((Component) content).getString().contains(text)) {
					return true;
				}
			}
			return false;
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static boolean hasNotification(String title, @Nullable String desc) {
		for (Notification notification : Client.getInstance().notificationManager.getNotifications()) {
			if (title.equals(notification.title) && (desc == null || desc.equals(notification.desc))) {
				return true;
			}
		}
		return false;
	}

	private static List<String> notifications(String title) {
		List<String> lines = new ArrayList<>();
		for (Notification notification : Client.getInstance().notificationManager.getNotifications()) {
			if (title.equals(notification.title)) {
				lines.add(notification.desc);
			}
		}
		return lines;
	}

	private static boolean stashNear(int x, int z) {
		for (Waypoint waypoint : WaypointStore.current().all()) {
			if (waypoint.type() == Waypoint.Type.STASH && Math.abs(waypoint.pos().getX() - x) <= 8 && Math.abs(waypoint.pos().getZ() - z) <= 8) {
				return true;
			}
		}
		return false;
	}

	private static void receive(net.minecraft.network.protocol.Packet<?> packet) {
		EventBus.call(new EventReceivePacket(packet));
	}

	/**
	 * A player-info update with one entry for {@code id}: built from the local server player, then its entry list is
	 * swapped (the packet has no public entry constructor). Dev-only reflection.
	 */
	private static ClientboundPlayerInfoUpdatePacket playerInfo(EnumSet<ClientboundPlayerInfoUpdatePacket.Action> actions, UUID id,
																@Nullable GameProfile profile) {
		Minecraft mc = Minecraft.getInstance();
		ServerPlayer self = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
		ClientboundPlayerInfoUpdatePacket packet = new ClientboundPlayerInfoUpdatePacket(actions, List.of(self));
		ClientboundPlayerInfoUpdatePacket.Entry entry = new ClientboundPlayerInfoUpdatePacket.Entry(id, profile, true, 20,
			GameType.SURVIVAL, null, true, 0, null);
		try {
			Field field = ClientboundPlayerInfoUpdatePacket.class.getDeclaredField("entries");
			field.setAccessible(true);
			field.set(packet, List.of(entry));
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
		return packet;
	}

	private static void record(Minecraft mc, boolean pass, String what) {
		String line = (pass ? "PASS " : "FAIL ") + what;
		results.add(line);
		LOGGER.info("[M7TEST] {}", line);
		if (OUT_DIR != null) {
			String slug = what.replaceAll(" \\(.*", "").toLowerCase().replaceAll("[^a-z0-9]+", "-");
			File file = new File(OUT_DIR, LocalTime.now().format(TIME) + "-" + slug + (pass ? "" : "-FAIL") + ".png");
			Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
		}
	}

	private static void save(NativeImage image, File file) {
		try (image) {
			Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
			image.writeToFile(file);
		} catch (IOException e) {
			LOGGER.error("[M7TEST] could not save {}", file, e);
		}
	}

	private static void finish(Minecraft mc) {
		phase = Phase.DONE;
		mc.options.keyAttack.setDown(false);
		long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
		String summary = "M7 in-game check: " + passed + "/" + results.size() + " passed";
		LOGGER.info("[M7TEST] {}", summary);
		if (OUT_DIR != null) {
			try {
				List<String> lines = new ArrayList<>(results);
				lines.add(summary);
				Files.createDirectories(new File(OUT_DIR).toPath());
				Files.write(new File(OUT_DIR, "m7-test-results.txt").toPath(), lines);
			} catch (IOException e) {
				LOGGER.error("[M7TEST] could not write results", e);
			}
		}
		mc.stop();
	}

	/** Records the brand the client sends while logging in (ServerSpoof). */
	public static final class SendProbe {
		@EventTarget
		public void onSend(EventSendPacket event) {
			if (event.getPacket() instanceof ServerboundCustomPayloadPacket packet && packet.payload() instanceof BrandPayload brand) {
				sentBrand = brand.brand();
				LOGGER.info("[M7TEST] client brand sent: {}", sentBrand);
			}
		}
	}
}
