package com.mentalfrostbyte.jello.module.impl.item.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.render.beacons.Beacons;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import team.sdhq.eventBus.EventBus;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Development-only in-game check of {@link Beacons} (temporary, lane M3). With {@code SIGMA_M3_TEST=beacons} it creates
 * a flat creative world, adds four waypoints around the player (Home at 34 m, Village at 142 m, a portal at 412 m and a
 * death behind you), turns Beacons on with edge arrows and looks at Home: the screenshot shows the look card, the other
 * two tags and the death's edge arrow. Then Enter on the card starts Go here, and Backspace hides Home's beam.
 * Screenshots and {@code m3-test-results.txt} go to {@code SIGMA_M3_TEST_OUT} as for {@link M3DevCheck}.
 */
public final class M3BeaconsCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final boolean ACTIVE = "beacons".equalsIgnoreCase(System.getenv("SIGMA_M3_TEST"));
    private static final @Nullable String OUT_DIR = System.getenv("SIGMA_M3_TEST_OUT");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");
    /** The player stands here (superflat ground is at Y -61), looking at Home. */
    private static final double X = 0.5, Y = -60.0, Z = 0.5;
    private static final float YAW = -25.0F, PITCH = 3.0F;

    private enum Phase { START, LOADING, SETTLE, RUN, DONE }

    private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
    }

    private static Phase phase = Phase.START;
    private static int phaseTicks;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();
    private static @Nullable Waypoint home;

    private M3BeaconsCheck() {
    }

    public static void tick(Minecraft mc) {
        if (phase == Phase.DONE || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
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
                        plan(mc);
                        phase = Phase.RUN;
                    }
                }
                case RUN -> run(mc);
                default -> {
                }
            }
        } catch (Throwable throwable) {
            LOGGER.error("[M3TEST] harness error", throwable);
            finish(mc);
        }
    }

    private static void start(Minecraft mc) {
        if (mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }
        mc.options.pauseOnLostFocus = false;
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.JELLO);
        }
        LevelSettings settings = new LevelSettings("M3 beacons test", GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder;
        try {
            folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "M3 beacons test", "");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        LOGGER.info("[M3TEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions(1L, false, false),
                provider -> provider.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
        phase = Phase.LOADING;
    }

    private static void run(Minecraft mc) {
        if (mc.gui.screen() instanceof PauseScreen) {
            mc.gui.setScreen(null);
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
                LOGGER.error("[M3TEST] action threw", throwable);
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
            LOGGER.error("[M3TEST] until threw", throwable);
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

    private static void plan(Minecraft mc) {
        Beacons beacons = Client.getInstance().getModule(Beacons.class);
        add("setup", () -> {
            cmd("time set noon", "weather clear");
            look(mc);
        }, null, 20, false);

        // Home straight ahead (yaw -25), Village 18 degrees and the portal 30 degrees to its right, the death behind
        // on the right (an edge arrow on the right edge).
        add("waypoints", () -> {
            var dim = mc.level.dimension();
            WaypointStore store = WaypointStore.current();
            // the store is kept per world name, so an earlier run's waypoints are still there
            for (Waypoint old : List.copyOf(store.all())) {
                store.remove(old.id());
            }
            home = Waypoint.create("Home", new BlockPos(14, -60, 31), dim, 0xFF34C77B, null, Waypoint.Type.MANUAL);
            store.add(home);
            store.add(Waypoint.create("Village", new BlockPos(17, -60, 141), dim, 0xFFF5A623, null, Waypoint.Type.MANUAL));
            store.add(Waypoint.create("Portal", new BlockPos(-36, -60, 410), dim, 0xFFA374F0, null, Waypoint.Type.PORTAL));
            store.add(Waypoint.create("Death", new BlockPos(-45, -60, 16), dim, 0xFFF0544F, null, Waypoint.Type.DEATH));
            setting(Beacons.class, "Edge arrows", true);
            beacons.setEnabled(true);
        }, null, 10, false);

        // setup already stands the player there; turning client-side only keeps the tp message out of the shot
        add("Beacons: look card on Home, two tags and an edge arrow", () -> {
            mc.getTutorial().setStep(TutorialSteps.NONE);
            mc.gui.hud.getChat().clearMessages(false);
            mc.player.setYRot(YAW);
            mc.player.setXRot(PITCH);
        },
                () -> stepTicks > 40 && "Home".equals(beacons.cardName()) && beacons.tagsShown() >= 2 && beacons.arrowsShown() >= 1,
                200, true);

        add("Enter on the card starts Go here", () -> EventBus.call(new EventKeyPress(GLFW.GLFW_KEY_ENTER, false, null)),
                () -> beacons.message() != null && PathingService.get().status().isActive(), 80, true);
        add("stop", W2Services::stopPathing, null, 20, false);

        add("card reopens", () -> look(mc), () -> stepTicks > 10 && "Home".equals(beacons.cardName()), 200, false);
        add("Backspace hides Home's beam", () -> {
            mc.gui.hud.getChat().clearMessages(false);
            EventBus.call(new EventKeyPress(GLFW.GLFW_KEY_BACKSPACE, false, null));
        },
                () -> stepTicks > 5 && home != null && beacons.isHidden(home.id()) && beacons.cardName() == null
                        && beacons.tagsShown() >= 2, 60, true);

        // Lets the last screenshot readback finish before the game stops.
        add("end", () -> {
        }, null, 40, false);
    }

    /** Back at the start spot, looking at Home. */
    private static void look(Minecraft mc) {
        cmd("tp @s " + X + " " + Y + " " + Z + " " + YAW + " " + PITCH);
        mc.player.setYRot(YAW);
        mc.player.setXRot(PITCH);
    }

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
        steps.add(new Step(name, action, until, ticks, report));
    }

    private static void cmd(String... commands) {
        for (String command : commands) {
            Minecraft.getInstance().player.connection.sendCommand(command);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void setting(Class<? extends Module> type, String name, Object value) {
        Setting setting = Client.getInstance().getModule(type).getSettingMap().get(name);
        setting.setCurrentValue(value);
    }

    private static void record(Minecraft mc, boolean pass, String what) {
        String line = (pass ? "PASS " : "FAIL ") + what;
        results.add(line);
        LOGGER.info("[M3TEST] {}", line);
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
            LOGGER.error("[M3TEST] could not save {}", file, e);
        }
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        long reported = results.stream().filter(line -> !line.startsWith("INFO")).count();
        String summary = "M3 in-game check: " + passed + "/" + reported + " passed";
        LOGGER.info("[M3TEST] {}", summary);
        if (OUT_DIR != null) {
            try {
                List<String> lines = new ArrayList<>(results);
                lines.add(summary);
                Files.createDirectories(new File(OUT_DIR).toPath());
                Files.write(new File(OUT_DIR, "m3-test-results.txt").toPath(), lines);
            } catch (IOException e) {
                LOGGER.error("[M3TEST] could not write results", e);
            }
        }
        mc.stop();
    }
}
