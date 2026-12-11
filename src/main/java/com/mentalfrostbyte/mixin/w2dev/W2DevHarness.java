package com.mentalfrostbyte.mixin.w2dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.MapFrame;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.MapsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.MapsHolder;
import com.mentalfrostbyte.jello.pathing.PathStatus;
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
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * TODO(release-remove): lane W2's dev harness (approved by the integrator for Phase 1, removed at the Phase 2 freeze).
 * <p>Does nothing unless {@code SIGMA_W2_TEST} is set. Then, from the client tick, it plays the Phase 1 card with real
 * mouse events through {@link net.minecraft.client.MouseHandler} (move, press, release next tick):
 * picks Jello, creates a flat peaceful world {@code w2dev-HHmmss} in the run directory (older {@code w2dev-} worlds
 * are deleted first), opens Maps, right-clicks the map to create a waypoint, clicks Add, clicks the new row, clicks
 * Goto, opens the Hub from the editor and watches the path, then visits the Goto, Mine and Settings screens and quits.
 * PNGs go to {@code SIGMA_W2_TEST_OUT} (default {@code D:\Projects\SigmaRemade-progress\w2}) as {@code HHmm-what.png}.
 */
public final class W2DevHarness {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_W2_TEST") != null;
    private static final Path OUT = Path.of(System.getenv().getOrDefault("SIGMA_W2_TEST_OUT", "D:/Projects/SigmaRemade-progress/w2"));
    private static final int TIMEOUT_TICKS = 20 * 60 * 8;
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HHmm");
    /** Optional suffix for the PNG names, e.g. the window size of this run. */
    private static final String TAG = System.getenv().getOrDefault("SIGMA_W2_TEST_TAG", "");

    private static int step;
    private static int wait;
    private static int ticks;
    private static int stepTicks;
    private static @Nullable MouseButtonInfo pendingRelease;
    private static @Nullable UUID created;
    private static String endState = "";
    private static final Set<UUID> before = new HashSet<>();

    private W2DevHarness() {
    }

    public static void tick(Minecraft mc) {
        if (!ENABLED) {
            return;
        }
        ticks++;
        stepTicks++;
        if (pendingRelease != null) {
            mc.mouseHandler.onButton(mc.getWindow().handle(), pendingRelease, 0);
            pendingRelease = null;
            return;
        }
        if (ticks > TIMEOUT_TICKS) {
            LOGGER.error("[W2 harness] timed out at step {}", step);
            shot(mc, "timeout");
            mc.stop();
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        try {
            run(mc);
        } catch (Throwable t) {
            LOGGER.error("[W2 harness] failed at step {}", step, t);
            shot(mc, "error-step" + step);
            step = 99;
            wait = 40;
        }
    }

    private static void next(int waitTicks) {
        step++;
        stepTicks = 0;
        wait = waitTicks;
        LOGGER.info("[W2 harness] step {}", step);
    }

    private static void run(Minecraft mc) throws IOException {
        switch (step) {
            case 0 -> {
                if (!mc.isGameLoadFinished() || mc.gui.overlay() != null || mc.gui.screen() == null) {
                    return;
                }
                mc.options.pauseOnLostFocus = false;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
                    Client.getInstance().setupClient(ClientMode.JELLO);
                }
                next(40);
            }
            case 1 -> {
                deleteOldWorlds(mc);
                String name = "w2dev-" + LocalTime.now().format(DateTimeFormatter.ofPattern("HHmmss"));
                LevelSettings settings = new LevelSettings(name, GameType.SURVIVAL,
                        new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(20261211L, false, false),
                        provider -> provider.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                        new TitleScreen());
                next(20);
            }
            case 2 -> {
                // In the world, no screen, chunks around and the pathing backend installed (first player tick).
                if (mc.player == null || mc.level == null || mc.gui.screen() != null || stepTicks < 100 || !PathingService.get().isAvailable()) {
                    return;
                }
                LOGGER.info("[W2 harness] pathing backend: {} (available {})", PathingService.get().backendName(), PathingService.get().isAvailable());
                for (Waypoint waypoint : WaypointStore.current().all()) {
                    before.add(waypoint.id());
                }
                // The Maps keybind's path: vanilla shows MapsHolder, Sigma swaps in a host that does not pause the game.
                mc.gui.setScreen(new MapsHolder(Component.literal("Jello Maps")));
                next(40);
            }
            case 3 -> {
                shot(mc, "maps-open");
                MapsScreen maps = (MapsScreen) root();
                MapFrame frame = maps.field21036.field20614;
                int cx = frame.method13271() + frame.getWidthA() / 2;
                int cy = frame.method13272() + frame.getHeightA() / 2;
                click(mc, cx + 150, cy - 60, InputConstants.MOUSE_BUTTON_RIGHT);
                next(20);
            }
            case 4 -> {
                shot(mc, "create-popover");
                clickChild(mc, "addButton");
                next(20);
            }
            case 5 -> {
                for (Waypoint waypoint : WaypointStore.current().all()) {
                    if (!before.contains(waypoint.id())) {
                        created = waypoint.id();
                    }
                }
                if (created == null) {
                    throw new IllegalStateException("Add did not create a waypoint");
                }
                shot(mc, "waypoint-added");
                clickChild(mc, "waypoint " + created);
                next(30);
            }
            case 6 -> {
                shot(mc, "editor");
                clickChild(mc, "goto");
                next(60);
            }
            case 7 -> {
                shot(mc, "goto-started");
                LOGGER.info("[W2 harness] status after Goto: {}", PathingService.get().status());
                clickChild(mc, "hub");
                next(30);
            }
            case 8 -> {
                shot(mc, "hub-mid-path-1");
                next(80);
            }
            case 9 -> {
                shot(mc, "hub-mid-path-2");
                next(0);
            }
            case 10 -> {
                PathStatus status = PathingService.get().status();
                if (status.isActive() && stepTicks < 20 * 90) {
                    return;
                }
                endState = status.state().name().toLowerCase();
                LOGGER.info("[W2 harness] path ended: {}", status);
                next(10);
            }
            case 11 -> {
                shot(mc, "hub-" + endState);
                clickChild(mc, "gotoTile");
                next(40);
            }
            case 12 -> {
                shot(mc, "goto-screen");
                clickChild(mc, "back");
                next(30);
            }
            case 13 -> {
                clickChild(mc, "mineTile");
                next(40);
            }
            case 14 -> {
                shot(mc, "mine-screen");
                clickChild(mc, "back");
                next(30);
            }
            case 15 -> {
                clickChild(mc, "settingsTile");
                next(40);
            }
            case 16 -> {
                shot(mc, "settings-screen");
                next(20);
            }
            default -> {
                LOGGER.info("[W2 harness] done, quitting");
                mc.stop();
                step = 100;
                wait = Integer.MAX_VALUE;
            }
        }
    }

    // ---- input ----

    private static CustomGuiScreen root() {
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host == null || host.getRoot() == null) {
            throw new IllegalStateException("No Sigma screen is open");
        }
        return host.getRoot();
    }

    private static void clickChild(Minecraft mc, String name) {
        CustomGuiScreen element = find(root(), name);
        if (element == null) {
            throw new IllegalStateException("No element named '" + name + "' on " + root().getClass().getSimpleName());
        }
        click(mc, element.method13271() + element.getWidthA() / 2.0, element.method13272() + element.getHeightA() / 2.0, InputConstants.MOUSE_BUTTON_LEFT);
    }

    private static @Nullable CustomGuiScreen find(CustomGuiScreen parent, String name) {
        for (CustomGuiScreen child : parent.getChildren()) {
            if (name.equals(child.getName()) && child.isSelfVisible()) {
                return child;
            }
            CustomGuiScreen found = find(child, name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /** Moves the real cursor state, presses now, releases on the next tick. */
    private static void click(Minecraft mc, double x, double y, int button) {
        long handle = mc.getWindow().handle();
        mc.mouseHandler.onMove(handle, x, y, 0.0, 0.0);
        if (mc.mouseHandler.xpos() != x || mc.mouseHandler.ypos() != y) {
            setCursor(mc, x, y);
        }
        MouseButtonInfo info = new MouseButtonInfo(button, 0);
        mc.mouseHandler.onButton(handle, info, 1);
        pendingRelease = info;
        LOGGER.info("[W2 harness] click {} at {},{}", button, (int) x, (int) y);
    }

    private static void setCursor(Minecraft mc, double x, double y) {
        try {
            Field xpos = mc.mouseHandler.getClass().getDeclaredField("xpos");
            Field ypos = mc.mouseHandler.getClass().getDeclaredField("ypos");
            xpos.setAccessible(true);
            ypos.setAccessible(true);
            xpos.setDouble(mc.mouseHandler, x);
            ypos.setDouble(mc.mouseHandler, y);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot move the cursor", e);
        }
    }

    // ---- output ----

    private static void shot(Minecraft mc, String what) {
        Path file = OUT.resolve(LocalTime.now().format(HHMM) + "-" + what + TAG + ".png");
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
    }

    private static void save(NativeImage image, Path file) {
        try (image) {
            Files.createDirectories(file.getParent());
            image.writeToFile(file);
            LOGGER.info("[W2 harness] saved {}", file);
        } catch (IOException e) {
            LOGGER.error("[W2 harness] could not save {}", file, e);
        }
    }

    private static void deleteOldWorlds(Minecraft mc) throws IOException {
        Path saves = mc.gameDirectory.toPath().resolve("saves");
        if (!Files.isDirectory(saves)) {
            return;
        }
        try (Stream<Path> worlds = Files.list(saves)) {
            for (Path world : worlds.filter(path -> path.getFileName().toString().startsWith("w2dev-")).toList()) {
                try (Stream<Path> files = Files.walk(world)) {
                    for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(path);
                    }
                }
            }
        }
    }
}
