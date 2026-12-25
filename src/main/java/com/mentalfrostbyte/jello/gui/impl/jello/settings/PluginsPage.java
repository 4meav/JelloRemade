package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.jello.i18n.ModuleText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.features.BuiltInFeature;
import com.mentalfrostbyte.jello.gui.impl.jello.store.PluginStoreScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.plugin.LoadedPlugin;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.plugin.api.PluginInfo;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mojang.blaze3d.Blaze3D;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;

/**
 * Jello Settings' Plugins page (lane j6-plugins), as the approved boards draw it; always shown since beta 5.
 * <ul>
 *   <li>Made by Jello (lane b5-settings, boards S01 and S04): Jello Studio, Jello Orbit and Spotify, parts of Jello the
 *   player can turn off ({@link BuiltInFeature}). On by default, the same in Jello and Jello Legit; turning one off takes
 *   away what it adds at once. In safe mode they are "Off for this start", locked, and keep the choice.</li>
 *   <li>By other people: each plugin's icon, name, version, author, what it adds, its state and the screen's own switch.
 *   States: running ("Details"), off, failed (red, with the error under "Show details": Copy error, Open log, Report to
 *   the author, Try again), can't run on this Jello (orange, switch locked), and waiting for a restart (orange bar at the
 *   bottom, as on Performance).</li>
 *   <li>Safe mode: a banner and every plugin "Not started"; the switches keep the choices for the next start.</li>
 *   <li>Jello Legit: Legit-safe plugins run only when the player allows them here; the others stay off.</li>
 *   <li>One plugin's page (a click on its row): the full-access warning, its own settings, what it adds, its links,
 *   its file and how long it took to start.</li>
 * </ul>
 * Sizes run from Minecraft's default 854x480 window ({@code k} = 0) to 1920x1080 and up ({@code k} = 1), as the rest of
 * the screen. Clicks go to the areas the last frame drew.
 */
final class PluginsPage implements SettingsPage {
    private static final int INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.86F);
    private static final int SUB = 0xFF757575;
    private static final int WHITE = ClientColors.LIGHT_GREYISH_BLUE.getColor();
    private static final int ACCENT = UxRender.ACCENT;
    private static final int HAIRLINE = 0xFFEFEFEF;
    private static final int WAIT_FILL = 0xFFFFF6E8;
    private static final int WAIT_INK = 0xFF7A4A00;
    private static final int RED = 0xFFC8372F;
    private static final int RED_FILL = 0xFFFDF0EF;
    private static final int CODE_INK = 0xFF6B2620;
    private static final int GREEN = 0xFF2F9E5B;
    private static final int INFO_INK = 0xFF164A7E;
    private static final int INFO_FILL = 0xFFE9F3FE;
    private static final int DIM_NAME = 0xFF9A9A9A;
    private static final int ITEM_ICON = 0xFF6B7380;
    private static final int GENERIC_FILL = 0xFFE9EBEE;
    private static final int GENERIC_GLYPH = 0xFF8A9099;
    private static final int RING = 0xFFC9CCD1;
    private static final int RING_OFF = 0xFFE3E5E8;
    private static final int CHECK_OFF = 0xFFB9D9FB;
    private static final int TRACK = 0xFFE3E6EA;
    /** The sidebar's dot: a plugin failed, or one needs something (a newer Jello, a restart). */
    static final int DOT_RED = 0xFFE5534B;
    static final int DOT_ORANGE = 0xFFF5A524;

    /** A dimmed tile's colours lean this way (safe mode). */
    private static final int TILE_GREY = 0xFF9AA0A8;

    private static final int[] LIGHT_SIZES = {12, 14, 18, 20, 24, 25, 28, 36, 40, 50};
    private static final TrueTypeFont[] LIGHT = {ResourceRegistry.JelloLightFont12, ResourceRegistry.JelloLightFont14,
            ResourceRegistry.JelloLightFont18, ResourceRegistry.JelloLightFont20, ResourceRegistry.JelloLightFont24, ResourceRegistry.JelloLightFont25,
            ResourceRegistry.JelloLightFont28, ResourceRegistry.JelloLightFont36, ResourceRegistry.JelloLightFont40, ResourceRegistry.JelloLightFont50};

    /** Something the last frame drew that takes a click. */
    private record Hit(int x1, int y1, int x2, int y2, Runnable run) {
        boolean contains(int x, int y) {
            return x >= this.x1 && x < this.x2 && y >= this.y1 && y < this.y2;
        }
    }

    /** How a plugin's row reads in the current view. */
    private static final class Look {
        String status = "";
        int statusColor = SUB;
        @Nullable UxIcons statusIcon;
        boolean iconAfter;
        String adds = "";
        int addsColor = SUB;
        boolean on;
        boolean locked;
        boolean dim;
        /** The failed row's "Show details" link. */
        boolean details;
    }

    private final Runnable askRestart;
    private final List<Hit> hits = new ArrayList<>();
    private final List<Hit> footerHits = new ArrayList<>();
    /** The plugin whose page is open, or null for the list. */
    private @Nullable LoadedPlugin open;
    /** The failed plugin whose error is shown under its row, or null. */
    private @Nullable LoadedPlugin expanded;
    private boolean viewChanged;
    /** Set while drawing: a "Copied" or "Try again" answer, and until when it shows. */
    private String flash = "";
    private long flashUntil;

    // Sizes for this window (measure()).
    private float k;
    private int width;
    private int height;
    private TrueTypeFont headingFont;
    private TrueTypeFont descFont;
    private TrueTypeFont linkFont;
    private TrueTypeFont headerFont;
    private TrueTypeFont nameFont;
    private TrueTypeFont smallFont;
    private TrueTypeFont noteFont;
    private TrueTypeFont titleFont;
    private TrueTypeFont mediumFont;
    private TrueTypeFont codeFont;
    private TrueTypeFont itemFont;
    private int headingY;
    private int descY;
    private int folderY;
    private int iconGap;
    private int sectionY;
    private int sectionGap;
    private int rowsTop;
    private int rowH;
    private int iconSize;
    private int iconY;
    private int textX;
    private int nameY;
    private int addsY;
    private int statusY;
    private int check;
    private int checkY;
    private int gap;
    private int noteGap;
    private int bannerTop;
    private boolean hub;
    private int bannerPadX;
    private int bannerPadY;
    private int bannerIcon;
    private int bannerR;
    private int barH;
    private int barUp;
    private int barPadX;
    private int barR;
    private int detailsTop;
    private int detailsPad;
    private int detailsPadX;

    PluginsPage(Runnable askRestart) {
        this.askRestart = askRestart;
    }

    // =====================================================================================================
    // Sizes
    // =====================================================================================================

    private int m(int compact, int full) {
        return Math.round(JelloSettingsScreen.size(compact, full, this.k));
    }

    private TrueTypeFont light(int compact, int full) {
        float size = JelloSettingsScreen.size(compact, full, this.k);
        int best = 0;
        for (int i = 1; i < LIGHT_SIZES.length; i++) {
            if (Math.abs(LIGHT_SIZES[i] - size) < Math.abs(LIGHT_SIZES[best] - size)) {
                best = i;
            }
        }
        return LIGHT[best];
    }

    @Override
    public boolean ownHeading() {
        return true;
    }

    @Override
    public int measure(float k, int width) {
        this.k = k;
        this.width = width;
        this.headingFont = this.light(24, 36);
        this.descFont = this.light(14, 20);
        this.linkFont = this.light(14, 20);
        this.headerFont = this.light(12, 18);
        this.nameFont = this.light(18, 25);
        this.smallFont = this.light(12, 18);
        this.noteFont = this.light(12, 18);
        this.titleFont = this.light(24, 36);
        this.mediumFont = ResourceRegistry.JelloMediumFont20;
        this.codeFont = this.light(12, 14);
        this.itemFont = this.light(14, 20);
        this.headingY = this.m(18, 38);
        this.descY = this.m(54, 96);
        this.folderY = this.m(22, 46);
        this.iconGap = this.m(6, 8);
        this.sectionY = this.m(88, 150);
        this.sectionGap = this.m(20, 30);
        this.rowsTop = this.sectionY + this.sectionGap;
        this.rowH = this.m(60, 86);
        this.iconSize = this.m(36, 52);
        this.iconY = (this.rowH - this.iconSize) / 2;
        this.textX = this.iconSize + this.m(14, 20);
        this.nameY = this.m(6, 10);
        this.addsY = this.m(32, 46);
        this.statusY = this.m(17, 25);
        this.check = this.m(24, 34);
        this.checkY = (this.rowH - this.check) / 2;
        this.gap = this.m(14, 22);
        this.noteGap = this.m(10, 14);
        this.bannerTop = this.m(96, 146);
        this.bannerPadX = this.m(12, 18);
        this.bannerPadY = this.m(10, 14);
        this.bannerIcon = this.m(18, 24);
        this.bannerR = this.m(8, 10);
        this.hub = Minecraft.getInstance().level != null;
        if (this.hub && this.open == null) {
            // A page of the Jello Hub: its header has the name, and the store is the tab beside it.
            this.descY = this.m(2, 4);
            this.folderY = this.m(2, 4);
            this.sectionY = this.m(32, 54);
            this.rowsTop = this.sectionY + this.sectionGap;
            this.bannerTop = this.m(28, 48);
        }
        this.barH = this.m(34, 50);
        this.barUp = this.barH + this.m(12, 20);
        this.barPadX = this.m(12, 18);
        this.barR = this.m(7, 8);
        this.detailsTop = this.m(56, 80);
        this.detailsPad = this.m(10, 12);
        this.detailsPadX = this.m(12, 16);
        this.height = this.open != null ? this.pluginPageHeight(this.open) : this.listHeight();
        return this.height;
    }

    @Override
    public boolean takeViewChange() {
        boolean changed = this.viewChanged;
        this.viewChanged = false;
        return changed;
    }

    @Override
    public int dot() {
        int dot = 0;
        for (LoadedPlugin plugin : PluginManager.plugins()) {
            switch (plugin.state()) {
                case FAILED -> {
                    return DOT_RED;
                }
                case INCOMPATIBLE, RESTART_PENDING -> dot = DOT_ORANGE;
                default -> {
                }
            }
        }
        return dot;
    }

    @Override
    public int footer() {
        if (this.open != null) {
            return this.m(40, 64);
        }
        return this.pendingRestart().isEmpty() ? 0 : this.barUp;
    }

    @Override
    public boolean keyPressed(int keyCode) {
        if (keyCode == 256 && this.open != null) {
            this.showList();
            return true;
        }
        return false;
    }

    /** Opens {@code plugin}'s page (from its row, or the Spotlight's "<name> settings"). */
    void showPlugin(LoadedPlugin plugin) {
        this.open = plugin;
        this.viewChanged = true;
    }

    private void showList() {
        this.open = null;
        this.viewChanged = true;
    }

    // =====================================================================================================
    // What the page says about a plugin
    // =====================================================================================================

    private static boolean legit() {
        return Client.getInstance().clientMode == ClientMode.LEGIT;
    }

    private List<LoadedPlugin> pendingRestart() {
        List<LoadedPlugin> pending = new ArrayList<>();
        for (LoadedPlugin plugin : PluginManager.plugins()) {
            if (plugin.state() == LoadedPlugin.State.RESTART_PENDING) {
                pending.add(plugin);
            }
        }
        return pending;
    }

    /** Legit-safe plugins that can run here, then the others ("Jello only"). */
    private static List<LoadedPlugin> legitSafe(boolean safe) {
        List<LoadedPlugin> out = new ArrayList<>();
        for (LoadedPlugin plugin : PluginManager.plugins()) {
            boolean runs = plugin.info().legitSafe() && plugin.incompatibility() == null;
            if (runs == safe) {
                out.add(plugin);
            }
        }
        return out;
    }

    private static String adds(LoadedPlugin plugin) {
        String adds = plugin.addsSummary();
        if (!adds.isEmpty()) {
            return adds;
        }
        String description = plugin.info().description();
        return description == null || description.isBlank() ? JelloText.t("plugins.adds.later", "What it adds shows once it has run") : description;
    }

    private static boolean failedStarting(LoadedPlugin plugin) {
        String phase = plugin.errorPhase();
        return phase == null || phase.equals("loading") || phase.equals("starting");
    }

    private Look look(LoadedPlugin plugin) {
        Look look = new Look();
        look.on = plugin.isWanted();
        look.adds = adds(plugin);
        LoadedPlugin.State state = plugin.state();
        if (state == LoadedPlugin.State.INCOMPATIBLE) {
            String why = plugin.incompatibility();
            look.status = why != null && why.startsWith("Needs") ? JelloText.t("plugins.status.newerJello", "Needs a newer Jello")
                    : JelloText.t("plugins.status.cantRun", "Can't run here");
            look.statusColor = WAIT_INK;
            look.statusIcon = UxIcons.CLOCK;
            look.adds = why == null ? "" : why;
            look.addsColor = WAIT_INK;
            look.on = false;
            look.locked = true;
            return look;
        }
        if (state == LoadedPlugin.State.SAFE_MODE) {
            look.status = notStarted();
            look.locked = true;
            look.dim = true;
            return look;
        }
        if (state == LoadedPlugin.State.FAILED) {
            boolean starting = failedStarting(plugin);
            look.status = starting ? JelloText.t("plugins.status.failed", "Failed to load")
                    : JelloText.t("plugins.status.error", "Turned off: error");
            look.statusColor = RED;
            look.statusIcon = UxIcons.ALERT;
            look.adds = starting ? JelloText.t("plugins.adds.failed", "Did not start: an error in its start-up code.")
                    : JelloText.t("plugins.adds.error", "Stopped after an error.");
            look.addsColor = RED;
            look.on = false;
            look.locked = true;
            look.details = true;
            return look;
        }
        if (legit()) {
            if (!plugin.info().legitSafe()) {
                look.status = JelloText.t("plugins.status.offInLegit", "Off in Legit");
                look.statusIcon = UxIcons.LOCK;
                look.adds = JelloText.t("plugins.adds.notLegitSafe", "Not marked Legit-safe · runs in Jello");
                look.on = false;
                look.locked = true;
                look.dim = true;
                return look;
            }
            boolean allowed = plugin.isAllowedInLegit() && plugin.isWanted();
            look.on = allowed;
            look.adds = plugin.addsSummary().isEmpty() ? JelloText.t("plugins.adds.legitSafe", "Says it is Legit-safe")
                    : JelloText.t("plugins.adds.legitSafeWith", "{0} · says it is Legit-safe", plugin.addsSummary());
            if (state == LoadedPlugin.State.RESTART_PENDING) {
                restartStatus(look, plugin);
            } else if (plugin.isRunning()) {
                look.status = JelloText.t("plugins.status.allowed", "Allowed in Legit");
                look.statusColor = GREEN;
            } else {
                look.status = JelloText.t("plugins.status.notAllowed", "Not allowed");
            }
            return look;
        }
        switch (state) {
            case RUNNING -> {
                look.status = JelloText.t("plugins.status.details", "Details");
                look.statusColor = ACCENT;
                look.statusIcon = UxIcons.CHEVRON_RIGHT;
                look.iconAfter = true;
            }
            case RESTART_PENDING -> restartStatus(look, plugin);
            case NOT_IN_MODE -> look.status = JelloText.t("plugins.status.notInMode", "Not in this mode");
            default -> look.status = JelloText.t("plugins.off", "Off");
        }
        return look;
    }

    private static void restartStatus(Look look, LoadedPlugin plugin) {
        look.status = plugin.isWanted() ? JelloText.t("plugins.status.restartOn", "Restart to turn on")
                : JelloText.t("plugins.status.restartOff", "Restart to turn off");
        look.statusColor = WAIT_INK;
        look.statusIcon = UxIcons.RESTART;
    }

    /** The switch on a row: turns the plugin on or off, or in Jello Legit allows it there. */
    private static void flip(LoadedPlugin plugin, Look look) {
        UxRender.sound("clicksound");
        PluginManager.turn(plugin, legit() ? !look.on : !plugin.isWanted());
    }

    // =====================================================================================================
    // The list
    // =====================================================================================================

    /** Where the Made by Jello rows start, from the card's top: under the safe-mode banner or the section header. */
    private int listRowsTop() {
        if (PluginManager.isSafeMode()) {
            return this.bannerTop + this.bannerHeight(this.safeBody()) + this.m(12, 18) + this.sectionGap;
        }
        return this.rowsTop;
    }

    /** The space between the Made by Jello rows and what follows them. */
    private int sectionStep() {
        return this.m(14, 20);
    }

    private int listHeight() {
        boolean safeMode = PluginManager.isSafeMode();
        List<LoadedPlugin> plugins = PluginManager.plugins();
        int y = this.listRowsTop() + BuiltIn.values().length * this.rowH;
        if (!plugins.isEmpty()) {
            y += this.sectionStep();
            if (legit() && !safeMode) {
                y += this.bannerHeight(legitBody()) + this.m(12, 18) + this.sectionGap + this.rowsHeight(legitSafe(true));
                List<LoadedPlugin> others = legitSafe(false);
                if (!others.isEmpty()) {
                    y += this.m(10, 14) + this.sectionGap + this.rowsHeight(others);
                }
            } else {
                y += this.sectionGap + this.rowsHeight(plugins);
            }
        }
        if (safeMode) {
            return y;
        }
        y += this.noteGap + this.wrapHeight(this.noteFont, builtInNote(), this.width, 1.1F);
        if (legit() && !plugins.isEmpty()) {
            y += this.m(8, 10) + this.wrapHeight(this.noteFont, legitNote(), this.width, 1.1F);
        }
        return y;
    }

    private int rowsHeight(List<LoadedPlugin> plugins) {
        int h = 0;
        for (LoadedPlugin plugin : plugins) {
            h += this.rowHeight(plugin);
        }
        return h;
    }

    private int rowHeight(LoadedPlugin plugin) {
        return this.expanded == plugin && plugin.error() != null ? this.detailsTop + this.detailsHeight(plugin) + this.m(10, 12) : this.rowH;
    }

    private String safeTitle() {
        return JelloText.t("plugins.safeMode.title", "Safe mode: Jello's parts and plugins were not started");
    }

    private String safeBody() {
        return PluginManager.safeModeByFlag()
                ? JelloText.t("plugins.safeMode.byFlag", "Jello was started in safe mode. Your on and off choices are kept for the next normal start.")
                : JelloText.t("plugins.safeMode.byShift", "You held Shift at launch. Your on and off choices are kept for the next normal start.");
    }

    private static String legitBody() {
        return JelloText.t("plugins.legit.body",
                "Legit runs only modules servers allow. A plugin can say it is Legit-safe; you still choose whether it runs here.");
    }

    private static String legitNote() {
        return JelloText.t("plugins.legit.note",
                "Legit-safe is the author’s promise, and Jello cannot check it. Allow only plugins you trust to follow server rules.");
    }

    private static String builtInNote() {
        return JelloText.t("plugins.builtIn.note", "Made by Jello parts are inside Jello and on until you turn them off. Turning one off "
                + "takes away what it adds at once; your replays, friends and Spotify sign-in stay.");
    }

    private void drawList(int x, int top, float alpha, int mouseX, int mouseY, boolean hover) {
        boolean safeMode = PluginManager.isSafeMode();
        boolean legit = legit() && !safeMode;
        if (!this.hub) {
            GuiUx.text(this.headingFont, x, top + this.headingY, JelloText.t("settings.plugins", "Plugins"), UxRender.alpha(INK, alpha));
        }
        GuiUx.text(this.descFont, x, top + this.descY, fit(this.descFont,
                JelloText.t("plugins.description", "Parts of Jello you can turn off, and add-ons made by other people."), this.width),
                UxRender.alpha(SUB, alpha));
        int folderLeft = this.drawFolderLink(x + this.width, top + this.folderY, alpha, mouseX, mouseY, hover);
        if (!this.hub) this.drawStoreButton(folderLeft - this.m(14, 24), top + this.folderY, alpha, mouseX, mouseY, hover);
        if (safeMode) {
            this.drawBanner(x, top + this.bannerTop, UxIcons.SHIELD, this.safeTitle(), this.safeBody(), INFO_INK, INFO_FILL,
                    JelloText.t("plugins.safeMode.restart", "Restart normally"), this.askRestart, alpha, mouseX, mouseY, hover);
        }

        // Made by Jello: Studio, Orbit, Spotify.
        int y = top + this.listRowsTop();
        BuiltIn[] builtIns = BuiltIn.values();
        this.header(x, y - this.sectionGap, JelloText.t("plugins.madeByJello", "Made by Jello · {0}", builtIns.length), alpha);
        for (int i = 0; i < builtIns.length; i++) {
            y = this.drawBuiltIn(builtIns[i], x, y, i == builtIns.length - 1, alpha, mouseX, mouseY, hover);
        }

        // By other people.
        List<LoadedPlugin> plugins = PluginManager.plugins();
        if (!plugins.isEmpty()) {
            y += this.sectionStep();
            if (legit) {
                this.drawBanner(x, y, UxIcons.LOCK, JelloText.t("plugins.legit.title", "Jello Legit: plugins are off unless you allow them"),
                        legitBody(), INFO_INK, INFO_FILL, null, null, alpha, mouseX, mouseY, hover);
                y += this.bannerHeight(legitBody()) + this.m(12, 18) + this.sectionGap;
                List<LoadedPlugin> safe = legitSafe(true);
                List<LoadedPlugin> others = legitSafe(false);
                this.header(x, y - this.sectionGap, JelloText.t("plugins.legit.safe", "Legit-safe · you choose"), alpha);
                for (int i = 0; i < safe.size(); i++) {
                    y = this.drawRow(safe.get(i), x, y, i == safe.size() - 1, alpha, mouseX, mouseY, hover);
                }
                if (safe.isEmpty()) {
                    GuiUx.text(this.smallFont, x, y + this.m(4, 6), JelloText.t("plugins.legit.none", "None of your plugins says it is Legit-safe."),
                            UxRender.alpha(SUB, alpha));
                }
                if (!others.isEmpty()) {
                    y += this.m(10, 14) + this.sectionGap;
                    this.header(x, y - this.sectionGap, JelloText.t("plugins.legit.others", "Jello only"), alpha);
                    for (int i = 0; i < others.size(); i++) {
                        y = this.drawRow(others.get(i), x, y, i == others.size() - 1, alpha, mouseX, mouseY, hover);
                    }
                }
            } else {
                y += this.sectionGap;
                this.header(x, y - this.sectionGap, JelloText.t("plugins.byOthers", "By other people · {0}", plugins.size()), alpha);
                for (int i = 0; i < plugins.size(); i++) {
                    y = this.drawRow(plugins.get(i), x, y, i == plugins.size() - 1, alpha, mouseX, mouseY, hover);
                }
            }
        }
        if (safeMode) {
            return;
        }
        this.wrap(this.noteFont, x, y + this.noteGap, builtInNote(), this.width, 1.1F, SUB, alpha);
        if (legit && !plugins.isEmpty()) {
            y += this.noteGap + this.wrapHeight(this.noteFont, builtInNote(), this.width, 1.1F);
            this.wrap(this.noteFont, x, y + this.m(8, 10), legitNote(), this.width, 1.1F, SUB, alpha);
        }
    }

    // ---- Made by Jello ----

    /** A part of Jello the player can turn off: its switch, its tile's colours (light, dark) and what it adds. */
    private enum BuiltIn {
        STUDIO(BuiltInFeature.STUDIO, 0xFFF5B14A, 0xFFE0703A),
        ORBIT(BuiltInFeature.ORBIT, 0xFF6A7CF5, 0xFF3F4FD0),
        SPOTIFY(BuiltInFeature.SPOTIFY, 0xFF3CCF7E, 0xFF169A5A);

        final BuiltInFeature feature;
        final int light;
        final int dark;

        BuiltIn(BuiltInFeature feature, int light, int dark) {
            this.feature = feature;
            this.light = light;
            this.dark = dark;
        }

        String adds() {
            return switch (this) {
                case STUDIO -> JelloText.t("plugins.builtIn.studio.adds",
                        "Instant replay, library, editor, export · buffer pill · a tab in Jello's Library · Spotlight entries");
                case ORBIT -> JelloText.t("plugins.builtIn.orbit.adds",
                        "Friends, party, messages · party list · menu button · Friends key · Spotlight entries");
                case SPOTIFY -> JelloText.t("plugins.builtIn.spotify.adds", "Spotify in the music player · now playing, controls, your playlists");
            };
        }
    }

    private static String notStarted() {
        return JelloText.t("plugins.status.notStarted", "Not started");
    }

    private static Look builtInLook(BuiltIn builtIn) {
        Look look = new Look();
        look.on = builtIn.feature.isWanted();
        look.adds = builtIn.adds();
        if (PluginManager.isSafeMode()) {
            // Off for this session; the switch keeps the choice for the next normal start.
            look.status = JelloText.t("plugins.builtIn.safeMode", "Off for this start");
            look.locked = true;
            look.dim = true;
        } else if (!look.on) {
            look.status = JelloText.t("plugins.off", "Off");
        }
        return look;
    }

    /** A Made by Jello row at {@code y}; a click anywhere on it flips its switch. Returns the next row's top. */
    private int drawBuiltIn(BuiltIn builtIn, int x, int y, boolean last, float alpha, int mouseX, int mouseY, boolean hover) {
        Look look = builtInLook(builtIn);
        int right = x + this.width;
        boolean overRow = hover && !look.locked && mouseX >= x && mouseX < right && mouseY >= y && mouseY < y + this.rowH;
        if (overRow) {
            UxRender.round(x - this.m(6, 10), y + 2, this.width + 2 * this.m(6, 10), this.rowH - 4, this.m(6, 8), UxRender.alpha(0x07000000, alpha));
        }
        this.drawTile(builtIn, x, y + this.iconY, this.iconSize, look.dim, alpha);
        int tx = x + this.textX;
        int checkX = right - this.check;
        int textRight = this.drawStatus(look, checkX - this.gap, y + this.statusY, alpha) - this.gap;
        GuiUx.text(this.nameFont, tx, y + this.nameY, fit(this.nameFont, builtIn.feature.title(), textRight - tx),
                UxRender.alpha(look.dim ? DIM_NAME : INK, alpha));
        GuiUx.text(this.smallFont, tx, y + this.addsY, fit(this.smallFont, look.adds, textRight - tx), UxRender.alpha(SUB, alpha));
        this.drawCheck(checkX, y + this.checkY, look.on, look.locked, alpha, overRow);
        if (!look.locked) {
            this.hits.add(new Hit(x, y, right + this.m(6, 10), y + this.rowH, () -> {
                UxRender.sound("clicksound");
                builtIn.feature.setEnabled(!builtIn.feature.isWanted());
            }));
        }
        if (!last) {
            UxRender.hairline(x, y + this.rowH - 1, this.width, UxRender.alpha(HAIRLINE, alpha));
        }
        return y + this.rowH;
    }

    /** The part's tile, as on the boards: a rounded square in its two colours with a white glyph; greyed when dim. */
    private void drawTile(BuiltIn builtIn, int x, int y, int size, boolean dim, float alpha) {
        int light = dim ? UxRender.mix(builtIn.light, TILE_GREY, 0.6F) : builtIn.light;
        int dark = dim ? UxRender.mix(builtIn.dark, TILE_GREY, 0.6F) : builtIn.dark;
        float a = alpha * (dim ? 0.45F : 1.0F);
        int middle = UxRender.mix(light, dark, 0.5F);
        GuiUx.gradient(x, y, size, size, size * 0.22F, UxRender.alpha(light, a), UxRender.alpha(middle, a), UxRender.alpha(dark, a),
                UxRender.alpha(middle, a));
        // The glyph on a 24-unit grid, 60% of the tile.
        float g = size * 0.6F;
        float gx = x + (size - g) / 2.0F;
        float gy = y + (size - g) / 2.0F;
        float u = g / 24.0F;
        float stroke = 1.8F * u;
        int white = UxRender.alpha(0xFFFFFFFF, a);
        switch (builtIn) {
            case STUDIO -> {
                // A video camera: the body, then the lens.
                UxRender.roundStroke(gx + 3.0F * u, gy + 7.0F * u, 12.5F * u, 10.0F * u, 2.0F * u, stroke, white);
                GuiUx.polyline(new float[] {gx + 15.5F * u, gy + 10.5F * u, gx + 20.5F * u, gy + 7.5F * u, gx + 20.5F * u, gy + 16.5F * u,
                        gx + 15.5F * u, gy + 13.5F * u, gx + 15.5F * u, gy + 10.5F * u}, stroke, white);
            }
            case ORBIT -> {
                // A planet, its tilted ring and a moon.
                UxRender.roundStroke(gx + 7.4F * u, gy + 7.4F * u, 9.2F * u, 9.2F * u, 4.6F * u, stroke, white);
                int steps = 48;
                float[] ring = new float[2 * (steps + 1)];
                double turn = Math.toRadians(-24.0);
                for (int i = 0; i <= steps; i++) {
                    double t = i * 2.0 * Math.PI / steps;
                    double px = 10.0 * Math.cos(t);
                    double py = 3.4 * Math.sin(t);
                    ring[2 * i] = gx + (float) (12.0 + px * Math.cos(turn) - py * Math.sin(turn)) * u;
                    ring[2 * i + 1] = gy + (float) (12.0 + px * Math.sin(turn) + py * Math.cos(turn)) * u;
                }
                GuiUx.polyline(ring, stroke, white);
                UxRender.circle(gx + 19.2F * u, gy + 4.8F * u, 1.7F * u, white);
            }
            case SPOTIFY -> UxIcons.MUSIC.draw(x + size / 2.0F, y + size / 2.0F, g, white);
        }
    }

    private void header(int x, int y, String label, float alpha) {
        GuiUx.text(this.headerFont, x, y, label.toUpperCase(Locale.ROOT), UxRender.alpha(SUB, alpha));
    }

    /** One plugin's row at {@code y}; returns the next row's top. */
    private int drawRow(LoadedPlugin plugin, int x, int y, boolean last, float alpha, int mouseX, int mouseY, boolean hover) {
        Look look = this.look(plugin);
        int h = this.rowHeight(plugin);
        int right = x + this.width;
        boolean overRow = hover && mouseX >= x && mouseX < right && mouseY >= y && mouseY < y + this.rowH;
        if (overRow) {
            UxRender.round(x - this.m(6, 10), y + 2, this.width + 2 * this.m(6, 10), this.rowH - 4, this.m(6, 8), UxRender.alpha(0x07000000, alpha));
        }
        this.drawIcon(plugin, x, y + this.iconY, this.iconSize, look.dim, alpha);

        // Name, version and author on one line.
        int tx = x + this.textX;
        int checkX = right - this.check;
        int statusRight = checkX - this.gap;
        int statusLeft = this.drawStatus(look, statusRight, y + this.statusY, alpha);
        int textRight = statusLeft - this.gap;
        PluginInfo info = plugin.info();
        String name = fit(this.nameFont, info.name(), textRight - tx);
        GuiUx.text(this.nameFont, tx, y + this.nameY, name, UxRender.alpha(look.dim ? DIM_NAME : INK, alpha));
        int vx = tx + GuiUx.width(this.nameFont, name) + this.m(6, 10);
        String meta = info.version() + (info.authors().isEmpty() ? "" : "  · " + byline(info));
        if (vx < textRight) {
            float vy = y + this.nameY + (this.nameFont.getHeight() - this.smallFont.getHeight()) * 0.7F;
            GuiUx.text(this.smallFont, vx, vy, fit(this.smallFont, meta, textRight - vx), UxRender.alpha(SUB, alpha));
        }

        // What it adds (or why it does not run), and the failed row's link.
        String adds = look.adds;
        String link = look.details ? (this.expanded == plugin ? JelloText.t("plugins.hideDetails", "Hide details") : JelloText.t("plugins.showDetails", "Show details")) : null;
        int linkW = link == null ? 0 : GuiUx.width(this.smallFont, link) + this.m(6, 10);
        String shown = fit(this.smallFont, adds, textRight - tx - linkW);
        GuiUx.text(this.smallFont, tx, y + this.addsY, shown, UxRender.alpha(look.addsColor, alpha));
        if (link != null) {
            int lx = tx + GuiUx.width(this.smallFont, shown) + this.m(6, 10);
            this.link(this.smallFont, lx, y + this.addsY, link, alpha, mouseX, mouseY, hover, () -> {
                UxRender.sound("clicksound");
                this.expanded = this.expanded == plugin ? null : plugin;
            });
        }

        this.drawCheck(checkX, y + this.checkY, look.on, look.locked, alpha,
                hover && !look.locked && mouseX >= checkX - 6 && mouseX < right + 6 && mouseY >= y && mouseY < y + this.rowH);
        if (!look.locked) {
            this.hits.add(new Hit(checkX - this.m(8, 12), y, right + this.m(6, 10), y + this.rowH, () -> flip(plugin, look)));
        }
        if (this.expanded == plugin && plugin.error() != null) {
            this.drawDetails(plugin, x + this.textX, y + this.detailsTop, this.width - this.textX, alpha, mouseX, mouseY, hover);
        }
        // Anywhere else on the row opens the plugin's page.
        this.hits.add(new Hit(x, y, right, y + this.rowH, () -> {
            UxRender.sound("clicksound");
            this.showPlugin(plugin);
        }));
        if (!last) {
            UxRender.hairline(x, y + h - 1, this.width, UxRender.alpha(HAIRLINE, alpha));
        }
        return y + h;
    }

    /** The state at the row's right, ending at {@code right}; returns its left edge. */
    private int drawStatus(Look look, int right, int y, float alpha) {
        if (look.status.isEmpty()) {
            return right;
        }
        int size = this.m(13, 18);
        int iconW = look.statusIcon == null ? 0 : size + this.m(4, 5);
        int textW = GuiUx.width(this.smallFont, look.status);
        int left = right - textW - iconW;
        int color = UxRender.alpha(look.statusColor, alpha);
        float cy = y + this.smallFont.getHeight() / 2.0F;
        if (look.statusIcon != null && look.iconAfter) {
            GuiUx.text(this.smallFont, left, y, look.status, color);
            look.statusIcon.draw(right - size / 2.0F, cy, size, color);
        } else {
            if (look.statusIcon != null) {
                look.statusIcon.draw(left + size / 2.0F, cy, size, color);
            }
            GuiUx.text(this.smallFont, left + iconW, y, look.status, color);
        }
        return left;
    }

    // ---- the failed row's details ----

    private List<String> errorLines(LoadedPlugin plugin) {
        Throwable error = plugin.error();
        List<String> lines = new ArrayList<>();
        if (error == null) {
            return lines;
        }
        lines.add(error.toString());
        int frames = 0;
        for (StackTraceElement frame : error.getStackTrace()) {
            if (frames == 2) {
                break;
            }
            lines.add("    at " + frame);
            frames++;
        }
        return lines;
    }

    private int codeLineH() {
        return Math.round(this.codeFont.getHeight() * 1.25F);
    }

    private static String said(LoadedPlugin plugin) {
        String phase = plugin.errorPhase();
        return phase == null
                ? JelloText.t("plugins.error.said", "{0} stopped with an error, so Jello turned it off and kept going.", plugin.info().name())
                : JelloText.t("plugins.error.saidWhile", "{0} stopped with an error while {1}, so Jello turned it off and kept going.",
                        plugin.info().name(), phase);
    }

    private int detailsHeight(LoadedPlugin plugin) {
        int said = this.wrapHeight(this.smallFont, said(plugin), this.width - this.textX - 2 * this.detailsPadX, 1.1F);
        int code = 2 * this.m(8, 10) + this.errorLines(plugin).size() * this.codeLineH();
        return 2 * this.detailsPad + said + this.m(8, 10) + code + this.m(8, 10) + this.smallFont.getHeight();
    }

    private void drawDetails(LoadedPlugin plugin, int x, int y, int w, float alpha, int mouseX, int mouseY, boolean hover) {
        int h = this.detailsHeight(plugin);
        UxRender.round(x, y, w, h, this.m(6, 8), UxRender.alpha(RED_FILL, alpha));
        int ix = x + this.detailsPadX;
        int iw = w - 2 * this.detailsPadX;
        int ty = y + this.detailsPad;
        this.wrap(this.smallFont, ix, ty, said(plugin), iw, 1.1F, INK, alpha);
        ty += this.wrapHeight(this.smallFont, said(plugin), iw, 1.1F) + this.m(8, 10);
        List<String> lines = this.errorLines(plugin);
        int codeH = 2 * this.m(8, 10) + lines.size() * this.codeLineH();
        UxRender.round(ix, ty, iw, codeH, this.m(4, 6), UxRender.alpha(0xFFFFFFFF, alpha));
        int cy = ty + this.m(8, 10);
        for (String line : lines) {
            GuiUx.text(this.codeFont, ix + this.m(8, 12), cy, fit(this.codeFont, line, iw - 2 * this.m(8, 12)), UxRender.alpha(CODE_INK, alpha));
            cy += this.codeLineH();
        }
        ty += codeH + this.m(8, 10);
        int lx = ix;
        int linkGap = this.m(16, 26);
        lx = this.link(this.smallFont, lx, ty, JelloText.t("plugins.copyError", "Copy error"), alpha, mouseX, mouseY, hover, () -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(stackTrace(plugin.error()));
            this.flash(JelloText.t("plugins.copied", "Copied"));
        }) + linkGap;
        lx = this.link(this.smallFont, lx, ty, JelloText.t("plugins.openLog", "Open log"), alpha, mouseX, mouseY, hover, () -> openPath(PluginManager.logFile())) + linkGap;
        String report = reportLink(plugin.info());
        if (report != null) {
            lx = this.link(this.smallFont, lx, ty, JelloText.t("plugins.report", "Report to the author"), alpha, mouseX, mouseY, hover, () -> openUri(report)) + linkGap;
        }
        lx = this.link(this.smallFont, lx, ty, JelloText.t("plugins.tryAgain", "Try again"), alpha, mouseX, mouseY, hover, () -> {
            if (PluginManager.retry(plugin)) {
                this.expanded = null;
            } else {
                // It failed while loading: only a new start gives it another try.
                this.askRestart.run();
            }
        }) + linkGap;
        if (Util.getMillis() < this.flashUntil) {
            GuiUx.text(this.smallFont, lx, ty, this.flash, UxRender.alpha(SUB, alpha));
        }
    }

    private void flash(String text) {
        this.flash = text;
        this.flashUntil = Util.getMillis() + 1500L;
    }

    private static String stackTrace(@Nullable Throwable error) {
        if (error == null) {
            return "";
        }
        StringWriter out = new StringWriter();
        error.printStackTrace(new PrintWriter(out));
        return out.toString();
    }

    /** Where to report a problem: its issue tracker, else its source, else its website; only web links. */
    private static @Nullable String reportLink(PluginInfo info) {
        for (String link : new String[] {info.issues(), info.sources(), info.website()}) {
            if (web(link)) {
                return link;
            }
        }
        return null;
    }

    private static boolean web(@Nullable String link) {
        return link != null && (link.startsWith("https://") || link.startsWith("http://"));
    }

    // =====================================================================================================
    // One plugin's page
    // =====================================================================================================

    private int columnsGap() {
        return this.m(30, 58);
    }

    private int columnW() {
        return (this.width - this.columnsGap()) / 2;
    }

    private String warningBody(LoadedPlugin plugin) {
        return JelloText.t("plugins.warning.body", "{0} is code, like any mod. It can read and change anything in your game, your accounts "
                + "and the files on this computer. Keep only plugins from people you trust.", plugin.info().name());
    }

    private int columnsTop(LoadedPlugin plugin) {
        return this.bannerTop + this.bannerHeight(this.warningBody(plugin)) + this.m(14, 22);
    }

    private int settingRowH() {
        return this.m(58, 82);
    }

    private int pluginPageHeight(LoadedPlugin plugin) {
        int top = this.columnsTop(plugin);
        int left = this.m(22, 34) + Math.max(1, plugin.settings().size()) * this.settingRowH() + this.m(4, 6)
                + this.wrapHeight(this.noteFont, this.moduleNote(plugin), this.columnW(), 1.1F);
        int itemH = this.m(28, 38);
        int items = this.addedItems(plugin).size();
        int right = this.m(28, 40) + Math.max(1, items) * itemH + (plugin.commandCount() == 0 ? itemH : 0) + this.m(8, 10)
                + this.m(28, 40) + this.aboutRows(plugin).size() * this.m(26, 36);
        return top + Math.max(left, right);
    }

    private String moduleNote(LoadedPlugin plugin) {
        List<String> names = plugin.moduleNames();
        if (names.isEmpty()) {
            return plugin.moduleCount() == 0 ? "" : JelloText.t("plugins.settings.inClickGui", "Settings of its modules stay in the Click GUI.");
        }
        return JelloText.t("plugins.settings.inClickGuiNamed", "Settings of its modules ({0}) stay in the Click GUI.", String.join(", ", names));
    }

    /** What it adds: icon, name and kind. */
    private record Item(UxIcons icon, String label, String kind) {
    }

    private List<Item> addedItems(LoadedPlugin plugin) {
        List<Item> items = new ArrayList<>();
        List<Module> modules = PluginManager.modulesOf(plugin);
        for (Module module : modules) {
            String category = module.getCategoryBasedOnMode() != null ? cap(module.getCategoryBasedOnMode().name()) : "";
            items.add(new Item(UxIcons.MODULE, module.getName(), category.isEmpty() ? JelloText.t("plugins.item.module", "Module") : JelloText.t("plugins.item.moduleIn", "Module · {0}", category)));
        }
        if (modules.isEmpty()) {
            for (String name : plugin.moduleNames()) {
                items.add(new Item(UxIcons.MODULE, name, JelloText.t("plugins.item.module", "Module")));
            }
        }
        for (String name : plugin.hudNames()) {
            items.add(new Item(UxIcons.HUD, name, JelloText.t("plugins.item.hud", "HUD element")));
        }
        for (String title : plugin.screenTitles()) {
            items.add(new Item(UxIcons.PUZZLE, title, JelloText.t("plugins.item.screen", "Screen")));
        }
        for (String name : plugin.commandNames()) {
            items.add(new Item(UxIcons.COMMAND, "." + name, JelloText.t("plugins.item.command", "Command")));
        }
        for (String title : plugin.spotlightTitles()) {
            items.add(new Item(UxIcons.SEARCH, title, JelloText.t("plugins.item.spotlight", "Spotlight action")));
        }
        return items;
    }

    /** About: a label, its value and an optional link. */
    private record About(String label, String value, @Nullable String link, @Nullable Runnable run) {
    }

    private List<About> aboutRows(LoadedPlugin plugin) {
        List<About> rows = new ArrayList<>();
        PluginInfo info = plugin.info();
        if (web(info.website())) {
            rows.add(new About(JelloText.t("plugins.about.website", "Website"), shortLink(info.website()), JelloText.t("settings.open", "Open"), () -> openUri(info.website())));
        }
        if (web(info.sources()) && !info.sources().equals(info.website())) {
            rows.add(new About(JelloText.t("plugins.about.source", "Source"), shortLink(info.sources()), JelloText.t("settings.open", "Open"), () -> openUri(info.sources())));
        }
        Path file = plugin.file();
        if (file != null) {
            Path folder = Files.isDirectory(file) ? file : file.getParent();
            rows.add(new About(JelloText.t("plugins.about.file", "File"), String.valueOf(file.getFileName()), JelloText.t("settings.show", "Show"), folder == null ? null : () -> openPath(folder)));
        }
        long millis = plugin.startMillis();
        rows.add(new About(JelloText.t("plugins.about.startedIn", "Started in"), millis < 0 ? JelloText.t("plugins.about.notStartedYet", "Not started yet")
                : JelloText.t("plugins.about.ms", "{0} ms", millis), null, null));
        return rows;
    }

    private static String shortLink(String link) {
        String s = link.replaceFirst("^https?://", "").replaceFirst("^www\\.", "");
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    private void drawPluginPage(LoadedPlugin plugin, int x, int top, float alpha, int mouseX, int mouseY, boolean hover) {
        PluginInfo info = plugin.info();
        Look look = this.look(plugin);
        int right = x + this.width;

        // Back to the list.
        int backSize = this.m(12, 18);
        int backY = top + this.m(10, 22);
        String backLabel = JelloText.t("settings.plugins", "Plugins");
        boolean overBack = hover && mouseX >= x - 4 && mouseX < x + backSize + GuiUx.width(this.headerFont, backLabel) + 8 && mouseY >= backY - 4
                && mouseY < backY + this.headerFont.getHeight() + 4;
        int backColor = UxRender.alpha(overBack ? UxRender.mix(ACCENT, 0xFF000000, 0.12F) : ACCENT, alpha);
        UxIcons.CHEVRON_LEFT.draw(x + backSize / 2.0F - 4, backY + this.headerFont.getHeight() / 2.0F, backSize, backColor);
        GuiUx.text(this.headerFont, x + backSize + this.m(2, 4), backY, backLabel, backColor);
        this.hits.add(new Hit(x - 6, backY - 6, x + backSize + GuiUx.width(this.headerFont, backLabel) + 10, backY + this.headerFont.getHeight() + 6,
                () -> {
                    UxRender.sound("clicksound");
                    this.showList();
                }));

        // Icon, name, version line, and its switch.
        int big = this.m(44, 64);
        int iconTop = top + this.m(36, 58);
        this.drawIcon(plugin, x, iconTop, big, false, alpha);
        int nx = x + big + this.m(14, 20);
        int checkX = right - this.check;
        int checkTop = top + this.m(46, 70);
        String onLabel = look.locked && look.status.equals(notStarted()) ? notStarted() : look.on ? JelloText.t("plugins.on", "On") : JelloText.t("plugins.off", "Off");
        int onW = GuiUx.width(this.linkFont, onLabel);
        int onX = checkX - this.m(10, 16) - onW;
        GuiUx.text(this.titleFont, nx, top + this.m(32, 54), fit(this.titleFont, info.name(), onX - nx - this.gap), UxRender.alpha(INK, alpha));
        String meta = info.version() + (info.authors().isEmpty() ? "" : " · " + byline(info)) + " · "
                + JelloText.t("plugins.meta.api", "made for plugin API {0}", info.apiVersion());
        GuiUx.text(this.smallFont, nx, top + this.m(66, 100), fit(this.smallFont, meta, onX - nx - this.gap), UxRender.alpha(SUB, alpha));
        GuiUx.text(this.linkFont, onX, checkTop + (this.check - this.linkFont.getHeight()) / 2.0F, onLabel, UxRender.alpha(INK, alpha));
        this.drawCheck(checkX, checkTop, look.on, look.locked, alpha,
                hover && !look.locked && mouseX >= checkX - 6 && mouseX < right + 6 && mouseY >= checkTop - 6 && mouseY < checkTop + this.check + 6);
        if (!look.locked) {
            this.hits.add(new Hit(onX - 6, checkTop - 6, right + 6, checkTop + this.check + 6, () -> flip(plugin, look)));
        }

        // The warning every plugin page carries.
        this.drawBanner(x, top + this.bannerTop, UxIcons.SHIELD, JelloText.t("plugins.warning.title", "Plugins run with full access"), this.warningBody(plugin), WAIT_INK, WAIT_FILL,
                null, null, alpha, mouseX, mouseY, hover);

        int colTop = top + this.columnsTop(plugin);
        int colW = this.columnW();
        this.drawSettings(plugin, x, colTop, colW, alpha, mouseX, mouseY, hover);
        this.drawAdds(plugin, x + colW + this.columnsGap(), colTop, colW, alpha, mouseX, mouseY, hover);
    }

    private void drawSettings(LoadedPlugin plugin, int x, int top, int w, float alpha, int mouseX, int mouseY, boolean hover) {
        this.header(x, top, plugin.info().name() + " settings", alpha);
        int y = top + this.m(22, 34);
        List<Setting<?>> settings = plugin.settings();
        int rowH = this.settingRowH();
        if (settings.isEmpty()) {
            GuiUx.text(this.itemFont, x, y + this.m(4, 6), plugin.isRunning() || plugin.error() != null ? JelloText.t("plugins.settings.none", "It has no settings of its own.")
                    : JelloText.t("plugins.settings.later", "Its settings show once it has run."), UxRender.alpha(SUB, alpha));
            y += rowH;
        }
        for (int i = 0; i < settings.size(); i++) {
            Setting<?> setting = settings.get(i);
            int controlLeft = this.drawControl(plugin, setting, x + w, y, alpha, mouseX, mouseY, hover);
            int textW = controlLeft - this.m(10, 16) - x;
            GuiUx.text(this.nameFont, x, y, fit(this.nameFont, ModuleText.label(setting), textW), UxRender.alpha(INK, alpha));
            String description = ModuleText.description(setting);
            GuiUx.text(this.smallFont, x, y + this.m(24, 34), fit(this.smallFont, description, textW), UxRender.alpha(SUB, alpha));
            if (i < settings.size() - 1) {
                UxRender.hairline(x, y + this.m(50, 70), w, UxRender.alpha(HAIRLINE, alpha));
            }
            y += rowH;
        }
        String note = this.moduleNote(plugin);
        if (!note.isEmpty()) {
            this.wrap(this.noteFont, x, y + this.m(4, 6), note, w, 1.1F, SUB, alpha);
        }
    }

    /** A setting's control at the row's right, ending at {@code right}; returns its left edge. */
    @SuppressWarnings("unchecked")
    private int drawControl(LoadedPlugin plugin, Setting<?> setting, int right, int y, float alpha, int mouseX, int mouseY, boolean hover) {
        Object value = setting.getCurrentValue();
        int middle = y + this.m(18, 26);
        if (value instanceof Boolean on) {
            int top = middle - this.check / 2;
            int left = right - this.check;
            boolean over = hover && mouseX >= left - 6 && mouseX < right + 6 && mouseY >= y - 4 && mouseY < y + this.settingRowH() - 8;
            this.drawCheck(left, top, on, false, alpha, over);
            this.hits.add(new Hit(right - this.columnW(), y - 4, right + 6, y + this.settingRowH() - 8, () -> {
                UxRender.sound("clicksound");
                ((Setting<Boolean>) setting).setCurrentValue(!on);
                changed();
            }));
            return left;
        }
        if (setting instanceof NumberSetting<?> number) {
            float min = number.getMin();
            float max = number.getMax();
            float current = ((Number) value).floatValue();
            String label = format(current, number.getDecimalPlaces());
            int valueW = Math.max(GuiUx.width(this.itemFont, label), GuiUx.width(this.itemFont, format(max, number.getDecimalPlaces())));
            int trackW = this.m(70, 104);
            int trackX = right - valueW - this.m(10, 16) - trackW;
            float frac = max > min ? Math.max(0.0F, Math.min(1.0F, (current - min) / (max - min))) : 0.0F;
            int trackY = middle - 2;
            UxRender.round(trackX, trackY, trackW, 4, 2, UxRender.alpha(TRACK, alpha));
            UxRender.round(trackX, trackY, trackW * frac, 4, 2, UxRender.alpha(ACCENT, alpha));
            float knob = this.m(16, 22);
            float kx = trackX + trackW * frac;
            UxRender.shadow(kx - knob / 2, middle - knob / 2, knob, knob, knob / 2, 3, 1, 0.22F * alpha);
            UxRender.circle(kx, middle, knob / 2, UxRender.alpha(ACCENT, alpha));
            UxRender.circle(kx, middle, knob / 2 - 2, UxRender.alpha(0xFFFFFFFF, alpha));
            GuiUx.text(this.itemFont, right - valueW, middle - this.itemFont.getHeight() / 2.0F, label, UxRender.alpha(INK, alpha));
            this.hits.add(new Hit(trackX - (int) knob / 2, middle - (int) knob, trackX + trackW + (int) knob / 2, middle + (int) knob, () -> {
                float t = Math.max(0.0F, Math.min(1.0F, (lastMouseX - trackX) / (float) trackW));
                float step = number.getStep() > 0 ? number.getStep() : (max - min) / 100.0F;
                float picked = min + Math.round((max - min) * t / step) * step;
                number.setCurrentValue(Math.max(min, Math.min(max, picked)));
                changed();
            }));
            return trackX - (int) knob / 2;
        }
        if (setting instanceof ModeSetting mode) {
            String label = mode.getCurrentValue();
            int size = this.m(12, 16);
            int textW = GuiUx.width(this.itemFont, label);
            int left = right - textW - size - this.m(4, 6);
            boolean over = hover && mouseX >= left - 6 && mouseX < right + 6 && mouseY >= middle - 16 && mouseY < middle + 16;
            int color = UxRender.alpha(over ? UxRender.mix(ACCENT, 0xFF000000, 0.12F) : ACCENT, alpha);
            GuiUx.text(this.itemFont, left, middle - this.itemFont.getHeight() / 2.0F, label, color);
            UxIcons.CHEVRON_RIGHT.draw(right - size / 2.0F, middle, size, color);
            this.hits.add(new Hit(left - 6, middle - 16, right + 6, middle + 16, () -> {
                UxRender.sound("clicksound");
                List<String> modes = mode.getAvailableModes();
                if (!modes.isEmpty()) {
                    mode.setModeByIndex((mode.getModeIndex() + 1) % modes.size());
                    changed();
                }
            }));
            return left;
        }
        if (setting instanceof ColorSetting color) {
            int sw = this.m(20, 26);
            int left = right - sw;
            UxRender.round(left, middle - sw / 2.0F, sw, sw, this.m(5, 7), UxRender.alpha(color.getCurrentValue() | 0xFF000000, alpha));
            return left;
        }
        String text = fit(this.itemFont, String.valueOf(value), this.columnW() / 2);
        int left = right - GuiUx.width(this.itemFont, text);
        GuiUx.text(this.itemFont, left, middle - this.itemFont.getHeight() / 2.0F, text, UxRender.alpha(SUB, alpha));
        return left;
    }

    private static String format(float value, int decimals) {
        return decimals <= 0 ? Integer.toString(Math.round(value)) : String.format(Locale.ROOT, "%." + decimals + "f", value);
    }

    /** A plugin setting changed: the observer wrote it into the config; this saves it, as the screen's other pages do. */
    private static void changed() {
        Client.getInstance().saveClientData();
    }

    private void drawAdds(LoadedPlugin plugin, int x, int top, int w, float alpha, int mouseX, int mouseY, boolean hover) {
        this.header(x, top, JelloText.t("plugins.whatItAdds", "What it adds"), alpha);
        int y = top + this.m(28, 40);
        int itemH = this.m(28, 38);
        int iconSize = this.m(14, 20);
        int labelX = x + iconSize + this.m(8, 12);
        List<Item> items = this.addedItems(plugin);
        if (items.isEmpty()) {
            GuiUx.text(this.smallFont, labelX, y, plugin.isRunning() ? JelloText.t("plugins.adds.nothingYet", "Nothing yet") : JelloText.t("plugins.adds.onceRun", "Shows once it has run"), UxRender.alpha(SUB, alpha));
            y += itemH;
        }
        for (Item item : items) {
            int kindW = GuiUx.width(this.smallFont, item.kind());
            item.icon().draw(x + iconSize / 2.0F, y + this.itemFont.getHeight() / 2.0F, iconSize, UxRender.alpha(ITEM_ICON, alpha));
            GuiUx.text(this.itemFont, labelX, y, fit(this.itemFont, item.label(), x + w - kindW - this.m(10, 16) - labelX), UxRender.alpha(INK, alpha));
            GuiUx.text(this.smallFont, x + w - kindW, y + (this.itemFont.getHeight() - this.smallFont.getHeight()) * 0.7F, item.kind(),
                    UxRender.alpha(SUB, alpha));
            y += itemH;
        }
        if (plugin.commandCount() == 0 && !items.isEmpty()) {
            GuiUx.text(this.smallFont, labelX, y, JelloText.t("plugins.noCommands", "No commands"), UxRender.alpha(SUB, alpha));
            y += itemH;
        }
        y += this.m(8, 10);
        this.header(x, y, JelloText.t("settings.about", "About"), alpha);
        y += this.m(28, 40);
        int labelW = this.m(80, 110);
        for (About row : this.aboutRows(plugin)) {
            GuiUx.text(this.itemFont, x, y, row.label(), UxRender.alpha(INK, alpha));
            int vx = x + labelW;
            int linkW = row.link() == null ? 0 : GuiUx.width(this.smallFont, row.link()) + this.m(10, 14);
            float vy = y + (this.itemFont.getHeight() - this.smallFont.getHeight()) * 0.7F;
            String value = fit(this.smallFont, row.value(), x + w - vx - linkW);
            GuiUx.text(this.smallFont, vx, vy, value, UxRender.alpha(SUB, alpha));
            if (row.link() != null && row.run() != null) {
                this.link(this.smallFont, vx + GuiUx.width(this.smallFont, value) + this.m(10, 14), Math.round(vy), row.link(), alpha, mouseX, mouseY,
                        hover, row.run());
            }
            y += this.m(26, 36);
        }
    }

    // =====================================================================================================
    // Pieces
    // =====================================================================================================

    /** "Open plugins folder" with its icon, ending at {@code right}. */
    private int drawFolderLink(int right, int y, float alpha, int mouseX, int mouseY, boolean hover, List<Hit> into) {
        String label = JelloText.t("plugins.openFolder", "Open plugins folder");
        int size = this.m(14, 20);
        int textW = GuiUx.width(this.linkFont, label);
        int left = right - textW - size - this.iconGap;
        boolean over = hover && mouseX >= left && mouseX < right && mouseY >= y - 4 && mouseY < y + this.linkFont.getHeight() + 4;
        int color = UxRender.alpha(over ? UxRender.mix(ACCENT, 0xFF000000, 0.12F) : ACCENT, alpha);
        UxIcons.FOLDER.draw(left + size / 2.0F, y + this.linkFont.getHeight() / 2.0F, size, color);
        GuiUx.text(this.linkFont, left + size + this.iconGap, y, label, color);
        into.add(new Hit(left - 4, y - 4, right + 4, y + this.linkFont.getHeight() + 4, () -> openPath(PluginManager.pluginsFolder())));
        return left;
    }

    private int drawFolderLink(int right, int y, float alpha, int mouseX, int mouseY, boolean hover) {
        return this.drawFolderLink(right, y, alpha, mouseX, mouseY, hover, this.hits);
    }

    /** "Plugin store", a small pill beside the folder link that ends at {@code right}; {@code y} is the link's. */
    private void drawStoreButton(int right, int y, float alpha, int mouseX, int mouseY, boolean hover) {
        String label = JelloText.t("store.title", "Plugin store");
        int padX = this.m(10, 16);
        int h = this.linkFont.getHeight() + this.m(8, 12);
        int w = GuiUx.width(this.linkFont, label) + 2 * padX;
        int left = right - w;
        float by = y + (this.linkFont.getHeight() - h) / 2.0F;
        boolean over = hover && mouseX >= left && mouseX < right && mouseY >= by && mouseY < by + h;
        UxRender.round(left, by, w, h, h / 2.0F, UxRender.alpha(over ? UxRender.mix(ACCENT, 0xFF000000, 0.12F) : ACCENT, alpha));
        GuiUx.text(this.linkFont, left + padX, y, label, UxRender.alpha(0xFFFFFFFF, alpha));
        this.hits.add(new Hit(left, (int) by, right, (int) by + h, () -> {
            UxRender.sound("clicksound");
            Minecraft.getInstance().gui.setScreen(new PluginStoreScreen(Minecraft.getInstance().gui.screen()));
        }));
    }

    /** A text link at ({@code x}, {@code y}); returns its right edge. */
    private int link(TrueTypeFont font, int x, int y, String label, float alpha, int mouseX, int mouseY, boolean hover, Runnable run) {
        int w = GuiUx.width(font, label);
        boolean over = hover && mouseX >= x && mouseX < x + w && mouseY >= y - 3 && mouseY < y + font.getHeight() + 3;
        GuiUx.text(font, x, y, label, UxRender.alpha(over ? UxRender.mix(ACCENT, 0xFF000000, 0.12F) : ACCENT, alpha));
        this.hits.add(new Hit(x - 3, y - 3, x + w + 3, y + font.getHeight() + 3, run));
        return x + w;
    }

    private int bannerHeight(String body) {
        int textW = this.width - 2 * this.bannerPadX - this.bannerIcon - this.m(10, 14);
        return 2 * this.bannerPadY + this.mediumFont.getHeight() + this.m(2, 4) + this.wrapHeight(this.smallFont, body, textW, 1.1F);
    }

    private void drawBanner(int x, int y, UxIcons icon, String title, String body, int ink, int fill, @Nullable String action,
                            @Nullable Runnable run, float alpha, int mouseX, int mouseY, boolean hover) {
        int h = this.bannerHeight(body);
        UxRender.round(x, y, this.width, h, this.bannerR, UxRender.alpha(fill, alpha));
        int ix = x + this.bannerPadX;
        int color = UxRender.alpha(ink, alpha);
        icon.draw(ix + this.bannerIcon / 2.0F, y + this.bannerPadY + this.mediumFont.getHeight() / 2.0F, this.bannerIcon, color);
        int tx = ix + this.bannerIcon + this.m(10, 14);
        int actionW = action == null ? 0 : GuiUx.width(this.mediumFont, action) + this.m(14, 20);
        GuiUx.text(this.mediumFont, tx, y + this.bannerPadY, fit(this.mediumFont, title, x + this.width - this.bannerPadX - actionW - tx), color);
        this.wrap(this.smallFont, tx, y + this.bannerPadY + this.mediumFont.getHeight() + this.m(2, 4), body,
                this.width - 2 * this.bannerPadX - this.bannerIcon - this.m(10, 14), 1.1F, ink, alpha * 0.92F);
        if (action != null && run != null) {
            int ax = x + this.width - this.bannerPadX - GuiUx.width(this.mediumFont, action);
            int ay = y + this.bannerPadY;
            boolean over = hover && mouseX >= ax && mouseX < ax + GuiUx.width(this.mediumFont, action) && mouseY >= ay - 3
                    && mouseY < ay + this.mediumFont.getHeight() + 3;
            GuiUx.text(this.mediumFont, ax, ay, action, UxRender.alpha(over ? UxRender.mix(ink, 0xFF000000, 0.2F) : ink, alpha));
            this.hits.add(new Hit(ax - 3, ay - 3, ax + GuiUx.width(this.mediumFont, action) + 3, ay + this.mediumFont.getHeight() + 3, run));
        }
    }

    /** The settings screen's own switch: a blue disc with the white check, or an empty ring; paler when locked. */
    private void drawCheck(int x, int y, boolean on, boolean locked, float alpha, boolean over) {
        float size = this.check;
        float cx = x + size / 2.0F;
        float cy = y + size / 2.0F;
        if (on) {
            int blue = locked ? CHECK_OFF : over ? UxRender.mix(ACCENT, 0xFF000000, 0.08F) : ACCENT;
            UxRender.circle(cx, cy, size / 2.0F, UxRender.alpha(blue, alpha));
            GuiUx.image(x, y, size, size, Resources.checkPNG, UxRender.alpha(UxRender.WHITE, alpha));
        } else {
            int ring = locked ? RING_OFF : over ? 0xFFA9AEB5 : RING;
            UxRender.roundStroke(x + 1.0F, y + 1.0F, size - 2.0F, size - 2.0F, size / 2.0F - 1.0F, 1.6F, UxRender.alpha(ring, alpha));
        }
    }

    /** The plugin's own icon (its {@code fabric.mod.json} "icon"), or a grey square with a puzzle piece. */
    private void drawIcon(LoadedPlugin plugin, int x, int y, int size, boolean dim, float alpha) {
        float a = alpha * (dim ? 0.45F : 1.0F);
        float r = size * 0.22F;
        var texture = PluginIcons.get(plugin.info().id());
        if (texture != null) {
            GuiUx.rounded(x, y, size, size, r, texture, UxRender.alpha(0xFFFFFFFF, a));
            return;
        }
        UxRender.round(x, y, size, size, r, UxRender.alpha(GENERIC_FILL, a));
        UxIcons.PUZZLE.draw(x + size / 2.0F, y + size / 2.0F, size * 0.58F, UxRender.alpha(GENERIC_GLYPH, a));
    }

    private int wrapHeight(TrueTypeFont font, String text, int width, float leading) {
        if (text.isEmpty()) {
            return 0;
        }
        int lines = lines(font, text, width).size();
        return Math.round((lines - 1) * font.getHeight() * leading) + font.getHeight();
    }

    private void wrap(TrueTypeFont font, int x, int y, String text, int width, float leading, int color, float alpha) {
        float ly = y;
        for (String line : lines(font, text, width)) {
            GuiUx.text(font, x, ly, line, UxRender.alpha(color, alpha));
            ly += font.getHeight() * leading;
        }
    }

    private static List<String> lines(TrueTypeFont font, String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (!line.isEmpty() && GuiUx.width(font, next) > width) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }

    private static String fit(TrueTypeFont font, String text, int width) {
        if (width <= 0) {
            return "";
        }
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

    private static String cap(String name) {
        String lower = name.toLowerCase(Locale.ROOT).replace('_', ' ');
        return lower.isEmpty() ? lower : Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    private static void openPath(Path path) {
        UxRender.sound("clicksound");
        try {
            if (!Files.exists(path) && path.getFileName() != null && !path.toString().endsWith(".log")) {
                Files.createDirectories(path);
            }
            Blaze3D.openPath(path.toAbsolutePath());
        } catch (Exception exception) {
            PluginManager.LOGGER.warn("Could not open {}", path, exception);
        }
    }

    private static void openUri(String link) {
        UxRender.sound("clicksound");
        if (web(link)) {
            try {
                Blaze3D.openUri(URI.create(link));
            } catch (RuntimeException exception) {
                PluginManager.LOGGER.warn("Could not open {}", link, exception);
            }
        }
    }

    // =====================================================================================================
    // Drawing and input
    // =====================================================================================================

    private int lastMouseX;

    @Override
    public void draw(int x, int top, float alpha, int mouseX, int mouseY, boolean hover) {
        this.hits.clear();
        this.lastMouseX = mouseX;
        LoadedPlugin plugin = this.open;
        if (plugin != null && !PluginManager.plugins().contains(plugin)) {
            this.open = plugin = null;
        }
        if (plugin != null) {
            this.drawPluginPage(plugin, x, top, alpha, mouseX, mouseY, hover);
        } else {
            this.drawList(x, top, alpha, mouseX, mouseY, hover);
        }
    }

    @Override
    public void drawFooter(int x, int right, int cardBottom, float alpha, int mouseX, int mouseY, boolean hover) {
        this.footerHits.clear();
        if (this.open != null) {
            this.drawFolderLink(right, cardBottom - this.m(36, 52), alpha, mouseX, mouseY, hover, this.footerHits);
            return;
        }
        List<LoadedPlugin> pending = this.pendingRestart();
        if (pending.isEmpty()) {
            return;
        }
        int top = cardBottom - this.barUp;
        UxRender.round(x, top, right - x, this.barH, this.barR, UxRender.alpha(WAIT_FILL, alpha));
        String action = JelloText.t("settings.restartNow", "Restart now");
        int textY = top + (this.barH - this.linkFont.getHeight()) / 2;
        int ax2 = right - this.barPadX;
        int ax1 = ax2 - GuiUx.width(this.mediumFont, action);
        boolean over = hover && mouseX >= ax1 && mouseX < ax2 && mouseY >= top && mouseY < top + this.barH;
        GuiUx.text(this.mediumFont, ax1, top + (this.barH - this.mediumFont.getHeight()) / 2.0F, action,
                UxRender.alpha(over ? UxRender.mix(WAIT_INK, 0xFF000000, 0.2F) : WAIT_INK, alpha));
        this.footerHits.add(new Hit(ax1 - 4, top, ax2 + 4, top + this.barH, this.askRestart));
        String message;
        if (pending.size() == 1) {
            LoadedPlugin plugin = pending.getFirst();
            message = plugin.isWanted() ? JelloText.t("plugins.restart.on", "{0} turns on after a restart", plugin.info().name())
                    : JelloText.t("plugins.restart.off", "{0} turns off after a restart", plugin.info().name());
        } else {
            message = JelloText.t("plugins.restart.many", "{0} plugins change after a restart", pending.size());
        }
        int size = this.m(14, 20);
        int ix = x + this.barPadX;
        UxIcons.RESTART.draw(ix + size / 2.0F, top + this.barH / 2.0F, size, UxRender.alpha(WAIT_INK, alpha));
        int tx = ix + size + this.m(6, 10);
        GuiUx.text(this.linkFont, tx, textY, fit(this.linkFont, message, ax1 - this.gap - tx), UxRender.alpha(WAIT_INK, alpha));
    }

    @Override
    public boolean click(int mouseX, int mouseY) {
        this.lastMouseX = mouseX;
        for (Hit hit : List.copyOf(this.hits)) {
            if (hit.contains(mouseX, mouseY)) {
                hit.run().run();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean clickFooter(int mouseX, int mouseY) {
        for (Hit hit : List.copyOf(this.footerHits)) {
            if (hit.contains(mouseX, mouseY)) {
                hit.run().run();
                return true;
            }
        }
        return false;
    }

    /** "by A, B" in the player's language; author names stay as the plugin gives them. */
    private static String byline(PluginInfo info) {
        return JelloText.t("plugins.meta.by", "by {0}", String.join(", ", info.authors()));
    }
}
