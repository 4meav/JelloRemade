package com.mentalfrostbyte.jello.compat.via;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.via.JelloPortal;
import com.mentalfrostbyte.jello.gui.impl.jello.via.JelloPortalHost;
import com.mentalfrostbyte.jello.gui.impl.jello.via.JelloPortalSlider;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * TODO(release-remove): development-only check of lane VIA's facade and Jello Portal, driven from the client tick
 * ({@code mixin.via.dev.MinecraftViaDevMixin}). Inert unless {@code SIGMA_VIA_TEST} is set in a development launch.
 * <p>It checks the real "ViaFabricPlus absent" state, then installs a simulated ViaFabricPlus backend (the real mod is
 * a download that needs approval) and walks the multiplayer screen: portal shown in Jello mode, slider sets the
 * version and notifies listeners, follows outside changes, keeps clear of a ViaFabricPlus-style header button, shows
 * per-server pins, hides in Classic mode. Logs {@code [VIATEST] PASS/FAIL <step>}; with {@code SIGMA_VIA_TEST_OUT}
 * set, saves {@code HHMM-<step>.png} screenshots and {@code via-test-results.txt} there. Closes the game when done.
 */
public final class ViaDevCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_VIA_TEST") != null;
    private static final @Nullable String OUT_DIR = System.getenv("SIGMA_VIA_TEST_OUT");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");

    private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, @Nullable String shot) {
    }

    private static boolean started;
    private static boolean done;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();
    private static final List<String> heard = new ArrayList<>();
    private static @Nullable SimulatedVia simulated;
    private static @Nullable AbstractWidget fakeVfpButton;
    private static boolean pinShown;

    private ViaDevCheck() {
    }

    /** From the client tick. */
    public static void tick(Minecraft mc) {
        if (!ENABLED || done || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }
        try {
            if (!started) {
                start(mc);
            } else {
                run(mc);
            }
        } catch (Throwable throwable) {
            LOGGER.error("[VIATEST] harness error", throwable);
            finish(mc);
        }
    }

    private static void start(Minecraft mc) {
        if (mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }
        started = true;
        mc.options.pauseOnLostFocus = false;
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.JELLO);
        }
        plan(mc);
    }

    private static void plan(Minecraft mc) {
        add("settle", () -> mc.gui.setScreen(new TitleScreen()), null, 40, null);

        // 1. Real state: no ViaFabricPlus in the dev run.
        check("absent reports native", () -> !ViaCompat.isPresent() && ViaCompat.targetVersion().isNative()
                && ViaCompat.availableVersions().equals(List.of(TargetVersion.NATIVE)) && !ViaCompat.setTargetVersion(TargetVersion.V1_8));
        add("absent hides portal", () -> openMultiplayer(mc), () -> portal(mc) == null && mc.gui.screen() instanceof JoinMultiplayerScreen
                && titleWidget(mc) != null && titleWidget(mc).isVisible(), 40, "absent-no-portal");

        // 2. Simulated ViaFabricPlus, Jello mode.
        add("simulated install", () -> {
            simulated = new SimulatedVia();
            ViaCompat.install(simulated, null);
            ViaCompat.addListener((previous, now) -> heard.add(previous.name() + "->" + now.name()));
            mc.gui.setScreen(new TitleScreen());
        }, null, 5, null);
        check("simulated present", () -> ViaCompat.isPresent() && ViaCompat.targetVersion().isNative());
        add("portal shown", () -> openMultiplayer(mc), () -> {
            JelloPortal portal = portal(mc);
            StringWidget title = titleWidget(mc);
            return portal != null && portal.slider().isVisible() && portal.label().isVisible()
                    && portal.slider().selected().isNative() && title != null && title.isVisible()
                    && title.getX() + mc.font.width(title.getMessage()) <= portal.label().getX();
        }, 40, "portal-native");
        add("slider picks 1.8", () -> {
            heard.clear();
            Objects.requireNonNull(portal(mc)).slider().pick(TargetVersion.V1_8);
        }, () -> simulated.target.equals(TargetVersion.V1_8) && ViaCompat.targetVersion().equalTo(TargetVersion.V1_8)
                && heard.contains("26.4.1->1.8.x") && portal(mc).slider().getMessage().getString().equals("1.8.x"), 40, "portal-1_8");
        add("follows outside change", () -> simulated.change(TargetVersion.V1_12_2),
                () -> portal(mc).slider().selected().equals(TargetVersion.V1_12_2), 40, "portal-follows-1_12_2");
        add("auto-detect stop", () -> {
        }, () -> {
            List<TargetVersion> stops = portal(mc).slider().stops();
            return stops.getLast().isAutoDetect() && stops.stream().allMatch(v -> v.era() == TargetVersion.Era.RELEASE || v.isAutoDetect()
                    || v.equals(ViaCompat.targetVersion()));
        }, 5, null);
        add("keeps clear of ViaFabricPlus button", () -> {
            int width = mc.gui.screen().width;
            fakeVfpButton = Button.builder(Component.literal("ViaFabricPlus"), button -> {
            }).bounds(width - 98 - 5, 5, 98, 20).build();
            portal(mc).addDevWidget(fakeVfpButton);
        }, () -> {
            JelloPortalSlider slider = portal(mc).slider();
            return slider.isVisible() && slider.getX() + slider.getWidth() <= fakeVfpButton.getX() - 2
                    && (!portal(mc).label().isVisible() || portal(mc).label().getX() + portal(mc).label().getWidth() <= slider.getX());
        }, 40, "portal-vfp-button");
        add("pinned server", () -> {
            ServerData server = new ServerData("Pinned", "pinned.example", ServerData.Type.OTHER);
            simulated.pins.put(server, TargetVersion.V1_8);
            portal(mc).tick(server); // the screen's own tick shows the selected entry's pin the same way
            pinShown = TargetVersion.V1_8.equals(portal(mc).shownPin());
        }, () -> pinShown, 5, null);
        add("restore 26.3", () -> portal(mc).slider().pick(TargetVersion.NATIVE),
                () -> simulated.target.isNative(), 20, null);

        // 3. Classic mode keeps ViaFabricPlus' own UI only.
        add("classic hides portal", () -> {
            Client.getInstance().clientMode = ClientMode.CLASSIC;
            openMultiplayer(mc);
        }, () -> mc.gui.screen() instanceof JoinMultiplayerScreen && portal(mc) == null, 40, "classic-no-portal");
        add("back to jello", () -> {
            Client.getInstance().clientMode = ClientMode.JELLO;
            ViaCompat.install(null, null);
            mc.gui.setScreen(new TitleScreen());
        }, null, 40, null);
    }

    // -----------------------------------------------------------------------------------------------------------------

    private static void run(Minecraft mc) {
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
                record(mc, false, current.name() + " (action threw " + throwable + ")", null);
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
        boolean ok;
        try {
            ok = stepTicks >= 20 && step.until().getAsBoolean();
        } catch (Throwable throwable) {
            ok = false;
        }
        if (ok) {
            record(mc, true, step.name() + " (" + stepTicks + " ticks)", step.shot());
            current = null;
        } else if (stepTicks >= Math.max(step.ticks(), 21)) {
            record(mc, false, step.name() + " (timed out after " + stepTicks + " ticks)", step.shot());
            current = null;
        }
    }

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, @Nullable String shot) {
        steps.add(new Step(name, action, until, ticks, shot));
    }

    private static void check(String name, BooleanSupplier condition) {
        add(name, () -> {
        }, condition, 21, null);
    }

    private static void openMultiplayer(Minecraft mc) {
        mc.gui.setScreen(new JoinMultiplayerScreen(new TitleScreen()));
    }

    private static @Nullable JelloPortal portal(Minecraft mc) {
        Screen screen = mc.gui.screen();
        return screen instanceof JelloPortalHost host ? host.sigmaVia$getPortal() : null;
    }

    private static @Nullable StringWidget titleWidget(Minecraft mc) {
        Screen screen = mc.gui.screen();
        if (screen == null) {
            return null;
        }
        for (GuiEventListener child : screen.children()) {
            if (child instanceof StringWidget text && Objects.equals(text.getMessage(), screen.getTitle())) {
                return text;
            }
        }
        return null;
    }

    private static void record(Minecraft mc, boolean pass, String what, @Nullable String shot) {
        String line = (pass ? "PASS " : "FAIL ") + what;
        results.add(line);
        LOGGER.info("[VIATEST] {}", line);
        if (OUT_DIR != null && shot != null) {
            File file = new File(OUT_DIR, LocalTime.now().format(TIME) + "-" + shot + (pass ? "" : "-FAIL") + ".png");
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
        }
    }

    private static void save(NativeImage image, File file) {
        try (image) {
            Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
            image.writeToFile(file);
        } catch (IOException e) {
            LOGGER.error("[VIATEST] could not save {}", file, e);
        }
    }

    private static void finish(Minecraft mc) {
        done = true;
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        String summary = "VIA in-game check: " + passed + "/" + results.size() + " passed";
        LOGGER.info("[VIATEST] {}", summary);
        if (OUT_DIR != null) {
            try {
                List<String> lines = new ArrayList<>(results);
                lines.add(summary);
                Files.createDirectories(new File(OUT_DIR).toPath());
                Files.write(new File(OUT_DIR, "via-test-results.txt").toPath(), lines);
            } catch (IOException e) {
                LOGGER.error("[VIATEST] could not write results", e);
            }
        }
        mc.stop();
    }

    /** TODO(release-remove): the stand-in below for the capture scenes. */
    public static void installSimulated() {
        ViaCompat.install(new SimulatedVia(), null);
    }

    /** Stands in for ViaFabricPlus: the release list, two legacy versions, an April Fools version and auto-detect. */
    private static final class SimulatedVia implements ViaBackend {
        final List<TargetVersion> versions = new ArrayList<>();
        final Map<ServerData, TargetVersion> pins = new IdentityHashMap<>();
        volatile TargetVersion target = TargetVersion.NATIVE;
        private @Nullable ChangeSink sink;

        SimulatedVia() {
            this.versions.add(TargetVersion.of(TargetVersion.Era.BETA_LATER, 14, "b1.7-b1.7.3"));
            this.versions.add(TargetVersion.of(TargetVersion.Era.RELEASE_INITIAL, 78, "1.6.4"));
            for (TargetVersion version : List.of(TargetVersion.V1_7_2, TargetVersion.V1_7_6, TargetVersion.V1_8, TargetVersion.V1_9,
                    TargetVersion.V1_10, TargetVersion.V1_11_1, TargetVersion.V1_12_2, TargetVersion.V1_13_2, TargetVersion.V1_14_4,
                    TargetVersion.V1_15_2, TargetVersion.V1_16_4, TargetVersion.V1_17, TargetVersion.V1_19_3, TargetVersion.V1_20_5,
                    TargetVersion.V1_21, TargetVersion.V1_21_4, TargetVersion.V1_21_5, TargetVersion.V1_21_9, TargetVersion.V26_1,
                    TargetVersion.V26_2, TargetVersion.NATIVE)) {
                this.versions.add(version);
            }
            this.versions.add(TargetVersion.special(1, "3D Shareware", TargetVersion.V1_14_4, 1));
            this.versions.add(TargetVersion.autoDetect(-2, "Auto Detect"));
            this.versions.sort(null);
        }

        void change(TargetVersion version) {
            TargetVersion previous = this.target;
            this.target = version;
            if (this.sink != null) {
                this.sink.changed(previous, version);
            }
        }

        @Override
        public boolean available() {
            return true;
        }

        @Override
        public String status() {
            return "";
        }

        @Override
        public TargetVersion targetVersion() {
            return this.target;
        }

        @Override
        public boolean setTargetVersion(TargetVersion version) {
            if (!this.versions.contains(version)) {
                return false;
            }
            this.change(version);
            return true;
        }

        @Override
        public List<TargetVersion> availableVersions() {
            return List.copyOf(this.versions);
        }

        @Override
        public @Nullable TargetVersion serverVersion(ServerData server) {
            return this.pins.get(server);
        }

        @Override
        public boolean subscribe(ChangeSink sink) {
            this.sink = sink;
            return true;
        }
    }
}
