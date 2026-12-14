package com.mentalfrostbyte.jello.module.impl.item.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloSettingsScreen;
import com.mentalfrostbyte.jello.optivisuals.OptiVisuals;
import com.mentalfrostbyte.jello.optivisuals.VisualsMods;
import com.mentalfrostbyte.jello.optivisuals.VisualsMods.Feature;
import com.mentalfrostbyte.jello.optivisuals.VisualsPrefs;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Development-only screenshot run of Jello Settings' Visuals page and its options (temporary, lane M3). With
 * {@code SIGMA_M3_TEST=visuals}: the page at 1920x1080 and 854x480, then a flat creative world with a scene per option,
 * each shot before and after at both sizes (Better grass on a grass pyramid, Natural textures on sand and grass, Clear
 * water on a pool with coloured floor, Dynamic lights in a closed stone room holding a torch, Animated textures at a
 * spawner, a campfire and a redstone torch). Each pair is checked: the picture changes (dynamic lights: gets brighter;
 * animations: no particles are made). Screenshots and {@code m3-test-results.txt} go to {@code SIGMA_M3_TEST_OUT}.
 */
public final class M3VisualsCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final boolean ACTIVE = "visuals".equalsIgnoreCase(System.getenv("SIGMA_M3_TEST"));
    private static final @Nullable String OUT_DIR = System.getenv("SIGMA_M3_TEST_OUT");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");
    private static final int GRID_W = 64;
    private static final int GRID_H = 36;

    private enum Phase { TITLE, LOADING, SETTLE, RUN, DONE }

    private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
    }

    private static Phase phase = Phase.TITLE;
    private static boolean planned;
    private static int phaseTicks;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();
    /** Luminance grids of the shots taken, by shot name. */
    private static final Map<String, float[]> grids = new HashMap<>();
    private static final Map<String, Integer> dirtCounts = new HashMap<>();
    private static int particlesBefore = -1;

    private M3VisualsCheck() {
    }

    public static void tick(Minecraft mc) {
        if (phase == Phase.DONE || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }
        try {
            switch (phase) {
                case TITLE -> {
                    if (mc.gui.overlay() != null || mc.gui.screen() == null) {
                        return;
                    }
                    if (!planned) {
                        planned = true;
                        mc.options.pauseOnLostFocus = false;
                        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
                            Client.getInstance().setupClient(ClientMode.JELLO);
                        }
                        planPage(mc);
                    }
                    if (run(mc)) {
                        createWorld(mc);
                        phase = Phase.LOADING;
                    }
                }
                case LOADING -> {
                    if (mc.player != null && mc.level != null && mc.gui.screen() == null) {
                        phase = Phase.SETTLE;
                        phaseTicks = 0;
                    }
                }
                case SETTLE -> {
                    if (++phaseTicks >= 60) {
                        planWorld(mc);
                        phase = Phase.RUN;
                    }
                }
                case RUN -> {
                    if (mc.gui.screen() instanceof PauseScreen) {
                        mc.gui.setScreen(null);
                    }
                    if (run(mc)) {
                        finish(mc);
                    }
                }
                default -> {
                }
            }
        } catch (Throwable throwable) {
            LOGGER.error("[M3TEST] harness error", throwable);
            finish(mc);
        }
    }

    /** Runs the queued steps; true once they are all done. */
    private static boolean run(Minecraft mc) {
        if (current == null) {
            current = steps.poll();
            if (current == null) {
                return true;
            }
            stepTicks = 0;
            try {
                current.action().run();
            } catch (Throwable throwable) {
                LOGGER.error("[M3TEST] action threw", throwable);
                result(false, current.name() + " (action threw " + throwable + ")");
                current = null;
                return false;
            }
        }
        stepTicks++;
        Step step = current;
        if (step.until() == null) {
            if (stepTicks >= step.ticks()) {
                current = null;
            }
            return false;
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
                result(true, step.name() + " (" + stepTicks + " ticks)");
            }
            current = null;
        } else if (stepTicks >= step.ticks()) {
            result(false, step.name() + " (timed out after " + stepTicks + " ticks)");
            current = null;
        }
        return false;
    }

    // -------------------------------------------------------------------------------------------------------------
    // The page
    // -------------------------------------------------------------------------------------------------------------

    private static void planPage(Minecraft mc) {
        for (int[] size : new int[][]{{1920, 1080}, {854, 480}}) {
            String tag = size[0] + "x" + size[1];
            add("resize " + tag, () -> mc.getWindow().setWindowed(size[0], size[1]), null, 15, false);
            add("open the page " + tag, () -> {
                JelloSettingsScreen settings = new JelloSettingsScreen();
                settings.showCategory(settings.categoryIndex("Visuals"));
                Client.getInstance().guiManager.handleScreen(settings);
            }, null, 25, false);
            add("Visuals page " + tag, () -> shot(mc, "visuals-page-" + tag, true), () -> {
                SigmaScreenHost host = SigmaScreenHost.current();
                return stepTicks > 3 && host != null && host.getRoot() instanceof JelloSettingsScreen;
            }, 40, true);
        }
        add("bundled mods: switches on the page, off by default", () -> {
        }, () -> {
            for (Feature feature : new Feature[]{Feature.CONNECTED, Feature.RANDOM, Feature.EMISSIVE, Feature.SKY}) {
                if (!VisualsMods.switchable(feature) || VisualsMods.get(feature)) {
                    return false;
                }
            }
            return true;
        }, 20, true);
        add("back to the title screen", () -> mc.gui.setScreen(new TitleScreen()), null, 10, false);
    }

    private static void createWorld(Minecraft mc) {
        LevelSettings settings = new LevelSettings("M3 visuals test", GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder;
        try {
            folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "M3 visuals test", "");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        LOGGER.info("[M3TEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions(1L, false, false),
                provider -> provider.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }

    // -------------------------------------------------------------------------------------------------------------
    // The options (superflat: grass at Y -61, the player stands at -60)
    // -------------------------------------------------------------------------------------------------------------

    private static void planWorld(Minecraft mc) {
        add("build the scenes", () -> {
            mc.getTutorial().setStep(TutorialSteps.NONE);
            // No drifting clouds, so a before/after difference is the option's.
            mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
            cmd("time set noon", "weather clear",
                    // Better grass: a three-step grass pyramid.
                    "fill -6 -60 10 6 -60 22 grass_block", "fill -4 -59 12 4 -59 20 grass_block", "fill -2 -58 14 2 -58 18 grass_block",
                    // Natural textures: a sand square in the grass.
                    "fill 22 -61 6 38 -61 22 sand",
                    // Clear water: a pool three deep over a white floor with two coloured squares.
                    "fill -40 -63 10 -20 -63 30 white_concrete", "fill -36 -63 14 -32 -63 18 red_concrete",
                    "fill -28 -63 22 -24 -63 26 blue_concrete", "fill -40 -62 10 -20 -61 30 water",
                    // Dynamic lights: a closed stone room.
                    "fill 40 -61 -50 50 -55 -40 stone hollow",
                    // Animated textures: a spawner, a campfire, a redstone torch and some lava.
                    "setblock 62 -60 16 spawner{SpawnData:{entity:{id:\"minecraft:pig\"}},Delay:32000s,MinSpawnDelay:32000s,MaxSpawnDelay:32000s}", "setblock 58 -60 16 campfire", "setblock 66 -60 16 redstone_torch",
                    "setblock 70 -61 16 lava",
                    // Connected textures (Continuity's built-in pack): a glass wall over a bookshelf row.
                    "fill -6 -60 -40 6 -60 -40 bookshelf", "fill -6 -59 -40 6 -55 -40 glass");
            VisualsPrefs.setNaturalTextures(false);
            VisualsPrefs.setBetterGrass(VisualsPrefs.OFF);
            VisualsPrefs.setClearWater(false);
            VisualsPrefs.setDynamicLights(VisualsPrefs.OFF);
        }, null, 60, false);
        add("grass and sand models are wrapped", () -> {
        }, () -> OptiVisuals.changes(mc.getModelManager().getBlockStateModelSet().get(Blocks.GRASS_BLOCK.defaultBlockState()))
                && OptiVisuals.changes(mc.getModelManager().getBlockStateModelSet().get(Blocks.SAND.defaultBlockState())), 20, true);

        add("Continuity's default pack", () -> {
            String id = mc.getResourcePackRepository().getAvailableIds().stream()
                    .filter(pack -> pack.startsWith("continuity") && pack.endsWith("default")).findFirst().orElse(null);
            LOGGER.info("[M3TEST] Continuity pack {} of {}", id, mc.getResourcePackRepository().getAvailableIds());
            if (id != null && mc.getResourcePackRepository().addPack(id)) {
                mc.reloadResourcePacks();
            }
        }, () -> stepTicks > 20 && mc.gui.overlay() == null, 600, false);
        pair(mc, "connected-textures", "tp @s 0.5 -58 -33 180 8", () -> VisualsMods.set(Feature.CONNECTED, true),
                () -> VisualsMods.set(Feature.CONNECTED, false), Check.CHANGED);
        pair(mc, "better-grass", "tp @s -8 -57 2 -30 12", () -> VisualsPrefs.setBetterGrass(VisualsPrefs.FANCY),
                () -> VisualsPrefs.setBetterGrass(VisualsPrefs.OFF), Check.LESS_DIRT);
        pair(mc, "natural-textures", "tp @s 30 -52 0 0 55", () -> VisualsPrefs.setNaturalTextures(true),
                () -> VisualsPrefs.setNaturalTextures(false), Check.CHANGED);
        pair(mc, "clear-water", "tp @s -30 -56 4 0 40", () -> VisualsPrefs.setClearWater(true),
                () -> VisualsPrefs.setClearWater(false), Check.CHANGED);
        add("hold a torch", () -> cmd("item replace entity @s weapon.mainhand with torch"), null, 5, false);
        pair(mc, "dynamic-lights", "tp @s 45.5 -60 -45.5 0 10", () -> VisualsPrefs.setDynamicLights(VisualsPrefs.FANCY),
                () -> VisualsPrefs.setDynamicLights(VisualsPrefs.OFF), Check.BRIGHTER);
        add("empty hand", () -> cmd("item replace entity @s weapon.mainhand with air"), null, 5, false);
        pair(mc, "animated-textures", "tp @s 64 -59 9 0 22", () -> {
            for (int bit = 1; bit <= VisualsPrefs.ANIM_SPAWNERS; bit <<= 1) {
                VisualsPrefs.setAnimated(bit, false);
            }
            particlesBefore = particles(mc);
            mc.particleEngine.clearParticles();
        }, () -> {
            for (int bit = 1; bit <= VisualsPrefs.ANIM_SPAWNERS; bit <<= 1) {
                VisualsPrefs.setAnimated(bit, true);
            }
        }, Check.NO_PARTICLES);
        add("end", () -> mc.getWindow().setWindowed(854, 480), null, 40, false);
    }

    private enum Check { CHANGED, BRIGHTER, NO_PARTICLES, LESS_DIRT }

    /** Before at both sizes, the change, a wait for the chunks to rebuild, after at both sizes, then back. */
    private static void pair(Minecraft mc, String name, String tp, Runnable on, Runnable off, Check check) {
        add(name + ": go there", () -> {
            cmd(tp);
            // Creative flight, so the player stays where the shot is framed.
            mc.player.getAbilities().flying = true;
            mc.player.onUpdateAbilities();
            mc.gui.hud.getChat().clearMessages(false);
        }, null, 40, false);
        for (String when : new String[]{"before", "after"}) {
            if (when.equals("after")) {
                add(name + ": on", on, null, check == Check.NO_PARTICLES ? 80 : 50, false);
            }
            int[][] sizes = when.equals("before") ? new int[][]{{1920, 1080}, {854, 480}} : new int[][]{{854, 480}, {1920, 1080}};
            for (int[] size : sizes) {
                String tag = size[0] + "x" + size[1];
                add(name + ": " + tag, () -> mc.getWindow().setWindowed(size[0], size[1]), null, 12, false);
                add(name + " " + when + " " + tag, () -> {
                    mc.gui.hud.getChat().clearMessages(false);
                    shot(mc, name + "-" + when + "-" + tag, true);
                }, null, 8, false);
                if (when.equals("before") && size[0] == 1920) {
                    // The same view again (not saved): how much water, smoke and the sky change on their own.
                    add(name + " noise", () -> shot(mc, name + "-noise-" + tag, false), null, 8, false);
                }
            }
        }
        add(name + ": " + switch (check) {
            case CHANGED -> "the picture changes";
            case BRIGHTER -> "the room gets lighter";
            case NO_PARTICLES -> "no particles once the chips are off";
            case LESS_DIRT -> "dirt sides turn green";
        }, () -> {
        }, () -> switch (check) {
            case CHANGED -> difference(name, "after") > Math.max(1.0F, 2.0F * difference(name, "noise") + 0.5F);
            case BRIGHTER -> brightness(name, "after") - brightness(name, "before") > 8.0F;
            case NO_PARTICLES -> particlesBefore > 0 && particles(mc) == 0;
            // The pyramid's sides are about 75 of the sample points; the arm (also "dirt") stays in view.
            case LESS_DIRT -> dirt(name, "after") >= 0 && dirt(name, "before") - dirt(name, "after") >= 40;
        }, 20, true);
        add(name + ": back off", () -> {
            LOGGER.info("[M3TEST] {}: difference {} (noise {}), dirt {} -> {}, brightness {} -> {}, particles {} -> {}", name,
                    difference(name, "after"), difference(name, "noise"), dirt(name, "before"), dirt(name, "after"),
                    brightness(name, "before"), brightness(name, "after"), particlesBefore, particles(mc));
            off.run();
        }, null, 40, false);
    }

    /** The particle count: {@code countParticles()} lists the groups and ends with "T" and the total. */
    private static int particles(Minecraft mc) {
        java.util.regex.Matcher total = java.util.regex.Pattern.compile("(\\d+)\\s*$").matcher(mc.particleEngine.countParticles());
        return total.find() ? Integer.parseInt(total.group(1)) : -1;
    }

    /** Mean absolute luminance difference (0-255) between a pair's 1080p "before" shot and another of its shots. */
    private static float difference(String name, String other) {
        float[] a = grids.get(name + "-before-1920x1080");
        float[] b = grids.get(name + "-" + other + "-1920x1080");
        if (a == null || b == null) {
            return -1.0F;
        }
        float sum = 0.0F;
        for (int i = 0; i < a.length; i++) {
            sum += Math.abs(a[i] - b[i]);
        }
        return sum / a.length;
    }

    /** Sample points of a pair's 1080p shot that are dirt brown (red over green). */
    private static int dirt(String name, String when) {
        return dirtCounts.getOrDefault(name + "-" + when + "-1920x1080", -1);
    }

    private static float brightness(String name, String when) {
        float[] grid = grids.get(name + "-" + when + "-1920x1080");
        if (grid == null) {
            return -1.0F;
        }
        float sum = 0.0F;
        for (float value : grid) {
            sum += value;
        }
        return sum / grid.length;
    }

    // -------------------------------------------------------------------------------------------------------------

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
        steps.add(new Step(name, action, until, ticks, report));
    }

    private static void cmd(String... commands) {
        for (String command : commands) {
            Minecraft.getInstance().player.connection.sendCommand(command);
        }
    }

    private static void result(boolean pass, String what) {
        String line = (pass ? "PASS " : "FAIL ") + what;
        results.add(line);
        LOGGER.info("[M3TEST] {}", line);
    }

    /** A screenshot to {@code OUT_DIR}, and its luminance grid for the checks. */
    private static void shot(Minecraft mc, String name, boolean save) {
        File file = OUT_DIR != null && save ? new File(OUT_DIR, LocalTime.now().format(TIME) + "-" + name + ".png") : null;
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                grids.put(name, grid(image, name));
                if (file != null) {
                    Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
                    image.writeToFile(file);
                }
            } catch (IOException e) {
                LOGGER.error("[M3TEST] could not save {}", file, e);
            }
        });
    }

    private static float[] grid(NativeImage image, String name) {
        float[] grid = new float[GRID_W * GRID_H];
        int dirt = 0;
        int w = image.getWidth();
        int h = image.getHeight();
        for (int gy = 0; gy < GRID_H; gy++) {
            for (int gx = 0; gx < GRID_W; gx++) {
                int argb = image.getPixel(Math.min(w - 1, (gx * w + w / 2) / GRID_W), Math.min(h - 1, (gy * h + h / 2) / GRID_H));
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                grid[gy * GRID_W + gx] = 0.299F * r + 0.587F * g + 0.114F * b;
                if (r > g + 12 && r > b + 12) {
                    dirt++;
                }
            }
        }
        dirtCounts.put(name, dirt);
        return grid;
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        String summary = "M3 visuals check: " + passed + "/" + results.size() + " passed";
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
