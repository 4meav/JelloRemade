package com.mentalfrostbyte.jello.module.impl.render.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.cosmetics.CosmeticsCapture;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6World;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordedStackTrace;
import jdk.jfr.consumer.RecordingStream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Development only (TODO(release-remove)): the world-render frame-time bench of the beta 5 speed pass. Inert unless
 * {@code SIGMA_WORLD_BENCH=1}.
 * <p>Makes a fixed-seed world and plays two scenes with the view locked:
 * <ul>
 *   <li>field: a cleared stone floor with 200 mobs, 8 remote players (with cosmetics) and 64 chests in view;</li>
 *   <li>cave: spectator, underground in the natural terrain.</li>
 * </ul>
 * Each scene times an "off" stage (no render modules) and one stage per module or variant, in two passes
 * (off, A, B, ..., off, A, B, ...). Per stage: frame time p50/p90/p99, the mean time inside
 * {@code GameRenderer.renderLevel}, the render thread's allocation per frame, and (from a JFR stream on the render
 * thread) the share of samples with a Jello frame plus the top Jello methods. Shots per stage for a pixel compare.
 * Results go to {@code SIGMA_WORLD_BENCH_OUT/world-bench<tag>.txt}.
 */
public final class WorldBench {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/WorldBench");
    public static final boolean ENABLED = "1".equals(System.getenv("SIGMA_WORLD_BENCH"));
    private static final String OUT_DIR = System.getenv().getOrDefault("SIGMA_WORLD_BENCH_OUT", "jello-dev/worldbench");
    private static final String TAG = System.getenv().getOrDefault("SIGMA_WORLD_BENCH_TAG", "");
    /** "|"-separated variant names to run (others skipped), for short reruns. Empty: all. */
    private static final String ONLY = System.getenv().getOrDefault("SIGMA_WORLD_BENCH_ONLY", "");
    private static final long SETTLE_MS = Long.getLong("worldbench.settle", 1500);
    private static final long TIMED_MS = Long.getLong("worldbench.timed", 4000);
    private static final int PASSES = Integer.parseInt(System.getenv().getOrDefault("SIGMA_WORLD_BENCH_PASSES", "3"));

    private enum Phase { START, LOADING, SETTLE, RUN, DONE }

    private record Stage(String name, Runnable action, long millis) {
    }

    /** One timed variant of a scene: what to switch on (and back off). */
    private record Variant(String name, Runnable on, Runnable off) {
    }

    private static Phase phase = Phase.START;
    private static int phaseTicks;
    private static BlockPos base = BlockPos.ZERO;
    private static final Deque<Stage> stages = new ArrayDeque<>();
    private static Stage current;
    private static long stageStart;
    private static final List<String> results = new ArrayList<>();
    private static float lockYaw = -90.0F;
    private static float lockPitch;
    private static boolean viewLocked;
    private static int fakePlayers;
    /** What the remote players wear; the frozen shots leave the wings off (their flap follows the real clock). */
    private static String othersOutfit = "feather crown gold slime";

    // Per frame, while a timed stage runs.
    private static boolean recording;
    private static final long[] frameAt = new long[1 << 16];
    private static final long[] levelNs = new long[1 << 16];
    private static final long[] allocAt = new long[1 << 16];
    private static final long[] cpuAt = new long[1 << 16];
    private static int frameCount;
    private static long levelStart;
    private static long levelAccum;
    private static final com.sun.management.ThreadMXBean THREADS = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    // JFR samples of the render thread, by stage.
    private static RecordingStream stream;
    private static volatile long renderThreadId = -1;
    private static final List<Object[]> windows = new ArrayList<>();
    private static final Map<String, Profile> profiles = new ConcurrentHashMap<>();
    private static Instant windowStart;

    private static final class Profile {
        int samples;
        int jello;
        final Map<String, Integer> inclusive = new HashMap<>();
        final Map<String, Integer> leaf = new HashMap<>();
        final Map<String, Long> allocBySite = new HashMap<>();
        long allocTotal;
    }

    private WorldBench() {
    }

    /** {@code Minecraft.runTick} HEAD: one frame starts. */
    public static void frame() {
        if (!recording) {
            return;
        }
        if (frameCount < frameAt.length) {
            frameAt[frameCount] = System.nanoTime();
            allocAt[frameCount] = THREADS.getCurrentThreadAllocatedBytes();
            cpuAt[frameCount] = THREADS.getCurrentThreadCpuTime();
            levelNs[frameCount] = levelAccum;
            frameCount++;
        }
        levelAccum = 0;
    }

    /** {@code GameRenderer.renderLevel} HEAD. */
    public static void levelStart() {
        if (recording) {
            levelStart = System.nanoTime();
        }
    }

    /** {@code GameRenderer.renderLevel} RETURN. */
    public static void levelEnd() {
        if (recording && levelStart != 0) {
            levelAccum += System.nanoTime() - levelStart;
            levelStart = 0;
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
                        renderThreadId = Thread.currentThread().threadId();
                        startStream();
                        plan(mc);
                        phase = Phase.RUN;
                    }
                }
                case RUN -> run(mc);
                default -> {
                }
            }
        } catch (Throwable throwable) {
            LOGGER.error("[WORLDBENCH] harness error", throwable);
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
        mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.JELLO);
        }
        LevelSettings settings = new LevelSettings("World bench", GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder;
        try {
            folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "World bench", "");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        LOGGER.info("[WORLDBENCH] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("worldbench".hashCode(), false, false),
                WorldPresets::createTestWorldDimensions, new TitleScreen());
        phase = Phase.LOADING;
    }

    private static void plan(Minecraft mc) {
        int x = base.getX();
        int y = base.getY();
        int z = base.getZ();
        // Every render module off, whatever the profile saved.
        add("modules off", () -> renderModulesOff(true), 200);
        add("clear", () -> cmd(mc, "time set 6000", "weather clear", "gamerule spawn_mobs false", "gamerule advance_time false",
                "fill " + (x - 4) + " " + (y - 1) + " " + (z - 24) + " " + (x + 44) + " " + (y - 1) + " " + (z + 24) + " stone",
                "fill " + (x - 4) + " " + y + " " + (z - 24) + " " + (x + 44) + " " + (y + 20) + " " + (z + 24) + " air",
                "kill @e[type=!player]"), 1500);
        add("chests", () -> {
            List<String> commands = new ArrayList<>();
            for (int i = 0; i < 64; i++) {
                commands.add("setblock " + (x + 6 + (i % 16) * 2) + " " + y + " " + (z - 18 + (i / 16) * 2) + " chest");
            }
            cmd(mc, commands.toArray(String[]::new));
        }, 800);
        String[] kinds = {"zombie", "skeleton", "cow", "sheep", "pig", "villager", "creeper", "spider"};
        add("mobs", () -> {
            List<String> commands = new ArrayList<>();
            int n = 0;
            for (int col = 0; col < 10; col++) {
                for (int row = 0; row < 20; row++) {
                    double mx = x + 10 + col * 3;
                    double mz = z - 15 + row * 1.5;
                    commands.add(String.format(Locale.ROOT, "summon %s %.1f %d %.1f {NoAI:1b,NoGravity:1b,Silent:1b,PersistenceRequired:1b,Rotation:[90f,0f]}",
                            kinds[n++ % kinds.length], mx, y, mz));
                }
            }
            cmd(mc, commands.toArray(String[]::new));
        }, 2500);
        add("stand", () -> {
            cmd(mc, "tp @s " + (x + 0.5) + " " + y + " " + (z + 0.5) + " -90 0", "effect clear @s");
            lockYaw = -90.0F;
            lockPitch = 0.0F;
            viewLocked = true;
        }, 2000);
        add("players", () -> {
            for (int i = 0; i < 8; i++) {
                fakePlayer(mc, "Bench" + i, x + 5.5 + (i % 4) * 1.5, y, z - 3 + (i / 4) * 6 + (i % 4), 90.0F);
            }
            CosmeticsCapture.run("others " + othersOutfit);
        }, 1500);
        add("count", () -> {
            long entities = 0;
            for (var ignored : mc.level.entitiesForRendering()) {
                entities++;
            }
            note("field: " + entities + " entities, 64 chests, window " + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight()
                    + ", render distance " + mc.options.getEffectiveRenderDistance() + ", Sodium " + FabricLoader.getInstance().isModLoaded("sodium")
                    + ", backend " + com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo());
        }, 300);

        List<Variant> field = new ArrayList<>();
        field.add(module("ESP", "Type", "Vanilla"));
        field.add(module("ESP", "Type", "Shadow"));
        field.add(module("ESP", "Type", "Sims"));
        field.add(module("ESP", "Type", "Box Outline"));
        field.add(module("NameTags", null, null));
        field.add(module("Tracers", null, null));
        field.add(module("ChestESP", null, null));
        // the same draws with a fresh Ui6World canvas each time, as before its arrays were pooled
        field.add(fresh(module("ESP", "Type", "Shadow")));
        field.add(fresh(module("ChestESP", null, null)));
        field.add(module("Chams", null, null));
        field.add(module("SkeletonESP", null, null));
        field.add(module("SkinLayers3D", null, null));
        // the same scene with the cosmetics drawn the old way (built every frame, vanilla vertex calls): before/after in one run
        field.add(new Variant("cosmetics old paths", () -> CosmeticsCapture.devOldPaths = true, () -> CosmeticsCapture.devOldPaths = false));
        field.add(new Variant("no cosmetics on others", () -> CosmeticsCapture.run("others"), () -> CosmeticsCapture.run("others " + othersOutfit)));
        field.add(new Variant("self third person, cosmetics", () -> {
            CosmeticsCapture.run(othersOutfit.startsWith("feather") ? "wear feather crown gold slime" : "wear crown gold slime");
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        }, () -> {
            CosmeticsCapture.run("clear");
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }));
        field.add(new Variant("self third person, none", () -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK),
                () -> mc.options.setCameraType(CameraType.FIRST_PERSON)));
        scene("field", field);

        add("to the cave", () -> {
            cmd(mc, "gamemode spectator", "tp @s " + (x + 0.5) + " -38 " + (z + 0.5) + " 45 20");
            lockYaw = 45.0F;
            lockPitch = 20.0F;
        }, 5000);
        List<Variant> cave = new ArrayList<>();
        cave.add(module("XRay", null, null));
        cave.add(new Variant("Search ores", () -> {
            Module search = Client.getInstance().moduleManager.getModuleByName("Search");
            ((com.mentalfrostbyte.jello.module.settings.impl.BlockListSetting) search.settingMap.get("Blocks")).setCurrentValue(List.of(
                    net.minecraft.world.level.block.Blocks.COAL_ORE, net.minecraft.world.level.block.Blocks.IRON_ORE,
                    net.minecraft.world.level.block.Blocks.DEEPSLATE_IRON_ORE, net.minecraft.world.level.block.Blocks.DEEPSLATE_DIAMOND_ORE,
                    net.minecraft.world.level.block.Blocks.DEEPSLATE_REDSTONE_ORE, net.minecraft.world.level.block.Blocks.DEEPSLATE_GOLD_ORE,
                    net.minecraft.world.level.block.Blocks.DEEPSLATE_LAPIS_ORE, net.minecraft.world.level.block.Blocks.DEEPSLATE_COPPER_ORE,
                    net.minecraft.world.level.block.Blocks.COPPER_ORE));
            search.setState(true);
        }, () -> Client.getInstance().moduleManager.getModuleByName("Search").setState(false)));
        cave.add(module("Freecam", null, null));
        cave.add(module("HoleESP", null, null));
        cave.add(module("Ore Outlines", null, null));
        cave.add(module("LightOverlay", null, null));
        cave.add(module("TunnelESP", null, null));
        scene("cave", cave);
        add("end", () -> finish(mc), 100);
    }

    /** Every render module off (XRay, for one, turns Fullbright on and leaves it on). */
    private static void renderModulesOff(boolean log) {
        for (Module module : Client.getInstance().moduleManager.getModules()) {
            if (module.getCategory() == com.mentalfrostbyte.jello.module.data.ModuleCategory.RENDER && module.isEnabled()) {
                if (log) {
                    note("was on: " + module.getName());
                }
                module.setState(false);
            }
        }
    }

    private static Variant fresh(Variant variant) {
        return new Variant(variant.name() + ", fresh canvases", () -> {
            Ui6World.devFresh = true;
            variant.on().run();
        }, () -> {
            variant.off().run();
            Ui6World.devFresh = false;
        });
    }

    private static Variant module(String name, String setting, String value) {
        String label = setting == null ? name : name + " " + value;
        return new Variant(label, () -> {
            Module module = Client.getInstance().moduleManager.getModuleByName(name);
            if (module == null) {
                note("no module " + name);
                return;
            }
            if (setting != null) {
                module.setSetting(setting, value);
            }
            module.setState(true);
        }, () -> {
            Module module = Client.getInstance().moduleManager.getModuleByName(name);
            if (module != null) {
                module.setState(false);
            }
        });
    }

    private static void scene(String scene, List<Variant> variants) {
        List<Variant> all = new ArrayList<>();
        all.add(new Variant("off", () -> {
        }, () -> {
        }));
        all.addAll(variants);
        for (int pass = 1; pass <= PASSES; pass++) {
            for (Variant variant : all) {
                String label = scene + " | " + variant.name() + " #" + pass;
                if (skipped(variant)) {
                    continue;
                }
                add("settle " + label, variant.on(), SETTLE_MS);
                add("time " + label, () -> {
                    frameCount = 0;
                    levelAccum = 0;
                    windowStart = Instant.now();
                    recording = true;
                }, TIMED_MS);
                add("report " + label, () -> report(label), 50);
                add("undo " + label, () -> {
                    variant.off().run();
                    renderModulesOff(false);
                }, 50);
            }
        }
        frozenShots(scene, all);
    }

    /** Not in {@code SIGMA_WORLD_BENCH_ONLY} ("|"-separated variant names; "off" always runs). */
    private static boolean skipped(Variant variant) {
        return !ONLY.isEmpty() && !variant.name().equals("off") && !Arrays.asList(ONLY.split("\\|")).contains(variant.name());
    }

    /** Ticks frozen (no idle motion), one shot per variant, for a pixel compare between builds. */
    private static void frozenShots(String scene, List<Variant> all) {
        Minecraft mc = Minecraft.getInstance();
        add("freeze " + scene, () -> {
            cmd(mc, "tick freeze");
            mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
            othersOutfit = "crown gold slime";
            CosmeticsCapture.run("others " + othersOutfit);
        }, 1500);
        for (Variant variant : all) {
            if (skipped(variant)) {
                continue;
            }
            String shotName = (scene + "-" + variant.name()).replaceAll("[^A-Za-z0-9]+", "_");
            add("shot on " + shotName, variant.on(), 1200);
            add("shot " + shotName, () -> shoot(mc, shotName), 600);
            add("shot off " + shotName, () -> {
                variant.off().run();
                renderModulesOff(false);
            }, 300);
        }
        add("unfreeze " + scene, () -> {
            cmd(mc, "tick unfreeze");
            othersOutfit = "feather crown gold slime";
            CosmeticsCapture.run("others " + othersOutfit);
        }, 500);
    }

    private static void fakePlayer(Minecraft mc, String name, double px, double py, double pz, float yaw) {
        UUID id = new UUID(0x5EBE0000L, 2L * fakePlayers + 1);
        RemotePlayer player = new RemotePlayer(mc.level, new GameProfile(id, name)) {
            @Override
            public PlayerSkin getSkin() {
                return DefaultPlayerSkin.get(new UUID(0L, 15L));
            }
        };
        player.setId(-5151 - fakePlayers++);
        player.snapTo(px, py, pz, yaw, 0.0F);
        player.setYHeadRot(yaw);
        player.yHeadRotO = yaw;
        player.setYBodyRot(yaw);
        player.yBodyRotO = yaw;
        mc.level.addEntity(player);
    }

    private static void startStream() {
        try {
            RecordingStream rs = new RecordingStream();
            rs.enable("jdk.ExecutionSample").withPeriod(Duration.ofMillis(1)).withStackTrace();
            rs.enable("jdk.ObjectAllocationSample").with("throttle", "1000/s").withStackTrace();
            rs.onEvent("jdk.ExecutionSample", e -> sample(e, false));
            rs.onEvent("jdk.ObjectAllocationSample", e -> sample(e, true));
            rs.startAsync();
            stream = rs;
        } catch (RuntimeException e) {
            LOGGER.error("[WORLDBENCH] no JFR stream", e);
        }
    }

    private static void sample(RecordedEvent event, boolean alloc) {
        var thread = alloc ? event.getThread("eventThread") : event.getThread("sampledThread");
        if (thread == null || thread.getJavaThreadId() != renderThreadId) {
            return;
        }
        Instant at = event.getStartTime();
        String label = null;
        synchronized (windows) {
            for (Object[] w : windows) {
                if (!at.isBefore((Instant) w[0]) && !at.isAfter((Instant) w[1])) {
                    label = (String) w[2];
                    break;
                }
            }
        }
        if (label == null) {
            return;
        }
        Profile p = profiles.computeIfAbsent(label, k -> new Profile());
        RecordedStackTrace trace = event.getStackTrace();
        if (trace == null) {
            return;
        }
        List<RecordedFrame> frames = trace.getFrames();
        synchronized (p) {
            if (alloc) {
                long weight = event.getLong("weight");
                p.allocTotal += weight;
                String site = null;
                for (RecordedFrame f : frames) {
                    String m = method(f);
                    if (m.startsWith("com.mentalfrostbyte")) {
                        site = m;
                        break;
                    }
                }
                p.allocBySite.merge(site == null ? "(not Jello) " + (frames.isEmpty() ? "?" : method(frames.getFirst())) : site, weight, Long::sum);
                return;
            }
            p.samples++;
            Set<String> seen = new HashSet<>();
            String deepest = null;
            for (RecordedFrame f : frames) {
                String m = method(f);
                if (m.startsWith("com.mentalfrostbyte")) {
                    if (deepest == null) {
                        deepest = m + " <- leaf " + method(frames.getFirst());
                    }
                    if (seen.add(m)) {
                        p.inclusive.merge(m, 1, Integer::sum);
                    }
                }
            }
            if (deepest != null) {
                p.jello++;
                p.leaf.merge(deepest, 1, Integer::sum);
            }
        }
    }

    private static String method(RecordedFrame f) {
        return f.getMethod().getType().getName() + "." + f.getMethod().getName();
    }

    private static void report(String label) {
        recording = false;
        synchronized (windows) {
            windows.add(new Object[]{windowStart, Instant.now(), label});
        }
        int n = frameCount;
        if (n < 3) {
            note(label + ": too few frames (" + n + ")");
            return;
        }
        double[] ms = new double[n - 1];
        double level = 0;
        for (int i = 1; i < n; i++) {
            ms[i - 1] = (frameAt[i] - frameAt[i - 1]) / 1.0E6;
            level += levelNs[i] / 1.0E6;
        }
        double seconds = (frameAt[n - 1] - frameAt[0]) / 1.0E9;
        double allocKb = (allocAt[n - 1] - allocAt[0]) / 1024.0 / (n - 1);
        double cpuMs = (cpuAt[n - 1] - cpuAt[0]) / 1.0E6 / (n - 1);
        Arrays.sort(ms);
        note(String.format(Locale.ROOT, "%-44s %5.0f fps  p50 %6.2f  p90 %6.2f  p99 %6.2f ms  renderLevel %6.3f ms  cpu %6.3f ms  alloc %7.1f KB/frame",
                label, (n - 1) / seconds, ms[ms.length / 2], ms[(int) (ms.length * 0.9)], ms[Math.min(ms.length - 1, (int) (ms.length * 0.99))],
                level / (n - 1), cpuMs, allocKb));
    }

    private static void shoot(Minecraft mc, String name) {
        File file = new File(OUT_DIR, "shots" + TAG + "/" + name + ".png");
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (NativeImage ignored = image) {
                Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
                image.writeToFile(file);
            } catch (IOException e) {
                LOGGER.error("[WORLDBENCH] could not save {}", file, e);
            }
        });
    }

    private static void add(String name, Runnable action, long millis) {
        stages.add(new Stage(name, action, millis));
    }

    private static void run(Minecraft mc) {
        if (mc.gui.screen() instanceof PauseScreen) {
            mc.gui.setScreen(null);
        }
        if (mc.mouseHandler.isMouseGrabbed()) {
            mc.mouseHandler.releaseMouse();
        }
        if (viewLocked && mc.player != null) {
            mc.player.absSnapRotationTo(lockYaw, lockPitch);
            mc.player.yRotO = lockYaw;
            mc.player.xRotO = lockPitch;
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
        LOGGER.info("[WORLDBENCH] {}", line);
        results.add(line);
    }

    private static void finish(Minecraft mc) {
        if (phase == Phase.DONE) {
            return;
        }
        phase = Phase.DONE;
        recording = false;
        try {
            if (stream != null) {
                Thread.sleep(2500); // the stream flushes about once a second
                stream.close();
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        List<String> profileLines = new ArrayList<>();
        synchronized (windows) {
            for (Object[] w : windows) {
                String label = (String) w[2];
                Profile p = profiles.get(label);
                if (p == null) {
                    continue;
                }
                synchronized (p) {
                    profileLines.add(String.format(Locale.ROOT, "== %s: %d samples, %.1f%% with a Jello frame; %.1f MB allocated (sampled)",
                            label, p.samples, p.samples == 0 ? 0.0 : 100.0 * p.jello / p.samples, p.allocTotal / 1048576.0));
                    top(profileLines, "  incl ", p.inclusive, p.samples, 10);
                    top(profileLines, "  leaf ", p.leaf, p.samples, 8);
                    Map<String, Integer> alloc = new LinkedHashMap<>();
                    p.allocBySite.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(8)
                            .forEach(e -> alloc.put(e.getKey(), (int) (e.getValue() / 1024)));
                    alloc.forEach((k, v) -> profileLines.add("  alloc " + v + " KB " + k));
                }
            }
        }
        try {
            Files.createDirectories(new File(OUT_DIR).toPath());
            List<String> all = new ArrayList<>(results);
            all.add("");
            all.addAll(profileLines);
            Files.write(new File(OUT_DIR, "world-bench" + TAG + ".txt").toPath(), all);
        } catch (IOException e) {
            LOGGER.error("[WORLDBENCH] could not write results", e);
        }
        mc.stop();
    }

    private static void top(List<String> out, String prefix, Map<String, Integer> map, int total, int limit) {
        map.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(limit)
                .forEach(e -> out.add(String.format(Locale.ROOT, "%s%5.1f%% %s", prefix, 100.0 * e.getValue() / Math.max(1, total), e.getKey())));
    }
}
