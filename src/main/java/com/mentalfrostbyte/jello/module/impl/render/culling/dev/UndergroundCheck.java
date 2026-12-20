package com.mentalfrostbyte.jello.module.impl.render.culling.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.ai.exec.MoveKeys;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.render.EntityCulling;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.visuals.CameraController;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Options;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Development only (TODO(release-remove)): checks what Freecam and XRay draw underground. Inert unless
 * {@code SIGMA_B5X_TEST} is {@code under} (Freecam, then XRay), {@code hands} (only Freecam flown by hand) or
 * {@code underfps} (what drawing every section costs).
 * <p>Makes a normal world from a fixed seed, puts the Freecam camera at fixed spots (above ground, inside stone, inside
 * deepslate, in a cave) and compares each view with the same view with the game's own occlusion switch
 * ({@code Minecraft.smartCull}) off, which draws every section. A step ends when its result is there (chunks built and
 * steady), not after a fixed time. Results go to the log ({@code [UNDER]}) and {@code SIGMA_B5X_TEST_OUT}.
 */
public final class UndergroundCheck {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Under");
    private static final String TEST = String.valueOf(System.getenv("SIGMA_B5X_TEST"));
    private static final boolean ENABLED = TEST.equals("under") || TEST.equals("hands") || TEST.equals("underfps");
    private static final String OUT_DIR = System.getenv().getOrDefault("SIGMA_B5X_TEST_OUT", "jello-dev/under");
    private static final long SEED = 4242L;
    private static final long TIMEOUT_MS = 90_000L;

    private record Step(String name, Runnable action, BooleanSupplier done) {
    }

    private record Spot(String name, Vec3 at, float yaw, float pitch) {
    }

    private static boolean started;
    private static boolean planned;
    private static boolean finished;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static Step current;
    private static long stepStart;
    private static final List<String> results = new ArrayList<>();
    private static final Map<String, int[]> shots = new HashMap<>();
    /** Where the camera was in each shot. */
    private static final Map<String, Spot> seenFrom = new HashMap<>();
    private static int pendingShots;
    /** The check holds the keys and the mouse: see {@link #window}. */
    private static boolean handsOn;

    private static int steadyTicks;
    private static int lastSections = -1;
    /** A flight in progress: the camera goes down {@link #flightStep} blocks a tick. */
    private static double flightY = Double.NaN;

    private static boolean recording;
    private static final long[] frames = new long[1 << 16];
    private static int frameCount;

    private UndergroundCheck() {
    }

    /** {@code Minecraft.runTick} HEAD. */
    public static void frame() {
        if (recording && frameCount < frames.length) {
            frames[frameCount++] = System.nanoTime();
        }
    }

    /** {@code Minecraft.tick} TAIL. */
    public static void tick(Minecraft mc) {
        if (!ENABLED || finished || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }
        try {
            if (!started) {
                start(mc);
                return;
            }
            if (mc.player == null || mc.level == null) {
                return;
            }
            if (mc.gui.screen() instanceof PauseScreen) {
                mc.gui.setScreen(null);
            }
            if (handsOn) {
                window(mc, true);
            } else if (mc.mouseHandler.isMouseGrabbed()) {
                mc.mouseHandler.releaseMouse();
            }
            if (mc.gui.screen() != null) {
                return;
            }
            int sections = mc.levelExtractor.countRenderedSections();
            steadyTicks = mc.levelRenderer.hasRenderedAllSections() && sections == lastSections ? steadyTicks + 1 : 0;
            lastSections = sections;
            if (!planned) {
                planned = true;
                plan(mc);
            }
            if (current != null) {
                boolean late = System.currentTimeMillis() - stepStart > TIMEOUT_MS;
                if (!late && !current.done().getAsBoolean()) {
                    return;
                }
                if (late) {
                    note("TIMEOUT " + current.name());
                }
            }
            current = steps.poll();
            if (current == null) {
                finish(mc);
                return;
            }
            stepStart = System.currentTimeMillis();
            steadyTicks = 0;
            current.action().run();
        } catch (Throwable throwable) {
            LOGGER.error("[UNDER] harness error", throwable);
            finish(mc);
        }
    }

    private static void start(Minecraft mc) {
        if (mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }
        started = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.framerateLimit().set(260);
        mc.options.enableVsync().set(false);
        mc.options.renderDistance().set(10);
        mc.options.cloudStatus().set(CloudStatus.OFF);
        mc.options.chunkSectionFadeInTime().set(0.0);
        mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.JELLO);
        }
        LevelSettings settings = new LevelSettings("B5X under", GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder;
        try {
            folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "B5X under", "");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions(SEED, false, false),
                WorldPresets::createNormalWorldDimensions, new TitleScreen());
    }

    private static void plan(Minecraft mc) {
        add("prepare", () -> {
            command(mc, "time set 6000", "weather clear", "gamerule spawn_mobs false", "gamerule advance_time false",
                    "gamerule random_tick_speed 0", "tp @p 0.5 120 0.5 -90 0", "gamemode spectator @p", "kill @e[type=!player]");
            if (!mc.gui.hud.isHidden()) {
                mc.gui.hud.toggle();
            }
            on(mc, "Fullbright", true);
        }, () -> loaded(mc) && steadyTicks >= 40);
        // Not a spectator: the game itself stops occlusion for a spectator inside a solid block.
        add("stand", () -> command(mc, "gamemode creative @p", "setblock 0 118 0 barrier", "tp @p 0.5 119 0.5 -90 0"),
                () -> !mc.player.isSpectator() && Math.abs(mc.player.getY() - 119.0) < 1.5 && steadyTicks >= 20);
        add("spots", () -> {
            Vec3 stone = find(mc, 30, pos -> solidAround(mc, pos));
            Vec3 deep = find(mc, -45, pos -> solidAround(mc, pos));
            Vec3 cave = find(mc, -20, pos -> openAround(mc, pos));
            // A walled-in room in front of the deep spot, with cows and chests: they show through the stone there.
            int rx = (int) Math.floor(deep.x) + 14;
            int ry = (int) Math.floor(deep.y);
            int rz = (int) Math.floor(deep.z);
            command(mc, String.format(Locale.ROOT, "fill %d %d %d %d %d %d deepslate", rx - 1, ry - 3, rz - 5, rx + 5, ry + 3, rz + 5),
                    String.format(Locale.ROOT, "fill %d %d %d %d %d %d air", rx, ry - 2, rz - 4, rx + 4, ry + 2, rz + 4),
                    String.format(Locale.ROOT, "fill %d %d %d %d %d %d chest", rx + 4, ry - 2, rz - 2, rx + 4, ry - 2, rz + 2));
            for (int i = 0; i < 5; i++) {
                command(mc, String.format(Locale.ROOT,
                        "summon cow %.1f %d %.1f {NoAI:1b,Silent:1b,PersistenceRequired:1b,Rotation:[90f,0f]}", rx + 1.5, ry - 2, rz - 3 + i * 1.5));
            }
            Spot above = new Spot("above", new Vec3(4.5, 100.0, 4.5), -90.0F, 30.0F); // clear of the barrier's column
            Spot inStone = new Spot("stone", stone, -90.0F, 10.0F);
            Spot inDeep = new Spot("deepslate", deep, -90.0F, 5.0F);
            Spot inCave = new Spot("cave", cave, -90.0F, 0.0F);
            // Past the loaded chunks, looking back: the ground there isn't known.
            Spot outside = new Spot("outside", new Vec3(216.5, 30.5, 8.5), 90.0F, 0.0F);
            for (Spot spot : List.of(above, inStone, inDeep, inCave, outside)) {
                BlockPos at = BlockPos.containing(spot.at());
                note(String.format(Locale.ROOT, "spot %s: %.1f %.1f %.1f in %s, ground at %d", spot.name(), spot.at().x, spot.at().y, spot.at().z,
                        mc.level.getBlockState(at).getBlock().getDescriptionId(),
                        mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ())));
            }
            if (TEST.equals("under")) {
                planFreecam(mc, above, inStone, inDeep, inCave, outside);
                planHands(mc);
                planXRay(mc, above, inStone, inDeep, inCave);
            } else if (TEST.equals("hands")) {
                planHands(mc);
            } else {
                planFps(mc, above, inStone, inDeep);
            }
        }, () -> steadyTicks >= 20);
    }

    // ---- Freecam -------------------------------------------------------------------------------------------------------

    private static void planFreecam(Minecraft mc, Spot... spots) {
        // Compare sections, not mobs: the mobs are counted on their own below.
        add("freecam on", () -> {
            on(mc, "EntityCulling", false);
            on(mc, "Freecam", true);
        }, () -> VisualsHooks.camera != null);
        for (Spot spot : spots) {
            go(mc, spot);
            shot(mc, spot.name());
            truth(mc, true);
            shot(mc, spot.name() + "-all");
            compare(spot.name(), spot.name() + "-all");
            truth(mc, false);
        }

        Spot deep = spots[2];
        go(mc, deep);
        add("culling on", () -> on(mc, "EntityCulling", true), () -> steadyTicks >= 60);
        shot(mc, "mobs-culling-on");
        add("count mobs", () -> note("deepslate, EntityCulling on: hides " + EntityCulling.lastHiddenEntities + " mobs and "
                + EntityCulling.lastHiddenBlockEntities + " chests"), () -> true);
        add("culling off", () -> on(mc, "EntityCulling", false), () -> steadyTicks >= 20);

        // Fly down from above ground at the default speed, into sections nobody has seen yet.
        Spot top = new Spot("flight", new Vec3(spots[1].at().x, 90.0, spots[1].at().z), -90.0F, 15.0F);
        go(mc, top);
        add("forget chunks", () -> mc.levelExtractor.allChanged(), () -> steadyTicks >= 20);
        int[] stops = {50, 30, 10, -10, -30, -50};
        add("fly down", () -> flightY = 90.0, () -> {
            flightY -= 2.0;
            place(new Vec3(top.at().x, flightY, top.at().z), top.yaw(), top.pitch());
            return flightY <= 50.0;
        });
        for (int stop : stops) {
            String name = "flight" + stop;
            add("shoot " + name, () -> shoot(mc, name), () -> {
                flightY -= 2.0;
                place(new Vec3(top.at().x, flightY, top.at().z), top.yaw(), top.pitch());
                return flightY <= stop - 20.0;
            });
        }
        for (int stop : stops) {
            // From exactly where the moving camera was in that shot.
            add("go flight" + stop, () -> place(seenFrom.get("flight" + stop).at(), top.yaw(), top.pitch()), () -> steadyTicks >= 20);
            truth(mc, true);
            shot(mc, "flight" + stop + "-all");
            compare("flight" + stop, "flight" + stop + "-all");
            truth(mc, false);
        }

        orders(mc, deep);
        add("freecam off", () -> on(mc, "Freecam", false), () -> VisualsHooks.camera == null && steadyTicks >= 20);
        add("after", () -> note("all off: game smartCull " + mc.smartCull + ", camera smartCull " + cameraCull(mc)), () -> true);
    }

    /** XRay and Freecam together, turned on and off in both orders: what the camera's occlusion is after each change. */
    private static void orders(Minecraft mc, Spot deep) {
        go(mc, deep);
        String[][] changes = {
                {"XRay", "on"}, {"XRay", "off"}, {"XRay", "on"}, {"Freecam", "off"}, {"XRay", "off"},
                {"XRay", "on"}, {"Freecam", "on"}, {"XRay", "off"}, {"Freecam", "off"}, {"Freecam", "on"}};
        for (String[] change : changes) {
            add(change[0] + " " + change[1], () -> {
                on(mc, change[0], change[1].equals("on"));
                if (VisualsHooks.camera != null && !VisualsHooks.camera.isReturning()) {
                    place(deep.at(), deep.yaw(), deep.pitch());
                }
            }, () -> steadyTicks >= 10);
            add("state", () -> note("order: " + change[0] + " " + change[1] + " -> Freecam " + isOn("Freecam") + ", XRay " + isOn("XRay")
                    + ", sections drawn behind walls: " + !cameraCull(mc) + " (game smartCull " + mc.smartCull + ")"), () -> true);
        }
        go(mc, deep);
        shot(mc, "deepslate-again");
        compare("deepslate-again", "deepslate-all");
    }

    // ---- Freecam by hand -----------------------------------------------------------------------------------------------

    /** What a leg should do: blocks forward, right and up as the camera looks, and degrees turned. */
    private record Leg(double forward, double right, double up, double yaw, double pitch) {
    }

    /** Freecam alone (no Jello AI job), flown with real key and mouse events, above ground and underground. */
    private static void planHands(Minecraft mc) {
        Options o = mc.options;
        // Freecam starts in the player's head, which must not show: the same picture as just before.
        shot(mc, "eyes");
        for (CameraType type : List.of(CameraType.THIRD_PERSON_BACK, CameraType.FIRST_PERSON)) {
            String name = type == CameraType.FIRST_PERSON ? "hand-start" : "hand-start-third";
            add("hands on", () -> {
                handsOn = true;
                window(mc, true);
                o.setCameraType(type);
                on(mc, "Freecam", true);
            }, () -> VisualsHooks.camera != null && steadyTicks >= 20);
            shot(mc, name);
            compare(name, "eyes");
            add("hand", () -> note(name + ": first-person hand " + (mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.isFirstPerson
                    ? "drawn: WRONG" : "not drawn: ok")), () -> true);
            if (type != CameraType.FIRST_PERSON) {
                add("freecam off", () -> on(mc, "Freecam", false), () -> VisualsHooks.camera == null);
            }
        }
        leg(mc, "a step back", 1, 0, 0, null, new Leg(-2, 0, 0, 0, 0), o.keyDown);
        shot(mc, "hand-behind");
        compare("hand-behind", "eyes");
        leg(mc, "a step forward", 1, 0, 0, null, new Leg(2, 0, 0, 0, 0), o.keyUp);
        shot(mc, "hand-in-head-again");
        compare("hand-in-head-again", "eyes");
        // Speed 4 is 2 blocks a tick; at the default sensitivity a pixel of mouse is 0.15 degrees.
        leg(mc, "above, forward", 10, 0, 0, null, new Leg(20, 0, 0, 0, 0), o.keyUp);
        leg(mc, "above, back", 10, 0, 0, null, new Leg(-20, 0, 0, 0, 0), o.keyDown);
        leg(mc, "above, left", 10, 0, 0, null, new Leg(0, -20, 0, 0, 0), o.keyLeft);
        leg(mc, "above, right", 10, 0, 0, null, new Leg(0, 20, 0, 0, 0), o.keyRight);
        leg(mc, "above, up", 5, 0, 0, null, new Leg(0, 0, 10, 0, 0), o.keyJump);
        leg(mc, "above, down", 5, 0, 0, null, new Leg(0, 0, -10, 0, 0), o.keyShift);
        leg(mc, "above, forward and right", 10, 0, 0, null, new Leg(20 * Math.sqrt(0.5), 20 * Math.sqrt(0.5), 0, 0, 0), o.keyUp, o.keyRight);
        leg(mc, "above, mouse right and down", 10, 30, 10, "hand-above-turned", new Leg(0, 0, 0, 45, 15));
        leg(mc, "above, forward while turning", 10, -20, 0, "hand-above-flying", null, o.keyUp);
        leg(mc, "down into the ground", 50, 0, 0, "hand-down", new Leg(0, 0, -100, 0, 0), o.keyShift);
        leg(mc, "underground, forward", 10, 0, 0, "hand-under-flying", new Leg(20, 0, 0, 0, 0), o.keyUp);
        leg(mc, "underground, mouse left and up", 10, -60, -10, "hand-under-turned", new Leg(0, 0, 0, -90, -15));
        leg(mc, "underground, forward while turning", 10, 30, 0, "hand-under-both", null, o.keyUp);
        leg(mc, "underground, up", 5, 0, 0, null, new Leg(0, 0, 10, 0, 0), o.keyJump);
        for (String name : List.of("hand-above-turned", "hand-above-flying", "hand-down", "hand-under-flying", "hand-under-turned", "hand-under-both")) {
            add("go " + name, () -> place(seenFrom.get(name).at(), seenFrom.get(name).yaw(), seenFrom.get(name).pitch()), () -> steadyTicks >= 20);
            truth(mc, true);
            shot(mc, name + "-all");
            compare(name, name + "-all");
            truth(mc, false);
        }
        add("freecam off", () -> on(mc, "Freecam", false), () -> VisualsHooks.camera == null);
        int[] ticks = new int[1];
        add("keys back", () -> press(mc, o.keyUp, 1), () -> ++ticks[0] >= 2);
        add("keys back to the player", () -> {
            boolean walks = mc.player.input.keyPresses.forward();
            note("hand: Freecam off, forward held: the player " + (walks ? "walks: ok" : "does not walk: WRONG"));
            press(mc, o.keyUp, 0);
            handsOn = false;
            window(mc, false);
        }, () -> steadyTicks >= 20);
    }

    /** Holds keys and moves the mouse for some ticks, lets go, waits for the camera to stop, and checks what it did. */
    private static void leg(Minecraft mc, String name, int ticks, double mouseX, double mouseY, @Nullable String shot, @Nullable Leg expected,
                            KeyMapping... keys) {
        int[] left = {ticks};
        Vec3[] from = new Vec3[2];
        float[] look = new float[4];
        String[] during = new String[1];
        add(name, () -> {
            CameraController camera = VisualsHooks.camera;
            from[0] = camera.position(1.0F);
            from[1] = mc.player.position();
            look[0] = camera.yaw();
            look[1] = camera.pitch();
            look[2] = mc.player.getYRot();
            look[3] = mc.player.getXRot();
            for (KeyMapping key : keys) {
                press(mc, key, 1);
            }
        }, () -> {
            if (mouseX != 0 || mouseY != 0) {
                mc.mouseHandler.onMove(mc.getWindow().handle(), 0, 0, mouseX, mouseY);
            }
            if (--left[0] > 0) {
                return false;
            }
            if (shot != null) {
                shoot(mc, shot);
            }
            during[0] = MoveKeys.share() + (mc.player.input.keyPresses.equals(Input.EMPTY) ? "" : ", but the player gets " + mc.player.input.keyPresses);
            return true;
        });
        int[] waited = new int[1];
        add(name + ", let go", () -> {
            for (KeyMapping key : keys) {
                press(mc, key, 0);
            }
        }, () -> ++waited[0] >= 4 && VisualsHooks.camera.velocity() == 0.0 && pendingShots == 0);
        add(name + ", check", () -> {
            CameraController camera = VisualsHooks.camera;
            Vec3 moved = camera.position(1.0F).subtract(from[0]);
            double yaw = Math.toRadians(camera.yaw());
            Leg did = new Leg(-Math.sin(yaw) * moved.x + Math.cos(yaw) * moved.z, -Math.cos(yaw) * moved.x - Math.sin(yaw) * moved.z, moved.y,
                    camera.yaw() - look[0], camera.pitch() - look[1]);
            boolean still = mc.player.position().distanceTo(from[1]) < 0.01 && mc.player.getYRot() == look[2] && mc.player.getXRot() == look[3];
            boolean right = still && during[0].equals("CAMERA") && (expected == null ? moved.length() > 10.0
                    : near(did.forward, expected.forward) && near(did.right, expected.right) && near(did.up, expected.up)
                    && near(did.yaw, expected.yaw) && near(did.pitch, expected.pitch));
            note(String.format(Locale.ROOT, "hand: %s: forward %.1f, right %.1f, up %.1f, turned %.1f and %.1f; player %s; keys to %s; y %.0f: %s",
                    name, did.forward, did.right, did.up, did.yaw, did.pitch, still ? "still" : "MOVED", during[0], camera.position(1.0F).y, right ? "ok" : "WRONG"));
        }, () -> true);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 0.5;
    }

    /** A key event as the window sends it. */
    private static void press(Minecraft mc, KeyMapping key, int action) {
        mc.keyboardHandler.keyPress(mc.getWindow().handle(), action, new KeyEvent(InputConstants.getKey(key.saveString()).getValue(), 0, 0, false));
    }

    /** The game takes its window as focused and the mouse as held, without taking the computer's real cursor. */
    private static void window(Minecraft mc, boolean held) {
        try {
            set(Window.class, mc.getWindow(), "focused", held);
            set(MouseHandler.class, mc.mouseHandler, "mouseGrabbed", held);
            set(MouseHandler.class, mc.mouseHandler, "ignoreFirstMove", false);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void set(Class<?> type, Object target, String name, boolean value) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.setBoolean(target, value);
    }

    // ---- XRay ----------------------------------------------------------------------------------------------------------

    private static void planXRay(Minecraft mc, Spot... spots) {
        add("freecam on", () -> {
            on(mc, "EntityCulling", true);
            on(mc, "Freecam", true);
        }, () -> VisualsHooks.camera != null);
        for (Spot spot : spots) {
            go(mc, spot);
            shot(mc, spot.name() + "-normal");
            add("xray on", () -> on(mc, "XRay", true), () -> steadyTicks >= 20);
            shot(mc, spot.name() + "-xray");
            add("count mobs", () -> note(spot.name() + " XRay, EntityCulling on: hides " + EntityCulling.lastHiddenEntities + " mobs and "
                    + EntityCulling.lastHiddenBlockEntities + " chests"), () -> true);
            add("xray off", () -> on(mc, "XRay", false), () -> steadyTicks >= 20);
            shot(mc, spot.name() + "-after");
            compare(spot.name() + "-after", spot.name() + "-normal");
        }
    }

    // ---- Cost ----------------------------------------------------------------------------------------------------------

    private static void planFps(Minecraft mc, Spot... spots) {
        add("freecam on", () -> on(mc, "Freecam", true), () -> VisualsHooks.camera != null);
        for (Spot spot : spots) {
            go(mc, spot);
            for (int round = 0; round < 6; round++) {
                boolean all = round % 2 == 1;
                truth(mc, all);
                long[] until = new long[1];
                add("time", () -> {
                    frameCount = 0;
                    recording = true;
                    until[0] = System.currentTimeMillis() + 4000L;
                }, () -> System.currentTimeMillis() >= until[0]);
                add("report", () -> {
                    recording = false;
                    double[] ms = new double[Math.max(0, frameCount - 1)];
                    for (int i = 1; i < frameCount; i++) {
                        ms[i - 1] = (frames[i] - frames[i - 1]) / 1.0E6;
                    }
                    Arrays.sort(ms);
                    note(String.format(Locale.ROOT, "fps %s, every section %s: %.0f fps, p50 %.2f ms, %d sections", spot.name(), all,
                            (frameCount - 1) / ((frames[frameCount - 1] - frames[0]) / 1.0E9), ms[ms.length / 2], lastSections));
                }, () -> true);
            }
            truth(mc, false);
        }
    }

    // ---- Steps ---------------------------------------------------------------------------------------------------------

    private static void add(String name, Runnable action, BooleanSupplier done) {
        steps.add(new Step(name, action, done));
    }

    private static void go(Minecraft mc, Spot spot) {
        add("go " + spot.name(), () -> place(spot.at(), spot.yaw(), spot.pitch()), () -> steadyTicks >= 20);
    }

    private static void place(Vec3 at, float yaw, float pitch) {
        if (VisualsHooks.camera != null) {
            VisualsHooks.camera.setPosition(at);
            VisualsHooks.camera.setRotation(yaw, pitch);
        }
    }

    /** The reference: the game's own debug switch, which draws every section whatever any module does. */
    private static void truth(Minecraft mc, boolean all) {
        // Sodium looks at the switch only when the camera moves or a section changes: turn the camera away and back.
        add("every section " + all, () -> {
            mc.smartCull = !all;
            turn(mc, 5.0F);
        }, () -> steadyTicks >= 3);
        add("turn back", () -> turn(mc, -5.0F), () -> steadyTicks >= 20);
    }

    private static void turn(Minecraft mc, float degrees) {
        VisualsHooks.camera.setRotation(mc.gameRenderer.mainCamera().yRot() + degrees, mc.gameRenderer.mainCamera().xRot());
    }

    private static void shot(Minecraft mc, String name) {
        add("shot " + name, () -> shoot(mc, name), () -> pendingShots == 0);
    }

    private static void shoot(Minecraft mc, String name) {
        pendingShots++;
        int sections = mc.levelExtractor.countRenderedSections();
        boolean cull = cameraCull(mc);
        Camera camera = mc.gameRenderer.mainCamera();
        seenFrom.put(name, new Spot(name, camera.position(), camera.yRot(), camera.xRot()));
        File file = new File(OUT_DIR, name + ".png");
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                shots.put(name, pixels(image));
                Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
                image.writeToFile(file);
                note("shot " + name + ": " + sections + " sections drawn, hidden behind walls: " + cull);
            } catch (IOException e) {
                LOGGER.error("[UNDER] could not save {}", file, e);
            } finally {
                pendingShots--;
            }
        });
    }

    private static void compare(String name, String reference) {
        add("compare " + name, () -> {
            int[] a = shots.get(name);
            int[] b = shots.get(reference);
            int differ = 0;
            for (int i = 0; i < a.length; i++) {
                if (distance(a[i], b[i]) > 24) {
                    differ++;
                }
            }
            note(String.format(Locale.ROOT, "%s against %s: %d of %d pixels differ (%.2f%%)", name, reference, differ, a.length, 100.0 * differ / a.length));
        }, () -> true);
    }

    private static int distance(int a, int b) {
        return Math.max(Math.abs((a & 255) - (b & 255)),
                Math.max(Math.abs((a >> 8 & 255) - (b >> 8 & 255)), Math.abs((a >> 16 & 255) - (b >> 16 & 255))));
    }

    private static int[] pixels(NativeImage image) {
        int[] pixels = new int[image.getWidth() * image.getHeight()];
        for (int py = 0; py < image.getHeight(); py++) {
            for (int px = 0; px < image.getWidth(); px++) {
                pixels[py * image.getWidth() + px] = image.getPixel(px, py);
            }
        }
        return pixels;
    }

    // ---- World --------------------------------------------------------------------------------------------------------

    private static boolean loaded(Minecraft mc) {
        for (int x = -9; x <= 9; x++) {
            for (int z = -9; z <= 9; z++) {
                if (x * x + z * z <= 81 && !mc.level.getChunkSource().hasChunk(x, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The middle of the nearest block to (8, y, 8) that passes. */
    private static Vec3 find(Minecraft mc, int y, Predicate<BlockPos> test) {
        for (BlockPos pos : BlockPos.withinManhattan(new BlockPos(8, y, 8), 80)) {
            if (Math.abs(pos.getY() - y) <= 30 && test.test(pos)) {
                return Vec3.atCenterOf(pos);
            }
        }
        throw new IllegalStateException("no spot near y " + y);
    }

    private static boolean solidAround(Minecraft mc, BlockPos pos) {
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-2, -2, -2), pos.offset(2, 2, 2))) {
            if (!mc.level.getBlockState(near).isSolidRender()) {
                return false;
            }
        }
        return true;
    }

    private static boolean openAround(Minecraft mc, BlockPos pos) {
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            BlockState state = mc.level.getBlockState(near);
            if (!state.isAir() || mc.level.getBrightness(LightLayer.SKY, near) > 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean cameraCull(Minecraft mc) {
        return mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.smartCull;
    }

    private static void on(Minecraft mc, String name, boolean on) {
        Module module = Client.getInstance().moduleManager.getModuleByName(name);
        module.setState(on);
    }

    private static boolean isOn(String name) {
        return Client.getInstance().moduleManager.getModuleByName(name).isEnabled();
    }

    private static void command(Minecraft mc, String... commands) {
        IntegratedServer server = mc.getSingleplayerServer();
        for (String command : commands) {
            server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command));
        }
    }

    private static void note(String line) {
        LOGGER.info("[UNDER] {}", line);
        results.add(line);
    }

    private static void finish(Minecraft mc) {
        if (finished) {
            return;
        }
        finished = true;
        note("finished");
        try {
            Files.createDirectories(new File(OUT_DIR).toPath());
            Files.write(new File(OUT_DIR, TEST + ".txt").toPath(), results);
        } catch (IOException e) {
            LOGGER.error("[UNDER] could not write results", e);
        }
        mc.stop();
    }
}
