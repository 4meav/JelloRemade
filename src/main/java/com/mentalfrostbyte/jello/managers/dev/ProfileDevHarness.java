package com.mentalfrostbyte.jello.managers.dev;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ProfileSwitcher;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.SettingGroup;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.managers.util.profile.ProfileRules;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * TODO(release-remove): development-only in-game check of module presets. With {@code SIGMA_PROFILE_TEST} set in a
 * development launch it adds two profiles at the title screen ("Mining", bound to J, and "PvP", tied to
 * singleplayer), creates a superflat world (joining switches to PvP), switches with the key, by clicking the ClickGUI
 * switcher, and with the key again while KillAura's settings are open (the editors must follow the load); shows the
 * profiles popover with the key and the server rule, and the Keybind Manager with the profile on J; then leaves the
 * world (back to the first profile), removes the two profiles and closes the game. It logs {@code [PROFILETEST] PASS/FAIL <step>} and saves screenshots to {@code SIGMA_PROFILE_TEST_OUT}
 * (default D:/Projects/SigmaRemade-progress/profiles). Installed from the {@code .config} command's constructor (it
 * runs at startup; the harness picks Jello). Inert otherwise.
 */
public final class ProfileDevHarness {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_PROFILE_TEST") != null;
    private static final Path OUT = Path.of(System.getenv().getOrDefault("SIGMA_PROFILE_TEST_OUT", "D:/Projects/SigmaRemade-progress/profiles"));
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HHmm");
    private static final String MINING = "Mining";
    private static final String PVP = "PvP";
    private static final String MINING_KEY = "key.keyboard.j";
    private static final float PVP_RANGE = 6.5F;

    private enum Phase { START, LOADING, RUN, DONE }

    private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
    }

    private static boolean installed;
    private static int guiScaleBefore;
    private static Phase phase = Phase.START;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();
    private static String firstProfile = "Default";
    private static float firstRange;

    private ProfileDevHarness() {
    }

    public static void installIfRequested() {
        if (ENABLED && !installed && FabricLoader.getInstance().isDevelopmentEnvironment()) {
            installed = true;
            ClientTickEvents.END_CLIENT_TICK.register(ProfileDevHarness::tick);
            LOGGER.info("[PROFILETEST] harness installed");
        }
    }

    private static void tick(Minecraft mc) {
        if (phase == Phase.DONE) {
            return;
        }
        try {
            switch (phase) {
                case START -> start(mc);
                case LOADING -> {
                    if (mc.player != null && mc.level != null && mc.gui.screen() == null) {
                        // At once, while the join toast is up.
                        shot(mc, "01-join-toast");
                        record(isCurrent(PVP), "joining singleplayer switched to " + PVP + " (current: " + currentName() + ")");
                        plan();
                        phase = Phase.RUN;
                    }
                }
                case RUN -> run(mc);
                default -> {
                }
            }
        } catch (Throwable throwable) {
            LOGGER.error("[PROFILETEST] harness error", throwable);
            record(false, "harness (" + throwable + ")");
            finish(mc);
        }
    }

    private static void start(Minecraft mc) {
        if (!mc.isGameLoadFinished() || mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }
        mc.options.pauseOnLostFocus = false;
        mc.getWindow().setWindowed(1280, 800);
        guiScaleBefore = mc.options.guiScale().get();
        mc.getTutorial().setStep(TutorialSteps.NONE);
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.JELLO);
        }
        setUpProfiles();

        LevelSettings settings = new LevelSettings("Profile test", GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder;
        try {
            folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "Profile test", "");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        LOGGER.info("[PROFILETEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions(20261213L, false, false),
                provider -> provider.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
        phase = Phase.LOADING;
    }

    /** "Mining" (Fullbright and Tracers on, bound to J) and "PvP" (KillAura on with Range 6.5, tied to singleplayer). */
    private static void setUpProfiles() {
        ProfileManager profiles = ProfileManager.current();
        ModuleManager modules = Client.getInstance().moduleManager;
        KeyManager keys = modules.getKeyManager();
        for (String leftover : List.of(MINING, PVP)) {
            Profile profile = profiles.getConfigByName(leftover);
            if (profile != null) {
                profiles.removeConfig(profile.profileName);
            }
        }
        firstProfile = profiles.getCurrentConfig().profileName;
        firstRange = modules.getModuleByName("KillAura").getNumberValueBySettingName("Range");
        if (profiles.getAllConfigs().size() == 1) {
            record(!ProfileSwitcher.wanted(), "one profile: no ClickGUI switcher (1.16 parity)");
        }

        JsonObject mining = modules.writeModulesOver(null).deepCopy();
        setEnabled(mining, "Fullbright", true);
        setEnabled(mining, "Tracers", true);
        profiles.saveConfig(new Profile(MINING, mining));
        keys.bindProfile(MINING_KEY, MINING);

        JsonObject pvp = modules.writeModulesOver(null).deepCopy();
        setEnabled(pvp, "KillAura", true);
        setOption(pvp, "KillAura", "Range", PVP_RANGE);
        Profile pvpProfile = new Profile(PVP, pvp);
        pvpProfile.servers.add(ProfileRules.SINGLEPLAYER);
        profiles.saveConfig(pvpProfile);
        Client.getInstance().saveClientData();
        record(profiles.getAllConfigs().size() >= 3 && MINING_KEY.equals(keys.getKeybindForProfile(MINING)),
                "set up " + MINING + " (key J) and " + PVP + " (singleplayer rule)");
    }

    private static void plan() {
        // The join's toast waits for the world (ProfileAutoSwitch); give it time to slide in.
        add("join toast", () -> {
        }, null, 15, false);
        add("join toast shot", () -> shot(Minecraft.getInstance(), "01-join-toast"), null, 60, false);

        add("key J switches to " + MINING, () -> Client.getInstance().moduleManager.getKeyManager().press(MINING_KEY),
                () -> isCurrent(MINING) && module("Fullbright").isEnabled(), 20, true);
        add("keybind toast", () -> {
        }, null, 12, false);
        add("keybind toast shot", () -> shot(Minecraft.getInstance(), "02-keybind-toast"), null, 100, false);

        add("open ClickGUI", () -> Minecraft.getInstance().gui.setScreen(new ClickGuiHolder(Component.literal("Click GUI"))),
                () -> clickGui() != null, 40, true);
        add("ClickGUI shows the switcher on " + MINING, () -> {
        }, () -> switcher() != null && MINING.equals(switcher().shownProfile()), 40, true);
        add("open animation", () -> {
        }, null, 30, false);
        add("switcher at the top right", () -> {
        }, () -> switcher().method13271() + switcher().getWidthA() > clickGui().getWidthA() - 20, 2, true);
        add("switcher shot", () -> shot(Minecraft.getInstance(), "03-clickgui-switcher"), null, 2, false);

        add("press on the switcher", () -> press(switcher().pillCenter()), null, 1, false);
        add("clicking the switcher opens the list", () -> release(switcher().pillCenter()),
                () -> switcher() != null && switcher().isOpen(), 10, true);
        // Hover the PvP row so the shot shows the highlight next to Mining's check and J.
        add("hover " + PVP, () -> mouseTo(switcher().rowCenter(PVP)), null, 25, false);
        add("switcher open shot", () -> shot(Minecraft.getInstance(), "04-switcher-open"), null, 2, false);

        add("press on " + PVP, () -> press(switcher().rowCenter(PVP)), null, 1, false);
        add("clicking " + PVP + " in the list switches", () -> release(switcher().rowCenter(PVP)),
                () -> isCurrent(PVP) && Math.abs(module("KillAura").getNumberValueBySettingName("Range") - PVP_RANGE) < 1e-4, 20, true);
        add("switcher follows and closes", () -> {
        }, () -> switcher() != null && PVP.equals(switcher().shownProfile()) && !switcher().isOpen(), 20, true);
        add("ClickGUI toast", () -> mouseTo(640, 780), null, 12, false);
        add("ClickGUI switch shot", () -> shot(Minecraft.getInstance(), "05-switched-in-clickgui"), null, 100, false);

        add("open KillAura settings", () -> {
            ClickGuiScreen gui = clickGui();
            gui.runThisOnDimensionUpdate(() -> {
                gui.addToList(gui.settingGroup = new SettingGroup(gui, "settings", 0, 0, gui.getWidthA(), gui.getHeightA(), module("KillAura")));
                gui.settingGroup.setReAddChildren(true);
            });
        }, null, 40, false);
        add("settings shot", () -> shot(Minecraft.getInstance(), "06-settings-" + PVP.toLowerCase()), null, 2, false);
        add("key J with KillAura's settings open", () -> Client.getInstance().moduleManager.getKeyManager().press(MINING_KEY),
                () -> isCurrent(MINING) && Math.abs(module("KillAura").getNumberValueBySettingName("Range") - firstRange) < 1e-4, 20, true);
        add("editors follow", () -> {
        }, null, 12, false);
        add("settings after shot", () -> shot(Minecraft.getInstance(), "07-settings-after-key"), null, 2, false);
        add("toasts clear", () -> Minecraft.getInstance().gui.setScreen(null), null, 100, false);

        add("open profiles popover", () -> {
            Minecraft.getInstance().gui.setScreen(new ClickGuiHolder(Component.literal("Click GUI")));
        }, () -> clickGui() != null, 40, false);
        // The "more" button at the bottom right (69 x 55 from the corner, 55 x 41).
        add("press on more", () -> press(clickGui().getWidthA() - 41, clickGui().getHeightA() - 34), null, 1, false);
        add("more opens the profiles popover", () -> release(clickGui().getWidthA() - 41, clickGui().getHeightA() - 34),
                () -> clickGui().configButton != null, 10, true);
        add("popover animation", () -> {
        }, null, 40, false);
        add("profiles popover shot", () -> shot(Minecraft.getInstance(), "08-profiles-key-and-rule"), null, 2, false);

        // Sigma units are window pixels: the GUI scale must not move the switcher, and a narrow window moves it
        // below the status pill's box instead of over it. Each size uses the largest GUI scale it allows.
        for (int[] size : new int[][]{{1280, 800, 3}, {800, 600, 2}, {640, 480, 1}, {1280, 800, 0}}) {
            String label = size[0] + "x" + size[1] + (size[2] > 0 ? ", GUI scale " + size[2] : "");
            add("window " + label, () -> resize(size[0], size[1], size[2] > 0 ? size[2] : guiScaleBefore), null, 20, false);
            add("switcher clear of the watermark and status pill at " + label, () -> {
            }, ProfileDevHarness::switcherClear, 30, true);
            if (size[0] == 640) {
                add("narrow: open the list", () -> {
                    press(switcher().pillCenter());
                    release(switcher().pillCenter());
                }, () -> switcher().isOpen(), 5, false);
                add("narrow: pick " + PVP, () -> {
                    press(switcher().rowCenter(PVP));
                    release(switcher().rowCenter(PVP));
                    mouseTo(320, 400);
                }, () -> isCurrent(PVP), 10, false);
                add("narrow: status pill and toast", () -> {
                }, null, 14, false);
                add("narrow window shot", () -> shot(Minecraft.getInstance(), "10-narrow-window"), null, 2, false);
                add("switcher still clear with the status pill showing", () -> {
                }, ProfileDevHarness::switcherClear, 2, true);
            }
        }

        add("Keybind Manager lists " + MINING + " on J", () -> Minecraft.getInstance().gui.setScreen(
                        new com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.KeyboardHolder(Component.literal("Keybind Manager"))),
                () -> com.mentalfrostbyte.jello.gui.impl.jello.ingame.KeyboardScreen.method13328().stream()
                        .anyMatch(target -> MINING.equals(target.profile) && target.method21599() == KeyManager.toGlfwKey(MINING_KEY)), 20, true);
        add("Keybind Manager animation", () -> {
        }, null, 40, false);
        add("Keybind Manager shot", () -> shot(Minecraft.getInstance(), "09-keybind-manager"), null, 2, false);

        add("leave the world restores " + firstProfile, () -> {
            Minecraft mc = Minecraft.getInstance();
            mc.gui.setScreen(null);
            mc.disconnect(new TitleScreen(), false);
        }, () -> Minecraft.getInstance().level == null && isCurrent(firstProfile), 200, true);
        add("first profile settings back", () -> {
        }, () -> Math.abs(module("KillAura").getNumberValueBySettingName("Range") - firstRange) < 1e-4, 20, true);
    }

    /** As SigmaScreenHost's end of tick: the mouse where the user put it, then the press. */
    private static void press(int x, int y) {
        mouseTo(x, y);
        clickGui().onClick(x, y, 0);
    }

    private static void release(int x, int y) {
        mouseTo(x, y);
        clickGui().onClick2(x, y, 0);
    }

    private static void press(int[] at) {
        press(at[0], at[1]);
    }

    private static void release(int[] at) {
        release(at[0], at[1]);
    }

    private static void mouseTo(int[] at) {
        mouseTo(at[0], at[1]);
    }

    private static void resize(int width, int height, int guiScale) {
        Minecraft mc = Minecraft.getInstance();
        mc.getWindow().setWindowed(width, height);
        mc.options.guiScale().set(guiScale);
        mc.resizeGui();
    }

    /** True when the switcher's pill is on screen and clear of the watermark's and the status pill's boxes. */
    private static boolean switcherClear() {
        ProfileSwitcher switcher = switcher();
        ClickGuiScreen gui = clickGui();
        if (switcher == null || gui == null || !switcher.isSettled() || gui.getWidthA() != Minecraft.getInstance().getWindow().getScreenWidth()) {
            return false;
        }
        int w = gui.getWidthA();
        int h = gui.getHeightA();
        List<int[]> boxes = new ArrayList<>();
        boxes.add(new int[]{0, 0, 170, 104});
        StatusPill pill = StatusPill.INSTANCE;
        HudLayout layout = HudLayoutStore.get(pill);
        if (layout.shown()) {
            SigmaHudElement.Size size = pill.size();
            boxes.add(new int[]{layout.resolveX(w, size.width()), layout.resolveY(h, size.height()), size.width(), size.height()});
        }
        int[] b = switcher.pillBounds();
        for (int[] box : boxes) {
            if (b[0] < box[0] + box[2] && b[0] + b[2] > box[0] && b[1] < box[1] + box[3] && b[1] + b[3] > box[1]) {
                return false;
            }
        }
        boolean clear = b[0] >= 0 && b[0] + b[2] <= w && b[1] + b[3] <= h;
        if (clear) {
            LOGGER.info("[PROFILETEST] pill at x={} y={} w={} h={} in {}x{}, GUI scale {}", b[0], b[1], b[2], b[3], w, h,
                    Minecraft.getInstance().getWindow().getGuiScale());
        }
        return clear;
    }

    /** Puts the game's mouse position (which the Sigma host reads every tick) at window pixel (x, y). */
    private static void mouseTo(int x, int y) {
        try {
            java.lang.reflect.Field xpos = net.minecraft.client.MouseHandler.class.getDeclaredField("xpos");
            java.lang.reflect.Field ypos = net.minecraft.client.MouseHandler.class.getDeclaredField("ypos");
            xpos.setAccessible(true);
            ypos.setAccessible(true);
            xpos.setDouble(Minecraft.getInstance().mouseHandler, x);
            ypos.setDouble(Minecraft.getInstance().mouseHandler, y);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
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
            LOGGER.info("[PROFILETEST] step {}", current.name());
            try {
                current.action().run();
            } catch (Throwable throwable) {
                LOGGER.error("[PROFILETEST] step {} threw", current.name(), throwable);
                record(false, current.name() + " (action threw " + throwable + ")");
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
        boolean done = step.until().getAsBoolean();
        if (done || stepTicks >= step.ticks()) {
            if (!done && switcher() != null) {
                LOGGER.info("[PROFILETEST] switcher at x={} y={} w={}, screen {}x{}", switcher().method13271(), switcher().method13272(),
                        switcher().getWidthA(), clickGui().getWidthA(), clickGui().getHeightA());
            }
            if (step.report()) {
                record(done, step.name() + (done ? "" : " (timed out after " + stepTicks + " ticks; current " + currentName() + ")"));
            }
            current = null;
        }
    }

    // ---- helpers ----

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
        steps.add(new Step(name, action, until, ticks, report));
    }

    private static Module module(String name) {
        return Client.getInstance().moduleManager.getModuleByName(name);
    }

    private static boolean isCurrent(String name) {
        Profile profile = ProfileManager.current() != null ? ProfileManager.current().getCurrentConfig() : null;
        return profile != null && profile.profileName.equalsIgnoreCase(name);
    }

    private static String currentName() {
        Profile profile = ProfileManager.current() != null ? ProfileManager.current().getCurrentConfig() : null;
        return profile != null ? profile.profileName : "none";
    }

    private static @Nullable ClickGuiScreen clickGui() {
        SigmaScreenHost host = SigmaScreenHost.current();
        CustomGuiScreen root = host != null ? host.getRoot() : null;
        return root instanceof ClickGuiScreen gui ? gui : null;
    }

    private static @Nullable ProfileSwitcher switcher() {
        ClickGuiScreen gui = clickGui();
        return gui != null ? gui.profileSwitcher : null;
    }

    private static @Nullable JsonObject entry(JsonObject config, String module) {
        for (JsonElement element : config.getAsJsonArray("mods")) {
            if (element.isJsonObject() && module.equals(element.getAsJsonObject().get("name").getAsString())) {
                return element.getAsJsonObject();
            }
        }
        return null;
    }

    private static void setEnabled(JsonObject config, String module, boolean enabled) {
        JsonObject entry = entry(config, module);
        if (entry != null) {
            entry.addProperty("enabled", enabled);
        }
    }

    private static void setOption(JsonObject config, String module, String option, float value) {
        JsonObject entry = entry(config, module);
        if (entry == null || !entry.has("options")) {
            return;
        }
        for (JsonElement element : entry.getAsJsonArray("options")) {
            if (option.equals(element.getAsJsonObject().get("name").getAsString())) {
                element.getAsJsonObject().addProperty("value", value);
            }
        }
    }

    private static void record(boolean pass, String what) {
        String line = (pass ? "PASS " : "FAIL ") + what;
        results.add(line);
        LOGGER.info("[PROFILETEST] {}", line);
    }

    private static void shot(Minecraft mc, String what) {
        Path file = OUT.resolve(LocalTime.now().format(HHMM) + "-" + what + ".png");
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
    }

    private static void save(NativeImage image, Path file) {
        try (image) {
            Files.createDirectories(file.getParent());
            image.writeToFile(file);
            LOGGER.info("[PROFILETEST] saved {}", file);
        } catch (IOException e) {
            LOGGER.error("[PROFILETEST] could not save {}", file, e);
        }
    }

    /** Puts the dev profiles back as they were: the first profile current, the test profiles and their key gone. */
    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        try {
            ProfileManager profiles = ProfileManager.current();
            Profile first = profiles.getConfigByName(firstProfile);
            if (first != null && profiles.getCurrentConfig() != first) {
                profiles.loadConfig(first);
            }
            for (String name : List.of(MINING, PVP)) {
                Profile profile = profiles.getConfigByName(name);
                if (profile != null) {
                    profiles.removeConfig(profile.profileName);
                }
            }
            Client.getInstance().moduleManager.getKeyManager().unbindProfile(MINING);
            Client.getInstance().saveClientData();
            Files.deleteIfExists(profiles.getDirectory().resolve(MINING + ".profile"));
            Files.deleteIfExists(profiles.getDirectory().resolve(PVP + ".profile"));
        } catch (IOException | RuntimeException exception) {
            LOGGER.error("[PROFILETEST] cleanup failed", exception);
        }
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        LOGGER.info("[PROFILETEST] {}/{} passed", passed, results.size());
        for (String line : results) {
            LOGGER.info("[PROFILETEST] result: {}", line);
        }
        try {
            Files.createDirectories(OUT);
            List<String> lines = new ArrayList<>(results);
            lines.add(passed + "/" + results.size() + " passed");
            Files.write(OUT.resolve("profile-test-results.txt"), lines);
        } catch (IOException e) {
            LOGGER.error("[PROFILETEST] could not write results", e);
        }
        mc.stop();
    }
}
