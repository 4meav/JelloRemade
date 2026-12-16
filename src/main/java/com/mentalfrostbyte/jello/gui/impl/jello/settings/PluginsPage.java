package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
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
 * Jello Settings' Plugins page (lane j6-plugins), as the approved boards draw it. Shown only when a plugin was found.
 * <ul>
 *   <li>The list: each plugin's icon, name, version, author, what it adds, its state and the screen's own switch.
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

    private static final String LIST_DESC = "Add-ons made by other people. Turn each one on or off here.";
    private static final String LEGIT_DESC = "Add-ons made by other people. Only Legit-safe ones can run here.";
    private static final String NOTE = "A plugin is a Fabric mod with a Jello part. Turning one off removes what it adds to Jello; "
            + "to uninstall it, delete its file from the plugins folder.";
    private static final String LEGIT_NOTE = "Legit-safe is the author’s promise, and Jello cannot check it. Allow only plugins "
            + "you trust to follow server rules.";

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
        return Math.round(compact + (full - compact) * this.k);
    }

    private TrueTypeFont light(int compact, int full) {
        float size = compact + (full - compact) * this.k;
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
        return description == null || description.isBlank() ? "What it adds shows once it has run" : description;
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
            look.status = why != null && why.startsWith("Needs") ? "Needs a newer Jello" : "Can't run here";
            look.statusColor = WAIT_INK;
            look.statusIcon = UxIcons.CLOCK;
            look.adds = why == null ? "" : why;
            look.addsColor = WAIT_INK;
            look.on = false;
            look.locked = true;
            return look;
        }
        if (state == LoadedPlugin.State.SAFE_MODE) {
            look.status = "Not started";
            look.locked = true;
            look.dim = true;
            return look;
        }
        if (state == LoadedPlugin.State.FAILED) {
            boolean starting = failedStarting(plugin);
            look.status = starting ? "Failed to load" : "Turned off: error";
            look.statusColor = RED;
            look.statusIcon = UxIcons.ALERT;
            look.adds = starting ? "Did not start: an error in its start-up code." : "Stopped after an error.";
            look.addsColor = RED;
            look.on = false;
            look.locked = true;
            look.details = true;
            return look;
        }
        if (legit()) {
            if (!plugin.info().legitSafe()) {
                look.status = "Off in Legit";
                look.statusIcon = UxIcons.LOCK;
                look.adds = "Not marked Legit-safe · runs in Jello";
                look.on = false;
                look.locked = true;
                look.dim = true;
                return look;
            }
            boolean allowed = plugin.isAllowedInLegit() && plugin.isWanted();
            look.on = allowed;
            look.adds = (plugin.addsSummary().isEmpty() ? "Says" : plugin.addsSummary() + " · says") + " it is Legit-safe";
            if (state == LoadedPlugin.State.RESTART_PENDING) {
                restartStatus(look, plugin);
            } else if (plugin.isRunning()) {
                look.status = "Allowed in Legit";
                look.statusColor = GREEN;
            } else {
                look.status = "Not allowed";
            }
            return look;
        }
        switch (state) {
            case RUNNING -> {
                look.status = "Details";
                look.statusColor = ACCENT;
                look.statusIcon = UxIcons.CHEVRON_RIGHT;
                look.iconAfter = true;
            }
            case RESTART_PENDING -> restartStatus(look, plugin);
            case NOT_IN_MODE -> look.status = "Not in this mode";
            default -> look.status = "Off";
        }
        return look;
    }

    private static void restartStatus(Look look, LoadedPlugin plugin) {
        look.status = plugin.isWanted() ? "Restart to turn on" : "Restart to turn off";
        look.statusColor = WAIT_INK;
        look.statusIcon = UxIcons.RESTART;
    }

    /** The switch on a row: turns the plugin on or off, or in Jello Legit allows it there. */
    private static void flip(LoadedPlugin plugin, Look look) {
        UxRender.sound("clicksound");
        if (legit()) {
            boolean allow = !look.on;
            if (allow && !plugin.isWanted()) {
                PluginManager.setWanted(plugin, true);
            }
            PluginManager.setAllowedInLegit(plugin, allow);
        } else {
            PluginManager.setWanted(plugin, !plugin.isWanted());
        }
    }

    // =====================================================================================================
    // The list
    // =====================================================================================================

    /** Where the list's rows start, from the card's top: under the banner (safe mode, Legit) or the section header. */
    private int listRowsTop() {
        if (PluginManager.isSafeMode()) {
            return this.bannerTop + this.bannerHeight(this.safeBody()) + this.m(12, 18);
        }
        if (legit()) {
            return this.bannerTop + this.bannerHeight(legitBody()) + this.m(12, 18) + this.sectionGap;
        }
        return this.rowsTop;
    }

    private int listHeight() {
        int y = this.listRowsTop();
        if (legit() && !PluginManager.isSafeMode()) {
            List<LoadedPlugin> safe = legitSafe(true);
            List<LoadedPlugin> others = legitSafe(false);
            y += this.rowsHeight(safe);
            if (!others.isEmpty()) {
                y += this.m(10, 14) + this.sectionGap + this.rowsHeight(others);
            }
            return y + this.m(8, 10) + this.wrapHeight(this.noteFont, LEGIT_NOTE, this.width, 1.1F);
        }
        y += this.rowsHeight(PluginManager.plugins());
        if (PluginManager.isSafeMode()) {
            return y;
        }
        return y + this.noteGap + this.wrapHeight(this.noteFont, NOTE, this.width, 1.1F);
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
        return "Safe mode: plugins were not started";
    }

    private String safeBody() {
        return PluginManager.safeModeByFlag()
                ? "Jello was started in safe mode. Your on and off choices are kept for the next normal start."
                : "You held Shift at launch. Your on and off choices are kept for the next normal start.";
    }

    private static String legitBody() {
        return "Legit runs only modules servers allow. A plugin can say it is Legit-safe; you still choose whether it runs here.";
    }

    private void drawList(int x, int top, float alpha, int mouseX, int mouseY, boolean hover) {
        boolean legit = legit() && !PluginManager.isSafeMode();
        GuiUx.text(this.headingFont, x, top + this.headingY, "Plugins", UxRender.alpha(INK, alpha));
        GuiUx.text(this.descFont, x, top + this.descY, fit(this.descFont, legit ? LEGIT_DESC : LIST_DESC, this.width), UxRender.alpha(SUB, alpha));
        this.drawFolderLink(x + this.width, top + this.folderY, alpha, mouseX, mouseY, hover);

        int y = top + this.listRowsTop();
        if (PluginManager.isSafeMode()) {
            this.drawBanner(x, top + this.bannerTop, UxIcons.SHIELD, this.safeTitle(), this.safeBody(), INFO_INK, INFO_FILL, "Restart normally",
                    this.askRestart, alpha, mouseX, mouseY, hover);
            List<LoadedPlugin> plugins = PluginManager.plugins();
            for (int i = 0; i < plugins.size(); i++) {
                y = this.drawRow(plugins.get(i), x, y, i == plugins.size() - 1, alpha, mouseX, mouseY, hover);
            }
            return;
        }
        if (legit) {
            this.drawBanner(x, top + this.bannerTop, UxIcons.LOCK, "Jello Legit: plugins are off unless you allow them", legitBody(), INFO_INK,
                    INFO_FILL, null, null, alpha, mouseX, mouseY, hover);
            List<LoadedPlugin> safe = legitSafe(true);
            List<LoadedPlugin> others = legitSafe(false);
            this.header(x, y - this.sectionGap, "Legit-safe · you choose", alpha);
            for (int i = 0; i < safe.size(); i++) {
                y = this.drawRow(safe.get(i), x, y, i == safe.size() - 1, alpha, mouseX, mouseY, hover);
            }
            if (safe.isEmpty()) {
                GuiUx.text(this.smallFont, x, y + this.m(4, 6), "None of your plugins says it is Legit-safe.", UxRender.alpha(SUB, alpha));
            }
            if (!others.isEmpty()) {
                y += this.m(10, 14) + this.sectionGap;
                this.header(x, y - this.sectionGap, "Jello only", alpha);
                for (int i = 0; i < others.size(); i++) {
                    y = this.drawRow(others.get(i), x, y, i == others.size() - 1, alpha, mouseX, mouseY, hover);
                }
            }
            this.wrap(this.noteFont, x, y + this.m(8, 10), LEGIT_NOTE, this.width, 1.1F, SUB, alpha);
            return;
        }
        List<LoadedPlugin> plugins = PluginManager.plugins();
        this.header(x, top + this.sectionY, "Installed · " + plugins.size(), alpha);
        for (int i = 0; i < plugins.size(); i++) {
            y = this.drawRow(plugins.get(i), x, y, i == plugins.size() - 1, alpha, mouseX, mouseY, hover);
        }
        this.wrap(this.noteFont, x, y + this.noteGap, NOTE, this.width, 1.1F, SUB, alpha);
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
        String meta = info.version() + (info.byline().isEmpty() ? "" : "  · " + info.byline());
        if (vx < textRight) {
            float vy = y + this.nameY + (this.nameFont.getHeight() - this.smallFont.getHeight()) * 0.7F;
            GuiUx.text(this.smallFont, vx, vy, fit(this.smallFont, meta, textRight - vx), UxRender.alpha(SUB, alpha));
        }

        // What it adds (or why it does not run), and the failed row's link.
        String adds = look.adds;
        String link = look.details ? (this.expanded == plugin ? "Hide details" : "Show details") : null;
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
        return plugin.info().name() + " stopped with an error" + (phase == null ? "" : " while " + phase)
                + ", so Jello turned it off and kept going.";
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
        lx = this.link(this.smallFont, lx, ty, "Copy error", alpha, mouseX, mouseY, hover, () -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(stackTrace(plugin.error()));
            this.flash("Copied");
        }) + linkGap;
        lx = this.link(this.smallFont, lx, ty, "Open log", alpha, mouseX, mouseY, hover, () -> openPath(PluginManager.logFile())) + linkGap;
        String report = reportLink(plugin.info());
        if (report != null) {
            lx = this.link(this.smallFont, lx, ty, "Report to the author", alpha, mouseX, mouseY, hover, () -> openUri(report)) + linkGap;
        }
        lx = this.link(this.smallFont, lx, ty, "Try again", alpha, mouseX, mouseY, hover, () -> {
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
        return plugin.info().name() + " is code, like any mod. It can read and change anything in your game, your accounts and the "
                + "files on this computer. Keep only plugins from people you trust.";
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
            return plugin.moduleCount() == 0 ? "" : "Settings of its modules stay in the Click GUI.";
        }
        return "Settings of its modules (" + String.join(", ", names) + ") stay in the Click GUI.";
    }

    /** What it adds: icon, name and kind. */
    private record Item(UxIcons icon, String label, String kind) {
    }

    private List<Item> addedItems(LoadedPlugin plugin) {
        List<Item> items = new ArrayList<>();
        List<Module> modules = PluginManager.modulesOf(plugin);
        for (Module module : modules) {
            String category = module.getCategoryBasedOnMode() != null ? cap(module.getCategoryBasedOnMode().name()) : "";
            items.add(new Item(UxIcons.MODULE, module.getName(), category.isEmpty() ? "Module" : "Module · " + category));
        }
        if (modules.isEmpty()) {
            for (String name : plugin.moduleNames()) {
                items.add(new Item(UxIcons.MODULE, name, "Module"));
            }
        }
        for (String name : plugin.hudNames()) {
            items.add(new Item(UxIcons.HUD, name, "HUD element"));
        }
        for (String name : plugin.commandNames()) {
            items.add(new Item(UxIcons.COMMAND, "." + name, "Command"));
        }
        for (String title : plugin.spotlightTitles()) {
            items.add(new Item(UxIcons.SEARCH, title, "Spotlight action"));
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
            rows.add(new About("Website", shortLink(info.website()), "Open", () -> openUri(info.website())));
        }
        if (web(info.sources()) && !info.sources().equals(info.website())) {
            rows.add(new About("Source", shortLink(info.sources()), "Open", () -> openUri(info.sources())));
        }
        Path file = plugin.file();
        if (file != null) {
            Path folder = Files.isDirectory(file) ? file : file.getParent();
            rows.add(new About("File", String.valueOf(file.getFileName()), "Show", folder == null ? null : () -> openPath(folder)));
        }
        long millis = plugin.startMillis();
        rows.add(new About("Started in", millis < 0 ? "Not started yet" : millis + " ms", null, null));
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
        boolean overBack = hover && mouseX >= x - 4 && mouseX < x + backSize + GuiUx.width(this.headerFont, "Plugins") + 8 && mouseY >= backY - 4
                && mouseY < backY + this.headerFont.getHeight() + 4;
        int backColor = UxRender.alpha(overBack ? UxRender.mix(ACCENT, 0xFF000000, 0.12F) : ACCENT, alpha);
        UxIcons.CHEVRON_LEFT.draw(x + backSize / 2.0F - 4, backY + this.headerFont.getHeight() / 2.0F, backSize, backColor);
        GuiUx.text(this.headerFont, x + backSize + this.m(2, 4), backY, "Plugins", backColor);
        this.hits.add(new Hit(x - 6, backY - 6, x + backSize + GuiUx.width(this.headerFont, "Plugins") + 10, backY + this.headerFont.getHeight() + 6,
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
        String onLabel = look.locked && look.status.equals("Not started") ? "Not started" : look.on ? "On" : "Off";
        int onW = GuiUx.width(this.linkFont, onLabel);
        int onX = checkX - this.m(10, 16) - onW;
        GuiUx.text(this.titleFont, nx, top + this.m(32, 54), fit(this.titleFont, info.name(), onX - nx - this.gap), UxRender.alpha(INK, alpha));
        String meta = info.version() + (info.byline().isEmpty() ? "" : " · " + info.byline()) + " · made for plugin API "
                + info.apiVersion();
        GuiUx.text(this.smallFont, nx, top + this.m(66, 100), fit(this.smallFont, meta, onX - nx - this.gap), UxRender.alpha(SUB, alpha));
        GuiUx.text(this.linkFont, onX, checkTop + (this.check - this.linkFont.getHeight()) / 2.0F, onLabel, UxRender.alpha(INK, alpha));
        this.drawCheck(checkX, checkTop, look.on, look.locked, alpha,
                hover && !look.locked && mouseX >= checkX - 6 && mouseX < right + 6 && mouseY >= checkTop - 6 && mouseY < checkTop + this.check + 6);
        if (!look.locked) {
            this.hits.add(new Hit(onX - 6, checkTop - 6, right + 6, checkTop + this.check + 6, () -> flip(plugin, look)));
        }

        // The warning every plugin page carries.
        this.drawBanner(x, top + this.bannerTop, UxIcons.SHIELD, "Plugins run with full access", this.warningBody(plugin), WAIT_INK, WAIT_FILL,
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
            GuiUx.text(this.itemFont, x, y + this.m(4, 6), plugin.isRunning() || plugin.error() != null ? "It has no settings of its own."
                    : "Its settings show once it has run.", UxRender.alpha(SUB, alpha));
            y += rowH;
        }
        for (int i = 0; i < settings.size(); i++) {
            Setting<?> setting = settings.get(i);
            int controlLeft = this.drawControl(plugin, setting, x + w, y, alpha, mouseX, mouseY, hover);
            int textW = controlLeft - this.m(10, 16) - x;
            GuiUx.text(this.nameFont, x, y, fit(this.nameFont, setting.getName(), textW), UxRender.alpha(INK, alpha));
            String description = setting.getDescription() == null ? "" : setting.getDescription();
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
        this.header(x, top, "What it adds", alpha);
        int y = top + this.m(28, 40);
        int itemH = this.m(28, 38);
        int iconSize = this.m(14, 20);
        int labelX = x + iconSize + this.m(8, 12);
        List<Item> items = this.addedItems(plugin);
        if (items.isEmpty()) {
            GuiUx.text(this.smallFont, labelX, y, plugin.isRunning() ? "Nothing yet" : "Shows once it has run", UxRender.alpha(SUB, alpha));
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
            GuiUx.text(this.smallFont, labelX, y, "No commands", UxRender.alpha(SUB, alpha));
            y += itemH;
        }
        y += this.m(8, 10);
        this.header(x, y, "About", alpha);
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
        String label = "Open plugins folder";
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

    private void drawFolderLink(int right, int y, float alpha, int mouseX, int mouseY, boolean hover) {
        this.drawFolderLink(right, y, alpha, mouseX, mouseY, hover, this.hits);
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
        for (String word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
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
        String action = "Restart now";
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
            message = plugin.info().name() + (plugin.isWanted() ? " turns on" : " turns off") + " after a restart";
        } else {
            message = pending.size() + " plugins change after a restart";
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
}
