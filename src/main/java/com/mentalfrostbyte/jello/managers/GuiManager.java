package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.google.gson.JsonParseException;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.atlas.AtlasEntry;
import com.mentalfrostbyte.jello.event.impl.game.render.EventRender2DOffset;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.combined.holders.NoAddonHolder;
import com.mentalfrostbyte.jello.gui.combined.impl.LoadingScreen;
import com.mentalfrostbyte.jello.gui.combined.impl.ModeStart;
import com.mentalfrostbyte.jello.gui.combined.impl.SwitchScreen;
import com.mentalfrostbyte.jello.gui.host.MenuBlur;
import com.mentalfrostbyte.jello.gui.host.PlaceholderScreen;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.BaritoneHubHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.BirdHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.CreditsHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.JelloOptionsHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.KeyboardHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.MapsHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.SnakeHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.SpotlightHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.ui6.Ui6SpotlightScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.options.buttons.JelloOptionsButton;
import com.mentalfrostbyte.jello.gui.impl.jello.schematic.SchematicsHolder;
import com.mentalfrostbyte.jello.hud.Watermark;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.mixin.gui.LoadingOverlayAccessor;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mojang.blaze3d.platform.Window;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Overlay;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;
import team.sdhq.eventBus.EventBus;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.Supplier;

/**
 * Sigma's screen registry and the public face of the screen host.
 *
 * <p>The old class ran a screen stack in parallel to vanilla's and pulled input from patched GLFW
 * callbacks. In the port a single {@link SigmaScreenHost} (a vanilla {@code Screen}) hosts the
 * Sigma root and owns input and drawing; this class keeps the old public API as a facade over it:
 * <ul>
 *   <li>vanilla "holder" screens are swapped for their Sigma screen as they are set
 *       ({@code mixin.gui.GuiMixin} calls {@link #replaceVanillaScreen});</li>
 *   <li>{@link #handleScreen(Screen)} navigates inside the host ({@code SigmaScreenHost.setRoot});</li>
 *   <li>{@link #scaleFactor}, blur flags and UI-config persistence work as before.</li>
 * </ul>
 * Sigma screens owned by other lanes are registered by class name, so a screen that is not ported
 * yet falls back to a {@link PlaceholderScreen} instead of breaking the build.
 */
public class GuiManager {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final Map<Class<? extends net.minecraft.client.gui.screens.Screen>, String> screenToScreenName = new HashMap<>();
    /** Vanilla holder class to the fully qualified name of the Sigma screen that replaces it. */
    private static final Map<Class<? extends net.minecraft.client.gui.screens.Screen>, String> replacementScreens = new HashMap<>();
    /** Framebuffer pixels per window pixel (HiDPI), as before: {@code max(fbW / winW, fbH / winH)}. */
    public static float scaleFactor = 1.0F;
    private static boolean hidpiCocoa = true;
    /** Keep vanilla's title screen instead of the Sigma main menu (for modpacks). Also {@code -Dsigma.vanillaTitleScreen=true}. */
    private static boolean vanillaTitleScreen = Boolean.getBoolean("sigma.vanillaTitleScreen");
    private static final boolean VANILLA_LOADING = Boolean.getBoolean("sigma.vanillaLoading");

    private static final String JELLO_MAIN_MENU = "com.mentalfrostbyte.jello.gui.impl.jello.mainmenu.MainMenuScreen";
    private static final String CLASSIC_MAIN_MENU = "com.mentalfrostbyte.jello.gui.impl.classic.mainmenu.ClassicMainScreen";
    private static final String JELLO = "com.mentalfrostbyte.jello.gui.impl.jello.ingame.";
    /** C2: the Jello Multiplayer screen; replaces vanilla's server list while Jello Settings' switch is on. */
    private static final String JELLO_MULTIPLAYER = "com.mentalfrostbyte.jello.gui.impl.jello.multiplayer.JelloMultiplayerScreen";

    /** Which screen set {@link #replacementScreens} holds; follows {@code Client.clientMode} (see {@link #syncScreenSet}). */
    private static boolean classicScreens;

    private static GuiManager instance;

    static {
        registerJello();
    }

    public double field41347;
    /** Mouse position in window pixels, clamped, as of the last host frame. */
    public int[] field41354 = new int[2];
    /** True when the last host frame dispatched a scroll. */
    public boolean field41357;
    private boolean guiBlur = true;
    /** "Menu Blur" (Jello options): Sigma's blur behind the pause menu and container screens ({@link MenuBlur}). Jello only. */
    private boolean menuBlur = true;
    private boolean hqIngameBlur = true;

    public GuiManager() {
        instance = this;
        updateScaleFactor();
        if (!blurGuardRegistered) {
            blurGuardRegistered = true;
            ClientTickEvents.END_CLIENT_TICK.register(minecraft -> SigmaScreenHost.guardBlur(false));
            SigmaFrame.addWorldPassListener(MenuBlur::update);
            ModeStart.init(); // b5-splash: Ctrl held while Jello loads skips the remembered mode
        }
    }

    private static boolean blurGuardRegistered;

    /** The manager instance: the one {@code Client} built, or a new one before {@code Client} exists. */
    public static GuiManager get() {
        if (instance == null) {
            new GuiManager();
        }

        return instance;
    }

    // ---- client mode ----

    public static ClientMode getClientMode() {
        return Client.getInstance().clientMode;
    }

    /**
     * Keeps the registry on the screen set of the current mode. PORT: the old {@code Client.setupClient}
     * called {@link #useClassic}/{@link #useJello}; now the lookup follows {@code Client.clientMode} itself.
     * Calling {@code useX} explicitly stays harmless.
     */
    private static void syncScreenSet() {
        boolean classic = getClientMode() == ClientMode.CLASSIC;
        if (classic != classicScreens) {
            if (classic) {
                get().useClassic();
            } else {
                get().useJello();
            }
        }
    }

    // ---- registry ----

    private static void registerJello() {
        classicScreens = false;
        replacementScreens.clear();
        replacementScreens.put(TitleScreen.class, JELLO_MAIN_MENU);
        replacementScreens.put(ClickGuiHolder.class, JELLO + "clickgui.ClickGuiScreen");
        replacementScreens.put(KeyboardHolder.class, JELLO + "KeyboardScreen");
        replacementScreens.put(MapsHolder.class, JELLO + "MapsScreen");
        // W2-2: W2's Baritone Hub (registered here because syncScreenSet clears registerReplacement entries).
        replacementScreens.put(BaritoneHubHolder.class, "com.mentalfrostbyte.jello.gui.impl.jello.baritone.hub.BaritoneHubScreen");
        replacementScreens.put(SnakeHolder.class, JELLO + "SnakeGameScreen");
        replacementScreens.put(BirdHolder.class, JELLO + "BirdGameScreen");
        replacementScreens.put(SpotlightHolder.class, JELLO + "SpotlightScreen");
        replacementScreens.put(JelloOptionsHolder.class, JELLO + "options.JelloOptions");
        replacementScreens.put(CreditsHolder.class, JELLO + "options.CreditsScreen");
        screenToScreenName.put(ClickGuiHolder.class, "Click GUI");
        screenToScreenName.put(KeyboardHolder.class, "Keybind Manager");
        screenToScreenName.put(MapsHolder.class, "Jello Maps");
        screenToScreenName.put(BaritoneHubHolder.class, "Baritone Hub");
        screenToScreenName.put(SnakeHolder.class, "Snake");
        screenToScreenName.put(BirdHolder.class, "Bird");
        screenToScreenName.put(SpotlightHolder.class, "Spotlight");
        replacementScreens.put(SchematicsHolder.class, "com.mentalfrostbyte.jello.gui.impl.jello.schematic.SchematicsScreen");
        screenToScreenName.put(SchematicsHolder.class, "Schematics");
        replacementScreens.put(com.mentalfrostbyte.jello.gui.impl.jello.replay.ReplaysHolder.class, "com.mentalfrostbyte.jello.gui.impl.jello.replay.ReplaysScreen");
        screenToScreenName.put(com.mentalfrostbyte.jello.gui.impl.jello.replay.ReplaysHolder.class, "Replays");
        replacementScreens.put(JoinMultiplayerScreen.class, JELLO_MULTIPLAYER);
        screenToScreenName.put(JoinMultiplayerScreen.class, "Jello Multiplayer");
        // M6: the Stats dashboard (session, today and all-time stats).
        replacementScreens.put(com.mentalfrostbyte.jello.gui.impl.jello.stats.StatsHolder.class, "com.mentalfrostbyte.jello.gui.impl.jello.stats.StatsScreen");
        screenToScreenName.put(com.mentalfrostbyte.jello.gui.impl.jello.stats.StatsHolder.class, "Stats");
        // M5: the Screenshots manager (bindable, unbound by default).
        replacementScreens.put(com.mentalfrostbyte.jello.gui.impl.jello.screenshots.ScreenshotsHolder.class, "com.mentalfrostbyte.jello.gui.impl.jello.screenshots.ScreenshotsScreen");
        screenToScreenName.put(com.mentalfrostbyte.jello.gui.impl.jello.screenshots.ScreenshotsHolder.class, "Screenshots");
    }

    public void useClassic() {
        classicScreens = true;
        replacementScreens.clear();
        replacementScreens.put(TitleScreen.class, CLASSIC_MAIN_MENU);
        replacementScreens.put(ClickGuiHolder.class, "com.mentalfrostbyte.jello.gui.impl.classic.clickgui.ClassicClickGui");
    }

    public void useJello() {
        registerJello();
    }

    /** Registers (or overrides) the Sigma screen for a vanilla holder. For screens added after the port. */
    public static void registerReplacement(Class<? extends net.minecraft.client.gui.screens.Screen> holder, Class<? extends Screen> screen, String displayName) {
        replacementScreens.put(holder, screen.getName());
        if (displayName != null) {
            screenToScreenName.put(holder, displayName);
        }
    }

    /** The Sigma screen class registered for a holder, or null when none is registered or it is not ported yet. */
    @SuppressWarnings("unchecked")
    private static Class<? extends Screen> replacementClass(Class<?> holder) {
        String name = replacementScreens.get(holder);
        if (name == null) {
            return null;
        }

        try {
            Class<?> type = Class.forName(name, true, GuiManager.class.getClassLoader());
            return Screen.class.isAssignableFrom(type) ? (Class<? extends Screen>) type : null;
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    private static Supplier<Screen> factoryFor(Class<? extends Screen> type) {
        return () -> {
            try {
                return type.getConstructor().newInstance();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Error creating replacement screen " + type.getName(), e);
            }
        };
    }

    /** A factory for the Sigma screen that replaces this vanilla screen, a placeholder if it is not ported yet, or null. */
    private static Supplier<? extends Screen> replacementFactory(net.minecraft.client.gui.screens.Screen screen) {
        syncScreenSet();
        if (!replacementScreens.containsKey(screen.getClass())) {
            return null;
        }
        if (screen instanceof JoinMultiplayerScreen && !com.mentalfrostbyte.jello.gui.impl.jello.settings.JelloUiPrefs.customMultiplayer()) {
            return null; // C2: Jello Settings > "Jello Multiplayer" off keeps vanilla's server list.
        }

        Class<? extends Screen> type = replacementClass(screen.getClass());
        if (type != null) {
            return factoryFor(type);
        }

        String title = screen instanceof TitleScreen ? "Main Menu" : screenToScreenName.getOrDefault(screen.getClass(), screen.getTitle().getString());
        return () -> new PlaceholderScreen(title);
    }

    /**
     * The old static lookup: the Sigma screen that replaces a vanilla screen, or null.
     * {@code SwitchScreen} while no client mode has been chosen.
     */
    public static Screen handleScreen(net.minecraft.client.gui.screens.Screen screen) {
        if (screen == null) {
            return null;
        } else if (getClientMode() == ClientMode.INDETERMINATE) {
            return new SwitchScreen();
        } else {
            Supplier<? extends Screen> factory = replacementFactory(screen);
            if (factory == null) {
                return null;
            }

            try {
                return factory.get();
            } catch (RuntimeException e) {
                LOGGER.error("Error creating replacement screen", e);
                return null;
            }
        }
    }

    /**
     * Called for every screen vanilla is about to show. Returns the screen to show instead: a
     * {@link SigmaScreenHost} for registered holders and the title screen, {@link NoAddonHolder} for the
     * NOADDONS title screen, otherwise the screen itself.
     */
    public static net.minecraft.client.gui.screens.Screen replaceVanillaScreen(net.minecraft.client.gui.screens.Screen screen) {
        screen = com.mentalfrostbyte.jello.studio.StudioEntry.swap(screen);
        screen = com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen.swap(screen);
        screen = com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens.swap(screen); // B5-AI-UX: the Baritone Hub holder opens the Jello AI Hub
        if (screen == null || screen instanceof SigmaScreenHost) {
            return screen;
        }

        boolean title = screen instanceof TitleScreen && !(screen instanceof NoAddonHolder);
        ClientMode clientMode = getClientMode();
        if (title && clientMode == ClientMode.INDETERMINATE) {
            // b5-splash: a mode kept with "Remember my choice" starts without asking (the loading screen said so),
            // unless Ctrl was held while Jello loaded; then this is the first screen with that mode's menus.
            ClientMode remembered = ModeStart.rememberedStart();
            if (remembered != null) {
                LOGGER.info("Starting the remembered mode {}", remembered);
                Client.getInstance().setupClient(remembered);
                return replaceVanillaScreen(screen);
            }
            // The old code showed SwitchScreen for any screen until a mode was picked; the title
            // screen is the only one reachable before that in practice. Holder screens (opened by
            // the dev key before a mode exists) still go through the registry below.
            return new SigmaScreenHost(new SwitchScreen(), SwitchScreen::new, screen);
        }

        if (screen instanceof PauseScreen && !(screen instanceof JelloOptionsButton)) {
            // The pause menu with the "Jello for Sigma Options" button (old method33457).
            try {
                return new JelloOptionsButton();
            } catch (RuntimeException e) {
                LOGGER.error("Error creating the Sigma pause menu", e);
                return screen;
            }
        }

        if (title) {
            if (clientMode == ClientMode.NOADDONS) {
                return new NoAddonHolder();
            }

            if (vanillaTitleScreen) {
                return screen;
            }
        }

        if (screen instanceof MapsHolder && AtlasEntry.replacesMaps()) {
            return AtlasEntry.screen(); // Jello Atlas is the client's map
        }

        Supplier<? extends Screen> factory = replacementFactory(screen);
        if (factory == null) {
            return screen;
        }

        try {
            if (screen instanceof SpotlightHolder && clientMode == ClientMode.JELLO) {
                return new Ui6SpotlightScreen(); // a UI 6 screen: it needs no Sigma host
            }

            return new SigmaScreenHost(factory.get(), factory, screen);
        } catch (RuntimeException e) {
            LOGGER.error("Error creating replacement screen for {}", screen.getClass().getName(), e);
            return screen;
        }
    }

    /**
     * Called by {@code mixin.gui.GuiMixin} from {@code Gui.setOverlay}: vanilla's resource-reload
     * overlay becomes Sigma's {@link LoadingScreen}, as in the old client. {@code -Dsigma.vanillaLoading=true}
     * keeps vanilla's.
     */
    public static Overlay replaceVanillaOverlay(Overlay overlay) {
        if (VANILLA_LOADING || !(overlay instanceof LoadingOverlay) || overlay instanceof LoadingScreen) {
            return overlay;
        }
        // b5-splash, question U5-2 (switched off): a server pack's reload shows in the joining screen's bar instead
        if (com.mentalfrostbyte.jello.gui.loading.LoadingScreens.applyInBar(overlay)) {
            return overlay;
        }

        LoadingOverlayAccessor vanilla = (LoadingOverlayAccessor) overlay;
        try {
            return new LoadingScreen(vanilla.sigma$getMinecraft(), vanilla.sigma$getReload(), vanilla.sigma$getOnFinish(), vanilla.sigma$getFadeIn());
        } catch (RuntimeException e) {
            LOGGER.error("Error creating the Sigma loading screen", e);
            return overlay;
        }
    }

    /**
     * The hidden-HUD half of 1.16 {@code renderWatermark()}: the old client drew the watermark and fired
     * {@link EventRender2DOffset} after the HUD whenever a world was loaded, even with F1 (hide GUI). M6's HUD pass
     * ({@code hud.SigmaHudPass}) does it while the HUD shows; Fabric skips HUD elements while it is hidden, so
     * {@code mixin.gui.HudMixin} calls this then. (The other half, drawing the Sigma screen on top, is the
     * {@link SigmaScreenHost}.)
     */
    public static void renderWatermark(GuiGraphicsExtractor graphics) {
        if (Minecraft.getInstance().level == null || getClientMode() == ClientMode.NOADDONS) {
            return;
        }

        SigmaFrame.begin(graphics, true);
        try {
            Watermark.draw();
            EventBus.call(new EventRender2DOffset());
        } finally {
            SigmaFrame.end();
        }
    }

    public boolean hasReplacement(net.minecraft.client.gui.screens.Screen screen) {
        return replacementScreens.containsKey(screen.getClass());
    }

    // ---- current screen and navigation ----

    public Screen getScreen() {
        SigmaScreenHost host = SigmaScreenHost.current();
        return host != null && host.getRoot() instanceof Screen screen ? screen : null;
    }

    public Screen getCurrentScreen() {
        return this.getScreen();
    }

    /** Re-resolves vanilla's current screen, as the old {@code displayGuiScreen} hook did. */
    public void handleCurrentScreen() throws JsonParseException {
        net.minecraft.client.gui.screens.Screen current = Minecraft.getInstance().gui.screen();
        net.minecraft.client.gui.screens.Screen replacement = replaceVanillaScreen(current);
        if (replacement != current) {
            Minecraft.getInstance().gui.setScreen(replacement);
        }
    }

    /**
     * Shows a Sigma screen: navigates the open host to it, or opens a host. {@code null} closes the
     * host (vanilla's screen logic then decides what comes next).
     */
    public void handleScreen(Screen screen) {
        SigmaScreenHost host = SigmaScreenHost.current();
        if (screen == null) {
            if (host != null) {
                Minecraft.getInstance().gui.setScreen(null);
            }
        } else if (host != null) {
            host.setRoot(screen);
        } else {
            SigmaScreenHost.open(screen);
        }
    }

    // ---- UI config ----

    public static JsonObject config() {
        return Client.getInstance().config;
    }

    public void getUIConfig(JsonObject uiConfig) {
        saveScreenConfig(this.getHostRoot(), uiConfig);
        uiConfig.addProperty("guiBlur", this.guiBlur);
        uiConfig.addProperty("hqIngameBlur", this.hqIngameBlur);
        uiConfig.addProperty("menuBlur", this.menuBlur);
        uiConfig.addProperty("hidpicocoa", hidpiCocoa);
        uiConfig.addProperty("vanillaTitleScreen", vanillaTitleScreen);
    }

    public void loadUIConfig(JsonObject uiConfig) {
        loadScreenConfig(this.getHostRoot(), uiConfig);
        if (uiConfig.has("guiBlur")) {
            this.guiBlur = uiConfig.get("guiBlur").getAsBoolean();
        }

        if (uiConfig.has("hqIngameBlur")) {
            this.hqIngameBlur = uiConfig.get("hqIngameBlur").getAsBoolean();
        }

        if (uiConfig.has("menuBlur")) {
            this.menuBlur = uiConfig.get("menuBlur").getAsBoolean();
        }

        if (uiConfig.has("vanillaTitleScreen") && !Boolean.getBoolean("sigma.vanillaTitleScreen")) {
            vanillaTitleScreen = uiConfig.get("vanillaTitleScreen").getAsBoolean();
        }
    }

    /** Saves one root's layout (child positions and sizes) under its name, as the old screen switch did. */
    public static void saveScreenConfig(CustomGuiScreen root, JsonObject uiConfig) {
        if (root != null) {
            JsonObject var4 = root.toConfigWithExtra(new JsonObject());
            if (var4.size() != 0) {
                uiConfig.add(root.getName(), var4);
            }
        }
    }

    /** Restores one root's layout from the config. */
    public static void loadScreenConfig(CustomGuiScreen root, JsonObject uiConfig) {
        if (root != null) {
            JsonObject var4 = null;

            try {
                var4 = uiConfig.getAsJsonObject(root.getName());
            } catch (Exception var9) {
                var4 = new JsonObject();
            } finally {
                root.loadConfig(var4);
            }
        }
    }

    private CustomGuiScreen getHostRoot() {
        SigmaScreenHost host = SigmaScreenHost.current();
        return host != null ? host.getRoot() : null;
    }

    public void setGuiBlur(boolean to) {
        this.guiBlur = to;
    }

    public boolean getGuiBlur() {
        return this.guiBlur;
    }

    public void setMenuBlur(boolean to) {
        this.menuBlur = to;
    }

    public boolean getMenuBlur() {
        return this.menuBlur;
    }

    public void setHqIngameBlur(boolean to) {
        this.hqIngameBlur = to;
    }

    public boolean getHqIngameBlur() {
        return this.hqIngameBlur;
    }

    public void setHidpiCocoa(boolean var1) {
        hidpiCocoa = var1;
    }

    public boolean getHidpiCocoa() {
        return hidpiCocoa;
    }

    public static boolean isVanillaTitleScreen() {
        return vanillaTitleScreen;
    }

    public static void setVanillaTitleScreen(boolean keepVanilla) {
        vanillaTitleScreen = keepVanilla;
    }

    /** Every screen a key can be bound to: Jello's own and the running plugins'. */
    public static List<String> bindableScreenNames() {
        List<String> names = new ArrayList<>(screenToScreenName.values());
        names.addAll(PluginManager.screenNames());
        return names;
    }

    public Class<? extends net.minecraft.client.gui.screens.Screen> method33477(String var1) {
        for (Entry<Class<? extends net.minecraft.client.gui.screens.Screen>, String> var5 : screenToScreenName.entrySet()) {
            if (var1.equals(var5.getValue())) {
                return var5.getKey();
            }
        }

        return null;
    }

    /**
     * Opens the Sigma screen bound by name (a {@code KeyManager} screen target such as "Click GUI"), as the old
     * {@code ModuleKeyPress} did for SCREEN binds. Returns false for an unknown name or a screen without a replacement.
     */
    public boolean openScreenByName(String name) {
        Class<? extends net.minecraft.client.gui.screens.Screen> holder = name == null ? null : this.method33477(name);
        if (holder == null) {
            return PluginManager.openScreenByName(name);
        }

        try {
            net.minecraft.client.gui.screens.Screen screen = holder.getDeclaredConstructor(Component.class).newInstance(Component.literal(name));
            if (this.hasReplacement(screen)) {
                Minecraft.getInstance().gui.setScreen(screen);
                return true;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.error("Error opening screen {}", name, e);
        }

        return false;
    }

    public String getNameForTarget(Class<? extends net.minecraft.client.gui.screens.Screen> screen) {
        if (screen == null) {
            return "";
        } else {
            for (Entry<Class<? extends net.minecraft.client.gui.screens.Screen>, String> var5 : screenToScreenName.entrySet()) {
                if (screen == var5.getKey()) {
                    return var5.getValue();
                }
            }

            return "";
        }
    }

    // ---- resize ----

    /** Window resize: rebuilds the open Sigma screen and recomputes {@link #scaleFactor}. */
    public void onResize() throws JsonParseException {
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host != null) {
            host.rebuildRoot();
        }

        updateScaleFactor();
    }

    /**
     * PORT: the render layer owns the ratio now ({@link SigmaFrame#scaleFactor}, recomputed at every
     * {@code SigmaFrame.begin}); this keeps the old public field in step for the code that reads it.
     */
    public static void updateScaleFactor() {
        Minecraft minecraft = Minecraft.getInstance();
        Window window = minecraft != null ? minecraft.getWindow() : null;
        if (window != null && window.getScreenWidth() != 0 && window.getScreenHeight() != 0) {
            SigmaFrame.updateScaleFactor();
            scaleFactor = SigmaFrame.scaleFactor;
        }
    }

    // ---- legacy input entry points (the old vanilla patches); the host normally receives input itself ----

    public void handleKeyEvent(int key, int action) {
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host != null) {
            host.enqueueKey(key, action);
        }
    }

    public void addTypedChar(int codePoint, int modifiers) {
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host != null) {
            host.enqueueChar(codePoint);
        }
    }

    public void method33455(double var1, double var3) {
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host != null) {
            host.enqueueScroll(var3);
        }
    }

    public void onMouseButtonCallback(int button, int action) {
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host != null) {
            host.enqueueMouseButton(button, action);
        }
    }

    /** No-op: the host drains input once per rendered frame. Kept for callers of the old API. */
    public void endTick() {
    }

    public void onModifierPressed(int modifier) {
        Screen screen = this.getScreen();
        if (screen != null) {
            screen.modifierPressed(modifier);
        }
    }

    public void onCharTyped(char chr) {
        Screen screen = this.getScreen();
        if (screen != null) {
            screen.charTyped(chr);
        }
    }

    public void onKeyPressed(int key) {
        Screen screen = this.getScreen();
        if (screen != null) {
            screen.keyPressed(key);
        }
    }

    public void method33465(float var1) {
        Screen screen = this.getScreen();
        if (screen != null && Minecraft.getInstance().gui.overlay() == null) {
            screen.voidEvent3(var1);
        }
    }

    public void onMouseClick(int mouseX, int mouseY, int mouseButton) {
        Screen screen = this.getScreen();
        if (screen != null && Minecraft.getInstance().gui.overlay() == null) {
            screen.onClick(mouseX, mouseY, mouseButton);
        }
    }

    public void onMouseClick2(int mouseX, int mouseY, int mouseButton) {
        Screen screen = this.getScreen();
        if (screen != null && Minecraft.getInstance().gui.overlay() == null) {
            screen.onClick2(mouseX, mouseY, mouseButton);
        }
    }
}
