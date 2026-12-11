package com.mentalfrostbyte.jello.gui.impl.jello.ux.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * TODO(release-remove): lane UX's dev harness, removed at the Phase 2 freeze. Does nothing unless {@code SIGMA_UX_TEST}
 * is set to a comma list of scenarios (spotlight, pill, tour, music, maps). It picks Jello, makes a flat peaceful
 * world {@code uxdev-HHmmss}, then plays each scenario at 1920x1080 GUI scale 2 and at 1280x720 GUI scale 4 with real
 * key and char events where it matters, saving PNGs to {@code SIGMA_UX_TEST_OUT}
 * (default {@code D:/Projects/SigmaRemade-progress/ux}) as {@code HHmm-<feature>-<n>-<size>.png}, then quits.
 */
public final class UxDevHarness {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String ENV = System.getenv("SIGMA_UX_TEST");
    private static final boolean ENABLED = ENV != null && !ENV.isBlank();
    private static final Set<String> SCENARIOS = ENABLED ? Set.of(ENV.toLowerCase().split(",")) : Set.of();
    private static final Path OUT = Path.of(System.getenv().getOrDefault("SIGMA_UX_TEST_OUT", "D:/Projects/SigmaRemade-progress/ux"));
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HHmm");
    /** width, height, GUI scale, file tag. */
    private static final int[][] SIZES = {{1920, 1080, 2}, {1280, 720, 4}};

    /** One scripted step: wait {@code wait} ticks (or until {@code until}), then run. */
    public record Step(int delay, BooleanSupplier until, String label, Consumer<Minecraft> action) {
    }

    private static final List<Step> STEPS = new ArrayList<>();
    private static int setup;
    private static int index;
    private static int waited;
    private static int ticks;
    private static String tag = "";
    private static final StringBuilder TYPING = new StringBuilder();
    private static KeyEvent pendingRelease;

    private UxDevHarness() {
    }

    public static boolean active() {
        return ENABLED;
    }

    public static boolean enabled(String scenario) {
        return SCENARIOS.contains(scenario);
    }

    public static void tick(Minecraft mc) {
        if (!ENABLED) {
            return;
        }
        ticks++;
        if (pendingRelease != null) {
            mc.keyboardHandler.keyPress(mc.getWindow().handle(), 0, pendingRelease);
            pendingRelease = null;
            return;
        }
        if (!TYPING.isEmpty()) {
            mc.keyboardHandler.charTyped(mc.getWindow().handle(), new CharacterEvent(TYPING.charAt(0)));
            TYPING.deleteCharAt(0);
            return;
        }
        if (ticks > 20 * 60 * 12) {
            LOGGER.error("[UX harness] timed out at step {}", index);
            mc.stop();
            return;
        }
        try {
            if (setup < 3) {
                setup(mc);
            } else {
                run(mc);
            }
        } catch (Throwable t) {
            LOGGER.error("[UX harness] step {} failed", index, t);
            shot(mc, "error-" + index);
            index++;
            waited = 0;
        }
    }

    private static void setup(Minecraft mc) throws IOException {
        switch (setup) {
            case 0 -> {
                if (!mc.isGameLoadFinished() || mc.gui.overlay() != null || mc.gui.screen() == null) {
                    return;
                }
                mc.options.pauseOnLostFocus = false;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
                    Client.getInstance().setupClient(ClientMode.JELLO);
                }
                setup = 1;
            }
            case 1 -> {
                deleteOldWorlds(mc);
                String name = "uxdev-" + LocalTime.now().format(DateTimeFormatter.ofPattern("HHmmss"));
                LevelSettings settings = new LevelSettings(name, GameType.SURVIVAL,
                        new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(20261211L, false, false),
                        provider -> provider.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                        new TitleScreen());
                setup = 2;
                waited = 0;
            }
            case 2 -> {
                waited++;
                if (mc.player == null || mc.level == null || mc.gui.screen() != null || waited < 100) {
                    return;
                }
                LOGGER.info("[UX harness] in world; pathing {} ({})", PathingService.get().backendName(), PathingService.get().isAvailable());
                PathingService.get().addListener((previous, current) ->
                        LOGGER.info("[UX harness] path {} -> {} ({})", previous.state(), current.state(), current.message()));
                for (int[] size : SIZES) {
                    String sizeTag = "-" + size[1] + "p-gs" + size[2];
                    STEPS.add(new Step(0, null, "resize " + sizeTag, m -> resize(m, size[0], size[1], size[2], sizeTag)));
                    UxScenarios.add(STEPS, SCENARIOS);
                }
                STEPS.add(new Step(20, null, "quit", Minecraft::stop));
                setup = 3;
                waited = 0;
            }
            default -> {
            }
        }
    }

    private static void run(Minecraft mc) {
        if (index >= STEPS.size()) {
            return;
        }
        Step step = STEPS.get(index);
        waited++;
        if (waited <= step.delay() || (step.until() != null && !step.until().getAsBoolean() && waited < 20 * 90)) {
            return;
        }
        LOGGER.info("[UX harness] step {}: {}", index, step.label());
        index++;
        waited = 0;
        step.action().accept(mc);
    }

    private static void resize(Minecraft mc, int width, int height, int guiScale, String sizeTag) {
        tag = sizeTag;
        mc.getWindow().setWindowed(width, height);
        mc.options.guiScale().set(guiScale);
        mc.resizeGui();
    }

    // ---- helpers for scenarios ----

    public static void type(String text) {
        TYPING.append(text);
    }

    /** A real key press through vanilla's handler; released next tick. {@code key} is an InputConstants key. */
    public static void press(Minecraft mc, int key, int modifiers) {
        KeyEvent event = new KeyEvent(key, 0, modifiers);
        mc.keyboardHandler.keyPress(mc.getWindow().handle(), 1, event);
        pendingRelease = event;
    }

    public static void press(Minecraft mc, int key) {
        press(mc, key, 0);
    }

    public static Object root() {
        SigmaScreenHost host = SigmaScreenHost.current();
        return host == null ? null : host.getRoot();
    }

    public static Module module(String name) {
        return Client.getInstance().moduleManager.getModuleByName(name);
    }

    public static Waypoint waypoint(Minecraft mc, String name, int dx, int dz) {
        for (Waypoint w : WaypointStore.current().all()) {
            if (w.name().equals(name)) {
                return w;
            }
        }
        Waypoint w = Waypoint.create(name, mc.player.blockPosition().offset(dx, 0, dz), mc.level.dimension(), 0xFF3B9BFD, "pin", Waypoint.Type.MANUAL);
        WaypointStore.current().add(w);
        return w;
    }

    public static void shot(Minecraft mc, String what) {
        Path file = OUT.resolve(LocalTime.now().format(HHMM) + "-" + what + tag + ".png");
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
    }

    private static void save(NativeImage image, Path file) {
        try (image) {
            Files.createDirectories(file.getParent());
            image.writeToFile(file);
            LOGGER.info("[UX harness] saved {}", file);
        } catch (IOException e) {
            LOGGER.error("[UX harness] could not save {}", file, e);
        }
    }

    /** SDL modifier bits (26.3 KeyEvent): LCTRL | RCTRL. */
    public static final int CTRL = 0x40;
    public static final int KEY_SPACE = InputConstants.KEY_SPACE;

    private static void deleteOldWorlds(Minecraft mc) throws IOException {
        Path saves = mc.gameDirectory.toPath().resolve("saves");
        if (!Files.isDirectory(saves)) {
            return;
        }
        try (Stream<Path> worlds = Files.list(saves)) {
            for (Path world : worlds.filter(path -> path.getFileName().toString().startsWith("uxdev-")).toList()) {
                try (Stream<Path> files = Files.walk(world)) {
                    for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(path);
                    }
                }
            }
        }
    }
}
