package com.mentalfrostbyte.jello.module.impl.movement.dev;

import com.mentalfrostbyte.jello.compat.via.TargetVersion;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.event.impl.game.network.EventSendPacket;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.module.impl.combat.KillAura;
import com.mentalfrostbyte.jello.module.impl.movement.ClickTP;
import com.mentalfrostbyte.jello.module.impl.movement.CorrectMovement;
import com.mentalfrostbyte.jello.module.impl.movement.EntitySpeed;
import com.mentalfrostbyte.jello.module.impl.movement.TargetStrafe;
import com.mentalfrostbyte.jello.module.impl.movement.VClip;
import com.mentalfrostbyte.jello.util.game.player.rotation.RotationService;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.item.AutoMLG;
import com.mentalfrostbyte.jello.module.impl.misc.DebugSpeed;
import com.mentalfrostbyte.jello.module.impl.movement.BlockFly;
import com.mentalfrostbyte.jello.module.impl.movement.BoatFly;
import com.mentalfrostbyte.jello.module.impl.movement.ElytraFly;
import com.mentalfrostbyte.jello.module.impl.movement.Fly;
import com.mentalfrostbyte.jello.module.impl.movement.Jesus;
import com.mentalfrostbyte.jello.module.impl.movement.LongJump;
import com.mentalfrostbyte.jello.module.impl.movement.Strafe;
import com.mentalfrostbyte.jello.module.impl.movement.FastLadder;
import com.mentalfrostbyte.jello.module.impl.movement.HighJump;
import com.mentalfrostbyte.jello.module.impl.movement.NoSlow;
import com.mentalfrostbyte.jello.module.impl.movement.Phase;
import com.mentalfrostbyte.jello.module.impl.movement.SafeWalk;
import com.mentalfrostbyte.jello.module.impl.movement.Speed;
import com.mentalfrostbyte.jello.module.impl.movement.Spider;
import com.mentalfrostbyte.jello.module.impl.movement.Step;
import com.mentalfrostbyte.jello.module.impl.player.AntiVoid;
import com.mentalfrostbyte.jello.module.impl.player.AutoSprint;
import com.mentalfrostbyte.jello.module.impl.player.AutoWalk;
import com.mentalfrostbyte.jello.module.impl.player.Blink;
import com.mentalfrostbyte.jello.module.impl.player.InvMove;
import com.mentalfrostbyte.jello.module.impl.player.NoFall;
import com.mentalfrostbyte.jello.module.impl.player.Parkour;
import com.mentalfrostbyte.jello.module.impl.player.Sneak;
import com.mentalfrostbyte.jello.module.impl.gui.info.ToggleSneak;
import com.mentalfrostbyte.jello.module.impl.player.ToggleSprint;
import com.mentalfrostbyte.jello.module.impl.world.AntiCactus;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FileUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.Deque;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Development-only in-game check of lane M2's movement modules (temporary, like M3's {@code M3DevCheck};
 * TODO(release-remove)).
 * <p>With the environment variable {@code SIGMA_M2_TEST} set in a development launch, it picks the Jello mode, creates
 * a superflat survival world with cheats, builds a small stone arena and runs one scenario per module: movement keys are
 * held through {@link KeyMapping#setDown}, and each check measures what the player actually did (speed, height, health,
 * the server-side position). It logs {@code [M2TEST] PASS/FAIL <step>}; with {@code SIGMA_M2_TEST_OUT} set to a
 * directory it saves a screenshot per reported step and writes {@code m2-test-results.txt}. The game closes when all
 * steps ran. {@code SIGMA_M2_TEST_ONLY} (comma-separated name prefixes) limits the run to those scenarios. Inert in
 * a normal launch.
 * <p>Modules that read the physical keyboard (GUIMove) cannot be driven this way and are checked by hand.
 */
public final class M2DevCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_M2_TEST") != null;
    private static final @Nullable String OUT_DIR = System.getenv("SIGMA_M2_TEST_OUT");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");
    private static final List<Class<? extends Module>> TESTED = List.of(AutoSprint.class, AutoWalk.class, SafeWalk.class,
            Step.class, Spider.class, FastLadder.class, HighJump.class, Speed.class, NoSlow.class, Sneak.class, Blink.class,
            Phase.class, AntiCactus.class, NoFall.class, ElytraFly.class, Fly.class, Jesus.class, AntiVoid.class,
            LongJump.class, BlockFly.class, AutoMLG.class, Parkour.class, Strafe.class, BoatFly.class, DebugSpeed.class,
            VClip.class, ClickTP.class, EntitySpeed.class, CorrectMovement.class, TargetStrafe.class, KillAura.class);
    /** {@code SIGMA_M2_TEST_ONLY}: comma-separated step-name prefixes; other scenarios are skipped. */
    private static final @Nullable List<String> ONLY = System.getenv("SIGMA_M2_TEST_ONLY") == null ? null
            : Arrays.asList(System.getenv("SIGMA_M2_TEST_ONLY").split(","));

    private enum Phase2 { START, NO_WORLD, LOADING, SETTLE, RUN, DONE }

    /**
     * One step: {@code action} once, then wait until {@code until} holds (PASS) or {@code ticks} ran out (FAIL).
     * {@code detail} is appended to the reported line (measured values).
     */
    private record Stage(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report,
                        @Nullable Supplier<String> detail) {
    }

    private static Phase2 phase = Phase2.START;
    private static int phaseTicks;
    private static final Deque<Stage> steps = new ArrayDeque<>();
    private static @Nullable Stage current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();

    private static BlockPos base = BlockPos.ZERO;
    // Per-scenario measurements, reset by mark().
    private static double startX;
    private static double startY;
    private static double startZ;
    private static double maxY;
    private static double maxSpeed;
    private static double markY;
    private static float minHealth;
    private static int good;
    private static int sinceTick;
    private static double serverX;
    private static double serverZ;
    private static double minY;
    private static double maxX;
    private static int snapbacks;
    private static double takeoff;
    private static double landed;
    private static boolean sawPlacing;
    private static double orbit;
    private static double lastAngle;
    /** Server yaw held every tick for the CorrectMovement check; NaN when off. */
    private static float heldYaw = Float.NaN;
    /** Via scenario: ground-touch positions sent while flying (VanillaFly's 1.8 kick bypass). */
    private static int groundPackets;

    /** RotationService goes back to the camera after each tick's pick, so the held yaw is set again on EventUpdate. */
    public static final class RotationHold {
        @EventTarget
        public void onUpdate(EventUpdate event) {
            if (!Float.isNaN(heldYaw)) {
                RotationService.setRotation(heldYaw, 0.0F);
            }
        }

        /** Counts on-ground positions more than a block below the player (VanillaFly's 1.8 kick bypass). */
        @EventTarget
        public void onSend(EventSendPacket event) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && event.getPacket() instanceof ServerboundMovePlayerPacket move && move.hasPosition()
                    && move.isOnGround() && move.getY(mc.player.getY()) < mc.player.getY() - 1.0) {
                groundPackets++;
            }
        }
    }

    private M2DevCheck() {
    }

    /** From the client tick (mixin {@code movement.dev.MinecraftM2DevMixin}). */
    public static void tick(Minecraft mc) {
        if (!ENABLED || phase == Phase2.DONE || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }

        try {
            switch (phase) {
                case START -> start(mc);
                case NO_WORLD -> {
                    if (++phaseTicks >= NO_WORLD_HOLD_TICKS) {
                        setAllNoWorld(false, "off");
                        if (++noWorldVariant < noWorldVariants) {
                            holdNoWorld(noWorldVariant);
                            phaseTicks = 0;
                        } else {
                            finishNoWorld(mc);
                            createWorld(mc);
                        }
                    }
                }
                case LOADING -> {
                    if (mc.player != null && mc.level != null && mc.gui.screen() == null) {
                        phase = Phase2.SETTLE;
                        phaseTicks = 0;
                    }
                }
                case SETTLE -> {
                    if (++phaseTicks >= 60) {
                        base = mc.player.blockPosition();
                        plan();
                        phase = Phase2.RUN;
                    }
                }
                case RUN -> run(mc);
                default -> {
                }
            }
        } catch (Throwable throwable) {
            LOGGER.error("[M2TEST] harness error", throwable);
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

        if (ONLY == null || ONLY.stream().anyMatch("No world"::startsWith)) {
            watchListenerErrors(true);
            // Positive control: the watch must see a listener exception that the event bus logs and swallows.
            WatchControl control = new WatchControl();
            EventBus.register(control);
            EventBus.call(new WatchControlEvent());
            EventBus.unregister(control);

            noWorldCheck(mc);

            noWorldVariants = 1;
            for (Module module : noWorldModules()) {
                if (module instanceof ModuleWithModuleSettings container) {
                    noWorldOriginalModes.put(container, container.modeSetting.getModeIndex());
                    noWorldVariants = Math.max(noWorldVariants, container.modeSetting.getAvailableModes().size());
                }
            }
            noWorldVariant = 0;
            holdNoWorld(0);
            phase = Phase2.NO_WORLD;
            phaseTicks = 0;
            return;
        }

        createWorld(mc);
    }

    private static void createWorld(Minecraft mc) throws IOException {
        LevelSettings settings = new LevelSettings("M2 test", GameType.SURVIVAL,
                new LevelSettings.DifficultySettings(Difficulty.EASY, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "M2 test", "");
        LOGGER.info("[M2TEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("m2".hashCode(), false, false),
                WorldPresets::createTestWorldDimensions, new TitleScreen());
        phase = Phase2.LOADING;
    }

    private static void run(Minecraft mc) {
        if (mc.gui.screen() instanceof PauseScreen) {
            mc.gui.setScreen(null);
        }

        if (mc.player == null || mc.getSingleplayerServer() == null) {
            record(mc, false, "lost the world during " + (current == null ? "setup" : current.name()));
            finish(mc);
            return;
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
                record(mc, false, current.name() + " (action threw " + throwable + ")");
                current = null;
                return;
            }
        }

        stepTicks++;
        sample(mc);
        Stage step = current;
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
            LOGGER.warn("[M2TEST] check of {} threw", step.name(), throwable);
            done = false;
        }

        String detail = step.detail() == null ? "" : ", " + step.detail().get();
        if (done) {
            if (step.report()) {
                record(mc, true, step.name() + " (" + stepTicks + " ticks" + detail + ")");
            }
            current = null;
        } else if (stepTicks >= step.ticks()) {
            record(mc, false, step.name() + " (timed out after " + stepTicks + " ticks" + detail + ")");
            current = null;
        }
    }

    private static void sample(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }

        maxY = Math.max(maxY, player.getY());
        minY = Math.min(minY, player.getY());
        maxX = Math.max(maxX, player.getX());
        if (player.getX() < player.xo - 0.1) {
            snapbacks++;
        }
        maxSpeed = Math.max(maxSpeed, speed());
        minHealth = Math.min(minHealth, player.getHealth());
        sawPlacing |= AutoMLG.isPlacing();
    }

    // -------------------------------------------------------------------------------------------------------------
    // Scenarios

    private static void plan() {
        Minecraft mc = Minecraft.getInstance();
        int bx = base.getX();
        int by = base.getY();
        int bz = base.getZ();
        EventBus.register(new RotationHold());
        add("setup", () -> cmd("time set day", "weather clear", "kill @e[type=!player]", "clear @s",
                "fill " + (bx - 4) + " " + by + " " + (bz - 4) + " " + (bx + 14) + " " + (by + 16) + " " + (bz + 4) + " air",
                "fill " + (bx - 4) + " " + (by - 1) + " " + (bz - 4) + " " + (bx + 14) + " " + (by - 1) + " " + (bz + 4) + " stone",
                "effect give @s resistance infinite 255 true"), null, 20, false);

        // Sprint: sprints while walking forward; Omni: also while strafing.
        reset("Sprint");
        add("Sprint enable", () -> {
            keys(mc.options.keyUp);
            enable(AutoSprint.class);
        }, null, 2, false);
        check("Sprint sprints walking forward", () -> mc.player.isSprinting(), 40, null);
        add("Sprint Omni", () -> {
            setting(AutoSprint.class, "Omni", true);
            keys();
        }, null, 10, false);
        add("Sprint Omni keys", () -> keys(mc.options.keyLeft), null, 1, false);
        check("Sprint Omni sprints strafing", () -> mc.player.isSprinting(), 40, null);
        add("Sprint off", () -> setting(AutoSprint.class, "Omni", false), null, 1, false);

        // AutoWalk: walks forward with no keys held, and lets go of forward when turned off.
        reset("AutoWalk");
        add("AutoWalk enable", () -> {
            mark();
            enable(AutoWalk.class);
        }, null, 1, false);
        check("AutoWalk walks forward", () -> mc.player.getX() - startX > 3.0, 80, M2DevCheck::moved);
        add("AutoWalk off", () -> disable(AutoWalk.class), null, 1, false);
        check("AutoWalk releases forward", () -> !mc.options.keyUp.isDown(), 10, null);
        reset("AutoWalk Smart");
        add("AutoWalk Smart enable", () -> {
            mark();
            setting(AutoWalk.class, "Mode", "Smart");
            enable(AutoWalk.class);
        }, null, 1, false);
        check("AutoWalk Smart walks", () -> horizontalDistance() > 5.0, 300, M2DevCheck::moved);
        add("AutoWalk Smart off", () -> {
            disable(AutoWalk.class);
            setting(AutoWalk.class, "Mode", "Simple");
        }, null, 1, false);

        // SafeWalk: stops at the edge of a pit instead of walking off.
        reset("SafeWalk");
        add("SafeWalk pit", () -> {
            cmd(fill(3, -3, -3, 12, -1, 3, "air"));
            enable(SafeWalk.class);
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("SafeWalk stops at the edge", () -> stepTicks >= 60 && mc.player.getY() >= by - 0.01
                && mc.player.getX() > bx + 2.3, 61, M2DevCheck::position);
        add("SafeWalk refill", () -> {
            disable(SafeWalk.class);
            keys();
            cmd(fill(3, -3, -3, 12, -1, 3, "stone"));
        }, null, 5, false);

        // Step (Vanilla): walks up a one-block wall without jumping.
        reset("Step");
        add("Step wall", () -> {
            cmd(fill(3, 0, -3, 3, 0, 3, "stone"));
            setting(Step.class, "Type", "Vanilla");
            enable(Step.class);
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("Step climbs a 1-block wall", () -> mc.player.getY() >= by + 0.99 && mc.player.onGround(), 60, M2DevCheck::position);
        add("Step clear", () -> cmd(fill(3, 0, -3, 3, 0, 3, "air")), null, 1, false);

        // Spider (Vanilla): climbs a wall it walks into.
        reset("Spider");
        add("Spider wall", () -> {
            cmd(fill(2, 0, -3, 2, 6, 3, "stone"));
            setting(Spider.class, "Type", "Vanilla");
            enable(Spider.class);
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("Spider climbs a wall", () -> mc.player.getY() > by + 3.0, 80, M2DevCheck::position);
        add("Spider clear", () -> {
            disable(Spider.class);
            keys();
            cmd(fill(2, 0, -3, 2, 6, 3, "air"));
        }, null, 30, false);

        // FastLadder: climbs a ladder faster than vanilla's 0.2 blocks per tick.
        reset("FastLadder");
        add("FastLadder ladder", () -> {
            cmd(fill(3, 0, 0, 3, 15, 0, "stone"), fill(2, 0, 0, 2, 15, 0, "ladder[facing=west]"));
            enable(FastLadder.class);
            keys(mc.options.keyUp);
            sinceTick = -1;
        }, null, 1, false);
        check("FastLadder climbs over 5.5 blocks in 20 ticks", () -> {
            if (sinceTick < 0 && mc.player.onClimbable() && mc.player.horizontalCollision) {
                sinceTick = stepTicks;
                markY = mc.player.getY();
            }
            return sinceTick >= 0 && stepTicks - sinceTick >= 20 && mc.player.getY() - markY > 5.5;
        }, 80, () -> "climbed " + round(mc.player.getY() - markY));
        add("FastLadder clear", () -> {
            disable(FastLadder.class);
            keys();
            cmd(fill(2, 0, 0, 3, 15, 0, "air"));
        }, null, 40, false);

        // HighJump (Vanilla, motion 0.75): a jump peaks well above vanilla's 1.25 blocks.
        reset("HighJump");
        add("HighJump jump", () -> {
            mark();
            setting(HighJump.class, "Type", "Vanilla");
            enable(HighJump.class);
            keys(mc.options.keyJump);
        }, null, 3, false);
        add("HighJump release", M2DevCheck::keys, null, 1, false);
        check("HighJump jumps over 2 blocks", () -> stepTicks >= 25 && maxY - startY > 2.0, 26, () -> "peak " + round(maxY - startY));

        // Speed (Vanilla x4 and Strafe).
        reset("Speed Vanilla");
        add("Speed Vanilla enable", () -> {
            mark();
            setting(Speed.class, "Type", "Vanilla");
            enable(Speed.class);
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("Speed Vanilla moves over 0.6 blocks per tick", () -> (good = speed() > 0.6 ? good + 1 : 0) >= 3, 40, M2DevCheck::speeds);
        reset("Speed Strafe");
        add("Speed Strafe enable", () -> {
            mark();
            setting(Speed.class, "Type", "Strafe");
            enable(Speed.class);
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("Speed Strafe auto-jumps at boosted speed", () -> maxY - startY > 0.5 && maxSpeed > 0.42, 60, M2DevCheck::speeds);

        // NoSlow (Vanilla): walks at full speed while eating.
        reset("NoSlow");
        add("NoSlow food", () -> {
            cmd("item replace entity @s hotbar.0 with bread 16");
            mc.player.getInventory().setSelectedSlot(0);
            setFood(6);
            setting(NoSlow.class, "Mode", "Vanilla");
            enable(NoSlow.class);
        }, null, 10, false);
        add("NoSlow eat", () -> {
            mark();
            keys(mc.options.keyUp, mc.options.keyUse);
        }, null, 1, false);
        check("NoSlow walks at full speed while eating", () -> {
            if (mc.player.isUsingItem()) {
                good = speed() > 0.15 ? good + 1 : 0;
            }
            return good >= 5;
        }, 60, () -> "using " + mc.player.isUsingItem() + ", " + speeds());
        add("NoSlow off", () -> {
            keys();
            cmd("clear @s");
        }, null, 5, false);

        // Sneak: the server sees the player sneaking.
        reset("Sneak");
        add("Sneak enable", () -> enable(Sneak.class), null, 1, false);
        check("Sneak makes the server see sneaking", () -> {
            ServerPlayer player = serverPlayer();
            return player != null && player.isShiftKeyDown();
        }, 30, null);
        add("Sneak off", () -> disable(Sneak.class), null, 1, false);
        check("Sneak off stops sneaking", () -> {
            ServerPlayer player = serverPlayer();
            return player != null && !player.isShiftKeyDown();
        }, 30, null);

        // Blink: the server position stays put while the client walks, then catches up on release.
        reset("Blink");
        add("Blink enable", () -> {
            mark();
            ServerPlayer player = serverPlayer();
            serverX = player.getX();
            serverZ = player.getZ();
            enable(Blink.class);
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("Blink holds the server position", () -> {
            ServerPlayer player = serverPlayer();
            return stepTicks >= 30 && horizontalDistance() > 2.0
                    && Math.hypot(player.getX() - serverX, player.getZ() - serverZ) < 0.2;
        }, 31, M2DevCheck::serverGap);
        add("Blink release", () -> {
            keys();
            disable(Blink.class);
        }, null, 1, false);
        check("Blink flushes on release", () -> {
            ServerPlayer player = serverPlayer();
            return Math.hypot(player.getX() - mc.player.getX(), player.getZ() - mc.player.getZ()) < 0.5;
        }, 40, M2DevCheck::serverGap);

        // Phase's NoClip mode stays @InDevelopment: a 26.x server sends back every move into a block the player was not
        // already in (ServerGamePacketListenerImpl.isEntityCollidingWithAnythingNew); with the mark lifted, NoClip got
        // the client 0.17 into a 3-thick wall and the server kept it at the face. So: Phase turns on, NoClip does not.
        reset("Phase");
        add("Phase NoClip try", () -> {
            setting(Phase.class, "Type", "NoClip");
            Client.getInstance().getModule(Phase.class).setEnabled(true);
        }, null, 1, false);
        Supplier<String> phaseDetail = () -> "Phase on " + Client.getInstance().getModule(Phase.class).isEnabled() + ", mode "
                + modeOf(Phase.class).getName() + " on " + modeOf(Phase.class).isEnabled();
        check("Phase turns on", () -> Client.getInstance().getModule(Phase.class).isEnabled(), 2, phaseDetail);
        check("Phase NoClip mode stays locked (@InDevelopment: 26.x servers reject moves into blocks)",
                () -> modeOf(Phase.class).getName().equals("NoClip") && !modeOf(Phase.class).isEnabled(), 2, phaseDetail);
        add("Phase clear", () -> disable(Phase.class), null, 1, false);

        // Fly (Vanilla, speed 4): rises with jump, hovers with no keys, flies forward fast.
        reset("Fly Vanilla");
        add("Fly Vanilla enable", () -> {
            mark();
            setting(Fly.class, "Type", "Vanilla");
            enable(Fly.class);
            keys(mc.options.keyJump);
        }, null, 3, false);
        check("Fly Vanilla rises with jump", () -> mc.player.getY() - startY > 3.0, 20, () -> "rise " + round(mc.player.getY() - startY));
        add("Fly Vanilla hover mark", () -> {
            keys();
            markY = mc.player.getY();
        }, null, 1, false);
        check("Fly Vanilla hovers", () -> stepTicks >= 40 && !mc.player.onGround() && Math.abs(mc.player.getY() - markY) < 0.3, 41,
                () -> "drift " + round(mc.player.getY() - markY));
        add("Fly Vanilla forward", () -> {
            mark();
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("Fly Vanilla flies forward fast", () -> (good = speed() > 2.0 ? good + 1 : 0) >= 3, 30, M2DevCheck::speeds);

        // Fly (Creative): creative flight in survival; turning it off takes it away again.
        reset("Fly Creative");
        add("Fly Creative enable", () -> {
            setting(Fly.class, "Type", "Creative");
            enable(Fly.class);
            keys(mc.options.keyJump);
        }, null, 10, false);
        add("Fly Creative release", M2DevCheck::keys, null, 15, false);
        add("Fly Creative hover mark", () -> markY = mc.player.getY(), null, 1, false);
        check("Fly Creative hovers", () -> stepTicks >= 30 && mc.player.getAbilities().flying && !mc.player.onGround()
                && Math.abs(mc.player.getY() - markY) < 0.3, 31,
                () -> "flying " + mc.player.getAbilities().flying + ", drift " + round(mc.player.getY() - markY) + ", " + position());
        add("Fly Creative off", () -> disable(Fly.class), null, 1, false);
        check("Fly Creative off removes flight", () -> !mc.player.getAbilities().flying && !mc.player.getAbilities().mayfly, 10, null);

        // Jesus (Basic): walks across a pool on the surface.
        reset("Jesus");
        add("Jesus pool", () -> {
            cmd(fill(2, -3, -3, 12, -1, 3, "water"));
            setting(Jesus.class, "Mode", "Basic");
            enable(Jesus.class);
        }, null, 5, false);
        add("Jesus walk", () -> {
            mark();
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("Jesus walks on water", () -> stepTicks >= 40 && mc.player.getX() > bx + 6.0 && mc.player.getY() > by - 0.2
                && !mc.player.isInWater(), 80, () -> position() + ", in water " + mc.player.isInWater());
        add("Jesus clear", () -> {
            disable(Jesus.class);
            keys();
            cmd(fill(2, -3, -3, 12, -1, 3, "stone"));
        }, null, 5, false);

        // LongJump (NCP, Basic): one auto jump covers over 5 blocks (a sprint jump is about 4).
        reset("LongJump");
        add("LongJump enable", () -> {
            mark();
            landed = -1.0;
            setting(LongJump.class, "Type", "NCP");
            enable(LongJump.class);
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("LongJump NCP jumps over 5 blocks", () -> {
            if (!mc.player.onGround()) {
                if (good++ == 0) {
                    startX = mc.player.xo;
                    startZ = mc.player.zo;
                }
            } else if (good > 5 && landed < 0.0) {
                landed = horizontalDistance();
            }
            return landed > 5.0;
        }, 80, () -> "airborne " + good + " ticks, jump " + round(landed) + ", " + position());

        // BlockFly (NCP): bridges across a pit with blocks from the hotbar, then towers up.
        reset("BlockFly");
        add("BlockFly pit", () -> {
            cmd(fill(3, -3, -3, 12, -1, 3, "air"), "item replace entity @s hotbar.0 with stone 64");
            mc.player.getInventory().setSelectedSlot(0);
            setting(BlockFly.class, "Type", "NCP");
            enable(BlockFly.class);
        }, null, 5, false);
        add("BlockFly walk", () -> {
            mark();
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("BlockFly NCP bridges over a pit", () -> mc.player.getX() > bx + 8.0 && mc.player.getY() > by - 0.2, 200,
                () -> position() + ", stone left " + count(Items.STONE));
        // Tower from its own still start (straight off the bridge, momentum could carry the player off the column).
        reset("BlockFly tower");
        add("BlockFly tower", () -> {
            mc.player.getInventory().setSelectedSlot(0);
            setting(BlockFly.class, "Type", "NCP");
            enable(BlockFly.class);
            mark();
            keys(mc.options.keyJump);
        }, null, 1, false);
        check("BlockFly NCP towers up", () -> mc.player.getY() - startY > 3.0, 100,
                () -> "rise " + round(mc.player.getY() - startY) + ", stone left " + count(Items.STONE) + ", " + position());
        add("BlockFly clear", () -> {
            disable(BlockFly.class);
            keys();
            cmd("clear @s", fill(3, 0, -3, 12, 12, 3, "air"), fill(0, 0, 0, 0, 12, 0, "air"), fill(3, -3, -3, 12, -1, 3, "stone"));
        }, null, 5, false);

        // Parkour: walking toward a pit, it jumps at the edge (not before).
        reset("Parkour");
        add("Parkour pit", () -> {
            cmd(fill(3, -3, -3, 12, -1, 3, "air"));
            enable(Parkour.class);
        }, null, 5, false);
        add("Parkour walk", () -> {
            mark();
            takeoff = Double.NaN;
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("Parkour jumps at the edge", () -> {
            if (Double.isNaN(takeoff) && mc.player.getY() > startY + 0.05) {
                takeoff = mc.player.xo - bx;
            }
            return takeoff >= 2.0 && takeoff <= 3.6;
        }, 60, () -> "took off at x " + round(takeoff) + ", " + position());
        add("Parkour clear", () -> {
            disable(Parkour.class);
            keys();
            cmd(fill(3, -3, -3, 12, -1, 3, "stone"));
        }, null, 5, false);

        // Strafe: switching from forward to left in mid air turns the motion sideways at once.
        reset("Strafe");
        add("Strafe jump", () -> {
            enable(Strafe.class);
            keys(mc.options.keyUp, mc.options.keyJump);
        }, null, 4, false);
        add("Strafe turn", () -> keys(mc.options.keyLeft), null, 1, false);
        check("Strafe turns sideways in mid air", () -> {
            double dx = Math.abs(mc.player.getX() - mc.player.xo);
            double dz = Math.abs(mc.player.getZ() - mc.player.zo);
            return !mc.player.onGround() && dz > 0.05 && dz > 2.0 * dx;
        }, 5, () -> "dx " + round(mc.player.getX() - mc.player.xo) + ", dz " + round(mc.player.getZ() - mc.player.zo)
                + ", on ground " + mc.player.onGround());

        // BoatFly: lifts the boat the player rides with jump held.
        reset("BoatFly");
        add("BoatFly boat", () -> cmd("summon oak_boat " + (bx + 2.5) + " " + by + " " + (bz + 0.5)), null, 10, false);
        add("BoatFly ride", () -> cmd("ride @s mount @e[type=oak_boat,limit=1,sort=nearest]"), null, 10, false);
        add("BoatFly enable", () -> {
            mark();
            enable(BoatFly.class);
            keys(mc.options.keyJump);
        }, null, 1, false);
        check("BoatFly flies the boat up", () -> mc.player.getVehicle() != null && mc.player.getY() - startY > 3.0, 40,
                () -> "riding " + (mc.player.getVehicle() != null) + ", rise " + round(mc.player.getY() - startY));
        add("BoatFly off", () -> {
            keys();
            disable(BoatFly.class);
            cmd("ride @s dismount", "kill @e[type=oak_boat]", "kill @e[type=item]");
        }, null, 10, false);

        // VClip: "/hclip 3" moves three blocks forward, and the server keeps the new position.
        reset("VClip");
        add("VClip hclip", () -> {
            mark();
            enable(VClip.class);
            cmd("hclip 3");
        }, null, 1, false);
        check("VClip hclip moves 3 blocks forward", () -> stepTicks >= 10 && mc.player.getX() - startX > 2.5
                && Math.abs(serverPlayer().getX() - mc.player.getX()) < 0.2, 11,
                () -> "moved " + round(mc.player.getX() - startX) + ", server x " + round(serverPlayer().getX() - bx));

        // ClickTP (Basic): sneak + right-click on the floor 12 blocks ahead teleports there.
        reset("ClickTP");
        add("ClickTP aim", () -> {
            setting(ClickTP.class, "Type", "Basic");
            enable(ClickTP.class);
            mc.player.setXRot(6.0F);
            keys(mc.options.keyShift);
        }, null, 5, false);
        add("ClickTP click", () -> {
            mark();
            keys(mc.options.keyShift, mc.options.keyUse);
        }, null, 1, false);
        check("ClickTP teleports to the block looked at", () -> stepTicks >= 10 && mc.player.getX() - startX > 6.0
                && Math.abs(serverPlayer().getX() - mc.player.getX()) < 0.5, 30,
                () -> "moved " + round(mc.player.getX() - startX) + ", server x " + round(serverPlayer().getX() - bx));

        // EntitySpeed: a ridden horse goes well above its normal top speed (about 0.34 blocks per tick).
        reset("EntitySpeed");
        add("EntitySpeed horse", () -> cmd("summon horse " + (bx + 1.5) + " " + by + " " + (bz + 0.5)
                + " {Tame:1b,equipment:{saddle:{id:\"minecraft:saddle\",count:1}}}"), null, 10, false);
        add("EntitySpeed ride", () -> cmd("ride @s mount @e[type=horse,limit=1,sort=nearest]"), null, 10, false);
        add("EntitySpeed enable", () -> {
            mark();
            enable(EntitySpeed.class);
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("EntitySpeed speeds up a ridden horse", () -> {
            Entity vehicle = mc.player.getVehicle();
            return vehicle != null && (good = Math.hypot(vehicle.getX() - vehicle.xo, vehicle.getZ() - vehicle.zo) > 1.0 ? good + 1 : 0) >= 3;
        }, 40, () -> {
            Entity vehicle = mc.player.getVehicle();
            return vehicle == null ? "not riding" : "horse speed " + round(Math.hypot(vehicle.getX() - vehicle.xo, vehicle.getZ() - vehicle.zo));
        });
        add("EntitySpeed off", () -> {
            keys();
            disable(EntitySpeed.class);
            cmd("ride @s dismount", "kill @e[type=horse]", "kill @e[type=item]");
        }, null, 10, false);

        // CorrectMovement: with the server yaw 90 degrees left of the camera, forward becomes a right strafe that still
        // walks the camera's way.
        reset("CorrectMovement");
        add("CorrectMovement enable", () -> {
            heldYaw = mc.player.getYRot() - 90.0F;
            enable(CorrectMovement.class);
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("CorrectMovement keeps walking the camera way", () -> {
            Vec2 input = mc.player.input.getMoveVector();
            return input.y == 0.0F && input.x != 0.0F && mc.player.getX() - mc.player.xo > 0.1
                    && Math.abs(mc.player.getZ() - mc.player.zo) < 0.03;
        }, 40, () -> "input " + mc.player.input.getMoveVector() + ", dx " + round(mc.player.getX() - mc.player.xo)
                + ", dz " + round(mc.player.getZ() - mc.player.zo));
        add("CorrectMovement off", () -> heldYaw = Float.NaN, null, 1, false);

        // TargetStrafe (Basic): circles KillAura's target (a husk that cannot be hurt).
        reset("TargetStrafe");
        add("TargetStrafe husk", () -> cmd("summon husk " + (bx + 3.5) + " " + by + " " + (bz + 0.5) + " {NoAI:1b,PersistenceRequired:1b}",
                "effect give @e[type=husk] resistance infinite 255 true"), null, 10, false);
        add("TargetStrafe enable", () -> {
            mark();
            orbit = 0.0;
            lastAngle = Double.NaN;
            setting(KillAura.class, "Monsters", true);
            setting(TargetStrafe.class, "Only speed", false);
            setting(TargetStrafe.class, "Hold Spacebar", false);
            enable(KillAura.class);
            enable(TargetStrafe.class);
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("TargetStrafe circles the target", () -> {
            double angle = Math.toDegrees(Math.atan2(mc.player.getZ() - (bz + 0.5), mc.player.getX() - (bx + 3.5)));
            if (!Double.isNaN(lastAngle)) {
                orbit += Mth.wrapDegrees(angle - lastAngle);
            }
            lastAngle = angle;
            double distance = Math.hypot(mc.player.getX() - (bx + 3.5), mc.player.getZ() - (bz + 0.5));
            return Math.abs(orbit) > 180.0 && distance > 1.0 && distance < 3.5;
        }, 120, () -> "orbit " + round(orbit) + " degrees, distance "
                + round(Math.hypot(mc.player.getX() - (bx + 3.5), mc.player.getZ() - (bz + 0.5))) + ", KillAura target " + (KillAura.targetEntity != null || KillAura.targetData != null));
        add("TargetStrafe off", () -> {
            keys();
            disable(TargetStrafe.class);
            disable(KillAura.class);
            setting(KillAura.class, "Monsters", false);
            setting(TargetStrafe.class, "Only speed", true);
            setting(TargetStrafe.class, "Hold Spacebar", true);
            cmd("kill @e[type=husk]");
        }, null, 5, false);

        // BlockFly (Smooth): bridges across the pit too.
        reset("BlockFly Smooth");
        add("BlockFly Smooth pit", () -> {
            cmd(fill(3, -3, -3, 12, -1, 3, "air"), "item replace entity @s hotbar.0 with stone 64");
            mc.player.getInventory().setSelectedSlot(0);
            setting(BlockFly.class, "Type", "Smooth");
            enable(BlockFly.class);
        }, null, 5, false);
        add("BlockFly Smooth walk", () -> {
            mark();
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("BlockFly Smooth bridges over a pit", () -> mc.player.getX() > bx + 8.0 && mc.player.getY() > by - 0.2, 200,
                () -> position() + ", stone left " + count(Items.STONE));
        add("BlockFly Smooth clear", () -> {
            disable(BlockFly.class);
            keys();
            setting(BlockFly.class, "Type", "NCP");
            cmd("clear @s", fill(3, 0, -3, 12, 12, 3, "air"), fill(3, -3, -3, 12, -1, 3, "stone"));
        }, null, 5, false);

        // Damage checks run without resistance.
        // AntiCactus: walking into a cactus does no damage.
        reset("AntiCactus");
        add("AntiCactus cactus", () -> {
            cmd("effect clear @s", "effect give @s instant_health 1 5 true",
                    "setblock " + (bx + 2) + " " + (by - 1) + " " + bz + " sand",
                    "setblock " + (bx + 2) + " " + by + " " + bz + " cactus");
        }, null, 20, false);
        add("AntiCactus walk", () -> {
            mark();
            enable(AntiCactus.class);
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("AntiCactus takes no cactus damage", () -> stepTicks >= 40 && minHealth >= 19.9F && mc.player.getX() > bx + 1.4,
                41, () -> "min health " + minHealth + ", " + position());
        add("AntiCactus clear", () -> {
            keys();
            cmd("setblock " + (bx + 2) + " " + by + " " + bz + " air", "setblock " + (bx + 2) + " " + (by - 1) + " " + bz + " stone");
        }, null, 5, false);

        // NoFall (Vanilla, Modify then Packet): a 20-block fall does no damage.
        for (String method : new String[]{"Modify", "Packet"}) {
            reset("NoFall " + method);
            add("NoFall " + method + " heal", () -> cmd("effect clear @s", "effect give @s instant_health 1 5 true"), null, 20, false);
            add("NoFall " + method + " drop", () -> {
                mark();
                setting(NoFall.class, "Mode", "Vanilla");
                modeSetting(NoFall.class, "Method", method);
                enable(NoFall.class);
                place(0, 20, 0);
            }, null, 10, false);
            add("NoFall " + method + " land", () -> {
            }, () -> mc.player.onGround(), 80, false, null);
            check("NoFall " + method + " takes no fall damage", () -> stepTicks >= 20 && minHealth >= 19.5F, 21,
                    () -> "min health " + minHealth);
        }

        // Clutch (AutoMLG before beta 5) and NoFall's "Water Bucket" mode: a 25-block fall lands in placed water with no
        // damage.
        for (String mlg : new String[]{"Clutch water", "NoFall Water Bucket"}) {
            reset(mlg);
            add(mlg + " bucket", () -> cmd("effect clear @s", "effect give @s instant_health 1 5 true",
                    "item replace entity @s hotbar.3 with water_bucket"), null, 20, false);
            add(mlg + " drop", () -> {
                mark();
                if (mlg.equals("Clutch water")) {
                    enable(AutoMLG.class);
                } else {
                    setting(NoFall.class, "Mode", "Water Bucket");
                    enable(NoFall.class);
                }
                place(0, 25, 0);
            }, null, 10, false);
            add(mlg + " land", () -> {
            }, () -> mc.player.onGround() || mc.player.isInWater(), 100, false, null);
            check(mlg + " lands with no damage", () -> stepTicks >= 20 && minHealth >= 19.5F, 21,
                    () -> "min health " + minHealth + ", aimed " + sawPlacing + ", active " + mlgModule(mlg) + ", " + position());
            add(mlg + " clear", () -> cmd("clear @s", fill(-3, 0, -3, 3, 1, 3, "air")), null, 10, false);
        }

        // Clutch without water: each item alone in the hotbar, a 25-block fall (the ladder beside a stone pillar). Hay
        // takes a fifth of the damage (a 25-block fall does 22, so about 4.4).
        String[][] clutches = {{"powder snow", "powder_snow_bucket", "19.5"}, {"slime", "slime_block", "19.5"},
                {"hay", "hay_block", "14"}, {"cobweb", "cobweb", "19.5"}, {"wind charge", "wind_charge 4", "19.5"},
                {"ladder", "ladder 8", "19.5"}};
        for (String[] clutch : clutches) {
            String name = "Clutch " + clutch[0];
            float least = Float.parseFloat(clutch[2]);
            reset(name);
            add(name + " item", () -> {
                cmd("clear @s", "effect clear @s", "effect give @s instant_health 1 5 true",
                        "item replace entity @s hotbar.3 with " + clutch[1]);
                if (clutch[0].equals("ladder")) {
                    cmd(fill(1, 0, 0, 1, 27, 0, "stone"));
                }
            }, null, 20, false);
            add(name + " drop", () -> {
                mark();
                enable(AutoMLG.class);
                place(0, 25, 0);
            }, null, 10, false);
            add(name + " land", () -> {
            }, () -> mc.player.onGround() || mc.player.onClimbable(), 100, false, null);
            check(name + (least < 19.0F ? " takes a fifth of the damage" : " lands with no damage"),
                    () -> stepTicks >= 30 && minHealth >= least, 31, () -> "min health " + minHealth + ", " + position());
            add(name + " clear", () -> cmd("kill @e[type=minecraft:item]", "clear @s", fill(-3, 0, -3, 3, 1, 3, "air"),
                    fill(1, 0, 0, 1, 27, 0, "air")), null, 10, false);
        }

        // Clutch over the void: a one-block hole to the bottom of the world under the player, a block from the hotbar.
        reset("Clutch void block");
        add("Clutch void block hole", () -> cmd("clear @s", "item replace entity @s hotbar.3 with cobblestone 8",
                "fill " + (base.getX() + 2) + " " + mc.level.getMinY() + " " + base.getZ() + " " + (base.getX() + 2) + " "
                        + (base.getY() - 1) + " " + base.getZ() + " air"), null, 20, false);
        add("Clutch void block drop", () -> {
            enable(AutoMLG.class);
            place(2, 0, 0);
        }, null, 40, false);
        check("Clutch void block stops the fall", () -> stepTicks >= 20 && mc.player.onGround() && mc.player.getY() > base.getY() - 4.0,
                21, M2DevCheck::position);
        add("Clutch void block clear", () -> cmd("clear @s", "fill " + (base.getX() + 2) + " " + mc.level.getMinY() + " " + base.getZ()
                + " " + (base.getX() + 2) + " " + (base.getY() - 1) + " " + base.getZ() + " stone"), null, 10, false);

        // The sprint and sneak pairs turn each other off (beta 5).
        reset("Sprint pair");
        add("Sprint pair AutoSprint", () -> enable(AutoSprint.class), null, 5, false);
        add("Sprint pair ToggleSprint", () -> enable(ToggleSprint.class), null, 5, false);
        check("Sprint pair ToggleSprint turns AutoSprint off", () -> on(ToggleSprint.class) && !on(AutoSprint.class), 5, null);
        add("Sprint pair AutoSprint again", () -> enable(AutoSprint.class), null, 5, false);
        check("Sprint pair AutoSprint turns ToggleSprint off", () -> on(AutoSprint.class) && !on(ToggleSprint.class), 5, null);
        add("Sprint pair Sneak", () -> {
            disable(AutoSprint.class);
            enable(Sneak.class);
        }, null, 5, false);
        add("Sprint pair Toggle Sneak", () -> enable(ToggleSneak.class), null, 5, false);
        check("Sprint pair Toggle Sneak turns Sneak off", () -> on(ToggleSneak.class) && !on(Sneak.class), 5, null);
        add("Sprint pair Sneak again", () -> enable(Sneak.class), null, 5, false);
        check("Sprint pair Sneak turns Toggle Sneak off", () -> on(Sneak.class) && !on(ToggleSneak.class), 5, null);
        add("Sprint pair off", () -> disable(Sneak.class), null, 5, false);

        // ElytraFly, with resistance and an elytra.
        reset("ElytraFly");
        add("ElytraFly gear", () -> cmd("effect give @s resistance infinite 255 true", "item replace entity @s armor.chest with elytra"),
                null, 5, false);
        // Control: takes off, hovers with no keys, flies at "Speed" with forward held.
        add("ElytraFly Control up", () -> {
            setting(ElytraFly.class, "Mode", "Control");
            cmd(tp(0, 40, 0));
        }, null, 10, false);
        add("ElytraFly Control enable", () -> enable(ElytraFly.class), null, 1, false);
        check("ElytraFly Control takes off", () -> mc.player.isFallFlying(), 60, null);
        add("ElytraFly Control hover mark", () -> markY = mc.player.getY(), null, 10, false);
        check("ElytraFly Control hovers", () -> stepTicks >= 15 && Math.abs(mc.player.getY() - markY) < 0.3, 16,
                () -> "drift " + round(mc.player.getY() - markY));
        add("ElytraFly Control forward", () -> {
            mark();
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("ElytraFly Control flies forward", () -> (good = speed() > 1.2 ? good + 1 : 0) >= 3, 40, M2DevCheck::speeds);
        elytraLand();
        // Pitch40: holds +-40 degrees.
        add("ElytraFly Pitch40 up", () -> {
            setting(ElytraFly.class, "Mode", "Pitch40");
            cmd(tp(0, 60, 0));
        }, null, 10, false);
        add("ElytraFly Pitch40 enable", () -> enable(ElytraFly.class), null, 1, false);
        check("ElytraFly Pitch40 glides at 40 degrees", () -> mc.player.isFallFlying() && Math.abs(Math.abs(mc.player.getXRot()) - 40.0F) < 0.01F,
                60, () -> "pitch " + mc.player.getXRot());
        elytraLand();
        // Packet: the server glides, the client hovers and flies like Control.
        add("ElytraFly Packet up", () -> {
            setting(ElytraFly.class, "Mode", "Packet");
            cmd(tp(0, 40, 0));
        }, null, 10, false);
        add("ElytraFly Packet enable", () -> enable(ElytraFly.class), null, 1, false);
        add("ElytraFly Packet mark", () -> markY = mc.player.getY(), null, 5, false);
        check("ElytraFly Packet hovers with a server glide", () -> {
            ServerPlayer player = serverPlayer();
            return stepTicks >= 20 && Math.abs(mc.player.getY() - markY) < 0.5 && player != null && player.isFallFlying();
        }, 40, () -> "drift " + round(mc.player.getY() - markY) + ", server gliding " + serverPlayer().isFallFlying());
        add("ElytraFly Packet forward", () -> {
            mark();
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("ElytraFly Packet flies forward", () -> (good = speed() > 1.2 ? good + 1 : 0) >= 3, 40, M2DevCheck::speeds);
        elytraLand();
        // Sigma (upstream): auto take-off, then a fast flat glide with forward held.
        add("ElytraFly Jello up", () -> {
            setting(ElytraFly.class, "Mode", "Sigma");
            cmd(tp(0, 40, 0));
        }, null, 10, false);
        add("ElytraFly Jello enable", () -> {
            mark();
            enable(ElytraFly.class);
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("ElytraFly Jello glides fast", () -> mc.player.isFallFlying() && (good = speed() > 1.0 ? good + 1 : 0) >= 3, 80,
                M2DevCheck::speeds);
        elytraLand();
        // Bounce: from the ground, holding forward, gains speed beyond a sprint jump.
        add("ElytraFly Bounce food", () -> setFood(20), null, 10, false);
        add("ElytraFly Bounce enable", () -> {
            mark();
            setting(ElytraFly.class, "Mode", "Bounce");
            enable(ElytraFly.class);
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("ElytraFly Bounce builds speed", () -> maxSpeed > 0.7 && Math.abs(mc.player.getXRot() - 80.0F) < 0.01F, 200,
                () -> speeds() + ", pitch " + mc.player.getXRot());
        elytraLand();
        add("ElytraFly off", () -> {
            setting(ElytraFly.class, "Mode", "Sigma");
            cmd("clear @s");
        }, null, 5, false);

        // AntiVoid (TP), last: walking into a hole down to the void puts the player back on the edge.
        reset("AntiVoid");
        String hole = (bx + 3) + " " + mc.level.getMinY() + " " + (bz - 1) + " " + (bx + 5) + " " + (by - 1) + " " + (bz + 1);
        add("AntiVoid hole", () -> {
            cmd("fill " + hole + " air");
            setting(AntiVoid.class, "Mode", "TP");
            enable(AntiVoid.class);
        }, null, 5, false);
        add("AntiVoid walk", () -> {
            mark();
            keys(mc.options.keyUp);
        }, null, 1, false);
        check("AntiVoid TP catches a fall into the void", () -> minY < by - 5.0 && mc.player.getY() > by - 0.5, 120,
                () -> "lowest " + round(minY - by) + ", " + position());
        add("AntiVoid clear", () -> {
            keys();
            disable(AntiVoid.class);
            cmd("fill " + hole + " stone");
        }, null, 10, false);

        // NoFall VanillaLegit, after AntiVoid: a 20-block fall does no damage (a death respawns at the next reset).
        for (String mode : new String[]{"VanillaLegit"}) {
            reset("NoFall " + mode);
            add("NoFall " + mode + " heal", () -> cmd("effect clear @s", "effect give @s instant_health 1 5 true"), null, 20, false);
            add("NoFall " + mode + " drop", () -> {
                mark();
                setting(NoFall.class, "Mode", mode);
                enable(NoFall.class);
                place(0, 20, 0);
            }, null, 10, false);
            add("NoFall " + mode + " land", () -> {
            }, () -> mc.player.onGround() || !mc.player.isAlive(), 80, false, null);
            check("NoFall " + mode + " takes no fall damage", () -> stepTicks >= 20 && minHealth >= 19.5F, 21,
                    () -> "min health " + minHealth);
        }

        // NoFall "Cancel" stays @InDevelopment: 26.x Entity.checkFallDamage adds the move's own drop before its on-ground
        // check (1.16 checked on-ground first), so the one grounded packet Cancel sends on landing still takes the whole
        // fall; with the mark lifted, a 20-block fall did 17 damage. So: NoFall on, but its Cancel mode stays off.
        reset("NoFall Cancel");
        add("NoFall Cancel try", () -> {
            setting(NoFall.class, "Mode", "Cancel");
            Client.getInstance().getModule(NoFall.class).setEnabled(true);
        }, null, 1, false);
        check("NoFall Cancel mode stays locked (@InDevelopment: 26.x counts the landing packet's drop)",
                () -> modeOf(NoFall.class).getName().equals("Cancel") && !modeOf(NoFall.class).isEnabled(), 2,
                () -> "mode " + modeOf(NoFall.class).getName() + " on " + modeOf(NoFall.class).isEnabled());
        add("NoFall Cancel clear", () -> disable(NoFall.class), null, 1, false);

        if (ViaCompat.isPresent()) {
            planVia(bx, by, bz);
        }

        // Lets the last screenshot readback finish before the game stops.
        add("end", M2DevCheck::releaseAll, null, 40, false);
    }

    /**
     * With the real ViaFabricPlus ({@code -PwithVia}): sets its target to 1.8 in singleplayer, where the connection
     * stays native but {@link ViaCompat#targetVersion()} and ViaFabricPlus' client emulation follow the target, and
     * checks M2's 1.8 branches that need no key changes (see the Fly step). Puts the target back to native at the end
     * (ViaFabricPlus saves it).
     */
    private static void planVia(int bx, int by, int bz) {
        Minecraft mc = Minecraft.getInstance();
        reset("Via");
        add("Via target 1.8", () -> LOGGER.info("[M2TEST] Via {} accepted 1.8: {}", ViaCompat.status(),
                ViaCompat.setTargetVersion(TargetVersion.V1_8)), null, 5, false);
        check("Via reports 1.8 in singleplayer", () -> ViaCompat.targetVersion().equalTo(TargetVersion.V1_8), 5,
                () -> "target " + ViaCompat.targetVersion().name());

        add("Via ElytraFly enable", () -> enable(ElytraFly.class), null, 2, false);
        check("Via ElytraFly turns itself off before 1.9", () -> !Client.getInstance().getModule(ElytraFly.class).isEnabled(), 2, null);
        add("Via BoatFly enable", () -> enable(BoatFly.class), null, 2, false);
        check("Via BoatFly turns itself off before 1.9", () -> !Client.getInstance().getModule(BoatFly.class).isEnabled(), 2, null);

        // VanillaFly kick bypass: after 30 airborne ticks it touches the ground by packet instead of dipping 0.04.
        // No key changes from here on: with an old target ViaFabricPlus sends input packets through its Via connection,
        // which singleplayer does not have (NullPointerException in PacketWrapper.scheduleSendToServer).
        reset("Via Fly Vanilla");
        add("Via Fly Vanilla enable", () -> {
            cmd(tp(0, 5, 0));
            setting(Fly.class, "Type", "Vanilla");
            enable(Fly.class);
        }, null, 5, false);
        add("Via Fly Vanilla hover", () -> {
            markY = mc.player.getY();
            groundPackets = 0;
        }, null, 1, false);
        check("Via Fly Vanilla touches the ground by packet and keeps hovering", () -> stepTicks >= 40 && groundPackets > 0
                        && mc.getConnection() != null && !mc.player.onGround() && Math.abs(mc.player.getY() - markY) < 0.3, 41,
                () -> "ground packets " + groundPackets + ", drift " + round(mc.player.getY() - markY));
        add("Via Fly Vanilla off", () -> disable(Fly.class), null, 1, false);

        add("Via target native", () -> ViaCompat.setTargetVersion(TargetVersion.NATIVE), null, 5, false);
        check("Via back to native", () -> ViaCompat.targetVersion().isNative(), 5, () -> "target " + ViaCompat.targetVersion().name());

        // Sprint Omni on 1.21.4, strafing left along the arena: keys go down at native (see the Fly step), then the
        // target changes and the sprint is dropped. Without Omni it must not start again; with Omni it must, and last.
        reset("Via Sprint");
        add("Via Sprint place", () -> cmd(tp(-3, 0, 0)), null, 5, false);
        add("Via Sprint keys", () -> {
            mc.player.setYRot(0.0F);
            setting(AutoSprint.class, "Omni", false);
            enable(AutoSprint.class);
            keys(mc.options.keyLeft);
        }, null, 2, false);
        add("Via Sprint target 1.21.4", () -> ViaCompat.setTargetVersion(TargetVersion.V1_21_4), null, 2, false);
        add("Via Sprint drop", () -> {
            mc.player.setSprinting(false);
            good = 0;
        }, null, 1, false);
        check("Via Sprint without Omni does not sprint strafing on 1.21.4", () -> (good += mc.player.isSprinting() ? 1 : 0) == 0
                && stepTicks >= 8, 9, () -> "sprinting ticks " + good + ", target " + ViaCompat.targetVersion().name());
        add("Via Sprint Omni", () -> {
            setting(AutoSprint.class, "Omni", true);
            mc.player.setSprinting(false);
        }, null, 1, false);
        check("Via Sprint Omni starts sprinting strafing on 1.21.4", () -> mc.player.isSprinting(), 10,
                () -> "move " + round(mc.player.input.getMoveVector().x) + " " + round(mc.player.input.getMoveVector().y)
                        + ", target " + ViaCompat.targetVersion().name());
        add("Via Sprint hold", () -> {
            mark();
            good = 0;
        }, null, 1, false);
        check("Via Sprint Omni keeps sprinting on 1.21.4", () -> (good += mc.player.isSprinting() ? 0 : 1) == 0 && stepTicks >= 15,
                16, () -> "ticks not sprinting " + good + ", moved " + round(mc.player.getX() - startX));
        add("Via Sprint target native", () -> ViaCompat.setTargetVersion(TargetVersion.NATIVE), null, 2, false);
        check("Via Sprint back to native", () -> ViaCompat.targetVersion().isNative(), 5, null);
        add("Via Sprint off", () -> setting(AutoSprint.class, "Omni", false), null, 1, false);
    }

    /**
     * On the title screen, before any world: turns every M2 module on and off, each mode of a container too, the way
     * the ClickGUI can on the main menu. Nothing may throw (AntiVoid's onEnable did, as in upstream 5.1).
     */
    private static void noWorldCheck(Minecraft mc) {
        List<String> failures = new ArrayList<>();
        int toggles = 0;
        for (Module module : noWorldModules()) {
            if (module instanceof ModuleWithModuleSettings container) {
                int original = container.modeSetting.getModeIndex();
                for (int i = 0; i < container.modeSetting.getAvailableModes().size(); i++) {
                    container.modeSetting.setModeByIndex(i);
                    toggleWithoutWorld(module, module.getName() + " " + container.modeSetting.getCurrentValue(), failures);
                    toggles++;
                }
                container.modeSetting.setModeByIndex(original);
            } else {
                toggleWithoutWorld(module, module.getName(), failures);
                toggles++;
            }
        }
        record(mc, failures.isEmpty(), "No world: every M2 module and mode toggles on the title screen (" + toggles + " toggles"
                + (failures.isEmpty() ? ")" : ", threw: " + String.join("; ", failures) + ")"));
    }

    /** Every M2 module: the scenario modules without lane M1's KillAura (only there for TargetStrafe), plus InvMove. */
    private static List<Module> noWorldModules() {
        List<Module> modules = new ArrayList<>();
        for (Class<? extends Module> type : TESTED) {
            if (type != KillAura.class) {
                modules.add(Client.getInstance().getModule(type));
            }
        }
        modules.add(Client.getInstance().getModule(InvMove.class));
        return modules;
    }

    private static final int NO_WORLD_HOLD_TICKS = 20;
    private static int noWorldVariant;
    private static int noWorldVariants;
    private static final Map<ModuleWithModuleSettings, Integer> noWorldOriginalModes = new LinkedHashMap<>();
    private static final List<String> noWorldFailures = new ArrayList<>();
    /** "Owner#method Exception" of each listener exception the event bus logged while the watch was on, and its count. */
    private static final Map<String, Integer> listenerErrors = Collections.synchronizedMap(new LinkedHashMap<>());
    private static org.apache.logging.log4j.core.appender.AbstractAppender listenerWatch;

    /** Containers to mode {@code variant} (or their last), then every M2 module on, kept on while the title screen ticks. */
    private static void holdNoWorld(int variant) {
        for (Module module : noWorldModules()) {
            if (module instanceof ModuleWithModuleSettings container) {
                container.modeSetting.setModeByIndex(Math.min(variant, container.modeSetting.getAvailableModes().size() - 1));
            }
        }
        setAllNoWorld(true, "on");
    }

    private static void setAllNoWorld(boolean enabled, String what) {
        for (Module module : noWorldModules()) {
            try {
                module.setEnabled(enabled);
            } catch (Throwable throwable) {
                noWorldFailures.add(module.getName() + " " + what + " " + throwable.getClass().getSimpleName());
                LOGGER.error("[M2TEST] {} {} threw with no world", module.getName(), what, throwable);
            }
        }
    }

    private static void finishNoWorld(Minecraft mc) {
        watchListenerErrors(false);
        noWorldOriginalModes.forEach((container, index) -> container.modeSetting.setModeByIndex(index));
        List<String> ours = new ArrayList<>();
        List<String> others = new ArrayList<>();
        boolean controlSeen = false;
        synchronized (listenerErrors) {
            for (Map.Entry<String, Integer> entry : listenerErrors.entrySet()) {
                if (entry.getKey().startsWith(WatchControl.class.getName() + "#")) {
                    controlSeen = true;
                } else {
                    (isM2Listener(entry.getKey()) ? ours : others).add(entry.getKey() + " x" + entry.getValue());
                }
            }
        }
        if (!controlSeen) {
            ours.add("listener watch control not seen (the check is blind)");
        }
        if (!others.isEmpty()) {
            LOGGER.info("[M2TEST] INFO No world: other lanes' listeners threw on the title screen: {}", String.join("; ", others));
        }
        List<String> failures = new ArrayList<>(noWorldFailures);
        failures.addAll(ours);
        record(mc, failures.isEmpty(), "No world: every M2 module and mode stays on " + NO_WORLD_HOLD_TICKS
                + " title-screen ticks (" + noWorldVariants + " mode passes, " + noWorldModules().size() + " modules"
                + (failures.isEmpty() ? ", 0 listener errors; watch control seen)" : ", threw: " + String.join("; ", failures) + ")"));
    }

    /** A listener of an M2 module or of one of its mode modules, by its owner class name. */
    private static boolean isM2Listener(String what) {
        String owner = what.substring(0, Math.max(0, what.indexOf('#')));
        for (Module module : noWorldModules()) {
            List<Module> owners = new ArrayList<>(List.of(module));
            if (module instanceof ModuleWithModuleSettings container) {
                owners.addAll(Arrays.asList(container.moduleArray));
            }
            for (Module candidate : owners) {
                String name = candidate.getClass().getName();
                if (owner.equals(name) || owner.startsWith(name + "$")) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Fired only by the no-world check's control. */
    public static final class WatchControlEvent extends team.sdhq.eventBus.Event {
    }

    /** Throws from a listener once, so the no-world check proves it sees what the event bus logs and swallows. */
    public static final class WatchControl {
        @EventTarget
        public void onControl(WatchControlEvent event) {
            throw new IllegalStateException("M2 no-world check: listener-watch control (expected)");
        }
    }

    /** Counts the event bus's "Exception from listener" errors (it logs and swallows them) while on. */
    private static void watchListenerErrors(boolean on) {
        org.apache.logging.log4j.core.LoggerContext context =
                (org.apache.logging.log4j.core.LoggerContext) org.apache.logging.log4j.LogManager.getContext(false);
        org.apache.logging.log4j.core.config.LoggerConfig root = context.getConfiguration().getRootLogger();
        if (on) {
            listenerWatch = new org.apache.logging.log4j.core.appender.AbstractAppender("M2NoWorldWatch", null, null, true,
                    org.apache.logging.log4j.core.config.Property.EMPTY_ARRAY) {
                @Override
                public void append(org.apache.logging.log4j.core.LogEvent event) {
                    String message = event.getMessage().getFormattedMessage();
                    if (message.startsWith("Exception from listener: ")) {
                        Throwable thrown = event.getThrown();
                        String what = message.substring("Exception from listener: ".length())
                                + (thrown == null ? "" : " " + thrown.getClass().getSimpleName());
                        listenerErrors.merge(what, 1, Integer::sum);
                    }
                }
            };
            listenerWatch.start();
            root.addAppender(listenerWatch, org.apache.logging.log4j.Level.ERROR, null);
        } else if (listenerWatch != null) {
            root.removeAppender(listenerWatch.getName());
            listenerWatch.stop();
            listenerWatch = null;
        }
        context.updateLoggers();
    }

    private static void toggleWithoutWorld(Module module, String name, List<String> failures) {
        try {
            module.setEnabled(true);
            module.setEnabled(false);
        } catch (Throwable throwable) {
            failures.add(name + " " + throwable.getClass().getSimpleName());
            LOGGER.error("[M2TEST] {} threw with no world", name, throwable);
            try {
                module.setEnabled(false);
            } catch (Throwable ignored) {
                // Already reported.
            }
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Helpers

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
        add(name, action, until, ticks, report, null);
    }

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report,
                            @Nullable Supplier<String> detail) {
        if (ONLY != null && !name.equals("setup") && !name.equals("end") && ONLY.stream().noneMatch(name::startsWith)) {
            return;
        }

        steps.add(new Stage(name, action, until, ticks, report, detail));
    }

    /** A reported check with no action of its own. */
    private static void check(String name, BooleanSupplier until, int ticks, @Nullable Supplier<String> detail) {
        add(name, () -> {
        }, until, ticks, true, detail);
    }

    /** Releases the keys, turns every tested module off, and puts the player back at the arena start facing east. */
    private static void reset(String scenario) {
        add(scenario + " reset", () -> {
            Minecraft mc = Minecraft.getInstance();
            if (!mc.player.isAlive()) {
                LOGGER.warn("[M2TEST] respawning before {}", scenario);
                mc.player.respawn();
                mc.gui.setScreen(null);
            }

            releaseAll();
            place(0, 0, 0);
        }, M2DevCheck::settled, 60, false, M2DevCheck::position);
    }

    /**
     * Teleports to the block centre at {@code base + (dx, dy, dz)}, facing -90/0, with no velocity and no fall distance.
     * Runs on the integrated server with absolute (non-relative) values, so the client takes a zero velocity too.
     */
    private static void place(int dx, int dy, int dz) {
        Minecraft mc = Minecraft.getInstance();
        double x = base.getX() + dx + 0.5;
        double y = base.getY() + dy;
        double z = base.getZ() + dz + 0.5;
        mc.player.setDeltaMovement(Vec3.ZERO);
        mc.player.resetFallDistance();
        mc.player.setYRot(-90.0F);
        mc.player.setXRot(0.0F);
        IntegratedServer server = mc.getSingleplayerServer();
        java.util.UUID id = mc.player.getUUID();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                player.resetFallDistance();
                player.teleportTo(player.level(), x, y, z, Set.of(), -90.0F, 0.0F, true);
            }
        });
    }

    /** At the reset spot, on the ground, still, for at least 5 ticks. */
    private static boolean settled() {
        LocalPlayer player = Minecraft.getInstance().player;
        Vec3 motion = player.getDeltaMovement();
        return stepTicks >= 5 && player.onGround() && Math.abs(player.getX() - (base.getX() + 0.5)) < 1.0E-3
                && Math.abs(player.getZ() - (base.getZ() + 0.5)) < 1.0E-3 && Math.abs(player.getY() - base.getY()) < 1.0E-3
                && Math.abs(motion.x) < 1.0E-3 && Math.abs(motion.z) < 1.0E-3 && player.fallDistance == 0.0;
    }

    private static Module modeOf(Class<? extends ModuleWithModuleSettings> type) {
        return ((ModuleWithModuleSettings) Client.getInstance().getModule(type)).getModWithTypeSetToName();
    }

    private static void releaseAll() {
        keys();
        for (Class<? extends Module> type : TESTED) {
            disable(type);
        }
    }

    /** After an ElytraFly scenario: turn it off and drop back onto the arena. */
    private static void elytraLand() {
        add("ElytraFly land", () -> {
            keys();
            disable(ElytraFly.class);
            Minecraft.getInstance().player.setXRot(0.0F);
            cmd(tp(0, 0, 0));
        }, null, 20, false);
    }

    /** Holds exactly the given movement keys; every other movement key is released. */
    private static void keys(KeyMapping... held) {
        Minecraft mc = Minecraft.getInstance();
        KeyMapping[] all = {mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight,
                mc.options.keyJump, mc.options.keyShift, mc.options.keySprint, mc.options.keyUse};
        for (KeyMapping key : all) {
            boolean down = false;
            for (KeyMapping wanted : held) {
                down |= wanted == key;
            }
            key.setDown(down);
        }
    }

    /** Starts a measurement at the current position. */
    private static void mark() {
        LocalPlayer player = Minecraft.getInstance().player;
        startX = player.getX();
        startY = player.getY();
        startZ = player.getZ();
        maxY = startY;
        minY = startY;
        maxX = startX;
        snapbacks = 0;
        sawPlacing = false;
        maxSpeed = 0.0;
        minHealth = player.getHealth();
        good = 0;
    }

    private static String mlgModule(String scenario) {
        Module module = scenario.equals("Clutch water") ? Client.getInstance().getModule(AutoMLG.class)
                : ((ModuleWithModuleSettings) Client.getInstance().getModule(NoFall.class)).getModWithTypeSetToName();
        return module.getName() + (module.isEnabled() ? " on" : " off");
    }

    private static int count(Item item) {
        var inventory = Minecraft.getInstance().player.getInventory();
        int count = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(item)) {
                count += stack.getCount();
            }
        }

        return count;
    }

    private static double speed() {
        LocalPlayer player = Minecraft.getInstance().player;
        return Math.hypot(player.getX() - player.xo, player.getZ() - player.zo);
    }

    private static double horizontalDistance() {
        LocalPlayer player = Minecraft.getInstance().player;
        return Math.hypot(player.getX() - startX, player.getZ() - startZ);
    }

    private static String moved() {
        return "moved " + round(horizontalDistance());
    }

    private static String speeds() {
        return "speed " + round(speed()) + ", max " + round(maxSpeed) + ", rise " + round(maxY - startY);
    }

    private static String position() {
        LocalPlayer player = Minecraft.getInstance().player;
        return "at " + round(player.getX() - base.getX()) + " " + round(player.getY() - base.getY()) + " "
                + round(player.getZ() - base.getZ());
    }

    private static String serverGap() {
        ServerPlayer player = serverPlayer();
        LocalPlayer local = Minecraft.getInstance().player;
        return "client moved " + round(horizontalDistance()) + ", server behind by "
                + round(Math.hypot(player.getX() - local.getX(), player.getZ() - local.getZ()));
    }

    private static String round(double value) {
        return String.format("%.3f", value);
    }

    private static String tp(int dx, int dy, int dz) {
        return "tp @s " + (base.getX() + dx + 0.5) + " " + (base.getY() + dy) + " " + (base.getZ() + dz + 0.5) + " -90 0";
    }

    private static String fill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
        return "fill " + (base.getX() + x1) + " " + (base.getY() + y1) + " " + (base.getZ() + z1) + " "
                + (base.getX() + x2) + " " + (base.getY() + y2) + " " + (base.getZ() + z2) + " " + block;
    }

    private static void cmd(String... commands) {
        LocalPlayer player = Minecraft.getInstance().player;
        for (String command : commands) {
            player.connection.sendCommand(command);
        }
    }

    private static void enable(Class<? extends Module> type) {
        Module module = Client.getInstance().getModule(type);
        module.setEnabled(true);
        if (!module.isEnabled()) {
            LOGGER.warn("[M2TEST] {} could not be enabled (still @InDevelopment?)", module.getName());
        }
        if (module instanceof ModuleWithModuleSettings container && !container.getModWithTypeSetToName().isEnabled()) {
            LOGGER.warn("[M2TEST] {} mode {} could not be enabled (still @InDevelopment?)", module.getName(),
                    container.getModWithTypeSetToName().getName());
        }
    }

    private static boolean on(Class<? extends Module> type) {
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

    /** A setting of the container's active mode. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void modeSetting(Class<? extends Module> type, String name, Object value) {
        ModuleWithModuleSettings container = (ModuleWithModuleSettings) Client.getInstance().getModule(type);
        Setting setting = container.getModWithTypeSetToName().getSettingMap().get(name);
        setting.setCurrentValue(value);
    }

    private static @Nullable ServerPlayer serverPlayer() {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        return server == null || mc.player == null ? null : server.getPlayerList().getPlayer(mc.player.getUUID());
    }

    /** Sets the food level on the integrated server; the client learns it from the next health packet. */
    private static void setFood(int food) {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerPlayer player = serverPlayer();
            if (player != null) {
                player.getFoodData().setFoodLevel(food);
                player.getFoodData().setSaturation(0.0F);
            }
        });
    }

    private static void record(Minecraft mc, boolean pass, String what) {
        String line = (pass ? "PASS " : "FAIL ") + what;
        results.add(line);
        LOGGER.info("[M2TEST] {}", line);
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
            LOGGER.error("[M2TEST] could not save {}", file, e);
        }
    }

    private static void finish(Minecraft mc) {
        phase = Phase2.DONE;
        keys();
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        String summary = "M2 in-game check: " + passed + "/" + results.size() + " passed";
        LOGGER.info("[M2TEST] {}", summary);
        if (OUT_DIR != null) {
            try {
                List<String> lines = new ArrayList<>(results);
                lines.add(summary);
                Files.createDirectories(new File(OUT_DIR).toPath());
                Files.write(new File(OUT_DIR, "m2-test-results.txt").toPath(), lines);
            } catch (IOException e) {
                LOGGER.error("[M2TEST] could not write results", e);
            }
        }

        mc.stop();
    }
}
