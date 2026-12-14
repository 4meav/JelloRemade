package com.mentalfrostbyte.jello.hud.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.hud.HudLayout;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.hud.editor.HudEditorScreen;
import com.mentalfrostbyte.jello.hud.elements.ArmorElement;
import com.mentalfrostbyte.jello.hud.elements.InventoryElement;
import com.mentalfrostbyte.jello.hud.elements.PotionTimersElement;
import com.mentalfrostbyte.jello.hud.elements.TextElement;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorPreset;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorPresets;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import team.sdhq.eventBus.EventBus;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * DEV ONLY, remove before release (like F2's CompatTestScreen). With {@code SIGMA_HUD_CAPTURE=<dir>} in a dev launch it
 * runs lane V's jello-world HUD scenario on the new client and saves PNGs to {@code <dir>}, then quits:
 * void spectator world at noon facing south, then the HUD modules, a notification, and the HUD editor.
 *
 * <p>The modules are still {@code @InDevelopment}, so the harness forces them on ({@code enabled} plus bus
 * registration), which the normal toggle refuses.
 */
public final class HudCapture {
    private static final String OUT = System.getenv("SIGMA_HUD_CAPTURE");
    /** {@code classic} runs lane V's classic.txt HUD part instead of jello-world.txt. */
    private static final boolean CLASSIC = "classic".equalsIgnoreCase(System.getenv("SIGMA_HUD_CAPTURE_MODE"));
    /** {@code stats} plays a short session (mine, place, fight, travel, a totem and a death) and captures the Stats dashboard. */
    private static final boolean STATS = "stats".equalsIgnoreCase(System.getenv("SIGMA_HUD_CAPTURE_MODE"));
    /** SIGMA_HUD_CAPTURE_MODE=resize: the HUD editor's resizing and its "Reset to Jello defaults" confirm. */
    private static final boolean RESIZE = "resize".equalsIgnoreCase(System.getenv("SIGMA_HUD_CAPTURE_MODE"));
    /** SIGMA_HUD_CAPTURE_MODE=clickgui: the Click GUI (fitting small windows) and the Text element's default place. */
    private static final boolean CLICKGUI = "clickgui".equalsIgnoreCase(System.getenv("SIGMA_HUD_CAPTURE_MODE"));
    private static final String WORLD = "m6-hud-capture";
    private static final String[] JELLO_MODULES = {
            "TabGUI", "ActiveMods", "MiniMap", "KeyStrokes", "Compass", "Coords", "Info HUD", "AutoRespawn", "ChatCleaner", "NoHurtCam"};
    private static final String[] CLASSIC_MODULES = {"TabGUI", "ActiveMods", "ChatCleaner", "AutoRespawn"};

    private record Step(long atMs, Runnable action) {
    }

    private static final List<Step> STEPS = new ArrayList<>();
    private static int stage;
    private static int worldTicks;
    private static long mark;
    private static int next;
    private static int pendingSaves;

    private HudCapture() {
    }

    public static boolean isActive() {
        return OUT != null && FabricLoader.getInstance().isDevelopmentEnvironment();
    }

    public static void init() {
        if (!isActive()) {
            return;
        }
        Client.logger.info("HUD capture: saving to {}", OUT);
        ClientTickEvents.END_CLIENT_TICK.register(HudCapture::tick);
    }

    private static void tick(Minecraft mc) {
        try {
            run(mc);
        } catch (RuntimeException e) {
            Client.logger.error("HUD capture failed at stage {}", stage, e);
            mc.stop();
        }
    }

    private static final long STARTED = System.currentTimeMillis();

    private static void run(Minecraft mc) {
        if (stage < 3 && System.currentTimeMillis() - STARTED > 300_000L) {
            Client.logger.error("HUD capture: timed out at stage {}", stage);
            stage = 3;
            mc.stop();
            return;
        }
        // An unfocused window opens the pause menu; the capture must not wait on it.
        if (stage >= 1 && mc.gui.screen() instanceof PauseScreen) {
            mc.gui.setScreen(null);
        }
        switch (stage) {
            case 0 -> {
                // Wait for the title (or mode switch) screen, after the startup overlay.
                if (mc.gui.overlay() != null || mc.gui.screen() == null) {
                    return;
                }
                // Lane V's fixture options: no clouds, no tutorial toast, render distance 4.
                mc.options.cloudStatus().set(CloudStatus.OFF);
                mc.options.renderDistance().set(4);
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.options.pauseOnLostFocus = false;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                ClientMode mode = CLASSIC ? ClientMode.CLASSIC : ClientMode.JELLO;
                if (Client.getInstance().clientMode != mode) {
                    Client.getInstance().setupClient(mode);
                }
                if (titleHold == 0) {
                    watchListenerErrors();
                    noWorldCheck();
                    titleHold = 1;
                    return;
                }
                if (titleHold <= TITLE_HOLD_TICKS) {
                    titleHold++;
                    return;
                }
                for (Module module : titleHeld) {
                    module.setEnabled(false);
                }
                report("No world: " + titleOn + " M6 modules on for " + TITLE_HOLD_TICKS + " ticks on the title screen, no listener threw",
                        drainListenerErrors());
                if (mc.getLevelSource().levelExists(WORLD)) {
                    mc.createWorldOpenFlows().openWorld(WORLD, mc::stop);
                } else {
                    createVoidWorld(mc);
                }
                stage = 1;
            }
            case 1 -> {
                if (mc.player == null || mc.level == null || mc.gui.screen() != null) {
                    return;
                }
                if (++worldTicks == 40) {
                    command(mc, "gamemode spectator");
                    command(mc, "time set 6000");
                    command(mc, "tp @s 0.5 80 0.5 0 0");
                } else if (worldTicks == 80) {
                    if (STATS) {
                        buildStatsScenario(mc);
                    } else if (RESIZE) {
                        buildResizeScenario(mc);
                    } else if (CLICKGUI) {
                        buildClickGuiScenario(mc);
                    } else {
                        buildScenario(mc);
                    }
                    mark = System.currentTimeMillis();
                    stage = 2;
                }
            }
            case 2 -> {
                long elapsed = System.currentTimeMillis() - mark;
                while (next < STEPS.size() && elapsed >= STEPS.get(next).atMs) {
                    STEPS.get(next++).action.run();
                }
                if (next >= STEPS.size() && pendingSaves == 0) {
                    report("No M6 event listener threw during the rest of the run", drainListenerErrors());
                    stage = 3;
                    mc.stop();
                }
            }
            default -> {
            }
        }
    }

    /**
     * On the title screen, before any world (lane M2's "No world" check): turns each M6 module (GUI, VISX, preview,
     * DVD Simulator) on and off once per mode of a container and per value of each mode setting, the way the ClickGUI
     * can on the main menu, then restores the module. Nothing may throw.
     */
    private static final int TITLE_HOLD_TICKS = 60;
    private static int titleHold;
    /** Modules turned on for the title-screen hold (off before it, so they are turned off after it). */
    private static final List<Module> titleHeld = new ArrayList<>();

    private static void noWorldCheck() {
        List<String> failures = new ArrayList<>();
        List<String> covered = new ArrayList<>();
        int toggles = 0;
        for (Module module : Client.getInstance().moduleManager.getModules()) {
            String type = module.getClass().getName();
            if (!type.startsWith("com.mentalfrostbyte.jello.module.impl.gui.")
                    && !type.startsWith("com.mentalfrostbyte.jello.module.impl.render.visx.")
                    && !type.equals("com.mentalfrostbyte.jello.module.impl.render.DVDSimulator")) {
                continue;
            }
            boolean wasEnabled = module.isEnabled();
            covered.add(module.getName());
            toggleWithoutWorld(module, module.getName(), failures);
            toggles++;
            for (com.mentalfrostbyte.jello.module.settings.Setting<?> setting : module.getSettingMap().values()) {
                if (setting instanceof com.mentalfrostbyte.jello.module.settings.impl.ModeSetting modes) {
                    int original = modes.getModeIndex();
                    for (int i = 0; i < modes.getAvailableModes().size(); i++) {
                        if (i == original) {
                            continue;
                        }
                        String name = module.getName() + " " + modes.getName() + "=" + modes.getAvailableModes().get(i);
                        try {
                            modes.setModeByIndex(i);
                        } catch (Throwable throwable) {
                            failures.add(name + " (mode change) " + throwable.getClass().getSimpleName());
                            Client.logger.error("HUD capture: {} mode change threw with no world", name, throwable);
                            continue;
                        }
                        toggleWithoutWorld(module, name, failures);
                        toggles++;
                    }
                    try {
                        modes.setModeByIndex(original);
                    } catch (Throwable ignored) {
                        // Reported above.
                    }
                }
            }
            try {
                module.setEnabled(wasEnabled);
                // Then on through the hold, so its event handlers run without a world too; its mode settings are
                // stepped while it is on (a container's modes switch while on).
                if (!wasEnabled) {
                    module.setEnabled(true);
                    titleHeld.add(module);
                }
            } catch (Throwable ignored) {
                // Reported by the toggles.
            }
            if (module.isEnabled()) {
                titleOn++;
                for (com.mentalfrostbyte.jello.module.settings.Setting<?> setting : module.getSettingMap().values()) {
                    if (setting instanceof com.mentalfrostbyte.jello.module.settings.impl.ModeSetting modes) {
                        int original = modes.getModeIndex();
                        String name = module.getName() + " " + modes.getName();
                        try {
                            for (int i = 0; i < modes.getAvailableModes().size(); i++) {
                                modes.setModeByIndex(i);
                                modeChangesWhileOn++;
                            }
                            modes.setModeByIndex(original);
                        } catch (Throwable throwable) {
                            failures.add(name + " (stepped while on) " + throwable.getClass().getSimpleName());
                            Client.logger.error("HUD capture: {} threw stepping modes while on with no world", name, throwable);
                        }
                    }
                }
            }
        }
        Client.logger.info("HUD capture: No world: covered {}", String.join(", ", covered));
        failures.addAll(drainListenerErrors());
        report("No world: " + toggles + " toggles and " + modeChangesWhileOn + " mode changes while on, of M6 modules on the"
                + " title screen, none threw", failures);
    }

    private static int titleOn;
    private static int modeChangesWhileOn;

    /** Exceptions the event bus logged (and swallowed) from M6 listeners. */
    private static final List<String> listenerErrors = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static boolean errorWatchWorks;

    /**
     * Lane M1's watch: the event bus logs a listener's exception on {@code Sigma/EventBus} and swallows it, so a
     * try/catch around a toggle cannot see it. An appender collects the ones from M6 classes; a probe proves it.
     */
    private static void watchListenerErrors() {
        org.apache.logging.log4j.core.LoggerContext context =
                (org.apache.logging.log4j.core.LoggerContext) org.apache.logging.log4j.LogManager.getContext(false);
        org.apache.logging.log4j.core.appender.AbstractAppender appender = new org.apache.logging.log4j.core.appender.AbstractAppender(
                "M6ListenerErrors", null, null, true, org.apache.logging.log4j.core.config.Property.EMPTY_ARRAY) {
            @Override
            public void append(org.apache.logging.log4j.core.LogEvent event) {
                String message = event.getMessage().getFormattedMessage();
                if ("Sigma/EventBus".equals(event.getLoggerName()) && isM6(message)) {
                    listenerErrors.add(message.substring(message.lastIndexOf('.') + 1) + " "
                            + (event.getThrown() == null ? "" : event.getThrown().getClass().getSimpleName()));
                }
            }
        };
        appender.start();
        context.getConfiguration().getRootLogger().addAppender(appender, org.apache.logging.log4j.Level.ERROR, null);
        context.updateLoggers();

        // Self-test, so a check that sees no errors means something.
        org.slf4j.LoggerFactory.getLogger("Sigma/EventBus").error("Exception from listener: "
                + "com.mentalfrostbyte.jello.hud.dev.HudCapture#appenderProbe (M6 harness self-test, not an error)");
        errorWatchWorks = listenerErrors.size() == 1;
        listenerErrors.clear();
    }

    private static boolean isM6(String message) {
        return message.contains(".module.impl.gui.") || message.contains(".module.impl.render.visx.")
                || message.contains(".module.impl.render.DVDSimulator") || message.contains(".jello.hud.")
                || message.contains(".managers.NotificationManager");
    }

    private static List<String> drainListenerErrors() {
        List<String> errors = new ArrayList<>(listenerErrors);
        listenerErrors.removeAll(errors);
        if (!errorWatchWorks) {
            errors.add("the listener-error watch did not see its probe");
        }
        return errors;
    }

    private static void report(String passed, List<String> failures) {
        if (failures.isEmpty()) {
            Client.logger.info("HUD capture: PASS {}", passed);
        } else {
            Client.logger.error("HUD capture: FAIL {}: {}", passed, String.join("; ", failures));
        }
    }

    /** On then off, or off then on for a module that is on (HUD modules are on by default). */
    private static void toggleWithoutWorld(Module module, String name, List<String> failures) {
        boolean on = module.isEnabled();
        try {
            module.setEnabled(!on);
            module.setEnabled(on);
        } catch (Throwable throwable) {
            failures.add(name + " " + throwable.getClass().getSimpleName());
            Client.logger.error("HUD capture: {} threw with no world", name, throwable);
            try {
                module.setEnabled(on);
            } catch (Throwable ignored) {
                // Already reported.
            }
        }
    }

    private static void buildScenario(Minecraft mc) {
        STEPS.add(new Step(0, () -> capture(mc, "world_plain")));
        STEPS.add(new Step(200, () -> {
            for (String name : CLASSIC ? CLASSIC_MODULES : JELLO_MODULES) {
                forceEnable(name);
            }
        }));
        if (CLASSIC) {
            STEPS.add(new Step(3200, () -> capture(mc, "classic_hud")));
            STEPS.add(new Step(3300, () -> key(GLFW.GLFW_KEY_DOWN)));
            STEPS.add(new Step(3400, () -> key(GLFW.GLFW_KEY_RIGHT)));
            STEPS.add(new Step(4600, () -> capture(mc, "classic_tabgui_open")));
            STEPS.add(new Step(4800, () -> {
            }));
            return;
        }
        STEPS.add(new Step(500, () -> capture(mc, "hud_t300")));
        STEPS.add(new Step(5200, () -> capture(mc, "hud")));
        STEPS.add(new Step(5300, () -> Client.getInstance().notificationManager.send(new Notification("Capture", "Notification body text"))));
        STEPS.add(new Step(5700, () -> capture(mc, "notify_t400")));
        STEPS.add(new Step(6800, () -> capture(mc, "notify")));
        // Through the KeyManager screen-bind path ("HUD Editor"), not HudEditorScreen.open().
        STEPS.add(new Step(7000, () -> {
            if (!Client.getInstance().guiManager.openScreenByName(HudEditorScreen.SCREEN_NAME)) {
                Client.logger.error("HUD capture: \"{}\" is not a bindable screen", HudEditorScreen.SCREEN_NAME);
            }
        }));
        STEPS.add(new Step(7600, () -> capture(mc, "editor")));
        // Drag KeyStrokes, under the MiniMap (press, move, release in one tick, so the real mouse cannot interfere).
        STEPS.add(new Step(7700, () -> {
            if (SigmaScreenHost.current() != null && SigmaScreenHost.current().getRoot() instanceof HudEditorScreen editor) {
                editor.onClick(85, 460, 0);
                editor.updatePanelDimensions(885, 500);
                editor.onClick2(885, 500, 0);
            }
        }));
        STEPS.add(new Step(8100, () -> capture(mc, "editor_dragged")));
        STEPS.add(new Step(8300, () -> mc.gui.setScreen(null)));
        STEPS.add(new Step(8900, () -> capture(mc, "hud_moved")));
        STEPS.add(new Step(9000, () -> {
            HudLayoutStore.reset("sigma.keystrokes");
            HudLayoutStore.reset("sigma.minimap");
            HudLayoutStore.save();
        }));
        STEPS.add(new Step(9500, () -> capture(mc, "hud_reset")));
        // Scoreboard sidebar: Jello ActiveMods pushes it down when its list reaches it (EventRenderGUI).
        STEPS.add(new Step(9600, () -> {
            command(mc, "scoreboard objectives add m6 dummy");
            command(mc, "scoreboard objectives setdisplay sidebar m6");
            command(mc, "scoreboard players set Alpha m6 3");
            command(mc, "scoreboard players set Beta m6 2");
        }));
        STEPS.add(new Step(10300, () -> capture(mc, "scoreboard")));
        // TabGUI navigation through EventKeyPress (GLFW codes, as lane A fires them).
        STEPS.add(new Step(10400, () -> key(GLFW.GLFW_KEY_DOWN)));
        // Without HQ blur TabGUI's backdrop is a vertical gradient of sampled screen colours (per-vertex colours:
        // needs GL_SMOOTH). The samples ease in over several frames.
        STEPS.add(new Step(10500, () -> {
            key(GLFW.GLFW_KEY_RIGHT);
            GuiManager.get().setHqIngameBlur(false);
        }));
        STEPS.add(new Step(10950, () -> capture(mc, "tabgui_open_no_hq_blur")));
        STEPS.add(new Step(11050, () -> GuiManager.get().setHqIngameBlur(true)));
        STEPS.add(new Step(11300, () -> capture(mc, "tabgui_open")));
        STEPS.add(new Step(11400, () -> key(GLFW.GLFW_KEY_LEFT)));
        STEPS.add(new Step(11500, () -> command(mc, "scoreboard objectives remove m6")));
        // P1 elements: Potion Timers shown with three effects; Player Radar stays hidden (its editor preview).
        STEPS.add(new Step(11600, () -> {
            HudLayout potions = HudLayoutStore.get(HudRegistry.get(PotionTimersElement.ID));
            HudLayoutStore.set(PotionTimersElement.ID, new HudLayout(potions.anchor(), potions.offsetX(), potions.offsetY(), potions.layer(), true));
            command(mc, "effect give @s minecraft:speed 83 1");
            command(mc, "effect give @s minecraft:strength 31");
            command(mc, "effect give @s minecraft:fire_resistance 290");
        }));
        STEPS.add(new Step(12300, () -> capture(mc, "p1_potions")));
        STEPS.add(new Step(12400, HudEditorScreen::open));
        STEPS.add(new Step(13000, () -> capture(mc, "p1_editor")));
        STEPS.add(new Step(13100, () -> {
            mc.gui.setScreen(null);
            HudLayoutStore.reset(PotionTimersElement.ID);
            HudLayoutStore.save();
            command(mc, "effect clear @s");
        }));
        // InfoHUD with a full player model and armour: creative, flying (the world is void), damaged armour.
        STEPS.add(new Step(13200, () -> {
            command(mc, "gamemode creative");
            command(mc, "item replace entity @s armor.head with minecraft:iron_helmet[minecraft:damage=120]");
            command(mc, "item replace entity @s armor.chest with minecraft:diamond_chestplate");
            command(mc, "item replace entity @s armor.legs with minecraft:golden_leggings[minecraft:damage=90]");
            command(mc, "item replace entity @s armor.feet with minecraft:leather_boots");
        }));
        STEPS.add(new Step(13400, () -> {
            if (mc.player != null) {
                mc.player.getAbilities().flying = true;
            }
        }));
        STEPS.add(new Step(14200, () -> capture(mc, "infohud_creative")));
        // P1 Armor and Inventory, shown, with a few stacks in the main inventory.
        STEPS.add(new Step(14250, () -> {
            show(ArmorElement.ID);
            show(InventoryElement.ID);
            command(mc, "item replace entity @s inventory.0 with minecraft:cobblestone 64");
            command(mc, "item replace entity @s inventory.4 with minecraft:diamond_sword[minecraft:damage=1400]");
            command(mc, "item replace entity @s inventory.10 with minecraft:golden_apple 5");
            command(mc, "item replace entity @s inventory.20 with minecraft:ender_pearl 16");
            command(mc, "item replace entity @s inventory.26 with minecraft:oak_log 23");
        }));
        STEPS.add(new Step(14900, () -> capture(mc, "p1_armor_inventory")));
        STEPS.add(new Step(14950, () -> {
            HudLayoutStore.reset(ArmorElement.ID);
            HudLayoutStore.reset(InventoryElement.ID);
            HudLayoutStore.save();
        }));
        STEPS.add(new Step(15000, () -> {
            command(mc, "clear @s");
            command(mc, "gamemode spectator");
        }));
        STEPS.add(new Step(15100, () -> forceEnable("DVD Simulator")));
        STEPS.add(new Step(16100, () -> capture(mc, "dvd")));
        // BrainFreeze: snow over the Jello ClickGUI (lane C1's BrainFreezeOverlay reads the module).
        STEPS.add(new Step(16200, () -> {
            forceEnable("BrainFreeze");
            Client.getInstance().guiManager.openScreenByName("Click GUI");
        }));
        STEPS.add(new Step(17700, () -> capture(mc, "brainfreeze")));
        STEPS.add(new Step(17800, () -> mc.gui.setScreen(null)));
        // The watermark with no Sigma HUD module after it (how the other lanes' harnesses run).
        STEPS.add(new Step(17900, () -> {
            for (Module module : Client.getInstance().moduleManager.getModules()) {
                if (module.enabled) {
                    paused.add(module);
                    module.enabled = false;
                    EventBus.unregister(module);
                    module.onDisable();
                }
            }
        }));
        STEPS.add(new Step(19000, () -> capture(mc, "watermark_only")));
        STEPS.add(new Step(19100, () -> {
            for (Module module : paused) {
                forceEnable(module.getName());
            }
            paused.clear();
        }));
        // P1 Text: shown, then edited through the editor (double-click, type, Enter).
        STEPS.add(new Step(19200, () -> {
            show(TextElement.ID);
            HudEditorScreen.open();
        }));
        STEPS.add(new Step(19800, () -> {
            HudEditorScreen editor = editor();
            SigmaHudElement text = HudRegistry.get(TextElement.ID);
            if (editor == null || text == null) {
                Client.logger.error("HUD capture: no editor or Text element");
                return;
            }
            SigmaHudElement.Size size = text.size();
            HudLayout layout = HudLayoutStore.get(text);
            int x = layout.resolveX(HudState.width(), size.width()) + size.width() / 2;
            int y = layout.resolveY(HudState.height(), size.height()) + size.height() / 2;
            for (int i = 0; i < 2; i++) {
                editor.onClick(x, y, 0);
                editor.onClick2(x, y, 0);
            }
            if (editor.textField() == null) {
                Client.logger.error("HUD capture: double-click did not open the Text format field");
            }
        }));
        STEPS.add(new Step(20000, () -> {
            HudEditorScreen editor = editor();
            if (editor != null) {
                // One layout pass per character, as between real key presses.
                for (char c : "{name}  {x} {y} {z}  {facing}  {fps} FPS".toCharArray()) {
                    editor.charTyped(c);
                    editor.updatePanelDimensions(0, 0);
                }
            }
        }));
        STEPS.add(new Step(20600, () -> capture(mc, "p1_text_editing")));
        // Escape through the screen host, as a real key press: first it leaves the format field, then it closes.
        STEPS.add(new Step(20700, () -> hostEscape(mc)));
        STEPS.add(new Step(20800, () -> {
            HudEditorScreen editor = editor();
            if (editor == null || editor.textField() != null) {
                Client.logger.error("HUD capture: Escape in the format field should leave the field and keep the editor");
            }
            hostEscape(mc);
        }));
        STEPS.add(new Step(21000, () -> {
            if (editor() != null) {
                Client.logger.error("HUD capture: Escape did not close the HUD editor");
                mc.gui.setScreen(null);
            } else {
                Client.logger.info("HUD capture: Escape left the format field, then closed the editor");
            }
        }));
        STEPS.add(new Step(21400, () -> capture(mc, "p1_text")));
        STEPS.add(new Step(21500, () -> {
            HudLayoutStore.reset(TextElement.ID);
            HudLayoutStore.setText(TextElement.ID, TextElement.DEFAULT_FORMAT);
            HudLayoutStore.save();
        }));
        // MusicParticles with a faked song: the playing flag and one loud visualizer frame (no audio, no network).
        STEPS.add(new Step(21600, () -> {
            forceEnable("MusicParticles");
            double[] frame = new double[128];
            java.util.Arrays.fill(frame, 2.0E7);
            Client.getInstance().musicManager.visualizerData.add(frame);
            setMusicPlaying(true);
        }));
        STEPS.add(new Step(22600, () -> capture(mc, "music_particles")));
        STEPS.add(new Step(22700, () -> setMusicPlaying(false)));
        // CR-A-1 suffix in Jello ActiveMods: a dev-only module with a suffix, put straight into ActiveMods' list
        // (not the module registry) and taken out again.
        // No suffix first, then a long one: the row re-sorts to the top and glides there.
        STEPS.add(new Step(22800, () -> activeModsSuffixTest(true)));
        STEPS.add(new Step(23400, () -> capture(mc, "activemods_suffix_before")));
        STEPS.add(new Step(23500, () -> suffixText = "1,234 / 5,000 blocks"));
        STEPS.add(new Step(23650, () -> capture(mc, "activemods_suffix_glide")));
        for (int ms : new int[]{40, 100, 200, 300, 450}) {
            String name = String.format("activemods_seq_reorder_%04d", ms);
            STEPS.add(new Step(23500 + ms + (ms == 150 ? 1 : 0), () -> capture(mc, name)));
        }
        STEPS.add(new Step(24300, () -> capture(mc, "activemods_suffix")));
        STEPS.add(new Step(24400, () -> {
            activeModsSuffixTest(false);
            suffixText = null;
        }));
        // MiniMap over terrain (the void world only shows the empty-map colour): a patch of grass with a pond, a sand
        // shore and a stone road at x/z 2000, built before MiniMap samples it (1.16 samples a chunk once, when its
        // neighbours are loaded), so the map is turned off for the build and on again after. Render distance 8: at
        // lane V's 4 the server never sends the window's -5,-5 corner chunk (circular tracking), the client returns its
        // empty chunk at 0,0 for it, and away from spawn that stalls the map's chunk list (1.16 did the same at 4).
        STEPS.add(new Step(24600, () -> {
            mc.options.renderDistance().set(8);
            mc.options.broadcastOptions(); // the server sends chunks to the client's requested view distance
            setModule("MiniMap", false);
            command(mc, "forceload add 1936 1936 2063 2063");
            command(mc, "tp @s 2000.5 80 2000.5 0 0");
        }));
        STEPS.add(new Step(26600, () -> {
            command(mc, "fill 1936 60 1936 2063 60 2063 minecraft:grass_block");
            command(mc, "fill 1990 60 2010 2030 60 2045 minecraft:sand");
            command(mc, "fill 1994 60 2014 2026 60 2041 minecraft:water");
            command(mc, "fill 1998 60 1936 2003 60 2063 minecraft:stone");
            command(mc, "fill 1950 60 1950 1975 64 1975 minecraft:oak_leaves");
        }));
        STEPS.add(new Step(27600, () -> setModule("MiniMap", true)));
        STEPS.add(new Step(34500, HudCapture::logMiniMapBuffer));
        STEPS.add(new Step(34600, () -> capture(mc, "minimap_terrain")));
        // Same place at render distance 4 (lane V's fixture): the window's corner chunks are never sent; the map must
        // still fill, with those squares in the empty-map colour.
        STEPS.add(new Step(34650, () -> {
            mc.options.renderDistance().set(4);
            mc.options.broadcastOptions();
            setModule("MiniMap", false);
        }));
        STEPS.add(new Step(36650, () -> setModule("MiniMap", true)));
        STEPS.add(new Step(43500, HudCapture::logMiniMapBuffer));
        STEPS.add(new Step(43600, () -> capture(mc, "minimap_terrain_rd4")));
        STEPS.add(new Step(43700, () -> {
            command(mc, "tp @s 0.5 80 0.5 0 0");
            command(mc, "forceload remove all");
            mc.options.renderDistance().set(4);
            mc.options.broadcastOptions();
        }));
        // Ping/TPS element (off by default), under Coords.
        STEPS.add(new Step(44000, () -> setModule("ServerInfo HUD", true)));
        STEPS.add(new Step(46500, () -> capture(mc, "serverinfo")));
        STEPS.add(new Step(46600, () -> setModule("ServerInfo HUD", false)));
        // ActiveMods: a row slides in with its switch-on glow while the rows under it glide down, then slides out.
        STEPS.add(new Step(47000, () -> capture(mc, "activemods_seq_on_0000")));
        STEPS.add(new Step(47100, () -> setModule("AutoReconnect", true)));
        for (int ms : new int[]{40, 80, 120, 160, 200, 260, 330, 450, 700}) {
            String name = String.format("activemods_seq_on_%04d", ms);
            STEPS.add(new Step(47100 + ms, () -> capture(mc, name)));
        }
        STEPS.add(new Step(48500, () -> setModule("AutoReconnect", false)));
        for (int ms : new int[]{40, 80, 120, 160, 200, 260, 330, 450, 700}) {
            String name = String.format("activemods_seq_off_%04d", ms);
            STEPS.add(new Step(48500 + ms, () -> capture(mc, name)));
        }
        // One notification system: a real goto that arrives shows one notice (the pill's own result; no toast, no
        // chat line); the same event twice within a second collapses into one toast with ×2; Notifier's
        // Notifications settings in the ClickGUI.
        STEPS.add(new Step(49500, () -> {
            mc.options.renderDistance().set(8);
            mc.options.broadcastOptions();
            command(mc, "forceload add 1980 1980 2030 2030");
            command(mc, "gamemode survival");
            command(mc, "tp @s 2000.5 61 2000.5 0 0");
        }));
        STEPS.add(new Step(52500, () -> com.mentalfrostbyte.jello.pathing.PathingService.get().goTo(new net.minecraft.core.BlockPos(2000, 61, 2010),
                net.minecraft.world.level.Level.OVERWORLD, com.mentalfrostbyte.jello.pathing.GotoOptions.defaults("Home"))));
        for (int t = 53300; t <= 55700; t += 300) {
            String name = "notify_arrival_" + (t - 52500);
            STEPS.add(new Step(t, () -> {
                Client.logger.info("HUD capture: {} toast(s) shown", Client.getInstance().notificationManager.getNotifications().size());
                capture(mc, name);
            }));
        }
        STEPS.add(new Step(64000, () -> capture(mc, "notify_arrival_late")));
        STEPS.add(new Step(64200, () -> postRange(mc)));
        STEPS.add(new Step(64500, () -> postRange(mc)));
        STEPS.add(new Step(65300, () -> capture(mc, "notify_collapse_x2")));
        STEPS.add(new Step(65500, () -> {
            command(mc, "gamemode spectator");
            command(mc, "tp @s 0.5 80 0.5 0 0");
            command(mc, "forceload remove all");
            mc.options.renderDistance().set(4);
            mc.options.broadcastOptions();
            mc.gui.setScreen(new com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder(net.minecraft.network.chat.Component.literal("Click GUI")));
        }));
        STEPS.add(new Step(67000, HudCapture::openNotifierSettings));
        STEPS.add(new Step(68500, () -> capture(mc, "notify_settings")));
        STEPS.add(new Step(68700, () -> hostEscape(mc)));
        STEPS.add(new Step(69000, () -> {
        }));
    }

    /** A short real session for the Stats dashboard, then the dashboard on Session and on All time. */
    private static void buildStatsScenario(Minecraft mc) {
        STEPS.add(new Step(0, () -> {
            mc.options.renderDistance().set(8);
            mc.options.broadcastOptions();
            command(mc, "forceload add 1980 1980 2030 2100");
            command(mc, "gamemode creative");
            command(mc, "tp @s 2000.5 61 2000.5 0 0");
            command(mc, "spawnpoint @s 2000 61 2000");
            command(mc, "fill 1995 61 1995 2010 66 2100 air");
            command(mc, "fill 1996 60 2000 2004 60 2140 minecraft:grass_block");
            command(mc, "kill @e[type=!player]");
        }));
        String[] ores = {"stone", "coal_ore", "iron_ore", "diamond_ore", "stone", "deepslate"};
        STEPS.add(new Step(1500, () -> {
            for (int i = 0; i < ores.length; i++) {
                command(mc, "setblock " + (1998 + i) + " 61 1997 minecraft:" + ores[i]);
                command(mc, "setblock " + (1998 + i) + " 62 1997 minecraft:" + ores[(i + 2) % ores.length]);
            }
        }));
        for (int i = 0; i < 12; i++) {
            net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(1998 + i % 6, 61 + i / 6, 1997);
            STEPS.add(new Step(2500 + i * 150L, () -> mc.gameMode.startDestroyBlock(pos, net.minecraft.core.Direction.SOUTH)));
        }
        STEPS.add(new Step(4500, () -> command(mc, "item replace entity @s weapon.mainhand with minecraft:stone 64")));
        for (int i = 0; i < 8; i++) {
            net.minecraft.core.BlockPos ground = new net.minecraft.core.BlockPos(2001 + i % 4, 60 + i / 4, 1999);
            STEPS.add(new Step(5000 + i * 200L, () -> mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(ground).add(0, 0.5, 0), net.minecraft.core.Direction.UP, ground, false))));
        }
        STEPS.add(new Step(6600, () -> {
            for (String at : new String[]{"2002.5 61 2002.5", "2003.5 61 2001.5", "1998.5 61 2002.5"}) {
                command(mc, "summon pig " + at + " {NoAI:1b,Health:8f,PersistenceRequired:1b}");
            }
            command(mc, "item replace entity @s weapon.mainhand with minecraft:netherite_sword");
        }));
        for (long t : new long[]{7600, 8800, 10000, 10900}) {
            STEPS.add(new Step(t, () -> {
                java.util.List<net.minecraft.world.entity.animal.pig.Pig> husks = mc.level.getEntitiesOfClass(net.minecraft.world.entity.animal.pig.Pig.class,
                        mc.player.getBoundingBox().inflate(6), net.minecraft.world.entity.LivingEntity::isAlive);
                Client.logger.info("HUD capture: {} pig(s) in reach, session kills {}, dealt {}", husks.size(),
                        com.mentalfrostbyte.jello.stats.StatsTracker.get().span(com.mentalfrostbyte.jello.stats.StatsTracker.Span.SESSION).kills(),
                        com.mentalfrostbyte.jello.stats.StatsTracker.get().span(com.mentalfrostbyte.jello.stats.StatsTracker.Span.SESSION).dealt);
                if (!husks.isEmpty()) {
                    mc.gameMode.attack(mc.player, husks.get(0));
                }
            }));
        }
        STEPS.add(new Step(11000, () -> mc.options.keyUp.setDown(true)));
        STEPS.add(new Step(16000, () -> mc.options.keySprint.setDown(true)));
        STEPS.add(new Step(21000, () -> {
            mc.options.keyUp.setDown(false);
            mc.options.keySprint.setDown(false);
        }));
        STEPS.add(new Step(21500, () -> {
            mc.options.keyUp.setDown(true);
            mc.player.getAbilities().flying = true;
            mc.player.onUpdateAbilities();
            command(mc, "tp @s ~ ~3 ~");
        }));
        STEPS.add(new Step(23000, () -> {
            mc.options.keyUp.setDown(false);
            mc.options.keySprint.setDown(false);
            mc.player.getAbilities().flying = false;
            mc.player.onUpdateAbilities();
        }));
        STEPS.add(new Step(31000, () -> {
            command(mc, "xp add @s 160 points");
            for (int i = 0; i < 4; i++) {
                command(mc, "summon item ~ ~ ~ {Item:{id:\"minecraft:diamond\",count:" + (i + 2) + "}}");
            }
        }));
        STEPS.add(new Step(33000, () -> {
            command(mc, "gamemode survival");
            command(mc, "item replace entity @s weapon.offhand with minecraft:totem_of_undying");
        }));
        STEPS.add(new Step(34000, () -> command(mc, "damage @s 40 minecraft:cactus")));
        STEPS.add(new Step(36500, () -> command(mc, "damage @s 100 minecraft:fall")));
        STEPS.add(new Step(38500, () -> {
            if (mc.player != null && mc.player.isDeadOrDying()) {
                mc.player.respawn();
            }
            mc.gui.setScreen(null);
        }));
        STEPS.add(new Step(41000, () -> command(mc, "gamemode creative")));
        STEPS.add(new Step(61500, () -> {
            command(mc, "tp @s 2000.5 61 2000.5 0 0");
            for (int i = 0; i < ores.length; i++) {
                command(mc, "setblock " + (1998 + i) + " 61 1997 minecraft:" + ores[(i + 3) % ores.length]);
            }
        }));
        for (int i = 0; i < 6; i++) {
            net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(1998 + i, 61, 1997);
            STEPS.add(new Step(62500 + i * 150L, () -> mc.gameMode.startDestroyBlock(pos, net.minecraft.core.Direction.SOUTH)));
        }
        STEPS.add(new Step(63600, () -> mc.options.keyUp.setDown(true)));
        STEPS.add(new Step(67000, () -> mc.options.keyUp.setDown(false)));
        STEPS.add(new Step(69000, () -> com.mentalfrostbyte.jello.gui.impl.jello.stats.StatsScreen.openOn(com.mentalfrostbyte.jello.stats.StatsTracker.Span.SESSION)));
        STEPS.add(new Step(71500, () -> capture(mc, "stats_session")));
        STEPS.add(new Step(72000, () -> com.mentalfrostbyte.jello.gui.impl.jello.stats.StatsScreen.openOn(com.mentalfrostbyte.jello.stats.StatsTracker.Span.SESSION, 9999.0F)));
        STEPS.add(new Step(74500, () -> capture(mc, "stats_session_bottom")));
        STEPS.add(new Step(75000, () -> {
            com.mentalfrostbyte.jello.stats.StatsTracker.get().seedForCapture();
            com.mentalfrostbyte.jello.gui.impl.jello.stats.StatsScreen.openOn(com.mentalfrostbyte.jello.stats.StatsTracker.Span.ALL);
        }));
        STEPS.add(new Step(77500, () -> capture(mc, "stats_alltime")));
        STEPS.add(new Step(78000, () -> com.mentalfrostbyte.jello.gui.impl.jello.stats.StatsScreen.openOn(com.mentalfrostbyte.jello.stats.StatsTracker.Span.ALL, 9999.0F)));
        STEPS.add(new Step(80500, () -> capture(mc, "stats_alltime_bottom")));
        STEPS.add(new Step(81000, () -> com.mentalfrostbyte.jello.gui.impl.jello.stats.StatsScreen.openOn(com.mentalfrostbyte.jello.stats.StatsTracker.Span.ALL, 214.0F)));
        STEPS.add(new Step(83500, () -> capture(mc, "stats_alltime_middle")));
        STEPS.add(new Step(84000, () -> com.mentalfrostbyte.jello.gui.impl.jello.stats.StatsScreen.openOn(com.mentalfrostbyte.jello.stats.StatsTracker.Span.SESSION, 214.0F)));
        STEPS.add(new Step(86500, () -> capture(mc, "stats_session_middle")));
        STEPS.add(new Step(87000, () -> hostEscape(mc)));
        STEPS.add(new Step(87500, () -> {
            command(mc, "forceload remove all");
            mc.options.renderDistance().set(4);
            mc.options.broadcastOptions();
        }));
    }

    private static void postRange(Minecraft mc) {
        Client.getInstance().notificationManager.post(com.mentalfrostbyte.jello.managers.util.notifs.Notice.of(
                com.mentalfrostbyte.jello.managers.util.notifs.NoticeKind.RANGE, "Steve", "Entered render distance"));
    }

    /** What a right-click on Notifier's ClickGUI row does: its settings panel. */
    private static void openNotifierSettings() {
        com.mentalfrostbyte.jello.gui.host.SigmaScreenHost host = com.mentalfrostbyte.jello.gui.host.SigmaScreenHost.current();
        Module notifier = Client.getInstance().moduleManager.getModuleByName("Notifier");
        if (host == null || !(host.getRoot() instanceof com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen gui) || notifier == null) {
            Client.logger.error("HUD capture: no ClickGUI for the Notifier settings");
            return;
        }
        gui.runThisOnDimensionUpdate(() -> {
            gui.addToList(gui.settingGroup = new com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.SettingGroup(
                    gui, "settings", 0, 0, gui.getWidthA(), gui.getHeightA(), notifier));
            gui.settingGroup.setReAddChildren(true);
        });
    }

    /** How many distinct colours MiniMap's map image holds (1: nothing sampled but the empty-map colour). */
    private static void logMiniMapBuffer() {
        if (!(Client.getInstance().moduleManager.getModuleByName("MiniMap") instanceof com.mentalfrostbyte.jello.module.impl.gui.jello.MiniMap map)) {
            return;
        }
        java.nio.ByteBuffer image = map.field23704;
        java.util.Set<Integer> colours = new java.util.HashSet<>();
        if (image != null) {
            for (int i = 0; i + 2 < image.limit(); i += 3) {
                colours.add((image.get(i) & 0xFF) << 16 | (image.get(i + 1) & 0xFF) << 8 | image.get(i + 2) & 0xFF);
            }
        }
        Minecraft mc = mc();
        if (mc.player != null && mc.level != null) {
            net.minecraft.world.level.ChunkPos centre = mc.player.chunkPosition();
            int empty = 0;
            java.util.Set<String> emptyPos = new java.util.LinkedHashSet<>();
            for (int dx = -5; dx < 5; dx++) {
                for (int dz = -5; dz < 5; dz++) {
                    net.minecraft.world.level.chunk.LevelChunk chunk = mc.level.getChunk(centre.x() + dx, centre.z() + dz);
                    if (chunk == null || chunk instanceof net.minecraft.world.level.chunk.EmptyLevelChunk) {
                        empty++;
                        emptyPos.add((centre.x() + dx) + "," + (centre.z() + dz) + "->" + (chunk == null ? "null" : chunk.getPos().toString())
                                + " hasChunk=" + mc.level.getChunkSource().hasChunk(centre.x() + dx, centre.z() + dz));
                    }
                }
            }
            Client.logger.info("HUD capture: MiniMap window: {} of 100 chunks empty, empty positions {}, render distance {}, server view {}",
                    empty, emptyPos, mc.options.renderDistance().get(),
                    mc.getSingleplayerServer() == null ? -1 : mc.getSingleplayerServer().getPlayerList().getViewDistance());
        }
        Client.logger.info("HUD capture: MiniMap on={} player chunk {} image {} bytes, {} chunk handlers, {} distinct colours {}",
                map.isEnabled(), mc().player == null ? null : mc().player.chunkPosition(),
                image == null ? -1 : image.limit(), map.field23716.size(), colours.size(),
                colours.stream().limit(8).map(Integer::toHexString).toList());
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static void setModule(String name, boolean on) {
        Module module = Client.getInstance().moduleManager.getModuleByName(name);
        if (module == null) {
            Client.logger.warn("HUD capture: no module {}", name);
        } else {
            module.setEnabled(on);
        }
    }

    private static final List<Module> paused = new ArrayList<>();

    private static void forceEnable(String name) {
        Module module = Client.getInstance().moduleManager.getModuleByName(name);
        if (module == null) {
            Client.logger.warn("HUD capture: no module {}", name);
            return;
        }
        if (!module.enabled) {
            module.enabled = true;
            EventBus.register(module);
            module.onEnable();
        }
    }

    private static volatile String suffixText;
    private static final Module SUFFIX_TEST = new Module(com.mentalfrostbyte.jello.module.data.ModuleCategory.WORLD,
            "Suffix Test", "HUD capture only") {
        @Override
        public String getSuffix() {
            return suffixText;
        }
    };

    @SuppressWarnings("unchecked")
    private static void activeModsSuffixTest(boolean add) {
        Module activeMods = Client.getInstance().moduleManager.getModuleByName("ActiveMods");
        if (activeMods == null) {
            Client.logger.error("HUD capture: no ActiveMods");
            return;
        }
        try {
            java.lang.reflect.Field listField = activeMods.getClass().getDeclaredField("activeModules");
            listField.setAccessible(true);
            List<Module> list = (List<Module>) listField.get(activeMods);
            if (add) {
                SUFFIX_TEST.enabled = true;
                // Where ActiveMods' name-width sort puts it.
                int width = com.mentalfrostbyte.jello.util.client.render.ResourceRegistry.JelloLightFont20.getWidth(SUFFIX_TEST.getName());
                int index = 0;
                while (index < list.size() && com.mentalfrostbyte.jello.util.client.render.ResourceRegistry.JelloLightFont20
                        .getWidth(list.get(index).getName()) >= width) {
                    index++;
                }
                list.add(index, SUFFIX_TEST);
            } else {
                SUFFIX_TEST.enabled = false;
                list.remove(SUFFIX_TEST);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Client.logger.error("HUD capture: suffix test failed", e);
        }
    }

    private static void setMusicPlaying(boolean playing) {
        try {
            java.lang.reflect.Field field = com.mentalfrostbyte.jello.managers.MusicManager.class.getDeclaredField("playing");
            field.setAccessible(true);
            field.setBoolean(Client.getInstance().musicManager, playing);
        } catch (ReflectiveOperationException e) {
            Client.logger.error("HUD capture: could not fake the music player", e);
        }
    }

    private static void buildResizeScenario(Minecraft mc) {
        STEPS.add(new Step(200, () -> {
            HudLayoutStore.resetAll();
            for (String name : JELLO_MODULES) {
                forceEnable(name);
            }
        }));
        STEPS.add(new Step(3000, HudEditorScreen::open));
        // a few elements at different sizes, by wheel steps
        STEPS.add(new Step(3600, () -> {
            HudEditorScreen editor = editor();
            if (editor != null) {
                editor.wheel(HudRegistry.get("sigma.tabgui"), -2, false);
                editor.wheel(HudRegistry.get("sigma.coords"), 5, false);
                editor.wheel(HudRegistry.get("sigma.compass"), -5, true);
                editor.wheel(HudRegistry.get("sigma.activemods"), 2, false);
            }
        }));
        STEPS.add(new Step(5200, () -> capture(mc, "hud_sizes")));
        // drag KeyStrokes' corner handle (select, press, move, release in one tick so the real mouse cannot interfere);
        // the size label stays up for a moment after the drag
        STEPS.add(new Step(5600, () -> {
            HudEditorScreen editor = editor();
            SigmaHudElement info = HudRegistry.get("sigma.keystrokes");
            if (editor == null || info == null) {
                Client.logger.error("HUD capture: no editor or KeyStrokes");
                return;
            }
            editor.wheel(info, 0, false); // selects it, so its handle shows
            int[] handle = editor.handleOf(info);
            if (handle == null) {
                Client.logger.error("HUD capture: no KeyStrokes handle");
                return;
            }
            int toX = handle[0] + handle[2] * 40;
            int toY = handle[1] + handle[3] * 30;
            editor.onClick(handle[0], handle[1], 0);
            editor.updatePanelDimensions(toX, toY);
            editor.onClick2(toX, toY, 0);
            Client.logger.info("HUD capture: KeyStrokes resized to {}", HudLayoutStore.get(info).scale());
        }));
        STEPS.add(new Step(5900, () -> capture(mc, "hud_resize")));
        STEPS.add(new Step(7400, () -> {
            HudEditorScreen editor = editor();
            if (editor != null) {
                editor.openResetConfirm();
            }
        }));
        STEPS.add(new Step(8100, () -> capture(mc, "hud_reset_confirm")));
        STEPS.add(new Step(8400, () -> {
            HudEditorScreen editor = editor();
            if (editor != null) {
                editor.keyPressed(GLFW.GLFW_KEY_ENTER);
            }
        }));
        STEPS.add(new Step(9200, () -> capture(mc, "hud_reset_done")));
        STEPS.add(new Step(9400, () -> {
            int moved = 0;
            for (SigmaHudElement element : HudRegistry.all()) {
                if (HudLayoutStore.getOverride(element.id()) != null) {
                    moved++;
                }
            }
            report("Reset to Jello defaults left every element at its default", moved == 0 ? List.of() : List.of(moved + " element(s) still have a saved layout"));
        }));
        STEPS.add(new Step(9600, () -> hostEscape(mc)));
    }

    private static List<com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.PanelGroup> clickGuiPanels() {
        List<com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.PanelGroup> panels = new java.util.ArrayList<>();
        if (SigmaScreenHost.current() != null
                && SigmaScreenHost.current().getRoot() instanceof com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen root) {
            for (com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen child : root.getChildren()) {
                if (child instanceof com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.PanelGroup panel) {
                    panels.add(panel);
                }
            }
        }
        return panels;
    }

    private static void buildClickGuiScenario(Minecraft mc) {
        STEPS.add(new Step(200, HudLayoutStore::resetAll));
        STEPS.add(new Step(1000, () -> mc.gui.setScreen(new com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder(
                net.minecraft.network.chat.Component.literal("Click GUI")))));
        STEPS.add(new Step(3500, () -> {
            List<String> outside = new java.util.ArrayList<>();
            List<com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.PanelGroup> panels = clickGuiPanels();
            int w = mc.getWindow().getScreenWidth();
            int h = mc.getWindow().getScreenHeight();
            for (var panel : panels) {
                Client.logger.info("HUD capture: panel {} at {},{} size {}x{} in {}x{}", panel.getCategory(),
                        panel.getXA(), panel.getYA(), panel.getWidthA(), panel.getHeightA(), w, h);
                if (panel.getXA() < 0 || panel.getYA() < 0 || panel.getXA() + panel.getWidthA() > w || panel.getYA() + panel.getHeightA() > h) {
                    outside.add(panel.getCategory().name());
                }
            }
            if (panels.isEmpty()) {
                outside.add("no Click GUI panels found");
            }
            report("Every Click GUI panel is inside the window", outside);
        }));
        STEPS.add(new Step(3600, () -> capture(mc, "clickgui")));
        // each list scrolled to its end, to show the rest of every category is reachable
        STEPS.add(new Step(3900, () -> {
            for (var panel : clickGuiPanels()) {
                panel.modListView.method13512(9999);
            }
        }));
        STEPS.add(new Step(4900, () -> capture(mc, "clickgui_scrolled")));
        STEPS.add(new Step(5100, () -> {
            for (var panel : clickGuiPanels()) {
                panel.modListView.method13512(0);
                if (panel.getCategory() == com.mentalfrostbyte.jello.module.data.ModuleCategory.MOVEMENT) {
                    for (Module module : Client.getInstance().moduleManager.getModuleMap().values()) {
                        if (module.getCategoryBasedOnMode() == panel.getCategory()) {
                            panel.method13508(module);
                            break;
                        }
                    }
                }
            }
        }));
        STEPS.add(new Step(6600, () -> capture(mc, "clickgui_settings")));
        STEPS.add(new Step(7000, () -> mc.gui.setScreen(null)));
        STEPS.add(new Step(7600, HudEditorScreen::open));
        STEPS.add(new Step(9000, () -> capture(mc, "hud_editor_text")));
        STEPS.add(new Step(9400, () -> hostEscape(mc)));
    }

    private static void hostEscape(Minecraft mc) {
        if (mc.gui.screen() instanceof SigmaScreenHost host) {
            host.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE, 0, 0));
        }
    }

    private static HudEditorScreen editor() {
        return SigmaScreenHost.current() != null && SigmaScreenHost.current().getRoot() instanceof HudEditorScreen editor ? editor : null;
    }

    private static void show(String id) {
        HudLayout layout = HudLayoutStore.get(HudRegistry.get(id));
        HudLayoutStore.set(id, new HudLayout(layout.anchor(), layout.offsetX(), layout.offsetY(), layout.layer(), true));
    }

    private static void key(int glfwKey) {
        EventBus.call(new EventKeyPress(glfwKey, false, null));
    }

    /** Runs as the player on the integrated server, without chat feedback (V's captures have no chat). */
    private static void command(Minecraft mc, String command) {
        MinecraftServer server = mc.getSingleplayerServer();
        java.util.UUID id = mc.player.getUUID();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withSuppressedOutput(), command);
            }
        });
    }

    private static void capture(Minecraft mc, String name) {
        pendingSaves++;
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, name));
    }

    private static void save(NativeImage image, String name) {
        try (image) {
            File file = new File(OUT, name + ".png");
            Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
            image.writeToFile(file);
            Client.logger.info("HUD capture: saved {}", file.getAbsolutePath());
        } catch (IOException e) {
            Client.logger.error("HUD capture: could not save {}", name, e);
        } finally {
            pendingSaves--;
        }
    }

    private static void createVoidWorld(Minecraft mc) {
        LevelSettings settings = new LevelSettings(WORLD, GameType.SPECTATOR,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(0L, false, false), provider -> {
            HolderGetter<WorldPreset> presets = provider.lookupOrThrow(Registries.WORLD_PRESET);
            WorldDimensions flat = presets.getOrThrow(WorldPresets.FLAT).value().createWorldDimensions();
            HolderGetter<FlatLevelGeneratorPreset> flats = provider.lookupOrThrow(Registries.FLAT_LEVEL_GENERATOR_PRESET);
            return flat.replaceOverworldGenerator(provider,
                    new FlatLevelSource(flats.getOrThrow(FlatLevelGeneratorPresets.THE_VOID).value().settings()));
        }, mc.gui.screen());
    }
}
