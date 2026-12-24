package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.jello.ai.keys.AiKeys;
import com.mentalfrostbyte.jello.atlas.hud.AtlasHudPanelScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubContent;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen;
import com.mentalfrostbyte.jello.network.NetworkEntry;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.features.GraphicsChoice;
import com.mentalfrostbyte.jello.i18n.JelloLanguage;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.alerts.AlertComponent;
import com.mentalfrostbyte.jello.gui.base.alerts.ComponentType;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Alert;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.DevKeys;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.CreditsHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.KeyboardHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.mainmenu.MainMenuScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.multiplayer.JelloMultiplayerScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxStore;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.others.VersionText;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.plugin.LoadedPlugin;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.changelog.Changelog;
import com.mentalfrostbyte.jello.welcome.Welcome;
import com.mojang.blaze3d.Blaze3D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.PreferredGraphicsApi;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * Jello Settings (lane C2), from the main menu's sliders button: client UI preferences only, never modules. Laid out
 * like the ClickGUI's settings popup: a bold white title over the blurred panorama, one white rounded card with a grey
 * category column (the selected one a solid blue row, as a selected module) and the category's rows, each a thin label,
 * a grey sub-line and the Jello check. Categories fade in when switched; every change is saved at once.
 * <p>
 * Every row links a setting that exists already; nothing here is a new feature:
 * <ul>
 *   <li>Screens: the Jello Multiplayer screen ({@link JelloUiPrefs}) and the Jello main menu
 *   ({@code GuiManager.vanillaTitleScreen}), each with a live thumbnail of the screen itself, plus GUI blur.</li>
 *   <li>Interface: GPU-accelerated blur and menu blur ({@code GuiManager}), and the Spotlight key.</li>
 *   <li>Notifications: the status pill's totem pops and module toggles ({@code UxStore}).</li>
 *   <li>Performance (lane F2): the speed-up mods bundled in Jello's jar ({@link PerformanceMods}), with FPS, memory and
 *   how long the launch took. Each mod's check drives its own config switches for the next launch; Sodium has none and
 *   is always on. A bar offers to close the game when a change waits for a restart.</li>
 *   <li>Visuals (lane M3): OptiFine-style options, drawn by {@link VisualsPage}.</li>
 *   <li>Plugins (lane j6-plugins), only when a plugin was found: each plugin's state and switch, and its own page,
 *   drawn by {@link PluginsPage}.</li>
 *   <li>About: the versions, the settings folder, the welcome tour, the changelog and the credits.</li>
 * </ul>
 * Not shown, because the setting does not exist: a "Main menu" category (the menu has no background or particle
 * options), an Alt Manager toggle (vanilla has no screen to fall back to), "Animate screens" and a blur level (blur is
 * on or off). Lane F2's Jello UI scale row stays hidden ({@link #UI_SCALE_READY}) until the setting is on main.
 * <p>
 * Every size and font runs from a compact layout at Minecraft's default 854x480 window to the design at 1920x1080 and
 * up ({@link #m}); text too long for its row is cut with "...", and the content scrolls if it is taller than the card.
 */
public class JelloSettingsScreen extends Screen implements HubContent {
    /** Lane F2's Jello UI scale setting: the row stays hidden until it lands on main. */
    private static final boolean UI_SCALE_READY = false;

    private static final int ACCENT = UxRender.ACCENT;
    private static final int WHITE = ClientColors.LIGHT_GREYISH_BLUE.getColor();
    private static final int INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.86F);
    private static final int SUB = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.45F);
    private static final int CATEGORY_INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.78F);
    private static final int COLUMN = 0xFFF3F4F6;
    private static final int HAIRLINE = 0xFFEDEEF0;
    private static final int KEYCAP = 0xFFF2F3F5;

    private static final int[] LIGHT_SIZES = {12, 14, 18, 20, 24, 25, 28, 36, 40, 50};
    private static final TrueTypeFont[] LIGHT = {ResourceRegistry.JelloLightFont12, ResourceRegistry.JelloLightFont14,
            ResourceRegistry.JelloLightFont18, ResourceRegistry.JelloLightFont20, ResourceRegistry.JelloLightFont24, ResourceRegistry.JelloLightFont25,
            ResourceRegistry.JelloLightFont28, ResourceRegistry.JelloLightFont36, ResourceRegistry.JelloLightFont40, ResourceRegistry.JelloLightFont50};
    private static final int[] MEDIUM_SIZES = {20, 25, 40, 50};
    private static final TrueTypeFont[] MEDIUM = {ResourceRegistry.JelloMediumFont20, ResourceRegistry.JelloMediumFont25,
            ResourceRegistry.JelloMediumFont40, ResourceRegistry.JelloMediumFont50};

    /** The hub's {@link #k} at 1080p: its text is smaller than a screen's. */
    private static final float HUB_K = 0.3F;
    /** The compact sizes of {@link #m} are for Minecraft's default window, 854x480; the full ones for 1920x1080. */
    private static final float SMALL = 480.0F / 1080.0F;
    private static final int FADE_MS = 220;

    private static final int THUMB_NONE = 0;
    private static final int THUMB_MULTIPLAYER = 1;
    private static final int THUMB_MAIN_MENU = 2;

    private static final int RUNNING = 0xFF2F9E5B;
    private static final int WAITING = 0xFFB26A00;
    private static final int STATS_FILL = 0xFFF4F8FE;
    private static final int BAR_FILL = 0xFFFFF6E8;
    private static final int BAR_INK = 0xFF7A4A00;
    private static final int TRACK = 0xFFF4F5F7;
    private static final int LOCKED_LABEL = 0xFF9A9A9A;
    private static final int LOCKED_PICK = 0xFFB9D9FB;
    private static final int LOCKED_OPTION = 0xFFB4B8BF;
    private static final PreferredGraphicsApi[] GRAPHICS = {PreferredGraphicsApi.DEFAULT, PreferredGraphicsApi.VULKAN, PreferredGraphicsApi.OPENGL};

    enum Kind { TOGGLE, HEADER, KEY, INFO, LINK, NOTE, STATS, MOD, CHOICE, STYLE }

    /** One row of a category; positions are relative to the card's top. */
    static final class Row {
        final Kind kind;
        final String label;
        final String sub;
        int thumb = THUMB_NONE;
        @Nullable BooleanSupplier get;
        @Nullable Consumer<Boolean> set;
        boolean byDefault;
        /** A Jello screen's switch: off, Minecraft's own screen opens instead, and the sub line says so. */
        boolean minecraftWhenOff;
        String value = "";
        String link = "";
        @Nullable Runnable action;
        /** A Performance row's mod. */
        PerformanceMods.@Nullable Mod mod;
        // A CHOICE row (Graphics): its options, the one picked, picking one, whether it is locked, its live sub line.
        String[] options = {};
        @Nullable IntSupplier selected;
        @Nullable IntConsumer choose;
        @Nullable BooleanSupplier locked;
        @Nullable Supplier<String> subNow;
        @Nullable BooleanSupplier waiting;
        // The options' left edges and the control's top, written while drawing (-1: not in view).
        int[] optionX = {};
        int optionTop = -1;
        int y;
        int height;
        int checkY;
        boolean hairline;
        @Nullable JelloCheck box;
        // Link hit area, written while drawing.
        int linkX1;
        int linkX2;
        int linkY = -1;

        Row(Kind kind, String label, String sub) {
            this.kind = kind;
            this.label = label;
            this.sub = sub;
        }

        /** The line under the label while the row's check is {@code on}. */
        String subline(boolean on) {
            if (this.subNow != null) {
                return this.subNow.get();
            }
            return this.minecraftWhenOff && !on ? JelloText.t("settings.screens.offSub", "Off  ·  using Minecraft's screen") : this.sub;
        }
    }

    private static final class Category {
        /** The English name: what {@link #categoryIndex} looks for in every language. */
        final String id;
        /** The name shown, in the client's language. */
        final String name;
        final String description;
        final List<Row> rows = new ArrayList<>();
        boolean resettable;
        /** Height kept free at the card's bottom while a restart is pending (Performance's restart bar); 0 for none. */
        int footer;
        /** A page that draws its own content instead of rows (Visuals, Plugins). */
        @Nullable SettingsPage page;
        /** A page opened from one of the rows and shown instead of them until it goes back (Interface's language choice). */
        @Nullable SettingsPage sub;
        /** Where the content ends, from the card's top. */
        int bottom;
        /** Where the rows end, from the card's top (bottom again when the sub page closes). */
        int rowsBottom;

        Category(String id, String name, String description) {
            this.id = id;
            this.name = name;
            this.description = description;
        }
    }

    private static @Nullable JelloSettingsScreen active;
    private static boolean tickInstalled;

    /** In a world it is the Jello Hub's Settings and Plugins pages (board S7): another list, and no window of its own. */
    private final boolean hub = Minecraft.getInstance().level != null;
    private final List<Category> categories = new ArrayList<>();
    private int current;
    /** Interface, where the language choice opens. */
    private final Category interfaceCategory;
    private final LanguagePage languages = new LanguagePage(this::closeLanguages, this::chooseLanguage);
    private long switchedAt;
    private final String footerVersion;
    private String spotlightKey = "";
    private int mouseX;
    private int mouseY;
    private float bgX;
    private float bgY;
    private boolean bgInit = true;
    private int resetX1;
    private int resetX2;
    private int resetY = -1;
    private final Alert vanillaMenuAlert;
    private final Alert restartAlert;
    private @Nullable Category performance;
    private @Nullable PluginsPage plugins;
    /** Whether the FPS, memory and launch strip fits beside Performance's heading; otherwise it is the first row. */
    private boolean statsBeside;
    private int restartX1;
    private int restartX2;
    private int restartY = -1;
    private @Nullable JelloCheck mainMenuBox;
    private @Nullable JelloMultiplayerScreen multiplayerPreview;
    private @Nullable MainMenuScreen menuPreview;
    private float scroll;
    private float scrollTarget;

    // Sizes for this window (measure()): 0 <= k <= 1 from 854x480 to 1920x1080.
    private float k;
    private TrueTypeFont titleFont;
    private TrueTypeFont subtitleFont;
    private TrueTypeFont categoryFont;
    private TrueTypeFont footerFont;
    private TrueTypeFont headingFont;
    private TrueTypeFont descriptionFont;
    private TrueTypeFont labelFont;
    private TrueTypeFont sublineFont;
    private TrueTypeFont linkFont;
    private int cardX;
    private int cardY;
    private int cardW;
    private int cardH;
    private int cardR;
    private int titleUp;
    private int escUp;
    private int subtitleUp;
    private int columnW;
    private int categoryTop;
    private int categoryH;
    private int categoryStep;
    private int categoryTextX;
    private int footerUp1;
    private int footerUp2;
    private int contentX;
    private int contentRight;
    private int headingY;
    private int descriptionY;
    private int rowsTop;
    private int thumbW;
    private int thumbH;
    private int thumbR;
    private int thumbRow;
    private int thumbGap;
    private int thumbLabelY;
    private int thumbSubY;
    private int rowH;
    private int labelY;
    private int subY;
    private int headerRow;
    private int headerGap;
    private int headerTextY;
    private int noteRow;
    private int noteTextY;
    private int hairlineUp;
    private int check;
    /** The check's width: a switch in the hub. */
    private int checkW;
    private int checkVisual;
    private int styleW;
    private int styleH;
    private int sideY;
    private int resetUp;
    private int textGap;
    private int capPad;
    private int capGap;
    private int segH;
    private int segPad;
    private int segInset;
    private int capY;
    private int capH;
    private int capR;
    private int capTextX;
    private int capTextY;
    private int rise;
    private int hitUp;
    private int hitDown;
    private TrueTypeFont statsFont;
    private int statsPadX;
    private int statsPadY;
    private int statsGap;
    private int statsCaptionY;
    private int statsH;
    private int statsRowGap;
    private int versionGap;
    private int barH;
    private int barUp;
    private int barPadX;
    private int barR;

    public JelloSettingsScreen() {
        super("Jello Settings");
        this.setListening(false);
        JelloSettingsScreen previous = active;
        if (previous != null && previous != this) {
            previous.dispose();
        }
        active = this;
        if (!tickInstalled) {
            tickInstalled = true;
            ClientTickEvents.END_CLIENT_TICK.register(JelloSettingsScreen::tickActive);
        }

        this.measure(this.getWidthA(), this.getHeightA());
        this.footerVersion = "Jello " + Client.FULL_VERSION;

        GuiManager gui = Client.getInstance().guiManager;
        Row mainMenu;
        Category ui = null;
        if (this.hub) {
            mainMenu = this.hubCategories(gui);
        } else {
        Category screens = this.category("Screens", JelloText.t("settings.screens", "Screens"),
                JelloText.t("settings.screens.description", "Turn a Jello screen off to use Minecraft's own instead."));
        screens.resettable = true;
        this.thumbToggle(screens, THUMB_MULTIPLAYER, JelloText.t("settings.screens.multiplayer", "Multiplayer"),
                JelloText.t("settings.screens.multiplayer.sub", "Server cards, ping graph and friends online"), JelloUiPrefs::customMultiplayer,
                JelloUiPrefs::setCustomMultiplayer);
        mainMenu = this.thumbToggle(screens, THUMB_MAIN_MENU, JelloText.t("settings.screens.mainMenu", "Main menu"),
                JelloText.t("settings.screens.mainMenu.sub", "Animated background and round buttons"),
                () -> !GuiManager.isVanillaTitleScreen(), this::setMainMenu);
        this.header(screens, JelloText.t("settings.screens.behaviour", "Behaviour"));
        this.toggle(screens, JelloText.t("settings.screens.backgroundBlur", "Background blur"),
                JelloText.t("settings.screens.backgroundBlur.sub", "Blur the world behind Jello screens"), true, gui::getGuiBlur, gui::setGuiBlur);

        ui = this.category("Interface", JelloText.t("settings.interface", "Interface"),
                JelloText.t("settings.interface.description", "Language, blur and keys for the client's own screens."));
        ui.resettable = true;
        this.header(ui, JelloText.t("settings.language", "Language"));
        Row language = new Row(Kind.LINK, JelloText.t("settings.language", "Language"),
                JelloText.t("settings.interface.language.sub", "Jello's menus, settings and messages. Module names stay English."));
        language.value = languageValue();
        language.link = JelloText.t("settings.change", "Change");
        language.action = () -> {
            UxRender.sound("clicksound");
            this.openLanguages(true);
        };
        ui.rows.add(language);
        this.header(ui, JelloText.t("settings.interface.blur", "Blur"));
        this.toggle(ui, JelloText.t("settings.interface.gpuBlur", "GPU-accelerated blur"),
                JelloText.t("settings.interface.gpuBlur.sub", "Higher quality blur behind in-game panels"), true, gui::getHqIngameBlur, gui::setHqIngameBlur);
        this.toggle(ui, JelloText.t("settings.interface.menuBlur", "Menu blur"),
                JelloText.t("settings.interface.menuBlur.sub", "Blur behind the pause menu and inventories"), true, gui::getMenuBlur, gui::setMenuBlur);
        if (UI_SCALE_READY) {
            this.toggle(ui, JelloText.t("settings.interface.uiScale", "Jello UI scale"), "", true, () -> true, on -> { });
        }
        this.header(ui, JelloText.t("settings.interface.keys", "Keys"));
        Row key = new Row(Kind.KEY, JelloText.t("settings.interface.spotlightKey", "Spotlight key"),
                JelloText.t("settings.interface.spotlightKey.sub", "Opens the Spotlight search"));
        key.link = JelloText.t("settings.change", "Change");
        key.action = this::openKeybinds;
        ui.rows.add(key);
        }

        Category notifications = this.category("Notifications", JelloText.t("settings.notifications", "Notifications"),
                JelloText.t("settings.notifications.description", "What pops up in the status pill at the top of the screen."));
        notifications.resettable = true;
        this.toggle(notifications, JelloText.t("settings.notifications.totems", "Totem pops"),
                JelloText.t("settings.notifications.totems.sub", "Show totem pops in the status pill"), true, UxStore::pillTotems, UxStore::setPillTotems);
        this.toggle(notifications, JelloText.t("settings.notifications.toggles", "Module toggles"),
                JelloText.t("settings.notifications.toggles.sub", "Show modules turning on and off in the status pill"), true, UxStore::pillToggles,
                UxStore::setPillToggles);
        if (Client.getInstance().clientMode == com.mentalfrostbyte.jello.util.client.ClientMode.LEGIT) {
            this.toggle(notifications, JelloText.t("settings.notifications.ruleMarks", "Server rules marks"),
                    JelloText.t("settings.notifications.ruleMarks.sub", "Amber dots on modules a server's rules don't mention"), true,
                    com.mentalfrostbyte.jello.network.ServerLocks::marks, com.mentalfrostbyte.jello.network.ServerLocks::setMarks);
        }
        if (!this.hub) {
        Row serverRules = new Row(Kind.LINK, JelloText.t("settings.notifications.serverRules", "Server rules"),
                JelloText.t("settings.notifications.serverRules.sub", "What each server's own rules say about Jello Legit's modules"));
        serverRules.link = JelloText.t("settings.open", "Open");
        serverRules.action = () -> Minecraft.getInstance().gui.setScreen(
                com.mentalfrostbyte.jello.network.ui.ServerRulesScreen.here(Minecraft.getInstance().gui.screen()));
        notifications.rows.add(serverRules);
        }
        notifications.rows.add(new Row(Kind.NOTE, JelloText.t("settings.notifications.note", "Toasts, chat lines and Do Not Disturb are in the Notifier module."), ""));

        Category performance = this.category("Performance", JelloText.t("settings.performance", "Performance"),
                JelloText.t("settings.performance.description", "Graphics and the speed-up mods that come with Jello. Changes need a restart."));
        this.performance = performance;
        int besideRoom = this.contentRight - this.contentX - this.statsWidth() - this.textGap;
        this.statsBeside = !this.hub && GuiUx.width(this.descriptionFont, performance.description) <= besideRoom
                && GuiUx.width(this.headingFont, performance.name) <= besideRoom;
        if (!this.statsBeside) {
            performance.rows.add(new Row(Kind.STATS, "", ""));
        }
        // Graphics (lane b5-settings, boards S05a-c): Minecraft's backend option, from the next start.
        Row graphics = new Row(Kind.CHOICE, JelloText.t("settings.graphics", "Graphics"), "");
        graphics.options = new String[GRAPHICS.length];
        for (int i = 0; i < GRAPHICS.length; i++) {
            graphics.options[i] = GraphicsChoice.label(GRAPHICS[i]);
        }
        graphics.selected = () -> java.util.Arrays.asList(GRAPHICS).indexOf(GraphicsChoice.shown());
        graphics.choose = i -> GraphicsChoice.choose(GRAPHICS[i]);
        graphics.locked = () -> GraphicsChoice.forced() != null;
        graphics.subNow = JelloSettingsScreen::graphicsSub;
        graphics.waiting = GraphicsChoice::pending;
        performance.rows.add(graphics);
        this.header(performance, JelloText.t("settings.performance.mods", "Speed-up mods"));
        for (PerformanceMods.Mod mod : PerformanceMods.Mod.values()) {
            Row row = new Row(Kind.MOD, mod.title, PerformanceMods.switchable(mod) ? mod.description()
                    : JelloText.t("settings.performance.noSwitch", "{0}. It has no off switch.", mod.description()));
            row.mod = mod;
            if (PerformanceMods.switchable(mod)) {
                row.get = () -> PerformanceMods.wanted(mod);
                row.set = on -> PerformanceMods.set(mod, on);
                row.byDefault = true;
            }
            performance.rows.add(row);
        }
        performance.rows.add(new Row(Kind.NOTE, JelloText.t("settings.performance.note", "Shipped unmodified. The launcher chooses which of them load."), ""));
        performance.footer = this.barUp + this.m(4, 8);

        Category visuals = this.category("Visuals", JelloText.t("settings.visuals", "Visuals"),
                JelloText.t("settings.visuals.description", "OptiFine-style options. Resource packs made for OptiFine work too."));
        visuals.page = new VisualsPage();
        if (MusicPage.available()) { this.category(MusicPage.ID, MusicPage.categoryName(), MusicPage.categoryDescription()).page = new MusicPage(); } // b5-spotify: Music (board 15)

        if (this.hub) {
            this.category(ProxiesPage.ID, JelloText.t("settings.servers", "Servers and proxies"), "").page = new ProxiesPage(JelloSettingsScreen::openServerRules);
            Category language = this.category("Language", JelloText.t("settings.language", "Language"), "");
            language.page = new LanguagePage(null, this::chooseLanguage);
            this.interfaceCategory = language;
        } else {
            this.category(ProxiesPage.ID, ProxiesPage.categoryName(), ProxiesPage.categoryDescription()).page = new ProxiesPage(null); // b5-proxy (board 01)
            this.interfaceCategory = ui;
        }

        // Plugins (lane j6-plugins): always, for Made by Jello (Studio, Orbit, Spotify), then any plugins by other people.
        this.plugins = new PluginsPage(this::askRestart);
        this.category("Plugins", JelloText.t("settings.plugins", "Plugins"), "").page = this.plugins;

        Category about = this.category("About", JelloText.t("settings.about", "About"),
                JelloText.t("settings.about.description", "This client, and where its settings live."));
        Row client = new Row(Kind.INFO, "Jello", JelloText.t("settings.about.version", "Client version"));
        client.value = Client.FULL_VERSION;
        about.rows.add(client);
        Row game = new Row(Kind.INFO, "Minecraft", JelloText.t("settings.about.minecraft.sub", "Fabric, Java {0}", Runtime.version().feature()));
        game.value = VersionText.range();
        about.rows.add(game);
        Row folder = new Row(Kind.LINK, JelloText.t("settings.about.folder", "Settings"),
                JelloText.t("settings.about.folder.sub", "Kept in your Jello folder and saved as you change them"));
        folder.link = JelloText.t("settings.about.folder.open", "Open folder");
        folder.action = () -> Blaze3D.openPath(Client.getInstance().file.toPath().toAbsolutePath());
        about.rows.add(folder);
        Row welcome = new Row(Kind.LINK, JelloText.t("settings.about.welcome", "Show welcome again"),
                JelloText.t("settings.about.welcome.sub", "The Jello 6 tour: look, HUD, replay and keys"));
        welcome.link = JelloText.t("settings.show", "Show");
        welcome.action = Welcome::open;
        about.rows.add(welcome);
        Row whatsNew = new Row(Kind.LINK, JelloText.t("settings.about.whatsNew", "Show what's new again"),
                JelloText.t("settings.about.whatsNew.sub", "The Jello {0} changelog", Client.FULL_VERSION));
        whatsNew.link = JelloText.t("settings.show", "Show");
        whatsNew.action = Changelog::open;
        about.rows.add(whatsNew);
        Row credits = new Row(Kind.LINK, JelloText.t("settings.about.credits", "Credits"),
                JelloText.t("settings.about.credits.sub", "The people behind Jello"));
        credits.link = JelloText.t("settings.open", "Open");
        credits.action = () -> Minecraft.getInstance().gui.setScreen(
                new CreditsHolder(Component.literal("Credits"), this.hub ? () -> openCategory("About") : null));
        about.rows.add(credits);
        // Beta 5: only in a developer's launch, players see none of it.
        if (DevKeys.enabled()) {
            this.header(about, JelloText.t("settings.developer.header", "Developer"));
            // Unfinished modes stay out of the mode lists unless this is on.
            this.toggle(about, JelloText.t("settings.developer.unfinished", "Show unfinished"),
                    JelloText.t("settings.developer.unfinished.sub", "List modes that are not finished yet, marked WIP"), false,
                    UnfinishedModes::show, UnfinishedModes::setShow);
            // Every text shows its translation key. Never saved, so off again at the next start.
            this.toggle(about, JelloText.t("settings.developer.keys", "Show keys"),
                    JelloText.t("settings.developer.keys.sub", "Every text shows its translation key; off at the next start"), false,
                    JelloText::showKeys, this::showKeys);
        }

        for (Category category : this.categories) {
            this.layout(category);
        }
        this.mainMenuBox = mainMenu.box;
        this.spotlightKey = spotlightKeyLabel();

        this.addToList(this.vanillaMenuAlert = new Alert(this, "vanilla menu", true, "Vanilla menu",
                new AlertComponent(ComponentType.HEADER, JelloText.t("settings.vanillaMenu.title", "Vanilla menu?"), 50),
                new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("settings.vanillaMenu.line1", "The title screen becomes vanilla's."), 15),
                new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("settings.vanillaMenu.line2", "To undo, set vanillaTitleScreen"), 15),
                new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("settings.vanillaMenu.line3", "to false in Jello's config.json."), 40),
                new AlertComponent(ComponentType.BUTTON, JelloText.t("settings.vanillaMenu.button", "Use vanilla"), 50)));
        this.vanillaMenuAlert.onPress(element -> {
            GuiManager.setVanillaTitleScreen(true);
            if (this.mainMenuBox != null) {
                this.mainMenuBox.method13705(this.hub, false);
            }
            save();
        });
        // Minecraft cannot start itself again (the launcher does), so "Restart now" closes the game after asking.
        this.addToList(this.restartAlert = new Alert(this, "restart", true, "Restart",
                new AlertComponent(ComponentType.HEADER, JelloText.t("settings.restart.title", "Restart Minecraft?"), 50),
                new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("settings.restart.line1", "Jello closes the game so the"), 15),
                new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("settings.restart.line2", "change can take effect. Start"), 15),
                new AlertComponent(ComponentType.FIRST_LINE, JelloText.t("settings.restart.line3", "it again from your launcher."), 40),
                new AlertComponent(ComponentType.BUTTON, JelloText.t("settings.restart.button", "Close game"), 50)));
        this.restartAlert.onPress(element -> {
            save();
            Minecraft.getInstance().stop();
        });

        if (!this.hub) {
            this.multiplayerPreview = JelloMultiplayerScreen.preview();
            this.menuPreview = new MainMenuScreen();
        }
        this.select(0);
        this.switchedAt = Util.getMillis() - FADE_MS;
    }

    // =====================================================================================================
    // The Jello Hub (board S7)
    // =====================================================================================================

    @Override
    public HubPage hubPage() {
        return this.pluginsAlone() ? HubPage.INSTALLED : HubPage.SETTINGS;
    }

    @Override
    public boolean hubModal() {
        return this.alertOpen();
    }

    /** In the hub the plugins are a page of their own, without the list of categories. */
    private boolean pluginsAlone() {
        return this.hub && !this.categories.isEmpty() && this.isPlugins(this.current);
    }

    private boolean isPlugins(int index) {
        return "Plugins".equals(this.categories.get(index).id);
    }

    /** Opens the settings on the category {@code id}, in the hub or outside it. */
    public static void openCategory(String id) {
        JelloSettingsScreen settings = new JelloSettingsScreen();
        settings.showCategory(settings.categoryIndex(id));
        SigmaScreenHost.open(settings);
    }

    private static void openServerRules() {
        Minecraft.getInstance().gui.setScreen(com.mentalfrostbyte.jello.network.ui.ServerRulesScreen.here(Minecraft.getInstance().gui.screen()));
    }

    /** Look, HUD and Keys: what Jello Options, Screens and Interface had. Returns the title screen's row. */
    private Row hubCategories(GuiManager gui) {
        Category look = this.category("Look", JelloText.t("settings.look", "Look"), "");
        look.resettable = true;
        this.header(look, JelloText.t("settings.look.style", "Style"));
        look.rows.add(new Row(Kind.STYLE, "", ""));
        this.toggle(look, JelloText.t("settings.look.tinted", "Tinted glass"),
                JelloText.t("settings.look.tinted.sub", "Cards take on the accent colour"), false, JelloUi::isGlassTinted, JelloUi::setGlassTinted);
        this.toggle(look, JelloText.t("settings.interface.menuBlur", "Menu blur"),
                JelloText.t("settings.interface.menuBlur.sub", "Blur behind the pause menu and inventories"), true, gui::getMenuBlur, gui::setMenuBlur);
        this.toggle(look, JelloText.t("settings.screens.backgroundBlur", "Background blur"),
                JelloText.t("settings.screens.backgroundBlur.sub", "Blur the world behind Jello screens"), true, gui::getGuiBlur, gui::setGuiBlur);
        this.toggle(look, JelloText.t("settings.interface.gpuBlur", "GPU-accelerated blur"),
                JelloText.t("settings.interface.gpuBlur.sub", "Higher quality blur behind in-game panels"), true, gui::getHqIngameBlur, gui::setHqIngameBlur);
        this.toggle(look, JelloText.t("settings.look.multiplayer", "Jello multiplayer screen"),
                JelloText.t("settings.screens.multiplayer.sub", "Server cards, ping graph and friends online"), true, JelloUiPrefs::customMultiplayer,
                JelloUiPrefs::setCustomMultiplayer);
        Row title = this.toggle(look, JelloText.t("settings.look.vanillaTitle", "Vanilla title screen"),
                JelloText.t("settings.look.vanillaTitle.sub", "For modpacks"), false, GuiManager::isVanillaTitleScreen, on -> this.setMainMenu(!on));
        look.rows.add(new Row(Kind.NOTE, JelloText.t("settings.look.note", "Modules and their settings stay in the Click GUI."), ""));

        Category hud = this.category("HUD", JelloText.t("settings.hud", "HUD"), "");
        this.link(hud, JelloText.t("settings.hud.layout", "HUD layout"),
                JelloText.t("settings.hud.layout.sub", "Move, hide and layer what is on screen"), Ui6HudEditorScreen::open);
        if (AtlasHudPanelScreen.available()) {
            this.link(hud, JelloText.t("settings.hud.minimap", "Minimap"),
                    JelloText.t("settings.hud.minimap.sub", "Its size, zoom and what it shows"),
                    () -> AtlasHudPanelScreen.open(Minecraft.getInstance().gui.screen()));
        }

        Category keys = this.category("Keys", JelloText.t("settings.interface.keys", "Keys"), "");
        this.key(keys, JelloText.t("settings.keys.hub", "Jello"), JelloText.t("settings.keys.hub.sub", "Opens and closes this window"),
                AiKeys.HUB.text(), this::openControls);
        this.key(keys, JelloText.t("settings.keys.friends", "Friends"), JelloText.t("settings.keys.friends.sub", "Opens this window on your friends"),
                NetworkEntry.friendsKeyLabel(), this::openControls);
        this.key(keys, JelloText.t("settings.keys.clickGui", "Click GUI"), JelloText.t("settings.keys.clickGui.sub", "Modules and their settings"),
                screenKey(KeyManager.CLICK_GUI_SCREEN), this::openKeybinds);
        this.key(keys, JelloText.t("settings.keys.search", "Search"), JelloText.t("settings.keys.search.sub", "Finds any module, page or setting"),
                screenKey(KeyManager.SPOTLIGHT_SCREEN), this::openKeybinds);
        this.key(keys, JelloText.t("settings.keys.map", "Map"), JelloText.t("settings.keys.map.sub", "The full-screen map"),
                screenKey(KeyManager.MAPS_SCREEN), this::openKeybinds);
        this.header(keys, JelloText.t("settings.keys.all", "All keys"));
        this.link(keys, JelloText.t("settings.keys.manager", "Keybind Manager"),
                JelloText.t("settings.keys.manager.sub", "A keyboard with every module and screen on it"), this::openKeybinds);
        this.link(keys, JelloText.t("settings.keys.controls", "Minecraft's controls"),
                JelloText.t("settings.keys.controls.sub", "Jello AI, Studio, emotes, pings and Friends have their keys there"), this::openControls);
        return title;
    }

    private void link(Category category, String label, String sub, Runnable open) {
        Row row = new Row(Kind.LINK, label, sub);
        row.link = JelloText.t("settings.open", "Open");
        row.action = () -> {
            UxRender.sound("clicksound");
            open.run();
        };
        category.rows.add(row);
    }

    private void key(Category category, String label, String sub, String key, Runnable change) {
        Row row = new Row(Kind.KEY, label, sub);
        row.value = key.isEmpty() ? JelloText.t("settings.interface.unbound", "Unbound") : key;
        row.link = JelloText.t("settings.change", "Change");
        row.action = change;
        category.rows.add(row);
    }

    private static String screenKey(String screen) {
        KeyManager keys = Client.getInstance().moduleManager.getKeyManager();
        String label = keys == null ? null : PaletteIndex.keyLabel(keys.getKeybindFor(screen));
        return label == null ? "" : label;
    }

    private void openControls() {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.setScreen(new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(mc.gui.screen(), mc.options));
    }

    /** The hub page's sizes: the hub's text is smaller than a screen's, and the list has no column of its own. */
    private void measureHub() {
        JelloHub.Pane pane = JelloHub.sigmaPane();
        float s = pane.w() / JelloHub.PANE_W;
        this.categoryFont = this.light(14, 26);
        this.labelFont = this.light(14, 26);
        this.cardX = Math.round(pane.x());
        this.cardY = Math.round(pane.y());
        this.cardW = Math.round(pane.w());
        this.cardH = Math.round(pane.h());
        this.columnW = Math.round(258.0F * s);
        this.categoryTop = 0;
        this.categoryStep = Math.min(Math.round(Math.max(33.0F, 49.0F * s)), this.cardH / 10);
        this.categoryH = this.categoryStep - Math.max(1, Math.round(5.0F * s));
        this.categoryTextX = Math.round(16.0F * s);
        this.contentRight = this.cardX + this.cardW - Math.round(14.0F * s);
        this.rowsTop = 0;
        this.checkW = Math.round(this.check * 1.7F);
        this.styleW = Math.min(Math.round(314.0F * s), (this.contentRight - this.cardX - this.columnW - Math.round(52.0F * s)) / 2);
        this.styleH = Math.round(176.0F * s);
    }

    /** The two looks as small pictures, the one in use ringed. */
    private void drawStyles(Row row, int x, int y, float alpha, boolean inView) {
        float s = this.styleH / 176.0F;
        int gap = Math.round(16.0F * s);
        row.optionX = new int[]{x, x + this.styleW, x + this.styleW + gap, x + 2 * this.styleW + gap};
        row.optionTop = inView ? y : -1;
        JelloUi.Style chosen = JelloUi.chosen();
        for (int i = 0; i < 2; i++) {
            boolean six = i == 0;
            boolean on = (chosen == JelloUi.Style.JELLO6) == six;
            float cx = row.optionX[i * 2];
            boolean over = !this.alertOpen() && this.mouseX >= cx && this.mouseX < cx + this.styleW && this.mouseY >= y && this.mouseY < y + this.styleH;
            float r = 16.0F * s;
            UxRender.round(cx, y, this.styleW, this.styleH, r, UxRender.alpha(0xFFFFFFFF, (on || over ? 0.72F : 0.55F) * alpha));
            if (on) {
                UxRender.roundStroke(cx, y, this.styleW, this.styleH, r, 2.5F * s, UxRender.alpha(ACCENT, alpha));
            }
            float px = cx + 14.0F * s;
            float py = y + 14.0F * s;
            float pw = this.styleW - 28.0F * s;
            float ph = 92.0F * s;
            int left = UxRender.alpha(0xFF7FB2E5, alpha);
            int right = UxRender.alpha(0xFF5E9068, alpha);
            GuiUx.gradient(px, py, pw, ph, six ? 10.0F * s : 0.0F, left, right, right, left);
            float wx = px + 28.0F * s;
            float wy = py + 18.0F * s;
            float ww = Math.min(150.0F * s, pw - 40.0F * s);
            float wh = ph - 18.0F * s;
            if (six) {
                UxRender.round(wx, wy, ww, wh, 10.0F * s, UxRender.alpha(0xFFFFFFFF, alpha));
                UxRender.round(wx + 12.0F * s, wy + 14.0F * s, 60.0F * s, 9.0F * s, 4.5F * s, UxRender.alpha(ACCENT, alpha));
            } else {
                UxRender.rect(wx, wy, ww, wh, UxRender.alpha(0xFFFFFFFF, alpha));
                UxRender.rect(wx + 12.0F * s, wy + 14.0F * s, 60.0F * s, 9.0F * s, UxRender.alpha(ACCENT, alpha));
            }
            float line = Math.min(110.0F * s, ww - 24.0F * s);
            UxRender.rect(wx + 12.0F * s, wy + 34.0F * s, line, 6.0F * s, UxRender.alpha(0xFFD3D7DE, alpha));
            UxRender.rect(wx + 12.0F * s, wy + 48.0F * s, line * 0.82F, 6.0F * s, UxRender.alpha(0xFFD3D7DE, alpha));

            float ty = py + ph + 10.0F * s;
            GuiUx.text(this.labelFont, px + 4.0F * s, ty, six ? "Jello 6" : "Jello 5", UxRender.alpha(INK, alpha));
            GuiUx.text(this.sublineFont, px + 4.0F * s, ty + 22.0F * s, fit(this.sublineFont, six ? JelloText.t("settings.look.six", "Rounded, glass")
                    : JelloText.t("settings.look.five", "The Sigma look"), Math.round(pw - 44.0F * s)), UxRender.alpha(SUB, alpha));
            float dot = 11.0F * s;
            float dx = px + pw - 4.0F * s - dot;
            float dy = ty + 21.0F * s;
            if (on) {
                UxRender.circle(dx, dy, dot, UxRender.alpha(ACCENT, alpha));
                GuiUx.image(dx - dot, dy - dot, dot * 2.0F, dot * 2.0F, Resources.checkPNG, UxRender.alpha(0xFFFFFFFF, alpha));
            } else {
                UxRender.roundStroke(dx - dot, dy - dot, dot * 2.0F, dot * 2.0F, dot, 1.6F * s, UxRender.alpha(0xFF9AA1AD, alpha));
            }
        }
    }

    /** The list on the hub's own glass: words, the shown one on a pale pill, and a thin line to the content. */
    private void drawHubCategories() {
        int room = this.columnW - this.categoryTextX - Math.round(this.categoryH * 0.8F);
        int at = 0;
        for (int i = 0; i < this.categories.size(); i++) {
            if (this.isPlugins(i)) {
                continue;
            }
            int top = this.cardY + this.categoryTop + at++ * this.categoryStep;
            int w = this.columnW - Math.round(this.categoryH * 0.5F);
            boolean selected = i == this.current;
            boolean over = !selected && !this.alertOpen() && this.mouseX >= this.cardX && this.mouseX < this.cardX + w
                    && this.mouseY >= top && this.mouseY < top + this.categoryH;
            if (selected || over) {
                UxRender.round(this.cardX, top, w, this.categoryH, this.categoryH * 0.25F, selected ? UxRender.alpha(ACCENT, 0.15F) : 0x0C000000);
            }
            GuiUx.text(this.categoryFont, this.cardX + this.categoryTextX, top + (this.categoryH - this.categoryFont.getHeight()) / 2.0F,
                    fit(this.categoryFont, this.categories.get(i).name, room), selected ? ACCENT : INK);
        }
        UxRender.rect(this.cardX + this.columnW, this.cardY, 1.0F, this.cardH - this.m(8, 24), 0x1E1B2430);
    }

    // =====================================================================================================
    // Sizes
    // =====================================================================================================

    /** A size between its compact value (854x480 window) and its full one (1920x1080 and up). */
    /** A size between the compact and the full one; {@code k} above 1 is the hub on a screen past 1080p, that many times as big. */
    static float size(int compact, int full, float k) {
        return k <= 1.0F ? compact + (full - compact) * k : (compact + (full - compact) * HUB_K) * k;
    }

    private int m(int compact, int full) {
        return Math.round(size(compact, full, this.k));
    }

    private TrueTypeFont light(int compact, int full) {
        return nearest(LIGHT_SIZES, LIGHT, size(compact, full, this.k));
    }

    private TrueTypeFont medium(int compact, int full) {
        return nearest(MEDIUM_SIZES, MEDIUM, size(compact, full, this.k));
    }

    private static TrueTypeFont nearest(int[] sizes, TrueTypeFont[] fonts, float size) {
        int best = 0;
        for (int i = 1; i < sizes.length; i++) {
            if (Math.abs(sizes[i] - size) < Math.abs(sizes[best] - size)) {
                best = i;
            }
        }
        return fonts[best];
    }

    /** Sizes the card and everything in it to the window; at 1920x1080 and up it is the design as drawn. */
    private void measure(int w, int h) {
        float scale = Math.min(w / 1920.0F, h / 1080.0F);
        this.k = Math.max(0.0F, Math.min(1.0F, (scale - SMALL) / (1.0F - SMALL)));
        if (this.hub) {
            float s = JelloHub.sigmaPane().w() / JelloHub.PANE_W;
            this.k = s <= 1.0F ? Math.max(0.0F, HUB_K * (s - SMALL) / (1.0F - SMALL)) : s;
        }
        this.titleFont = this.medium(25, 50);
        this.subtitleFont = this.light(14, 20);
        this.categoryFont = this.light(18, 25);
        this.footerFont = this.light(12, 18);
        this.headingFont = this.light(24, 36);
        this.descriptionFont = this.light(14, 20);
        this.labelFont = this.light(18, 25);
        this.sublineFont = this.light(14, 18);
        this.linkFont = this.light(14, 20);

        int top = this.m(78, 150);
        int bottom = this.m(14, 24);
        this.cardW = Math.max(320, Math.min(this.m(806, 1320), w - 2 * this.m(24, 80)));
        this.cardH = Math.max(200, Math.min(this.m(388, 794), h - top - this.m(14, 40)));
        this.cardX = (w - this.cardW) / 2;
        this.cardY = Math.max(top, Math.min((h - this.cardH) / 2 + this.m(30, 71), h - bottom - this.cardH));
        this.cardR = this.m(10, 14);
        this.titleUp = this.m(62, 128);
        this.escUp = this.m(48, 92);
        this.subtitleUp = this.m(28, 56);

        this.columnW = this.m(190, 300);
        this.categoryTop = this.m(16, 30);
        this.categoryH = this.m(38, 60);
        this.categoryStep = this.categoryH + 1;
        this.categoryTextX = this.m(24, 40);
        this.footerUp1 = this.m(42, 66);
        this.footerUp2 = this.m(26, 44);

        this.contentX = this.cardX + this.columnW + this.m(32, 52);
        this.contentRight = this.cardX + this.cardW - this.m(28, 50);
        this.headingY = this.m(18, 38);
        this.descriptionY = this.m(54, 96);
        this.rowsTop = this.m(88, 146);
        this.thumbW = this.m(96, 144);
        this.thumbH = Math.round(this.thumbW * (float) h / (float) Math.max(1, w));
        this.thumbR = this.m(5, 7);
        this.thumbRow = Math.max(this.m(66, 100), this.thumbH + this.m(10, 19));
        this.thumbGap = this.m(18, 26);
        this.thumbLabelY = this.m(8, 14);
        this.thumbSubY = this.m(30, 48);
        this.rowH = this.m(54, 82);
        this.labelY = this.m(1, 2);
        this.subY = this.m(24, 34);
        this.headerRow = this.m(30, 44);
        this.headerGap = this.m(14, 22);
        this.headerTextY = this.m(8, 12);
        this.noteRow = this.m(40, 56);
        this.noteTextY = this.m(12, 18);
        this.hairlineUp = this.m(8, 10);
        this.check = this.m(24, 34);
        this.checkW = this.check;
        this.checkVisual = this.m(38, 56);
        this.sideY = this.m(10, 16);
        this.resetUp = this.m(34, 52);
        this.textGap = this.m(14, 20);
        this.capPad = this.m(16, 22);
        this.capGap = this.m(12, 18);
        this.segH = this.m(18, 33);
        this.segPad = this.m(7, 15);
        this.segInset = this.m(2, 3);
        this.capY = this.m(8, 13);
        this.capH = this.m(24, 30);
        this.capR = this.m(5, 7);
        this.capTextX = this.m(8, 11);
        this.capTextY = this.m(12, 18);
        this.rise = this.m(6, 10);
        this.hitUp = this.m(3, 4);
        this.hitDown = this.m(20, 28);

        this.statsFont = this.light(18, 28);
        this.statsPadX = this.m(12, 20);
        this.statsPadY = this.m(6, 10);
        this.statsGap = this.m(16, 30);
        this.statsCaptionY = this.statsFont.getHeight() + this.m(1, 2);
        this.statsH = this.statsPadY * 2 + this.statsCaptionY + this.sublineFont.getHeight();
        this.statsRowGap = this.m(10, 16);
        this.versionGap = this.m(6, 10);
        this.barH = this.m(34, 50);
        this.barUp = this.barH + this.m(12, 20);
        this.barPadX = this.m(12, 18);
        this.barR = this.m(7, 10);
        if (this.hub) {
            this.measureHub();
        }
    }

    /** Where the content starts: right of the list, or at the page's edge without one. */
    private int columnRight() {
        return this.pluginsAlone() ? this.cardX : this.cardX + this.columnW;
    }

    /** {@code text} cut to {@code width} with "..."; the same string when it fits. */
    private static String fit(TrueTypeFont font, String text, int width) {
        if (GuiUx.width(font, text) <= width) {
            return text;
        }
        int dots = GuiUx.width(font, "...");
        int end = text.length();
        while (end > 0 && GuiUx.width(font, text.substring(0, end)) + dots > width) {
            end--;
        }
        return text.substring(0, end).stripTrailing() + "...";
    }

    /** The bottom of the scrolling content's window, from the card's top: above "Reset to defaults" when it is shown. */
    private int viewBottom(Category category) {
        SettingsPage page = shown(category);
        if (page != null && page.footer() > 0) {
            return this.cardH - page.footer() - this.m(4, 8);
        }
        if (category.resettable && category.sub == null) {
            return this.cardH - this.resetUp - this.m(4, 8);
        }
        // Performance keeps room for its restart bar only while a change waits for a restart.
        return category.footer > 0 && (PerformanceMods.anyPending() || GraphicsChoice.pending()) ? this.cardH - category.footer : this.cardH - this.m(10, 16);
    }

    private static String statsCaption(int i) {
        return switch (i) {
            case 0 -> JelloText.t("settings.performance.fps", "FPS now");
            case 1 -> JelloText.t("settings.performance.memory", "Memory");
            default -> JelloText.t("settings.performance.launch", "Last launch");
        };
    }
    /** The widest each value gets, so the strip keeps its size as the numbers change. */
    private static final String[] STATS_WIDEST = {"999", "9,999 MB", "99.9 s"};

    private int statsColumn(int i) {
        return Math.max(GuiUx.width(this.statsFont, STATS_WIDEST[i]), GuiUx.width(this.sublineFont, statsCaption(i)));
    }

    private int statsWidth() {
        int width = 2 * this.statsPadX + 2 * this.statsGap;
        for (int i = 0; i < STATS_WIDEST.length; i++) {
            width += this.statsColumn(i);
        }
        return width;
    }

    // ---- the language choice (lane b5-settings, boards S02 and S03) ----

    /** The Language row's value: the language picked, or "Same as Minecraft" and what that shows. */
    private static String languageValue() {
        JelloLanguage chosen = JelloLanguage.byTag(JelloText.choice());
        if (chosen != null) {
            return chosen.nativeName();
        }
        JelloLanguage mapped = JelloLanguage.forMinecraft(JelloText.minecraftCode());
        JelloLanguage shown = JelloText.translated(mapped) > 0.0F ? mapped : JelloLanguage.ENGLISH;
        return JelloText.t("settings.language.sameAs", "Same as Minecraft · {0}", shown.nativeName());
    }

    /** Dev (capture runner): this screen on Interface with the language choice open. */
    public void devOpenLanguages() {
        this.showCategory(this.categoryIndex("Interface"));
        if (!this.hub) {
            this.openLanguages(false);
        }
    }

    /** Shows the language choice in place of Interface's rows; {@code fade}: with the category fade. */
    private void openLanguages(boolean fade) {
        this.interfaceCategory.sub = this.languages;
        this.layout(this.interfaceCategory);
        this.subChanged(fade);
    }

    private void closeLanguages() {
        Category ui = this.interfaceCategory;
        if (ui.sub != null) {
            ui.sub = null;
            ui.bottom = ui.rowsBottom;
            this.subChanged(true);
        }
    }

    private void subChanged(boolean fade) {
        this.switchedAt = fade ? Util.getMillis() : Util.getMillis() - FADE_MS;
        this.scroll = 0.0F;
        this.scrollTarget = 0.0F;
        this.select(this.current);
    }

    /** A pick in the language choice: saved at once, then this screen again in that language, still on the choice. */
    private void chooseLanguage(@Nullable JelloLanguage language) {
        this.applyLanguage(language, true);
    }

    /** Saves {@code language} and, when it changed, opens this screen again in it on Interface ({@code list}: with the choice open). */
    private void applyLanguage(@Nullable JelloLanguage language, boolean list) {
        String before = JelloText.choice();
        JelloText.choose(language);
        if (before.equals(JelloText.choice())) {
            return;
        }
        JelloSettingsScreen next = new JelloSettingsScreen();
        next.showCategory(next.categoryIndex("Interface"));
        if (list && !this.hub) {
            next.openLanguages(false);
        }
        SigmaScreenHost.open(next);
    }

    /** "Show keys": switched, then this screen again at the same place, so its own text follows at once (as after a language pick). */
    private void showKeys(boolean on) {
        JelloText.setShowKeys(on);
        JelloSettingsScreen next = new JelloSettingsScreen();
        next.showCategory(next.categoryIndex("About"));
        next.scroll = this.scroll;
        next.scrollTarget = this.scrollTarget;
        SigmaScreenHost.open(next);
    }

    /** The page a category shows: its sub page while one is open, else its own page, or null for rows. */
    private static @Nullable SettingsPage shown(Category category) {
        return category.sub != null ? category.sub : category.page;
    }

    /** The restart question; Plugins asks it for "Restart now", "Restart normally" and "Try again". */
    private void askRestart() {
        this.restartAlert.setFocused(true);
        this.restartAlert.method13603(true);
    }

    /** Opens Jello Settings on the page of the plugin {@code id}. */
    public static void openPlugin(String id) {
        JelloSettingsScreen settings = new JelloSettingsScreen();
        settings.showPlugin(id);
        SigmaScreenHost.open(settings);
    }

    /** Shows the Plugins category with {@code id}'s page open (the Spotlight's "<name> settings"); false without it. */
    public boolean showPlugin(String id) {
        LoadedPlugin plugin = PluginManager.byId(id);
        int index = this.categoryIndex("Plugins");
        if (plugin == null || this.plugins == null || index < 0) {
            return false;
        }
        this.showCategory(index);
        this.plugins.showPlugin(plugin);
        this.plugins.takeViewChange();
        return true;
    }

    /** An alert is open: it takes the input. */
    private boolean alertOpen() {
        return this.vanillaMenuAlert.isHovered() || this.restartAlert.isHovered();
    }

    private int maxScroll(Category category) {
        return Math.max(0, category.bottom - this.viewBottom(category));
    }

    // =====================================================================================================
    // Building
    // =====================================================================================================

    private Category category(String id, String name, String description) {
        Category category = new Category(id, name, description);
        this.categories.add(category);
        return category;
    }

    private Row toggle(Category category, String label, String sub, boolean byDefault, BooleanSupplier get, Consumer<Boolean> set) {
        Row row = new Row(Kind.TOGGLE, label, sub);
        row.get = get;
        row.set = set;
        row.byDefault = byDefault;
        category.rows.add(row);
        return row;
    }

    /** The switch of a Jello screen that replaces one of Minecraft's, with a picture of the one in use. */
    private Row thumbToggle(Category category, int thumb, String label, String sub, BooleanSupplier get, Consumer<Boolean> set) {
        Row row = this.toggle(category, label, sub, true, get, set);
        row.thumb = thumb;
        row.minecraftWhenOff = true;
        return row;
    }

    private void header(Category category, String title) {
        category.rows.add(new Row(Kind.HEADER, title.toUpperCase(Locale.ROOT), ""));
    }

    /** Places a category's rows and makes the checks of its toggles (shown only while it is the current one). */
    private void layout(Category category) {
        SettingsPage page = shown(category);
        if (page != null) {
            category.bottom = (page.ownHeading() ? 0 : this.rowsTop) + page.measure(this.k, this.contentRight - this.contentX);
            return;
        }
        int y = this.rowsTop;
        List<Row> rows = category.rows;
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row.kind == Kind.HEADER && i > 0) {
                y += this.headerGap;
            }
            row.y = y;
            row.height = switch (row.kind) {
                case HEADER -> this.headerRow;
                case NOTE -> this.noteRow;
                case STATS -> this.statsH + this.statsRowGap;
                case STYLE -> this.styleH + this.headerGap;
                default -> row.thumb != THUMB_NONE ? this.thumbRow : this.rowH;
            };
            Row next = i + 1 < rows.size() ? rows.get(i + 1) : null;
            row.hairline = row.kind != Kind.HEADER && row.kind != Kind.NOTE && row.kind != Kind.STATS && row.kind != Kind.STYLE && next != null && next.kind != Kind.HEADER
                    && next.kind != Kind.NOTE;
            int visual = row.thumb != THUMB_NONE ? this.thumbH : this.checkVisual;
            row.checkY = row.y + (visual - this.check) / 2;
            if ((row.kind == Kind.TOGGLE || row.kind == Kind.MOD) && row.get != null && row.set != null) {
                JelloCheck box = new JelloCheck(this, "setting " + category.id + " " + i, this.contentRight - this.checkW, this.cardY + row.checkY,
                        this.checkW, this.check);
                box.method13705(row.get.getAsBoolean(), false);
                Consumer<Boolean> set = row.set;
                BooleanSupplier get = row.get;
                box.onPress(element -> {
                    set.accept(box.method13703());
                    if (get.getAsBoolean() != box.method13703()) {
                        // Not applied (a mod's config could not be written): the check shows what is in effect.
                        box.method13705(get.getAsBoolean(), false);
                    }
                    save();
                });
                this.addToList(box);
                row.box = box;
            }
            y += row.height;
        }
        category.bottom = y;
        category.rowsBottom = y;
    }

    // =====================================================================================================
    // Settings
    // =====================================================================================================

    /** Turning the Jello main menu off asks first: there is no button back on vanilla's title screen. */
    private void setMainMenu(boolean on) {
        if (on) {
            GuiManager.setVanillaTitleScreen(false);
            return;
        }
        if (this.mainMenuBox != null) {
            this.mainMenuBox.method13705(!this.hub, false);
        }
        this.vanillaMenuAlert.setFocused(true);
        this.vanillaMenuAlert.method13603(true);
    }

    private void openKeybinds() {
        save();
        Minecraft.getInstance().gui.setScreen(new KeyboardHolder(Component.literal("Keybind Manager"), this.hub ? () -> openCategory("Keys") : null));
    }

    /** "Reset to defaults": the current category's toggles (and the Spotlight key) back to how a fresh client has them. */
    private void resetCategory() {
        Category category = this.categories.get(this.current);
        for (Row row : category.rows) {
            if (row.box != null && row.set != null && row.box.method13703() != row.byDefault) {
                row.box.method13705(row.byDefault, false);
                row.set.accept(row.byDefault);
            } else if (row.kind == Kind.KEY && row.value.isEmpty()) {
                KeyManager keys = Client.getInstance().moduleManager.getKeyManager();
                if (keys != null) {
                    keys.bindScreen(KeyManager.DEFAULT_SPOTLIGHT_KEY, KeyManager.SPOTLIGHT_SCREEN);
                    this.spotlightKey = spotlightKeyLabel();
                }
            }
        }
        save();
        if (category == this.interfaceCategory && !JelloText.choice().isEmpty()) {
            // Interface's Language goes back to Same as Minecraft too; the screen comes again in that language.
            this.applyLanguage(null, false);
        }
    }

    /** Settings are saved as they change ("Saved automatically"); UxStore keeps its own file. */
    private static void save() {
        Client.getInstance().saveClientData();
    }

    private static String spotlightKeyLabel() {
        try {
            KeyManager keys = Client.getInstance().moduleManager.getKeyManager();
            String key = keys != null ? keys.getKeybindFor(KeyManager.SPOTLIGHT_SCREEN) : null;
            String label = PaletteIndex.keyLabel(key);
            if (label == null) {
                return JelloText.t("settings.interface.unbound", "Unbound");
            }
            return KeyManager.DEFAULT_SPOTLIGHT_KEY.equals(key) ? JelloText.t("settings.interface.keyDefault", "{0}  (default)", label) : label;
        } catch (RuntimeException e) {
            return JelloText.t("settings.interface.unbound", "Unbound");
        }
    }

    // =====================================================================================================
    // Lifecycle
    // =====================================================================================================

    /** Frees the thumbnails' textures once this screen is no longer shown. */
    private static void tickActive(Minecraft mc) {
        JelloSettingsScreen screen = active;
        if (screen == null) {
            return;
        }
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host == null || host.getRoot() != screen) {
            screen.dispose();
            active = null;
        }
    }

    private void dispose() {
        if (this.multiplayerPreview != null) {
            this.multiplayerPreview.disposePreview();
            this.multiplayerPreview = null;
        }
        this.menuPreview = null;
    }

    /** The index of the category whose English name is {@code name}, or -1. */
    public int categoryIndex(String name) {
        if (this.hub && (name.equals("Screens") || name.equals("Interface"))) {
            // Where the hub keeps them.
            name = name.equals("Screens") ? "Look" : "Language";
        }
        for (int i = 0; i < this.categories.size(); i++) {
            if (this.categories.get(i).id.equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /** Shows the category at {@code index} without the fade. */
    public void showCategory(int index) {
        this.select(index);
        this.switchedAt = Util.getMillis() - FADE_MS;
    }

    private void select(int index) {
        if (index < 0 || index >= this.categories.size()) {
            return;
        }
        if (index != this.current) {
            this.switchedAt = Util.getMillis();
            this.scroll = 0.0F;
            this.scrollTarget = 0.0F;
            Category left = this.categories.get(this.current);
            if (left.sub != null) {
                left.sub = null;
                left.bottom = left.rowsBottom;
            }
        }
        this.current = index;
        if (this.hub) {
            this.contentX = this.columnRight() + (this.pluginsAlone() ? this.m(2, 14) : Math.round(this.columnW * 0.14F));
        }
        for (int c = 0; c < this.categories.size(); c++) {
            Category category = this.categories.get(c);
            for (Row row : category.rows) {
                if (row.box != null) {
                    row.box.setSelfVisible(c == index && category.sub == null);
                }
            }
        }
    }

    // =====================================================================================================
    // Input
    // =====================================================================================================

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (this.menuPreview != null) {
            // The thumbnail's bubbles drift with its own updates; (0, 0) keeps its parallax at rest and hovers nothing.
            this.menuPreview.updatePanelDimensions(0, 0);
        }
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        if (super.onClick(mouseX, mouseY, mouseButton)) {
            return true;
        }
        if (mouseButton != 0 || this.alertOpen()) {
            return false;
        }
        // Categories.
        if (mouseX >= this.cardX && mouseX < this.columnRight()) {
            int at = 0;
            for (int i = 0; i < this.categories.size(); i++) {
                if (this.hub && this.isPlugins(i)) {
                    continue;
                }
                int top = this.cardY + this.categoryTop + at++ * this.categoryStep;
                if (mouseY >= top && mouseY < top + this.categoryH) {
                    if (i != this.current) {
                        UxRender.sound("clicksound");
                        this.select(i);
                    }
                    return true;
                }
            }
            return false;
        }
        if (this.fade() < 1.0F) {
            return false;
        }
        Category category = this.categories.get(this.current);
        if (this.resetY >= 0 && category.resettable && mouseY >= this.resetY - this.hitUp && mouseY <= this.resetY + this.hitDown
                && mouseX >= this.resetX1 && mouseX <= this.resetX2) {
            this.resetCategory();
            return true;
        }
        if (this.restartY >= 0 && category == this.performance && mouseY >= this.restartY - this.hitUp && mouseY <= this.restartY + this.hitDown
                && mouseX >= this.restartX1 && mouseX <= this.restartX2) {
            this.restartAlert.setFocused(true);
            this.restartAlert.method13603(true);
            return true;
        }
        SettingsPage page = shown(category);
        if (page != null && page.clickFooter(mouseX, mouseY)) {
            return true;
        }
        if (mouseY < this.cardY || mouseY >= this.cardY + this.viewBottom(category)) {
            return false;
        }
        if (page != null) {
            return page.click(mouseX, mouseY);
        }
        int scrolled = Math.round(this.scroll);
        for (Row row : category.rows) {
            if (row.action != null && row.linkY >= 0 && mouseY >= row.linkY - this.hitUp && mouseY <= row.linkY + this.hitDown
                    && mouseX >= row.linkX1 && mouseX <= row.linkX2) {
                row.action.run();
                return true;
            }
            if (row.kind == Kind.CHOICE && row.choose != null && row.optionTop >= 0 && mouseY >= row.optionTop
                    && mouseY < row.optionTop + this.segH) {
                for (int i = 0; i + 1 < row.optionX.length; i++) {
                    if (mouseX >= row.optionX[i] && mouseX < row.optionX[i + 1]) {
                        if (row.selected == null || row.selected.getAsInt() != i) {
                            UxRender.sound("clicksound");
                            row.choose.accept(i);
                        }
                        return true;
                    }
                }
            }
            if (row.kind == Kind.STYLE && row.optionTop >= 0 && mouseY >= row.optionTop && mouseY < row.optionTop + this.styleH) {
                for (int i = 0; i < 2; i++) {
                    if (mouseX >= row.optionX[i * 2] && mouseX < row.optionX[i * 2 + 1]) {
                        UxRender.sound("clicksound");
                        JelloUi.setStyle(i == 0 ? JelloUi.Style.JELLO6 : JelloUi.Style.JELLO5);
                    }
                }
                return true;
            }
            // A click anywhere on a toggle's row flips it, as on its check.
            int top = this.cardY + row.y - scrolled;
            if (row.box != null && mouseX >= this.contentX && mouseX < this.contentRight && mouseY >= top
                    && mouseY < top + row.height - this.hairlineUp - 2) {
                row.box.method13704(!row.box.method13703());
                return true;
            }
        }
        return false;
    }

    @Override
    public void voidEvent3(float amount) {
        super.voidEvent3(amount);
        if (this.alertOpen()) {
            return;
        }
        if (this.mouseX >= this.columnRight() && this.mouseX < this.cardX + this.cardW && this.mouseY >= this.cardY
                && this.mouseY < this.cardY + this.cardH) {
            int max = this.maxScroll(this.categories.get(this.current));
            this.scrollTarget = Math.max(0.0F, Math.min(max, this.scrollTarget - amount * this.m(40, 60)));
        }
    }

    @Override
    public void keyPressed(int keyCode) {
        super.keyPressed(keyCode);
        if (keyCode == 256) {
            if (this.vanillaMenuAlert.isHovered()) {
                this.vanillaMenuAlert.method13603(false);
                return;
            }
            if (this.restartAlert.isHovered()) {
                this.restartAlert.method13603(false);
                return;
            }
            SettingsPage page = shown(this.categories.get(this.current));
            if (page != null && page.keyPressed(keyCode)) {
                return;
            }
            save();
            if (this.hub) {
                JelloHub.close();
            } else {
                Minecraft.getInstance().gui.setScreen(new TitleScreen());
            }
        } else if (!this.alertOpen() && !this.pluginsAlone() && (keyCode == 264 || keyCode == 265)) {
            int step = keyCode == 264 ? 1 : -1;
            int next = this.current + step;
            this.select(this.hub && next >= 0 && next < this.categories.size() && this.isPlugins(next) ? next + step : next);
        }
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public int getFPS() {
        return 60;
    }

    /** The Jello fade of the category content: 0 just switched, 1 settled (ease-out). */
    private float fade() {
        float t = Math.min(1.0F, (float) (Util.getMillis() - this.switchedAt) / FADE_MS);
        return 1.0F - (1.0F - t) * (1.0F - t);
    }

    @Override
    public void draw(float partialTicks) {
        if (this.hub) {
            if (!this.pluginsAlone()) {
                this.drawHubCategories();
            }
        } else {
        this.drawBackground();
        String esc = JelloText.t("settings.escToClose", "Esc to close");
        int escW = GuiUx.width(this.subtitleFont, esc);
        GuiUx.text(this.titleFont, this.cardX, this.cardY - this.titleUp,
                fit(this.titleFont, JelloText.t("settings.title", "Jello Settings"), this.cardW - escW - this.textGap), WHITE);
        GuiUx.text(this.subtitleFont, this.cardX + this.m(2, 3), this.cardY - this.subtitleUp,
                fit(this.subtitleFont, JelloText.t("settings.subtitle", "How the client looks and behaves. Modules stay in the Click GUI."), this.cardW), UxRender.alpha(WHITE, 0.9F));
        GuiUx.text(this.subtitleFont, this.cardX + this.cardW - escW, this.cardY - this.escUp, esc, UxRender.alpha(WHITE, 0.8F));

        // The card: grey column on the left, white content on the right.
        UxRender.shadow(this.cardX, this.cardY, this.cardW, this.cardH, this.cardR, this.m(18, 30), this.m(5, 8), 0.16F);
        UxRender.round(this.cardX, this.cardY, this.cardW, this.cardH, this.cardR, COLUMN);
        UxRender.round(this.cardX + this.columnW, this.cardY, this.cardW - this.columnW, this.cardH, this.cardR, WHITE);
        UxRender.rect(this.cardX + this.columnW, this.cardY, this.cardR, this.cardH, WHITE);
        this.drawCategories();
        }

        Category category = this.categories.get(this.current);
        SettingsPage page = shown(category);
        if (page != null) {
            // A page's height changes with what it shows (a plugin's page, an error opened under its row).
            this.layout(category);
            if (page.takeViewChange()) {
                this.switchedAt = Util.getMillis();
                this.scroll = 0.0F;
                this.scrollTarget = 0.0F;
            }
        }
        int viewBottom = this.viewBottom(category);
        int max = this.maxScroll(category);
        this.scrollTarget = Math.max(0.0F, Math.min(max, this.scrollTarget));
        this.scroll += (this.scrollTarget - this.scroll) * 0.35F;
        if (Math.abs(this.scrollTarget - this.scroll) < 0.5F) {
            this.scroll = this.scrollTarget;
        }
        int scrolled = Math.round(this.scroll);
        boolean clipped = max > 0;
        float alpha = this.fade();
        int dy = Math.round((1.0F - alpha) * this.rise) - scrolled;
        int width = this.contentRight - this.contentX;
        if (clipped) {
            UxRender.clip(this.columnRight(), this.cardY, this.cardX + this.cardW - this.columnRight(), viewBottom);
        }
        boolean stats = category == this.performance && this.statsBeside;
        int headWidth = stats ? width - this.statsWidth() - this.textGap : width;
        boolean ownHeading = page != null && page.ownHeading();
        if (!ownHeading && !this.hub) {
            GuiUx.text(this.headingFont, this.contentX, this.cardY + this.headingY + dy, fit(this.headingFont, category.name, headWidth),
                    UxRender.alpha(INK, alpha));
            GuiUx.text(this.descriptionFont, this.contentX, this.cardY + this.descriptionY + dy,
                    fit(this.descriptionFont, category.description, headWidth), UxRender.alpha(SUB, alpha));
        }
        if (stats) {
            this.drawStats(this.contentRight - this.statsWidth(), this.cardY + this.headingY + dy, alpha);
        }
        if (page != null) {
            boolean hover = !this.alertOpen() && this.mouseY >= this.cardY && this.mouseY < this.cardY + viewBottom;
            page.draw(this.contentX, this.cardY + (ownHeading ? 0 : this.rowsTop) + dy, alpha, this.mouseX, this.mouseY, hover);
        }
        if (category.sub == null) {
            List<Row> rows = category.rows;
            for (int i = 0; i < rows.size(); i++) {
                this.drawRow(rows.get(i), dy, alpha, viewBottom, clipped);
            }
        }
        if (clipped) {
            UxRender.unclip();
            this.drawScrollbar(category, viewBottom, max, alpha);
        }
        if (category.resettable && category.sub == null) {
            String reset = JelloText.t("settings.reset", "Reset to defaults");
            this.resetX2 = this.contentRight;
            this.resetX1 = this.contentRight - GuiUx.width(this.linkFont, reset);
            this.resetY = this.cardY + this.cardH - this.resetUp;
            GuiUx.text(this.linkFont, this.resetX1, this.resetY, reset,
                    UxRender.alpha(this.linkColor(this.resetX1, this.resetX2, this.resetY), alpha));
        } else {
            this.resetY = -1;
        }
        if (category == this.performance) {
            this.drawRestartBar(alpha);
        } else {
            this.restartY = -1;
        }
        if (page != null && page.footer() > 0) {
            page.drawFooter(this.contentX, this.contentRight, this.cardY + this.cardH, alpha, this.mouseX, this.mouseY, !this.alertOpen());
        }
        super.draw(alpha);
    }

    /** FPS now, memory in use and how long this launch took, in a tinted strip at {@code x, y}. */
    private void drawStats(int x, int y, float alpha) {
        UxRender.round(x, y, this.statsWidth(), this.statsH, this.barR, UxRender.alpha(STATS_FILL, alpha));
        Runtime runtime = Runtime.getRuntime();
        long usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L);
        long launch = PerformanceMods.launchMillis();
        String[] values = {Integer.toString(Minecraft.getInstance().getFps()), String.format(Locale.ROOT, "%,d MB", usedMb),
                launch < 0L ? "-" : String.format(Locale.ROOT, "%.1f s", launch / 1000.0)};
        int cx = x + this.statsPadX;
        for (int i = 0; i < values.length; i++) {
            GuiUx.text(this.statsFont, cx, y + this.statsPadY, values[i], UxRender.alpha(i == 0 ? ACCENT : INK, alpha));
            GuiUx.text(this.sublineFont, cx, y + this.statsPadY + this.statsCaptionY, statsCaption(i), UxRender.alpha(SUB, alpha));
            cx += this.statsColumn(i) + this.statsGap;
        }
    }

    /** While a mod's change waits for a restart: what changes, and "Restart now" (asks, then closes the game). */
    private void drawRestartBar(float alpha) {
        List<PerformanceMods.Mod> pending = PerformanceMods.pending();
        boolean graphics = GraphicsChoice.pending();
        if (pending.isEmpty() && !graphics) {
            this.restartY = -1;
            return;
        }
        int x = this.contentX;
        int top = this.cardY + this.cardH - this.barUp;
        UxRender.round(x, top, this.contentRight - x, this.barH, this.barR, UxRender.alpha(BAR_FILL, alpha));
        String link = JelloText.t("settings.restartNow", "Restart now");
        int textY = top + (this.barH - this.linkFont.getHeight()) / 2;
        this.restartX2 = this.contentRight - this.barPadX;
        this.restartX1 = this.restartX2 - GuiUx.width(this.linkFont, link);
        this.restartY = textY;
        GuiUx.text(this.linkFont, this.restartX1, textY, link, UxRender.alpha(this.linkColor(this.restartX1, this.restartX2, textY), alpha));
        String message;
        if (graphics && pending.isEmpty()) {
            PreferredGraphicsApi next = GraphicsChoice.chosen();
            message = next == PreferredGraphicsApi.DEFAULT
                    ? JelloText.t("settings.graphics.restartDefault", "Graphics goes back to Minecraft's default after a restart.")
                    : JelloText.t("settings.graphics.restart", "Graphics switches to {0} after a restart.", GraphicsChoice.label(next));
        } else if (pending.size() == 1 && !graphics) {
            PerformanceMods.Mod mod = pending.getFirst();
            message = PerformanceMods.wanted(mod)
                    ? JelloText.t("settings.performance.turnsOn", "{0} turns on after a restart.", mod.title)
                    : JelloText.t("settings.performance.turnsOff", "{0} turns off after a restart.", mod.title);
        } else {
            List<String> changing = new ArrayList<>();
            if (graphics) {
                changing.add(JelloText.t("settings.graphics", "Graphics"));
            }
            for (PerformanceMods.Mod mod : pending) {
                changing.add(mod.title);
            }
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < changing.size(); i++) {
                names.append(i == 0 ? "" : i == changing.size() - 1 ? JelloText.t("settings.list.and", " and ") : JelloText.t("settings.list.comma", ", "))
                        .append(changing.get(i));
            }
            message = JelloText.t("settings.performance.changeMany", "{0} change after a restart.", names);
        }
        GuiUx.text(this.linkFont, x + this.barPadX, textY, fit(this.linkFont, message, this.restartX1 - this.textGap - x - this.barPadX),
                UxRender.alpha(BAR_INK, alpha));
    }

    /**
     * A Performance row's right side: its status, then its check or "Always on" for a mod without an off switch. Returns
     * the status's left edge.
     */
    private int drawModSide(Row row, int sideTop, float alpha) {
        PerformanceMods.Mod mod = row.mod;
        int right = this.contentRight;
        if (row.box != null) {
            right -= this.checkW + this.textGap;
        } else if (mod != null && PerformanceMods.loaded(mod)) {
            String always = JelloText.t("settings.performance.alwaysOn", "Always on");
            right -= GuiUx.width(this.linkFont, always);
            GuiUx.text(this.linkFont, right, sideTop, always, UxRender.alpha(SUB, alpha));
            right -= this.textGap;
        }
        String status;
        int color;
        if (mod == null || !PerformanceMods.loaded(mod)) {
            status = JelloText.t("settings.performance.notLoaded", "Not loaded");
            color = SUB;
        } else if (PerformanceMods.pending(mod)) {
            status = JelloText.t("settings.performance.afterRestart", "After restart");
            color = WAITING;
        } else if (PerformanceMods.running(mod)) {
            status = JelloText.t("settings.performance.running", "Running");
            color = RUNNING;
        } else {
            status = JelloText.t("settings.off", "Off");
            color = SUB;
        }
        int statusX = right - GuiUx.width(this.linkFont, status);
        GuiUx.text(this.linkFont, statusX, sideTop, status, UxRender.alpha(color, alpha));
        return statusX;
    }

    private void drawCategories() {
        int textWidth = this.columnW - this.categoryTextX - this.m(10, 16);
        for (int i = 0; i < this.categories.size(); i++) {
            int top = this.cardY + this.categoryTop + i * this.categoryStep;
            boolean selected = i == this.current;
            boolean over = !selected && !this.alertOpen() && this.mouseX >= this.cardX && this.mouseX < this.cardX + this.columnW
                    && this.mouseY >= top && this.mouseY < top + this.categoryH;
            if (selected) {
                UxRender.rect(this.cardX, top, this.columnW, this.categoryH, ACCENT);
            } else if (over) {
                UxRender.rect(this.cardX, top, this.columnW, this.categoryH, 0x0A000000);
            }
            String name = fit(this.categoryFont, this.categories.get(i).name, textWidth);
            GuiUx.text(this.categoryFont, this.cardX + this.categoryTextX, top + (this.categoryH - this.categoryFont.getHeight()) / 2.0F,
                    name, selected ? WHITE : CATEGORY_INK);
            SettingsPage page = this.categories.get(i).page;
            int dot = page != null ? page.dot() : 0;
            if (dot != 0) {
                // A plugin failed (red) or needs something (orange): a dot after the name, ringed in the row's colour.
                float d = this.m(7, 9);
                float dx = this.cardX + this.categoryTextX + GuiUx.width(this.categoryFont, name) + this.m(7, 10) + d / 2.0F;
                float dy = top + this.categoryH / 2.0F;
                UxRender.circle(dx, dy, d / 2.0F + 2.0F, selected ? WHITE : COLUMN);
                UxRender.circle(dx, dy, d / 2.0F, dot);
            }
        }
        int bottom = this.cardY + this.cardH;
        GuiUx.text(this.footerFont, this.cardX + this.categoryTextX, bottom - this.footerUp1,
                fit(this.footerFont, this.footerVersion, textWidth), SUB);
        GuiUx.text(this.footerFont, this.cardX + this.categoryTextX, bottom - this.footerUp2, JelloText.t("settings.saved", "Saved automatically"), SUB);
    }

    /**
     * One row, {@code dy} below its place (the fade's rise less the scroll). With {@code clipped}, only what is inside the
     * content's window (from the card's top to {@code viewBottom}) shows or takes clicks.
     */
    private void drawRow(Row row, int dy, float alpha, int viewBottom, boolean clipped) {
        int top = this.cardY + row.y + dy;
        int x = this.contentX;
        int width = this.contentRight - x;
        switch (row.kind) {
            case HEADER -> GuiUx.text(this.sublineFont, x, top + this.headerTextY, fit(this.sublineFont, row.label, width),
                    UxRender.alpha(SUB, alpha));
            case NOTE -> GuiUx.text(this.sublineFont, x, top + this.noteTextY, fit(this.sublineFont, row.label, width),
                    UxRender.alpha(SUB, alpha));
            case STATS -> this.drawStats(x, top, alpha);
            case STYLE -> this.drawStyles(row, x, top, alpha, top + this.styleH / 2 >= this.cardY && top + this.styleH / 2 <= this.cardY + viewBottom);
            default -> {
                boolean on = row.box == null || row.box.method13703();
                int sideTop = top + this.sideY;
                boolean sideInView = sideTop + this.linkFont.getHeight() / 2 >= this.cardY && sideTop + this.linkFont.getHeight() / 2 <= this.cardY + viewBottom;
                // The text ends before whatever sits at the row's right: the check, a link, a key cap or a value.
                int right = this.contentRight;
                boolean locked = row.locked != null && row.locked.getAsBoolean();
                if (row.kind == Kind.MOD) {
                    right = this.drawModSide(row, sideTop, alpha) - this.textGap;
                } else if (row.kind == Kind.CHOICE) {
                    int segTop = this.cardY + row.checkY + dy + (this.check - this.segH) / 2;
                    boolean inView = segTop >= this.cardY && segTop + this.segH <= this.cardY + viewBottom;
                    right = this.drawChoice(row, segTop, locked, inView, alpha) - this.textGap;
                } else if (row.box != null) {
                    right = this.contentRight - this.checkW - this.textGap;
                } else if (row.kind == Kind.KEY) {
                    right = this.drawKeyRow(row, top, alpha, sideInView) - this.textGap;
                } else if (row.kind == Kind.LINK) {
                    this.drawLink(row, this.contentRight, sideTop, alpha, sideInView);
                    right = row.linkX1 - this.textGap;
                    if (!row.value.isEmpty()) {
                        int valueX = row.linkX1 - this.capGap - GuiUx.width(this.linkFont, row.value);
                        GuiUx.text(this.linkFont, valueX, sideTop, row.value, UxRender.alpha(SUB, alpha));
                        right = valueX - this.textGap;
                    }
                } else if (row.kind == Kind.INFO) {
                    int valueX = this.contentRight - GuiUx.width(this.linkFont, row.value);
                    GuiUx.text(this.linkFont, valueX, sideTop, row.value, UxRender.alpha(SUB, alpha));
                    right = valueX - this.textGap;
                }
                int textX = x;
                int labelTop = top + this.labelY;
                int subTop = top + this.subY;
                if (row.thumb != THUMB_NONE) {
                    this.drawThumb(row.thumb, x, top, on, alpha);
                    textX = x + this.thumbW + this.thumbGap;
                    labelTop = top + this.thumbLabelY;
                    subTop = top + this.thumbSubY;
                }
                String label = fit(this.labelFont, row.label, right - textX);
                GuiUx.text(this.labelFont, textX, labelTop, label, UxRender.alpha(locked ? LOCKED_LABEL : INK, alpha));
                if (row.mod != null) {
                    // The version and authors of the copy that runs, small and grey after the name.
                    PerformanceMods.Mod mod = row.mod;
                    int versionX = textX + GuiUx.width(this.labelFont, label) + this.versionGap;
                    String version = JelloText.t("settings.performance.versionBy", "{0} by {1}", PerformanceMods.version(mod), PerformanceMods.authors(mod))
                            + (PerformanceMods.userCopy(mod) ? "  ·  " + JelloText.t("settings.performance.yourCopy", "your copy") : "");
                    if (versionX < right) {
                        GuiUx.text(this.sublineFont, versionX, labelTop + (this.labelFont.getHeight() - this.sublineFont.getHeight()) * 0.7F,
                                fit(this.sublineFont, version, right - versionX), UxRender.alpha(SUB, alpha));
                    }
                }
                String sub = row.subline(on);
                boolean waiting = row.waiting != null && row.waiting.getAsBoolean();
                GuiUx.text(this.sublineFont, textX, subTop, fit(this.sublineFont, sub, right - textX), UxRender.alpha(waiting ? WAITING : SUB, alpha));
                if (row.box != null) {
                    int checkTop = this.cardY + row.checkY + dy;
                    int middle = checkTop + this.check / 2;
                    row.box.setYA(checkTop);
                    row.box.setSelfVisible(middle >= this.cardY && middle <= this.cardY + viewBottom);
                    row.box.clipTo(clipped ? this.cardY : 0, clipped ? this.cardY + viewBottom : -1);
                }
            }
        }
        if (row.hairline) {
            UxRender.hairline(this.contentX, top + row.height - this.hairlineUp, width, UxRender.alpha(this.hub ? 0x1A1B2430 : HAIRLINE, alpha));
        }
    }

    /**
     * A CHOICE row's options at the card's right, Visuals' Off/Fast/Fancy control: the picked one filled with the accent,
     * pale while the row is locked. Returns its left edge.
     */
    private int drawChoice(Row row, int top, boolean locked, boolean inView, float alpha) {
        int count = row.options.length;
        if (row.optionX.length != count + 1) {
            row.optionX = new int[count + 1];
        }
        int total = 2 * this.segInset;
        for (String option : row.options) {
            total += GuiUx.width(this.linkFont, option) + 2 * this.segPad;
        }
        int x = this.contentRight - total;
        UxRender.round(x, top, total, this.segH, this.segH / 2.0F, UxRender.alpha(TRACK, alpha));
        int picked = row.selected != null ? row.selected.getAsInt() : -1;
        int innerH = this.segH - 2 * this.segInset;
        int ox = x + this.segInset;
        for (int i = 0; i < count; i++) {
            int ow = GuiUx.width(this.linkFont, row.options[i]) + 2 * this.segPad;
            row.optionX[i] = ox;
            boolean over = !locked && !this.alertOpen() && i != picked && this.mouseX >= ox && this.mouseX < ox + ow && this.mouseY >= top
                    && this.mouseY < top + this.segH;
            if (i == picked) {
                UxRender.round(ox, top + this.segInset, ow, innerH, innerH / 2.0F, UxRender.alpha(locked ? LOCKED_PICK : ACCENT, alpha));
            } else if (over) {
                UxRender.round(ox, top + this.segInset, ow, innerH, innerH / 2.0F, UxRender.alpha(0x0F000000, alpha));
            }
            int ink = i == picked ? 0xFFFFFFFF : locked ? LOCKED_OPTION : INK;
            GuiUx.text(this.linkFont, ox + this.segPad, top + (this.segH - this.linkFont.getHeight()) / 2.0F, row.options[i], UxRender.alpha(ink, alpha));
            ox += ow;
        }
        row.optionX[count] = ox;
        row.optionTop = inView && !locked ? top : -1;
        return x;
    }

    /** The Graphics row's sub line: set by the launcher, waiting for a restart, or what the default is. */
    private static String graphicsSub() {
        PreferredGraphicsApi set = GraphicsChoice.forced();
        if (set != null) {
            return JelloText.t("settings.graphics.launcher", "This profile uses {0} (set in the launcher)", spoken(set));
        }
        if (GraphicsChoice.pending()) {
            String next = spoken(GraphicsChoice.chosen());
            String running = GraphicsChoice.running();
            return running.isEmpty() ? JelloText.t("settings.graphics.next", "{0} from the next start.", next)
                    : JelloText.t("settings.graphics.nextUntil", "{0} from the next start. {1} runs until then.", next, running);
        }
        return JelloText.t("settings.graphics.sub", "Minecraft's default is Vulkan. Takes effect at the next start.");
    }

    /** A backend as a sentence names it: "Vulkan", "OpenGL", or "Minecraft's default". */
    private static String spoken(PreferredGraphicsApi api) {
        return api == PreferredGraphicsApi.DEFAULT ? JelloText.t("settings.graphics.minecraftDefault", "Minecraft's default") : GraphicsChoice.label(api);
    }

    /** The Spotlight key as a key cap, then "Change" (opens the Keybind Manager); returns the cap's left edge. */
    private int drawKeyRow(Row row, int top, float alpha, boolean inView) {
        this.drawLink(row, this.contentRight, top + this.sideY, alpha, inView);
        String key = row.value.isEmpty() ? this.spotlightKey : row.value;
        int capW = GuiUx.width(this.sublineFont, key) + this.capPad;
        int capX = row.linkX1 - this.capGap - capW;
        UxRender.round(capX, top + this.capY, capW, this.capH, this.capR, UxRender.alpha(KEYCAP, alpha));
        GuiUx.text(this.sublineFont, capX + this.capTextX, top + this.capTextY, key, UxRender.alpha(INK, alpha));
        return capX;
    }

    private void drawLink(Row row, int right, int y, float alpha, boolean inView) {
        row.linkX2 = right;
        row.linkX1 = right - GuiUx.width(this.linkFont, row.link);
        row.linkY = inView ? y : -1;
        GuiUx.text(this.linkFont, row.linkX1, y, row.link, UxRender.alpha(this.linkColor(row.linkX1, row.linkX2, y), alpha));
    }

    private int linkColor(int x1, int x2, int y) {
        boolean over = !this.alertOpen() && this.mouseX >= x1 && this.mouseX <= x2 && this.mouseY >= y - this.hitUp
                && this.mouseY <= y + this.hitDown;
        return over ? UxRender.mix(ACCENT, 0xFF000000, 0.12F) : ACCENT;
    }

    /** A thin bar at the card's right edge while the content is taller than the card. */
    private void drawScrollbar(Category category, int viewBottom, int max, float alpha) {
        int trackTop = this.cardY + this.m(10, 16);
        int trackH = this.cardY + viewBottom - trackTop;
        int barH = Math.max(this.m(20, 30), Math.round(trackH * (float) viewBottom / (float) category.bottom));
        int barY = trackTop + Math.round((trackH - barH) * this.scroll / max);
        UxRender.round(this.cardX + this.cardW - this.m(9, 12), barY, 3.0F, barH, 1.5F, UxRender.alpha(0x2E000000, alpha));
    }

    /**
     * A live thumbnail: the screen itself (a preview instance) drawn at thumbnail scale inside a rounded frame. Off,
     * a white veil greys it out.
     */
    private void drawThumb(int thumb, int x, int y, boolean on, float alpha) {
        int w = this.thumbW;
        int h = this.thumbH;
        UxRender.shadow(x, y, w, h, this.thumbR, this.m(8, 12), this.m(2, 3), 0.12F * alpha);
        UxRender.rect(x, y, w, h, 0xFFF2F3F5);
        CustomGuiScreen screen = thumb == THUMB_MULTIPLAYER ? this.multiplayerPreview : this.menuPreview;
        if (screen != null) {
            float scale = w / (float) this.getWidthA();
            RenderUtil.startScissor((float) x, (float) y, (float) w, (float) h);
            GL11.glPushMatrix();
            GL11.glTranslatef(x, y, 0.0F);
            GL11.glScalef(scale, scale, 1.0F);
            screen.draw(1.0F);
            GL11.glPopMatrix();
            RenderUtil.restoreScissor();
        }
        float veil = (on ? 0.0F : 0.62F) + (1.0F - alpha) * (on ? 1.0F : 0.38F);
        if (veil > 0.0F) {
            UxRender.rect(x, y, w, h, UxRender.alpha(WHITE, veil));
        }
        float k = this.thumbR * 0.4F + 1.0F;
        UxRender.roundStroke(x - k, y - k, w + 2 * k, h + 2 * k, this.thumbR + k, 2 * k, WHITE);
    }

    /** The blurred panorama (as behind the Alt Manager, without its white veil), drifting with the mouse. */
    private void drawBackground() {
        int w = this.getWidthA();
        int h = this.getHeightA();
        float targetY = (float) this.mouseY / (float) Math.max(1, h) * -114.0F;
        float targetX = -this.mouseX;
        if (this.bgInit) {
            this.bgInit = false;
            this.bgX = targetX;
            this.bgY = targetY;
        }
        this.bgX += (targetX - this.bgX) * 0.5F;
        this.bgY += (targetY - this.bgY) * 0.5F;
        GuiUx.image((int) this.bgX, (int) this.bgY, w * 2, h + 114, Resources.panoramaPNG);
    }
}
