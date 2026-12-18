package com.mentalfrostbyte.jello.module.impl.render.culling.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.render.EntityCulling;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * Development only (TODO(release-remove)): EntityCulling's frame-time bench. Inert unless {@code SIGMA_B5X_TEST=cull}.
 * <p>Makes a world, builds a closed stone barn 10 blocks in front of the player with 540 mobs (cows, sheep, pigs,
 * villagers, no AI) and 406 chests inside, and times frames with culling off and on, alternating (off, on, off, on;
 * 2 s to settle, then 6 s timed; four rounds). Then it opens the barn's near wall and times eight rounds (everything visible: the
 * cost of the checks). For each scene it saves a shot with culling off and one with it on, ticks frozen, and counts the pixels
 * that differ. Results go to the log ({@code [B5XBENCH]}) and to {@code SIGMA_B5X_TEST_OUT/cull-bench.txt}.
 */
public final class CullingBench {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/B5XBench");
    private static final boolean ENABLED = "cull".equals(System.getenv("SIGMA_B5X_TEST"));
    private static final String OUT_DIR = System.getenv().getOrDefault("SIGMA_B5X_TEST_OUT", "jello-dev/b5x");
    private static final long SETTLE_MS = 2000;
    private static final long TIMED_MS = 6000;

    private enum Phase { START, LOADING, SETTLE, RUN, DONE }

    private record Stage(String name, Runnable action, long millis) {
    }

    private static Phase phase = Phase.START;
    private static int phaseTicks;
    private static BlockPos base = BlockPos.ZERO;
    private static final Deque<Stage> stages = new ArrayDeque<>();
    private static Stage current;
    private static long stageStart;
    private static final List<String> results = new ArrayList<>();
    /** Once the player stands at the barn: the view stays east and level, whatever the mouse does. */
    private static boolean viewLocked;

    // Frame times, recorded from Minecraft.runTick while a timed stage runs.
    private static boolean recording;
    private static long[] frames = new long[1 << 16];
    private static int frameCount;
    private static int[] firstShot;

    private CullingBench() {
    }

    /** {@code Minecraft.runTick} HEAD: one frame starts. */
    public static void frame() {
        if (recording && frameCount < frames.length) {
            frames[frameCount++] = System.nanoTime();
        }
    }

    /** {@code Minecraft.tick} TAIL. */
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
                        plan(mc);
                        phase = Phase.RUN;
                    }
                }
                case RUN -> run(mc);
                default -> {
                }
            }
        } catch (Throwable throwable) {
            LOGGER.error("[B5XBENCH] harness error", throwable);
            finish(mc);
        }
    }

    private static void start(Minecraft mc) {
        if (mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }
        mc.options.pauseOnLostFocus = false;
        mc.options.framerateLimit().set(260);
        mc.options.enableVsync().set(false);
        mc.options.renderDistance().set(12);
        // Otherwise the game drops to 30 fps after a minute without input.
        mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.JELLO);
        }
        LevelSettings settings = new LevelSettings("B5X bench", GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder;
        try {
            folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "B5X bench", "");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        LOGGER.info("[B5XBENCH] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("b5x".hashCode(), false, false),
                WorldPresets::createTestWorldDimensions, new TitleScreen());
        phase = Phase.LOADING;
    }

    private static void plan(Minecraft mc) {
        int x = base.getX();
        int y = base.getY();
        int z = base.getZ();
        add("clear", () -> cmd(mc, "time set 6000", "weather clear", "gamerule spawn_mobs false",
                "fill " + (x - 2) + " " + (y - 1) + " " + (z - 20) + " " + (x + 42) + " " + (y - 1) + " " + (z + 20) + " stone",
                "fill " + (x - 2) + " " + y + " " + (z - 20) + " " + (x + 42) + " " + (y + 14) + " " + (z + 20) + " air",
                "kill @e[type=!player]"), 1000);
        add("barn", () -> cmd(mc,
                "fill " + (x + 10) + " " + y + " " + (z - 15) + " " + (x + 40) + " " + (y + 12) + " " + (z + 15) + " stone hollow",
                "fill " + (x + 26) + " " + (y + 1) + " " + (z - 14) + " " + (x + 39) + " " + (y + 1) + " " + (z + 14) + " chest"), 1000);
        String[] kinds = {"cow", "sheep", "pig", "villager"};
        for (int layer = 0; layer < 3; layer++) {
            int ly = y + 1 + layer * 3;
            int index = layer;
            add("mobs " + layer, () -> {
                List<String> commands = new ArrayList<>();
                int n = 0;
                for (int col = 0; col < 9; col++) {
                    for (int row = 0; row < 20; row++) {
                        double mx = x + 12 + col * 1.5;
                        double mz = z - 14 + row * 1.5;
                        commands.add(String.format(Locale.ROOT, "summon %s %.1f %d %.1f {NoAI:1b,NoGravity:1b,Silent:1b,PersistenceRequired:1b,Rotation:[90f,0f]}",
                                kinds[(n++ + index) % kinds.length], mx, ly, mz));
                    }
                }
                cmd(mc, commands.toArray(String[]::new));
            }, 1500);
        }
        add("stand", () -> {
            cmd(mc, "tp @s " + (x + 0.5) + " " + y + " " + (z + 0.5) + " -90 0", "effect clear @s");
            viewLocked = true;
        }, 3000);
        add("count", () -> {
            long entities = 0;
            for (var ignored : mc.level.entitiesForRendering()) {
                entities++;
            }
            note("scene: " + entities + " entities in the level, 406 chests, window " + mc.getWindow().getWidth() + "x"
                    + mc.getWindow().getHeight() + ", render distance " + mc.options.getEffectiveRenderDistance()
                    + ", Sodium " + FabricLoader.getInstance().isModLoaded("sodium"));
        }, 500);

        timedRounds(mc, "barn closed", 4);
        shots(mc, "barn-closed");
        add("open the near wall", () -> cmd(mc, "tick unfreeze",
                "fill " + (x + 10) + " " + (y + 1) + " " + (z - 14) + " " + (x + 10) + " " + (y + 11) + " " + (z + 14) + " air"), 2000);
        timedRounds(mc, "barn open", 8);
        shots(mc, "barn-open");
        add("end", () -> finish(mc), 100);
    }

    /** Off, on, off, on, ...: each settles, then is timed. */
    private static void timedRounds(Minecraft mc, String scene, int rounds) {
        for (int round = 0; round < rounds; round++) {
            boolean on = round % 2 == 1;
            String label = scene + " culling " + (on ? "on" : "off") + " #" + (round / 2 + 1);
            add("settle " + label, () -> culling(on), SETTLE_MS);
            add("time " + label, () -> {
                frameCount = 0;
                EntityCulling.passCount = 0;
                EntityCulling.passNanosTotal = 0;
                recording = true;
            }, TIMED_MS);
            add("report " + label, () -> report(label, on), 50);
        }
    }

    /** Ticks frozen, a shot with culling off and one with it on; counts the pixels that differ. */
    private static void shots(Minecraft mc, String name) {
        add("freeze " + name, () -> {
            cmd(mc, "tick freeze");
            culling(false);
        }, 1500);
        add("shot " + name + " off", () -> shoot(mc, name + "-off", true), 1000);
        add("cull " + name, () -> culling(true), 1500);
        add("shot " + name + " on", () -> shoot(mc, name + "-on", false), 1000);
        add("off " + name, () -> culling(false), 200);
    }

    private static void shoot(Minecraft mc, String name, boolean first) {
        File file = new File(OUT_DIR, name + ".png");
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                int[] pixels = pixels(image);
                if (first) {
                    firstShot = pixels;
                } else if (firstShot != null) {
                    int differ = 0;
                    for (int i = 0; i < Math.min(pixels.length, firstShot.length); i++) {
                        if (pixels[i] != firstShot[i]) {
                            differ++;
                        }
                    }
                    note(name + ": " + differ + " of " + pixels.length + " pixels differ from culling off");
                }
                Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
                image.writeToFile(file);
            } catch (IOException e) {
                LOGGER.error("[B5XBENCH] could not save {}", file, e);
            }
        });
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

    private static void culling(boolean on) {
        Module module = Client.getInstance().getModule(EntityCulling.class);
        module.setState(on);
    }

    private static void report(String label, boolean on) {
        recording = false;
        int n = frameCount;
        if (n < 3) {
            note(label + ": too few frames (" + n + ")");
            return;
        }
        double[] ms = new double[n - 1];
        for (int i = 1; i < n; i++) {
            ms[i - 1] = (frames[i] - frames[i - 1]) / 1.0E6;
        }
        double seconds = (frames[n - 1] - frames[0]) / 1.0E9;
        Arrays.sort(ms);
        String line = String.format(Locale.ROOT, "%s: %.0f fps, p50 %.2f ms, p99 %.2f ms", label, (n - 1) / seconds,
                ms[ms.length / 2], ms[Math.min(ms.length - 1, (int) (ms.length * 0.99))]);
        if (on) {
            long passes = EntityCulling.passCount;
            line += String.format(Locale.ROOT, "; hidden per frame: %d entities, %d block entities; %d passes, %.2f ms each on average, %d boxes in the last",
                    EntityCulling.lastHiddenEntities, EntityCulling.lastHiddenBlockEntities, passes,
                    passes == 0 ? 0.0 : EntityCulling.passNanosTotal / 1.0E6 / passes, EntityCulling.lastPassTested);
        }
        note(line);
    }

    private static void add(String name, Runnable action, long millis) {
        stages.add(new Stage(name, action, millis));
    }

    private static void run(Minecraft mc) {
        if (mc.gui.screen() instanceof PauseScreen) {
            mc.gui.setScreen(null);
        }
        // A mouse moved over the window would turn the camera and change the scene between rounds.
        if (mc.mouseHandler.isMouseGrabbed()) {
            mc.mouseHandler.releaseMouse();
        }
        if (viewLocked && mc.player != null) {
            mc.player.absSnapRotationTo(-90.0F, 0.0F);
            mc.player.yRotO = -90.0F;
            mc.player.xRotO = 0.0F;
        }
        if (mc.player == null) {
            note("lost the world");
            finish(mc);
            return;
        }
        long now = System.currentTimeMillis();
        if (current != null && now - stageStart < current.millis()) {
            return;
        }
        current = stages.poll();
        if (current == null) {
            finish(mc);
            return;
        }
        stageStart = now;
        current.action().run();
    }

    private static void cmd(Minecraft mc, String... commands) {
        for (String command : commands) {
            mc.player.connection.sendCommand(command);
        }
    }

    private static void note(String line) {
        LOGGER.info("[B5XBENCH] {}", line);
        results.add(line);
    }

    private static void finish(Minecraft mc) {
        if (phase == Phase.DONE) {
            return;
        }
        phase = Phase.DONE;
        recording = false;
        try {
            Files.createDirectories(new File(OUT_DIR).toPath());
            Files.write(new File(OUT_DIR, "cull-bench.txt").toPath(), results);
        } catch (IOException e) {
            LOGGER.error("[B5XBENCH] could not write results", e);
        }
        mc.stop();
    }
}
