package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.optivisuals.VisualsMods;
import com.mentalfrostbyte.jello.optivisuals.VisualsPrefs;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.TrueTypeFont;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * Jello Settings' Visuals page (lane M3), as the approved mockup draws it: two columns of one-line rows (Textures; Sky
 * and light), each with an Off/Fast/Fancy switch or a toggle at its right, then the Animated textures chips and a note.
 * <p>Rows of the options written for this client ({@link VisualsPrefs}) always work. Rows a mod does ({@link VisualsMods})
 * are switches while that mod is there: Continuity, ETF and Nuit ship with Jello (separate jars); CIT Resewn and Polytone say "Needs
 * ... / install it yourself" until the player adds them. A mod there without a switch (Polytone, or a version whose
 * options Jello does not know) says "Using ...".
 * <p>Sizes run from Minecraft's default 854x480 window ({@code k} = 0) to 1920x1080 and up ({@code k} = 1), as the
 * rest of the screen; the screen gives the page its place, its fade and the mouse.
 */
final class VisualsPage implements SettingsPage {
    private static final int INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.86F);
    private static final int SUB = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F);
    private static final int WHITE = ClientColors.LIGHT_GREYISH_BLUE.getColor();
    private static final int ACCENT = UxRender.ACCENT;
    private static final int HAIRLINE = 0xFFECEDF0;
    private static final int TRACK = 0xFFF4F5F7;
    private static final int TOGGLE_OFF = 0xFFD5D8DE;
    private static final int CHIP_ON = 0xFFEAF3FE;
    private static final int CHIP_ON_TEXT = 0xFF2F78C4;
    private static final int CHIP_OFF_TEXT = 0xFF8A8A92;
    private static final int HINT = 0xFFA8A8B0;

    private static final int MODE_COUNT = 3;

    private static String[] modeNames() {
        return new String[]{JelloText.t("settings.visuals.mode.off", "Off"), JelloText.t("settings.visuals.mode.fast", "Fast"), JelloText.t("settings.visuals.mode.fancy", "Fancy")};
    }

    private static String note() {
        return JelloText.t("settings.visuals.note", "Turning animations off saves FPS on slow PCs.");
    }

    private static String install() {
        return JelloText.t("settings.visuals.install", "install it yourself");
    }

    private static final int[] LIGHT_SIZES = {12, 14, 18, 20, 24, 25, 28, 36, 40, 50};
    private static final TrueTypeFont[] LIGHT = {ResourceRegistry.JelloLightFont12, ResourceRegistry.JelloLightFont14,
            ResourceRegistry.JelloLightFont18, ResourceRegistry.JelloLightFont20, ResourceRegistry.JelloLightFont24, ResourceRegistry.JelloLightFont25,
            ResourceRegistry.JelloLightFont28, ResourceRegistry.JelloLightFont36, ResourceRegistry.JelloLightFont40, ResourceRegistry.JelloLightFont50};

    private enum Kind { MODES, TOGGLE, MOD }

    private static final class Row {
        final String label;
        final Kind kind;
        @Nullable IntSupplier get;
        @Nullable IntConsumer set;
        /** For {@link Kind#MOD}: the feature, the mods' names and, for one Jello does not ship, the install hint. */
        VisualsMods.@Nullable Feature feature;
        String needs = "";
        @Nullable String hint;
        /** The toggle's knob, 0 off to 1 on, eased toward the setting. */
        float knob = -1.0F;
        // Hit areas, written while drawing (screen coordinates); x1 < 0 when not shown.
        int top;
        int x1 = -1;
        int x2;
        final int[] optionX = new int[MODE_COUNT + 1];

        Row(String label, Kind kind) {
            this.label = label;
            this.kind = kind;
        }
    }

    private static final class Chip {
        final String name;
        final int bit;
        int x;
        int y;
        int w;

        Chip(String name, int bit) {
            this.name = name;
            this.bit = bit;
        }
    }

    private final Row[] left;
    private final Row[] right;
    private final Chip[] chips = {
            new Chip(JelloText.t("settings.visuals.anim.water", "Water"), VisualsPrefs.ANIM_WATER), new Chip(JelloText.t("settings.visuals.anim.lava", "Lava"), VisualsPrefs.ANIM_LAVA), new Chip(JelloText.t("settings.visuals.anim.fire", "Fire"), VisualsPrefs.ANIM_FIRE),
            new Chip(JelloText.t("settings.visuals.anim.portal", "Portal"), VisualsPrefs.ANIM_PORTAL), new Chip(JelloText.t("settings.visuals.anim.redstone", "Redstone"), VisualsPrefs.ANIM_REDSTONE),
            new Chip(JelloText.t("settings.visuals.anim.explosions", "Explosions"), VisualsPrefs.ANIM_EXPLOSIONS), new Chip(JelloText.t("settings.visuals.anim.particles", "Particles"), VisualsPrefs.ANIM_PARTICLES),
            new Chip(JelloText.t("settings.visuals.anim.spawners", "Mob spawners"), VisualsPrefs.ANIM_SPAWNERS)};

    // Sizes for this window (measure()).
    private float k;
    private int width;
    private TrueTypeFont headerFont;
    private TrueTypeFont labelFont;
    private TrueTypeFont controlFont;
    private TrueTypeFont needsFont;
    private TrueTypeFont noteFont;
    private int colGap;
    private int headerH;
    private int rowH;
    private int segH;
    private int segPad;
    private int segInset;
    private int togW;
    private int togH;
    private int sectionGap;
    private int chipH;
    private int chipPad;
    private int chipGap;
    private int noteGap;
    private int textGap;
    private int chipsTop;
    private int noteTop;
    private int height;
    private int rowsHeight;
    private int chipRows;
    /** Where the page was last drawn (screen coordinates), for clicks. */
    private int lastX;
    private int lastTop;

    VisualsPage() {
        this.left = new Row[] {
                mod(JelloText.t("settings.visuals.row.connected", "Connected textures"), VisualsMods.Feature.CONNECTED, "Continuity", null),
                mod(JelloText.t("settings.visuals.row.items", "Custom item textures"), VisualsMods.Feature.ITEMS, "CIT Resewn", install()),
                toggle(JelloText.t("settings.visuals.row.natural", "Natural textures"), () -> VisualsPrefs.naturalTextures() ? 1 : 0, on -> VisualsPrefs.setNaturalTextures(on != 0)),
                mod(JelloText.t("settings.visuals.row.random", "Random mob textures"), VisualsMods.Feature.RANDOM, "ETF", null),
                mod(JelloText.t("settings.visuals.row.emissive", "Emissive textures"), VisualsMods.Feature.EMISSIVE, "Continuity, ETF", null)};
        this.right = new Row[] {
                modes(JelloText.t("settings.visuals.row.dynamic", "Dynamic lights"), VisualsPrefs::dynamicLights, VisualsPrefs::setDynamicLights),
                mod(JelloText.t("settings.visuals.row.sky", "Custom sky"), VisualsMods.Feature.SKY, "Nuit", null),
                modes(JelloText.t("settings.visuals.row.grass", "Better grass"), VisualsPrefs::betterGrass, VisualsPrefs::setBetterGrass),
                toggle(JelloText.t("settings.visuals.row.water", "Clear water"), () -> VisualsPrefs.clearWater() ? 1 : 0, on -> VisualsPrefs.setClearWater(on != 0)),
                mod(JelloText.t("settings.visuals.row.colours", "Custom colours"), VisualsMods.Feature.COLOURS, "Polytone", install())};
    }

    private static Row modes(String label, IntSupplier get, IntConsumer set) {
        Row row = new Row(label, Kind.MODES);
        row.get = get;
        row.set = set;
        return row;
    }

    private static Row toggle(String label, IntSupplier get, IntConsumer set) {
        Row row = new Row(label, Kind.TOGGLE);
        row.get = get;
        row.set = set;
        return row;
    }

    private static Row mod(String label, VisualsMods.Feature feature, String names, @Nullable String hint) {
        Row row = new Row(label, Kind.MOD);
        row.feature = feature;
        row.needs = names;
        row.hint = hint;
        row.get = () -> VisualsMods.get(feature) ? 1 : 0;
        row.set = on -> VisualsMods.set(feature, on != 0);
        return row;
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

    /** Sizes the page for the window and the content's width; returns its height. */
    @Override
    public int measure(float k, int width) {
        this.k = k;
        this.width = width;
        this.headerFont = this.light(12, 18);
        this.labelFont = this.light(14, 24);
        this.controlFont = this.light(12, 20);
        this.needsFont = this.light(12, 18);
        this.noteFont = this.light(12, 18);
        this.colGap = this.m(22, 60);
        this.headerH = this.m(22, 34);
        this.rowH = this.m(32, 69);
        this.segH = this.m(18, 33);
        this.segPad = this.m(7, 15);
        this.segInset = this.m(2, 3);
        this.togW = this.m(30, 60);
        this.togH = this.m(17, 33);
        this.sectionGap = this.m(10, 18);
        this.chipH = this.m(22, 48);
        this.chipPad = this.m(10, 21);
        this.chipGap = this.m(6, 12);
        this.noteGap = this.m(6, 12);
        this.textGap = this.m(10, 16);

        this.rowsHeight = this.headerH + Math.max(this.left.length, this.right.length) * this.rowH;
        this.chipsTop = this.rowsHeight + this.sectionGap + this.headerH;
        // Chips wrap onto as many lines as the width needs.
        int x = 0;
        int line = 0;
        for (Chip chip : this.chips) {
            chip.w = GuiUx.width(this.controlFont, chip.name) + 2 * this.chipPad;
            if (x > 0 && x + chip.w > width) {
                x = 0;
                line++;
            }
            chip.x = x;
            chip.y = this.chipsTop + line * (this.chipH + this.chipGap);
            x += chip.w + this.chipGap;
        }
        this.chipRows = line + 1;
        this.noteTop = this.chipsTop + this.chipRows * this.chipH + (this.chipRows - 1) * this.chipGap + this.noteGap;
        this.height = this.noteTop + this.noteFont.getHeight();
        return this.height;
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    /** The page with its top-left at ({@code x}, {@code top}); {@code hover} false while something covers it. */
    @Override
    public void draw(int x, int top, float alpha, int mouseX, int mouseY, boolean hover) {
        int colW = (this.width - this.colGap) / 2;
        this.drawColumn(JelloText.t("settings.visuals.col.textures", "TEXTURES"), this.left, x, top, colW, alpha, mouseX, mouseY, hover);
        this.drawColumn(JelloText.t("settings.visuals.col.sky", "SKY AND LIGHT"), this.right, x + colW + this.colGap, top, colW, alpha, mouseX, mouseY, hover);

        GuiUx.text(this.headerFont, x, top + this.chipsTop - this.headerH + (this.headerH - this.headerFont.getHeight()) / 2.0F,
                JelloText.t("settings.visuals.col.animated", "ANIMATED TEXTURES"), UxRender.alpha(SUB, alpha));
        for (Chip chip : this.chips) {
            boolean on = VisualsPrefs.animated(chip.bit);
            int cx = x + chip.x;
            int cy = top + chip.y;
            boolean over = hover && mouseX >= cx && mouseX < cx + chip.w && mouseY >= cy && mouseY < cy + this.chipH;
            int bg = on ? CHIP_ON : TRACK;
            if (over) {
                bg = UxRender.mix(bg, 0xFF000000, 0.04F);
            }
            UxRender.round(cx, cy, chip.w, this.chipH, this.chipH / 2.0F, UxRender.alpha(bg, alpha));
            GuiUx.text(this.controlFont, cx + this.chipPad, cy + (this.chipH - this.controlFont.getHeight()) / 2.0F, chip.name,
                    UxRender.alpha(on ? CHIP_ON_TEXT : CHIP_OFF_TEXT, alpha));
        }
        GuiUx.text(this.noteFont, x, top + this.noteTop, fit(this.noteFont, note(), this.width), UxRender.alpha(SUB, alpha));
        this.lastX = x;
        this.lastTop = top;
    }

    private void drawColumn(String title, Row[] rows, int x, int top, int w, float alpha, int mouseX, int mouseY, boolean hover) {
        GuiUx.text(this.headerFont, x, top + (this.headerH - this.headerFont.getHeight()) / 2.0F, title, UxRender.alpha(SUB, alpha));
        int y = top + this.headerH;
        for (Row row : rows) {
            row.top = y;
            int right = x + w;
            int controlLeft = switch (row.kind) {
                case MODES -> this.drawModes(row, right, y, alpha, mouseX, mouseY, hover);
                case TOGGLE -> this.drawToggle(row, right, y, alpha);
                case MOD -> row.feature != null && VisualsMods.switchable(row.feature)
                        ? this.drawToggle(row, right, y, alpha)
                        : this.drawNeeds(row, right, y, w, alpha);
            };
            float labelY = y + (this.rowH - this.labelFont.getHeight()) / 2.0F;
            GuiUx.text(this.labelFont, x, labelY, fit(this.labelFont, row.label, controlLeft - this.textGap - x), UxRender.alpha(INK, alpha));
            UxRender.hairline(x, y + this.rowH - 1, w, UxRender.alpha(HAIRLINE, alpha));
            y += this.rowH;
        }
    }

    /** Off / Fast / Fancy at the row's right; returns its left edge. */
    private int drawModes(Row row, int right, int y, float alpha, int mouseX, int mouseY, boolean hover) {
        int total = 2 * this.segInset;
        String[] modeNames = modeNames();
        for (String mode : modeNames) {
            total += GuiUx.width(this.controlFont, mode) + 2 * this.segPad;
        }
        int x = right - total;
        int ty = y + (this.rowH - this.segH) / 2;
        UxRender.round(x, ty, total, this.segH, this.segH / 2.0F, UxRender.alpha(TRACK, alpha));
        int selected = row.get != null ? row.get.getAsInt() : 0;
        int ox = x + this.segInset;
        int innerH = this.segH - 2 * this.segInset;
        for (int i = 0; i < MODE_COUNT; i++) {
            int ow = GuiUx.width(this.controlFont, modeNames[i]) + 2 * this.segPad;
            row.optionX[i] = ox;
            boolean over = hover && i != selected && mouseX >= ox && mouseX < ox + ow && mouseY >= ty && mouseY < ty + this.segH;
            if (i == selected) {
                UxRender.round(ox, ty + this.segInset, ow, innerH, innerH / 2.0F, UxRender.alpha(ACCENT, alpha));
            } else if (over) {
                UxRender.round(ox, ty + this.segInset, ow, innerH, innerH / 2.0F, UxRender.alpha(0x0F000000, alpha));
            }
            GuiUx.text(this.controlFont, ox + this.segPad, ty + (this.segH - this.controlFont.getHeight()) / 2.0F, modeNames[i],
                    UxRender.alpha(i == selected ? WHITE : INK, alpha));
            ox += ow;
        }
        row.optionX[MODE_COUNT] = ox;
        row.x1 = x;
        row.x2 = right;
        return x;
    }

    /** The switch at the row's right, its knob easing to the setting; returns its left edge. */
    private int drawToggle(Row row, int right, int y, float alpha) {
        boolean on = row.get != null && row.get.getAsInt() != 0;
        float target = on ? 1.0F : 0.0F;
        row.knob = row.knob < 0.0F ? target : row.knob + (target - row.knob) * 0.3F;
        if (Math.abs(target - row.knob) < 0.01F) {
            row.knob = target;
        }
        int x = right - this.togW;
        int ty = y + (this.rowH - this.togH) / 2;
        UxRender.round(x, ty, this.togW, this.togH, this.togH / 2.0F, UxRender.alpha(UxRender.mix(TOGGLE_OFF, ACCENT, row.knob), alpha));
        float inset = Math.max(1.5F, this.togH * 0.09F);
        float d = this.togH - 2 * inset;
        float kx = x + inset + (this.togW - 2 * inset - d) * row.knob;
        UxRender.shadow(kx, ty + inset, d, d, d / 2.0F, Math.max(2.0F, d * 0.18F), Math.max(0.5F, d * 0.05F), 0.22F * alpha);
        UxRender.circle(kx + d / 2.0F, ty + this.togH / 2.0F, d / 2.0F, UxRender.alpha(0xFFFFFFFF, alpha));
        row.x1 = x;
        row.x2 = right;
        return x;
    }

    /**
     * "Needs Continuity" at the row's right ("Using Polytone" when the mod is there but has no switch), with the install
     * hint under it for a mod Jello does not ship; returns its left edge.
     */
    private int drawNeeds(Row row, int right, int y, int w, float alpha) {
        boolean installed = row.feature != null && VisualsMods.installed(row.feature);
        String text = fit(this.needsFont, installed ? JelloText.t("settings.visuals.using", "Using {0}", row.needs) : JelloText.t("settings.visuals.needs", "Needs {0}", row.needs), w / 2);
        String hint = installed || row.hint == null ? null : fit(this.needsFont, row.hint, w / 2);
        int lineH = this.needsFont.getHeight();
        int pull = -this.m(0, 2);
        int blockH = hint == null ? lineH : 2 * lineH - pull;
        float top = y + (this.rowH - blockH) / 2.0F;
        int x = right - GuiUx.width(this.needsFont, text);
        GuiUx.text(this.needsFont, x, top, text, UxRender.alpha(SUB, alpha));
        if (hint != null) {
            int hx = right - GuiUx.width(this.needsFont, hint);
            GuiUx.text(this.needsFont, hx, top + lineH - pull, hint, UxRender.alpha(HINT, alpha));
            x = Math.min(x, hx);
        }
        row.x1 = -1;
        return x;
    }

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

    // =====================================================================================================
    // Input
    // =====================================================================================================

    /** A click at the page (after it was drawn): a mode, a toggle's row or a chip. True when it changed something. */
    @Override
    public boolean click(int mouseX, int mouseY) {
        if (this.clickRows(this.left, mouseX, mouseY, this.lastX, (this.width - this.colGap) / 2)
                || this.clickRows(this.right, mouseX, mouseY, this.lastX + (this.width - this.colGap) / 2 + this.colGap, (this.width - this.colGap) / 2)) {
            return true;
        }
        for (Chip chip : this.chips) {
            int cx = this.lastX + chip.x;
            int cy = this.lastTop + chip.y;
            if (mouseX >= cx && mouseX < cx + chip.w && mouseY >= cy && mouseY < cy + this.chipH) {
                VisualsPrefs.setAnimated(chip.bit, !VisualsPrefs.animated(chip.bit));
                changed();
                return true;
            }
        }
        return false;
    }

    /** The click sound, and the settings saved as they change, as on the screen's other pages. */
    private static void changed() {
        UxRender.sound("clicksound");
        Client.getInstance().saveClientData();
    }

    private boolean clickRows(Row[] rows, int mouseX, int mouseY, int x, int w) {
        if (mouseX < x || mouseX >= x + w) {
            return false;
        }
        for (Row row : rows) {
            if (mouseY < row.top || mouseY >= row.top + this.rowH || row.set == null) {
                continue;
            }
            if (row.kind == Kind.TOGGLE || row.kind == Kind.MOD && row.feature != null && VisualsMods.switchable(row.feature)) {
                // Anywhere on a toggle's row flips it, as on the screen's other pages.
                row.set.accept(row.get != null && row.get.getAsInt() != 0 ? 0 : 1);
                changed();
                return true;
            }
            if (row.kind == Kind.MODES && row.x1 >= 0 && mouseX >= row.x1 && mouseX < row.x2) {
                for (int i = 0; i < MODE_COUNT; i++) {
                    if (mouseX >= row.optionX[i] && mouseX < row.optionX[i + 1]) {
                        if (row.get == null || row.get.getAsInt() != i) {
                            row.set.accept(i);
                            changed();
                        }
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
