package com.mentalfrostbyte.jello.module.impl.misc.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.network.EventReceivePacket;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.gui.jello.InfoHUD;
import com.mentalfrostbyte.jello.module.impl.gui.jello.InfoHudPlayerModel;
import com.mentalfrostbyte.jello.module.impl.misc.AutoReconnect;
import com.mentalfrostbyte.jello.module.impl.misc.ChatCleaner;
import com.mentalfrostbyte.jello.module.impl.misc.DiscordPresence;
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
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.SubOptionSetting2;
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
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FileUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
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
import java.util.Collection;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * TODO(release-remove): development-only in-game check of lane M7's modules (pattern: lane M3's {@code M3DevCheck}).
 * <p>With the environment variable {@code SIGMA_M7_TEST} set in a development launch, it picks the Jello mode, enables
 * FakeForge (the brand goes out at login), creates a superflat survival world with cheats and runs one scenario per
 * module, measuring what the module actually did (blocks gone, ticks per second, chat lines, notifications,
 * waypoints, screens). It logs {@code [M7TEST] PASS/FAIL <step>}; with {@code SIGMA_M7_TEST_OUT} set to a directory it
 * saves a screenshot per reported step and writes {@code m7-test-results.txt}. {@code SIGMA_M7_TEST_ONLY}
 * (comma-separated step-name prefixes) limits the run. "No world" runs first, on the title screen: every misc/world
 * module on and off in every mode, then all on together for a few ticks (the ClickGUI allows both on the main menu).
 * AutoReconnect runs last: it leaves the world and connects to a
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

	private enum Phase { START, NO_WORLD, LOADING, SETTLE, RUN, DONE }
	private static final int NO_WORLD_HOLD_TICKS = 60;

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
	/** The Wardrobe scenario shows the pause menu: {@link #run} leaves it open meanwhile. */
	private static boolean keepPause;
	/** The cosmetics file as it was before the Wardrobe scenario (null: there was none). */
	private static byte @Nullable [] cosmeticsBackup;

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
				case NO_WORLD -> {
					if (++phaseTicks >= NO_WORLD_HOLD_TICKS) {
						recordNoWorldHold(mc);
						createWorld(mc);
					}
				}
				case LOADING -> {
					if (heldThroughLoad && mc.player != null) {
						endHoldThroughLoad(mc);
					}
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
		if (wanted("No world")) {
			noWorldToggles(mc);
			startNoWorldHold();
			phase = Phase.NO_WORLD;
			phaseTicks = 0;
			return;
		}
		createWorld(mc);
	}

	private static void createWorld(Minecraft mc) throws IOException {
		// The brand is sent while logging in, so FakeForge must be on before the world exists.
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
		if (mc.gui.screen() instanceof PauseScreen && !keepPause) {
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

		// FakeForge: the brand sent at login was the spoofed one (enabled before the world was created).
		add("FakeForge brand", () -> {
		}, () -> "fml,forge".equals(sentBrand), 10, true);
		add("FakeForge off", () -> disable(FakeForge.class), null, 2, false);

		if (wanted("Timer")) {
			// Timer: default 2.0 doubles the client tick rate: 40 ticks take about one second instead of two.
			add("Timer on", () -> enable(Timer.class), () -> GameTimer.getSpeed() == 2.0F, 10, false);
			add("Timer doubles tick rate", () -> markMs = System.currentTimeMillis(),
				() -> stepTicks >= 40 && System.currentTimeMillis() - markMs < 1500L, 60, true);
			add("Timer resets on disable", () -> disable(Timer.class), () -> GameTimer.getSpeed() == 1.0F, 10, true);
		}

		if (wanted("FastBreak")) {
			// FastBreak: stone by hand (about 150 ticks), held attack, timed without and then with the module ("Break
			// at" 0.8 saves about 20%). The second stone is elsewhere: re-mining the same position takes vanilla's
			// "continue" path, which is checked separately below.
			BlockPos target = base.offset(2, 1, 0);
			BlockPos target2 = base.offset(2, 1, 1);
			add("FastBreak setup", () -> cmd("clear @s", "setblock " + pos(target) + " stone"), null, 10, false);
			add("FastBreak baseline", () -> holdAttackOn(target), () -> {
				if (isAir(target)) {
					baselineTicks = stepTicks;
					return true;
				}
				return false;
			}, 250, true);
			add("FastBreak release", () -> releaseAttack(), null, 10, false);
			add("FastBreak reset", () -> {
				cmd("setblock " + pos(target2) + " stone");
				enable(FastBreak.class);
			}, null, 10, false);
			add("FastBreak breaks faster", () -> holdAttackOn(target2), () -> {
				if (miningTicks == 0 && isAir(target2)) {
					miningTicks = stepTicks;
					LOGGER.info("[M7TEST] FastBreak: {} ticks vs {} without", miningTicks, baselineTicks);
				}
				// Still air 20 ticks later: the server accepted the early break instead of putting the block back.
				return miningTicks > 0 && miningTicks < baselineTicks * 0.9 && stepTicks >= miningTicks + 20 && isAir(target2);
			}, 250, true);
			add("FastBreak release 2", () -> releaseAttack(), null, 10, false);
			add("FastBreak same spot", () -> {
				miningTicks = 0;
				cmd("setblock " + pos(target2) + " stone");
			}, null, 10, false);
			add("FastBreak faster on the same spot", () -> holdAttackOn(target2), () -> {
				if (miningTicks == 0 && isAir(target2)) {
					miningTicks = stepTicks;
					LOGGER.info("[M7TEST] FastBreak same spot: {} ticks vs {} without", miningTicks, baselineTicks);
				}
				return miningTicks > 0 && miningTicks < baselineTicks * 0.9 && stepTicks >= miningTicks + 20 && isAir(target2);
			}, 250, true);
			add("FastBreak off", () -> {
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

		if (wanted("PacketDumper")) {
			Path file = Client.getInstance().file.toPath().resolve("latest_packets.txt");
			add("Packet dumper on", () -> enable(PacketDumper.class), null, 40, false);
			add("Packet dumper writes packets", () -> {
			}, () -> fileContains(file, "	-->	") && fileContains(file, "	<--	"), 100, true);
			add("Packet dumper off", () -> disable(PacketDumper.class), null, 5, false);
		}

		if (wanted("ChatCleaner")) {
			// ChatCleaner: an invite link is hidden, an ordinary line is not.
			add("ChatCleaner on", () -> {
				enable(ChatCleaner.class);
				chat.clear();
			}, null, 5, false);
			add("ChatCleaner hides spam", () -> cmd("tellraw @s \"<Bob> join discord.gg/m7test now\"",
					"tellraw @s \"<Bob> m7 control line\""),
				() -> chatHas("m7 control line") && !chatHas("discord.gg/m7test"), 60, true);
			add("ChatCleaner off", () -> disable(ChatCleaner.class), null, 5, false);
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

		if (wanted("PlayerModel")) {
			// Info HUD's player model (redesign 4), screenshots only: standing with Speed II and Strength looking up-left
			// (armour at 92/66/71/58%), sneaking with the helmet at 12% looking down-right, moved to the right edge, then
			// faded under an open chat screen. The effects keep their icons but hide their world particles: one drifting
			// past the first-person camera fills the screen (/effect's hideParticles would hide the icon too).
			add("PlayerModel setup", () -> {
				enable(InfoHUD.class);
				cmd("effect clear @s",
					"item replace entity @s armor.head with minecraft:iron_helmet[minecraft:damage=13]",
					"item replace entity @s armor.chest with minecraft:diamond_chestplate[minecraft:damage=180]",
					"item replace entity @s armor.legs with minecraft:iron_leggings[minecraft:damage=65]",
					"item replace entity @s armor.feet with minecraft:iron_boots[minecraft:damage=82]");
				giveQuietEffect(MobEffects.SPEED, 84, 1);
				giveQuietEffect(MobEffects.STRENGTH, 42, 0);
			}, null, 60, false);
			add("PlayerModel standing with Speed and Strength", () -> {
				look(-35.0F, -25.0F);
				clearChatAndToasts();
			}, () -> {
				look(-35.0F, -25.0F);
				return stepTicks >= 40 && mc.player.getActiveEffects().size() == 2;
			}, 100, true);
			add("PlayerModel sneaking with a damaged helmet", () -> {
				cmd("item replace entity @s armor.head with minecraft:iron_helmet[minecraft:damage=145]");
				mc.options.keyShift.setDown(true);
			}, () -> {
				if (stepTicks == 5) {
					clearChatAndToasts();
				}
				look(30.0F, 30.0F);
				return stepTicks >= 40 && mc.player.isCrouching()
					&& mc.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).getDamageValue() == 145;
			}, 100, true);
			add("PlayerModel stand up", () -> mc.options.keyShift.setDown(false), null, 10, false);
			add("PlayerModel on the right edge", () -> HudLayoutStore.set(InfoHudPlayerModel.ID,
				new HudLayout(SigmaHudElement.Anchor.MIDDLE_RIGHT, 10, 0, 0, true)), () -> {
				look(-35.0F, -10.0F);
				return stepTicks >= 40;
			}, 100, true);
			add("PlayerModel faded under a screen", () -> mc.gui.setScreen(new ChatScreen("", false)), () -> {
				look(-35.0F, -10.0F);
				return stepTicks >= 30 && mc.gui.screen() instanceof ChatScreen;
			}, 100, true);
			add("PlayerModel reset", () -> {
				mc.gui.setScreen(null);
				HudLayoutStore.reset(InfoHudPlayerModel.ID);
				disable(InfoHUD.class);
				cmd("effect clear @s", "clear @s");
			}, null, 10, false);
		}

		if (wanted("Wardrobe")) {
			wardrobeScenario(mc);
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

	/**
	 * Lane M7 cosmetics and emotes: a few cosmetics worn in third person (wings open while falling), the pause menu's
	 * Wardrobe button, every Wardrobe category, both wheel pages and an emote (the camera's swing, the emote itself,
	 * the swing back to first person). The cosmetics file is put back as it was afterwards.
	 */
	private static void wardrobeScenario(Minecraft mc) {
		add("Wardrobe setup", () -> {
			cosmeticsBackup = readCosmetics();
			for (com.mentalfrostbyte.jello.cosmetics.CosmeticCategory category : com.mentalfrostbyte.jello.cosmetics.CosmeticCategory.values()) {
				com.mentalfrostbyte.jello.cosmetics.CosmeticStore.unequip(category);
			}
			wear(com.mentalfrostbyte.jello.cosmetics.CosmeticCategory.CAPES, "sunset");
			wear(com.mentalfrostbyte.jello.cosmetics.CosmeticCategory.WINGS, "feather");
			wear(com.mentalfrostbyte.jello.cosmetics.CosmeticCategory.HATS, "crown");
			wear(com.mentalfrostbyte.jello.cosmetics.CosmeticCategory.HALOS, "gold");
			wear(com.mentalfrostbyte.jello.cosmetics.CosmeticCategory.PETS, "bee");
			com.mentalfrostbyte.jello.cosmetics.CosmeticStore.setWheel(List.of(com.mentalfrostbyte.jello.cosmetics.Emote.values()));
			cmd("effect clear @s", "clear @s", "time set day");
			mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
			clearChatAndToasts();
		}, null, 40, false);
		add("Wardrobe cosmetics from behind", () -> {
			look(-30.0F, 12.0F);
			clearChatAndToasts();
		}, () -> {
			look(-30.0F, 12.0F);
			return stepTicks >= 30 && com.mentalfrostbyte.jello.visuals.VisualsHooks.wardrobeCapeTexture != null;
		}, 80, true);
		add("Wardrobe cosmetics from the front", () -> mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT), () -> {
			look(-30.0F, 8.0F);
			return stepTicks >= 30;
		}, 80, true);
		add("Wardrobe wings open while falling", () -> {
			mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
			giveQuietEffect(MobEffects.SLOW_FALLING, 10, 0);
			cmd("tp @s ~ ~5 ~");
		}, () -> {
			if (stepTicks == 3) {
				clearChatAndToasts();
			}
			look(-30.0F, 20.0F);
			return stepTicks >= 14 && !mc.player.onGround();
		}, 60, true);
		add("Wardrobe land", () -> {
		}, () -> mc.player.onGround() && stepTicks >= 10, 200, false);
		add("Wardrobe clear chat", M7DevCheck::clearChatAndToasts, null, 2, false);
		add("Wardrobe cosmetics in the inventory", () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player)),
			() -> stepTicks >= 15 && mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen, 40, true);
		add("Wardrobe pause menu button", () -> {
			keepPause = true;
			mc.gui.setScreen(new com.mentalfrostbyte.jello.gui.impl.jello.ingame.options.buttons.JelloOptionsButton());
		}, () -> stepTicks >= 10, 40, true);
		add("Wardrobe open", () -> {
			keepPause = false;
			mc.gui.setScreen(null);
			com.mentalfrostbyte.jello.cosmetics.WardrobeScreen.open();
		}, () -> wardrobe() != null, 20, false);
		for (com.mentalfrostbyte.jello.cosmetics.CosmeticCategory category : com.mentalfrostbyte.jello.cosmetics.CosmeticCategory.values()) {
			add("Wardrobe " + category.title, () -> {
				com.mentalfrostbyte.jello.cosmetics.WardrobeScreen screen = wardrobe();
				screen.showCategory(category);
				if (category == com.mentalfrostbyte.jello.cosmetics.CosmeticCategory.EMOTES) {
					screen.previewEmote(com.mentalfrostbyte.jello.cosmetics.Emote.DAB);
				}
			}, () -> stepTicks >= 16 && wardrobe() != null, 40, true);
		}
		add("Emote wheel page 1", () -> {
			com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens.close();
			mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
			com.mentalfrostbyte.jello.cosmetics.EmoteWheel.open();
		}, () -> {
			com.mentalfrostbyte.jello.cosmetics.EmoteWheelScreen wheel = wheel();
			if (wheel != null) {
				wheel.demo(0, 0);
			}
			return stepTicks >= 12 && wheel != null;
		}, 40, true);
		add("Emote wheel page 2", () -> {
		}, () -> {
			com.mentalfrostbyte.jello.cosmetics.EmoteWheelScreen wheel = wheel();
			if (wheel != null) {
				wheel.demo(1, 3);
			}
			return stepTicks >= 8 && wheel != null;
		}, 40, true);
		add("Emote camera swing", () -> {
			com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens.close();
			look(-30.0F, 5.0F);
			com.mentalfrostbyte.jello.cosmetics.EmotePlayer.play(com.mentalfrostbyte.jello.cosmetics.Emote.WAVE);
		}, () -> stepTicks >= 5 && com.mentalfrostbyte.jello.cosmetics.EmotePlayer.cameraSwing() > 0.0F, 20, true);
		add("Emote wave mid-animation", () -> {
		}, () -> stepTicks >= 18 && com.mentalfrostbyte.jello.cosmetics.EmotePlayer.playing()
			&& mc.options.getCameraType() == net.minecraft.client.CameraType.THIRD_PERSON_FRONT, 40, true);
		add("Emote dab", () -> com.mentalfrostbyte.jello.cosmetics.EmotePlayer.play(com.mentalfrostbyte.jello.cosmetics.Emote.DAB),
			() -> stepTicks >= 16 && com.mentalfrostbyte.jello.cosmetics.EmotePlayer.playing(), 40, true);
		add("Emote stops on a key and swings back", () -> com.mentalfrostbyte.jello.cosmetics.EmotePlayer.keyPressed("key.keyboard.w"),
			() -> com.mentalfrostbyte.jello.cosmetics.EmotePlayer.current() == null
				&& mc.options.getCameraType() == net.minecraft.client.CameraType.FIRST_PERSON && stepTicks >= 25, 80, true);
		add("Wardrobe cleanup", () -> {
			for (com.mentalfrostbyte.jello.cosmetics.CosmeticCategory category : com.mentalfrostbyte.jello.cosmetics.CosmeticCategory.values()) {
				com.mentalfrostbyte.jello.cosmetics.CosmeticStore.unequip(category);
			}
			com.mentalfrostbyte.jello.cosmetics.CosmeticStore.setWheel(List.of());
			restoreCosmetics(cosmeticsBackup);
			mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
		}, null, 5, false);
	}

	private static void wear(com.mentalfrostbyte.jello.cosmetics.CosmeticCategory category, String id) {
		com.mentalfrostbyte.jello.cosmetics.Cosmetic cosmetic = com.mentalfrostbyte.jello.cosmetics.Cosmetic.byId(category, id);
		if (cosmetic != null && !com.mentalfrostbyte.jello.cosmetics.CosmeticStore.isEquipped(cosmetic)) {
			com.mentalfrostbyte.jello.cosmetics.CosmeticStore.toggle(cosmetic);
		}
	}

	private static @Nullable com.mentalfrostbyte.jello.cosmetics.WardrobeScreen wardrobe() {
		com.mentalfrostbyte.jello.gui.host.SigmaScreenHost host = com.mentalfrostbyte.jello.gui.host.SigmaScreenHost.current();
		return host != null && host.getRoot() instanceof com.mentalfrostbyte.jello.cosmetics.WardrobeScreen screen ? screen : null;
	}

	private static @Nullable com.mentalfrostbyte.jello.cosmetics.EmoteWheelScreen wheel() {
		com.mentalfrostbyte.jello.gui.host.SigmaScreenHost host = com.mentalfrostbyte.jello.gui.host.SigmaScreenHost.current();
		return host != null && host.getRoot() instanceof com.mentalfrostbyte.jello.cosmetics.EmoteWheelScreen screen ? screen : null;
	}

	private static Path cosmeticsFile() {
		return Client.getInstance().file.toPath().resolve(com.mentalfrostbyte.jello.cosmetics.CosmeticStore.FILE_NAME);
	}

	private static byte @Nullable [] readCosmetics() {
		try {
			Path file = cosmeticsFile();
			return Files.isRegularFile(file) ? Files.readAllBytes(file) : null;
		} catch (IOException e) {
			LOGGER.warn("[M7TEST] could not read the cosmetics file", e);
			return null;
		}
	}

	private static void restoreCosmetics(byte @Nullable [] bytes) {
		try {
			Path file = cosmeticsFile();
			if (bytes == null) {
				Files.deleteIfExists(file);
			} else {
				Files.write(file, bytes);
			}
		} catch (IOException e) {
			LOGGER.warn("[M7TEST] could not restore the cosmetics file", e);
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

	/** An effect with its HUD icon but no world particles, given on the integrated server. */
	private static void giveQuietEffect(Holder<MobEffect> effect, int seconds, int amplifier) {
		Minecraft mc = Minecraft.getInstance();
		MinecraftServer server = mc.getSingleplayerServer();
		UUID id = mc.player.getUUID();
		server.execute(() -> {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player != null) {
				player.addEffect(new MobEffectInstance(effect, seconds * 20, amplifier, false, false, true));
			}
		});
	}

	/** Clears the chat (the setup commands' replies) and the toasts, so a screenshot shows the HUD. */
	private static void clearChatAndToasts() {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.hud.getChat().clearMessages(false);
		mc.gui.toastManager().clear();
	}

	/** Turns the head {@code yaw} degrees from the body (within 50, so the body stays) and pitches it. */
	private static void look(float yaw, float pitch) {
		LocalPlayer player = Minecraft.getInstance().player;
		float headYaw = player.yBodyRot + yaw;
		player.setYRot(headYaw);
		player.setYHeadRot(headYaw);
		player.setXRot(pitch);
		player.yRotO = headYaw;
		player.yHeadRotO = headYaw;
		player.xRotO = pitch;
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

	// -------------------------------------------------------------------------------------------------------------
	// No world: the ClickGUI can toggle modules (and change modes) on the main menu, before any world exists.

	private static @Nullable ListenerErrors listenerErrors;

	/** Every registered misc/world module (lane M7's area, the farming, building and seed modules included). */
	private static List<Module> areaModules() {
		List<Module> modules = new ArrayList<>();
		for (Module module : Client.getInstance().moduleManager.getModules()) {
			String pkg = module.getClass().getPackageName();
			boolean area = pkg.startsWith("com.mentalfrostbyte.jello.module.impl.misc")
				|| pkg.startsWith("com.mentalfrostbyte.jello.module.impl.world");
			// DiscordPresence would set the user's real Discord status.
			if (area && !module.isInDevelopment() && !(module instanceof DiscordPresence)) {
				modules.add(module);
			}
		}
		return modules;
	}

	private static List<ModeSetting> modeSettings(Collection<? extends Setting<?>> settings) {
		List<ModeSetting> modes = new ArrayList<>();
		for (Setting<?> setting : settings) {
			if (setting instanceof ModeSetting mode) {
				modes.add(mode);
			} else if (setting instanceof SubOptionSetting2 parent) {
				modes.addAll(modeSettings(parent.getSubSettings()));
			}
		}
		return modes;
	}

	/**
	 * Each module on and off at its defaults, then in every option of every mode setting, then on while each mode
	 * is picked (a mode change on an enabled module). Nothing may throw.
	 */
	@SuppressWarnings("unchecked")
	private static void noWorldToggles(Minecraft mc) {
		List<String> failures = new ArrayList<>();
		int toggles = 0;
		List<Module> modules = areaModules();
		LOGGER.info("[M7TEST] no world, modules: {}", modules.stream().map(Module::getName).toList());
		for (Module module : modules) {
			toggleWithoutWorld(module, module.getName(), failures);
			toggles++;
			for (ModeSetting mode : modeSettings((Collection<? extends Setting<?>>) (Collection<?>) module.getSettingMap().values())) {
				int original = mode.getModeIndex();
				List<String> options = mode.getAvailableModes();
				for (int i = 0; i < options.size(); i++) {
					String name = module.getName() + " " + mode.getName() + "=" + options.get(i);
					try {
						mode.setModeByIndex(i);
					} catch (Throwable throwable) {
						failures.add(name + " (set) " + throwable.getClass().getSimpleName());
						LOGGER.error("[M7TEST] {}: setting the mode threw with no world", name, throwable);
					}
					toggleWithoutWorld(module, name, failures);
					toggles++;
				}
				String name = module.getName() + " " + mode.getName() + " changed while on";
				try {
					module.setEnabled(true);
					for (int i = 0; i < options.size(); i++) {
						mode.setModeByIndex(i);
					}
					mode.setModeByIndex(original);
					module.setEnabled(false);
				} catch (Throwable throwable) {
					failures.add(name + " " + throwable.getClass().getSimpleName());
					LOGGER.error("[M7TEST] {} threw with no world", name, throwable);
					safeDisable(module);
					mode.setModeByIndex(original);
				}
				toggles++;
			}
		}
		record(mc, failures.isEmpty(), "No world: " + modules.size() + " misc/world modules toggle in every mode on the title screen ("
			+ toggles + " toggles" + (failures.isEmpty() ? ")" : ", threw: " + String.join("; ", failures) + ")"));
	}

	private static void toggleWithoutWorld(Module module, String name, List<String> failures) {
		try {
			module.setEnabled(true);
			module.setEnabled(false);
		} catch (Throwable throwable) {
			failures.add(name + " " + throwable.getClass().getSimpleName());
			LOGGER.error("[M7TEST] {} threw with no world", name, throwable);
			safeDisable(module);
		}
	}

	private static void safeDisable(Module module) {
		try {
			module.setEnabled(false);
		} catch (Throwable ignored) {
			// Already reported.
		}
	}

	/**
	 * All of them on together while the title screen ticks and renders, then still on while the world loads (login
	 * packets arrive before there is a player), as after turning them on in the main-menu ClickGUI and joining.
	 * The event bus logs and swallows listener exceptions, so {@link ListenerErrors} watches its log for the whole run.
	 */
	private static void startNoWorldHold() {
		listenerErrors = ListenerErrors.attach();
		// Control: a listener in this package that throws must be collected, or a clean result means nothing.
		ThrowingProbe probe = new ThrowingProbe();
		EventBus.register(probe);
		EventBus.call(new ProbeEvent());
		EventBus.unregister(probe);
		if (listenerErrors != null) {
			List<String> control = listenerErrors.drain();
			errorWatchWorks = control.remove("M7DevCheck$ThrowingProbe#onProbe IllegalStateException") && control.isEmpty();
		}
		for (Module module : areaModules()) {
			try {
				module.setEnabled(true);
			} catch (Throwable throwable) {
				LOGGER.error("[M7TEST] {} threw on enable with no world", module.getName(), throwable);
			}
		}
		heldThroughLoad = true;
	}

	private static boolean errorWatchWorks;
	private static boolean heldThroughLoad;

	private static void recordNoWorldHold(Minecraft mc) {
		List<String> errors = listenerErrors != null ? listenerErrors.drain() : List.of();
		boolean pass = errorWatchWorks && errors.isEmpty();
		record(mc, pass, "No world: all on together for " + NO_WORLD_HOLD_TICKS + " title-screen ticks ("
			+ (!errorWatchWorks ? "the listener-error watch failed its self-test)" : errors.isEmpty() ? "0 listener errors)"
			: "listeners threw: " + String.join("; ", new LinkedHashSet<>(errors)) + ")"));
	}

	/** At the first tick with a player: off again before the in-world steps, which turn on what they test. */
	private static void endHoldThroughLoad(Minecraft mc) {
		heldThroughLoad = false;
		List<String> failures = new ArrayList<>();
		for (Module module : areaModules()) {
			try {
				module.setEnabled(false);
			} catch (Throwable throwable) {
				failures.add(module.getName() + " (disable) " + throwable.getClass().getSimpleName());
				LOGGER.error("[M7TEST] {} threw on disable after the world load", module.getName(), throwable);
				safeDisable(module);
			}
		}
		if (listenerErrors != null) {
			failures.addAll(listenerErrors.drain());
		}
		record(mc, errorWatchWorks && failures.isEmpty(), "No world: all on through the world load ("
			+ (failures.isEmpty() ? "0 listener errors)" : "threw: " + String.join("; ", new LinkedHashSet<>(failures)) + ")"));
	}

	/** Listener errors from the in-world steps, which a step's own check cannot see. */
	private static void recordRunListenerErrors(Minecraft mc) {
		if (listenerErrors == null) {
			return;
		}
		List<String> errors = listenerErrors.detach();
		listenerErrors = null;
		record(mc, errors.isEmpty(), "No listener errors in the in-world steps ("
			+ (errors.isEmpty() ? "0)" : String.join("; ", new LinkedHashSet<>(errors)) + ")"));
	}

	/** Collects the event bus's "Exception from listener" errors for misc/world modules. */
	private static final class ListenerErrors extends AbstractAppender {
		private final List<String> errors = Collections.synchronizedList(new ArrayList<>());

		private ListenerErrors() {
			super("M7NoWorldListenerErrors", null, null, true, new Property[0]);
		}

		/**
		 * On the root logger config, not on the event bus's logger: a logger's own appender gets it a config of its own
		 * that no longer passes events to the console and latest.log.
		 */
		static @Nullable ListenerErrors attach() {
			if (!(LogManager.getContext(false) instanceof LoggerContext context)) {
				LOGGER.warn("[M7TEST] not log4j-core: listener errors are not collected");
				return null;
			}
			ListenerErrors appender = new ListenerErrors();
			appender.start();
			context.getConfiguration().getRootLogger().addAppender(appender, null, null);
			context.updateLoggers();
			return appender;
		}

		List<String> drain() {
			synchronized (this.errors) {
				List<String> drained = new ArrayList<>(this.errors);
				this.errors.clear();
				return drained;
			}
		}

		List<String> detach() {
			if (LogManager.getContext(false) instanceof LoggerContext context) {
				context.getConfiguration().getRootLogger().removeAppender(this.getName());
				context.updateLoggers();
			}
			this.stop();
			synchronized (this.errors) {
				return new ArrayList<>(this.errors);
			}
		}

		@Override
		public void append(LogEvent event) {
			if (!"Sigma/EventBus".equals(event.getLoggerName())) {
				return;
			}
			String message = event.getMessage().getFormattedMessage();
			String prefix = "Exception from listener: com.mentalfrostbyte.jello.module.impl.";
			if (message.startsWith(prefix + "misc") || message.startsWith(prefix + "world")) {
				String where = message.substring(message.lastIndexOf('.') + 1);
				Throwable thrown = event.getThrown();
				this.errors.add(where + (thrown != null ? " " + thrown.getClass().getSimpleName() : ""));
			}
		}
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
		recordRunListenerErrors(mc);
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

	/** Records the brand the client sends while logging in (FakeForge). */
	public static final class ProbeEvent extends team.sdhq.eventBus.Event {
	}

	public static final class ThrowingProbe {
		@EventTarget
		public void onProbe(ProbeEvent event) {
			throw new IllegalStateException("M7 control");
		}
	}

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
