package com.mentalfrostbyte.jello.gui.impl.jello.multiplayer;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.compat.via.TargetVersion;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.via.PortalLayout;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * The Jello Portal on Jello Multiplayer (approved mockup, board 1): "Jello Portal" and a box in the sort dropdown's style in
 * the header, left of "Add +"; a click opens the version list under it. Shown only while ViaFabricPlus is present (the screen
 * asks {@link ViaCompat#isPresent()}).
 * <ul>
 *   <li>The list is Auto-detect, then every release from the game's own version down to 1.7.2, newest first
 *   ({@link PortalLayout#sliderVersions}, the vanilla screen's portal, reversed). Classic, beta and April Fools versions stay
 *   in ViaFabricPlus' own screen; the current one is listed if it is one of them.</li>
 *   <li>It opens on the current version; the wheel scrolls it; a click outside or Escape closes it.</li>
 *   <li>Picking sets ViaFabricPlus' global version through {@link ViaCompat#setTargetVersion}, the call ViaFabricPlus' own
 *   version screen makes; a version pinned to a server in ViaFabricPlus' server settings still wins on connect.</li>
 * </ul>
 * Coordinates are the screen's (window pixels). Client thread only.
 */
final class VersionPicker {
    static final String LABEL = "Jello Portal";
    static final int BOX_W = 170;
    static final int BOX_H = 32;
    static final int ROW = 31;
    static final int VISIBLE_ROWS = 9;
    private static final int LIST_PAD = 6;
    private static final int LABEL_GAP = 14;

    private static final int TEXT = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.7F);
    private static final int INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.85F);
    private static final int GREY = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.45F);
    private static final int SELECTED = 0xFFE6F1FE;
    private static final int HOVER = 0xFFF2F3F5;
    private static final int SCROLLBAR = 0xFFC9CBCF;

    private final Consumer<String> notice;
    private List<TargetVersion> rows = List.of();
    private TargetVersion current = TargetVersion.NATIVE;
    private boolean open;
    /** First row shown while open. */
    private int first;

    private int boxX;
    private int boxY;
    private int boxW = BOX_W;
    private boolean showLabel = true;

    /** @param notice shows a short line on the screen (a refused version) */
    VersionPicker(Consumer<String> notice) {
        this.notice = notice;
    }

    /**
     * Places the box with its right edge at {@code right}, at {@code y}, keeping clear of {@code left}: the label goes when it
     * doesn't fit, then the box narrows.
     */
    void layout(int right, int y, int left) {
        this.boxW = Math.max(110, Math.min(BOX_W, right - left));
        this.boxX = right - this.boxW;
        this.boxY = y;
        this.showLabel = this.boxX - LABEL_GAP - GuiUx.width(Fonts.BODY, LABEL) >= left;
    }

    boolean isOpen() {
        return this.open;
    }

    void close() {
        this.open = false;
    }

    /** The version shown: ViaFabricPlus' global choice, followed every frame unless the list is open. */
    TargetVersion current() {
        return this.current;
    }

    /** Every frame before drawing. */
    void sync() {
        if (!this.open) {
            this.current = ViaCompat.targetVersion();
        }
    }

    static String name(TargetVersion version) {
        if (version.isAutoDetect()) {
            return JelloText.t("screens.multiplayer.version.auto", "Auto-detect");
        }
        return version.isNative() ? JelloText.t("screens.multiplayer.version.thisGame", "{0} · this game", version.name()) : version.name();
    }

    /** The list's rows: Auto-detect first, then the releases newest first. */
    static List<TargetVersion> rows(List<TargetVersion> available, TargetVersion current) {
        List<TargetVersion> out = new ArrayList<>(PortalLayout.sliderVersions(available, current));
        Collections.reverse(out);
        // Auto-detect sorts right after native; reversed it is second. It goes first, as in ViaFabricPlus' own screen.
        for (int i = 0; i < out.size(); i++) {
            if (out.get(i).isAutoDetect()) {
                out.addFirst(out.remove(i));
                break;
            }
        }
        return List.copyOf(out);
    }

    /** The first row to show so that {@code index} is in view, as low in the list as it can sit (opening on it). */
    static int firstRowFor(int index, int count, int visible) {
        int shown = Math.min(visible, count);
        return Math.max(0, Math.min(count - shown, index - shown / 2));
    }

    // -------------------------------------------------------------------------------------------------------------
    // Drawing

    void draw(int mouseX, int mouseY) {
        float radius = GuiUx.radius("field");
        boolean over = this.overBox(mouseX, mouseY);
        if (GuiUx.six()) {
            GuiUx.round(this.boxX, this.boxY, this.boxW, BOX_H, radius, GuiUx.palette().field());
        } else if (this.open || over) {
            GuiUx.rect(this.boxX, this.boxY, this.boxX + this.boxW, this.boxY + BOX_H, ClientColors.LIGHT_GREYISH_BLUE.getColor());
        }
        if (this.showLabel) {
            String label = LABEL;
            GuiUx.text(Fonts.BODY, this.boxX - LABEL_GAP - GuiUx.width(Fonts.BODY, label), this.textY(), label, GREY);
        }
        String text = GuiUx.fit(Fonts.BODY, name(this.current), this.boxW - 10 - BOX_H / 2.0F - 8);
        GuiUx.text(Fonts.BODY, this.boxX + 10, this.textY(), text, TEXT);
        // The sort dropdown's ">" glyph, turned down while open.
        float turn = this.open ? 90.0F : 0.0F;
        GuiUx.chevron(this.boxX + this.boxW - BOX_H / 2.0F, this.boxY + BOX_H / 2.0F + 1, 3.6F, 4.1F, 1.0F, turn,
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), over || this.open ? 0.6F : 0.3F));
    }

    private float textY() {
        return this.boxY + (BOX_H - Fonts.BODY.getHeight()) / 2.0F + 1;
    }

    /** The open list, on top of the screen (before its dialogs). */
    void drawList(int mouseX, int mouseY) {
        if (!this.open || this.rows.isEmpty()) {
            return;
        }
        int x = this.listX();
        int y = this.listY();
        int w = this.listW();
        int shown = Math.min(VISIBLE_ROWS, this.rows.size());
        int h = shown * ROW + LIST_PAD * 2;
        float radius = GuiUx.six() ? GuiUx.radius("menu") : 8.0F;
        if (GuiUx.six()) {
            GuiUx.shadow(x, y, w, h, radius, "popover", 1.0F);
            GuiUx.round(x, y, w, h, radius, GuiUx.palette().surface());
        } else {
            GuiUx.shadow(x, y, w, h, 20.0F, 0.2F);
            UxRender.round(x, y, w, h, radius, ClientColors.LIGHT_GREYISH_BLUE.getColor());
        }

        int hovered = this.rowAt(mouseX, mouseY);
        for (int i = 0; i < shown; i++) {
            int index = this.first + i;
            TargetVersion version = this.rows.get(index);
            int ry = y + LIST_PAD + i * ROW;
            boolean selected = version.equals(this.current);
            if (selected) {
                UxRender.round(x + LIST_PAD, ry, w - LIST_PAD * 2, ROW, 6, SELECTED);
            } else if (index == hovered) {
                UxRender.round(x + LIST_PAD, ry, w - LIST_PAD * 2, ROW, 6, HOVER);
            }
            int color = selected ? GuiUx.accent() : INK;
            String text = GuiUx.fit(Fonts.BODY, name(version), w - 16 - 34);
            GuiUx.text(Fonts.BODY, x + 16, ry + (ROW - Fonts.BODY.getHeight()) / 2.0F + 1, text, color);
            if (selected) {
                UxIcons.CHECK.draw(x + w - 26, ry + ROW / 2.0F, 14, color);
            }
        }

        if (this.rows.size() > shown) {
            // A thin bar: where the shown rows sit in the whole list.
            float track = h - 16;
            float bar = Math.max(24, track * shown / this.rows.size());
            float at = (track - bar) * this.first / (this.rows.size() - shown);
            UxRender.round(x + w - 6, y + 8 + at, 3, bar, 1.5F, SCROLLBAR);
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Input

    private boolean overBox(int x, int y) {
        return x >= this.boxX && x <= this.boxX + this.boxW && y >= this.boxY && y <= this.boxY + BOX_H;
    }

    private int listX() {
        return this.boxX + this.boxW - this.listW();
    }

    private int listY() {
        return this.boxY + BOX_H + 6;
    }

    private int listW() {
        return this.boxW + 20;
    }

    private boolean overList(int x, int y) {
        int shown = Math.min(VISIBLE_ROWS, this.rows.size());
        return x >= this.listX() && x <= this.listX() + this.listW() && y >= this.listY()
                && y <= this.listY() + shown * ROW + LIST_PAD * 2;
    }

    private int rowAt(int x, int y) {
        if (!this.overList(x, y)) {
            return -1;
        }
        int row = (y - this.listY() - LIST_PAD) / ROW;
        int shown = Math.min(VISIBLE_ROWS, this.rows.size());
        return row >= 0 && row < shown ? this.first + row : -1;
    }

    /** A left click; true when the picker took it (a click outside the open list closes it and goes no further). */
    boolean click(int x, int y) {
        if (this.open) {
            int row = this.rowAt(x, y);
            if (row >= 0) {
                this.pick(this.rows.get(row));
                this.open = false;
                return true;
            }
            this.open = false;
            return true;
        }
        if (this.overBox(x, y)) {
            this.current = ViaCompat.targetVersion();
            this.rows = rows(ViaCompat.availableVersions(), this.current);
            int index = Math.max(0, this.rows.indexOf(this.current));
            this.first = firstRowFor(index, this.rows.size(), VISIBLE_ROWS);
            this.open = true;
            return true;
        }
        return false;
    }

    /** The wheel over the open list; true when it scrolled the list. */
    boolean scroll(float amount, int mouseX, int mouseY) {
        if (!this.open || !this.overList(mouseX, mouseY)) {
            return false;
        }
        int max = Math.max(0, this.rows.size() - VISIBLE_ROWS);
        this.first = Math.max(0, Math.min(max, this.first - (int) Math.signum(amount) * Math.max(1, Math.round(Math.abs(amount)))));
        return true;
    }

    private void pick(TargetVersion version) {
        if (version.equals(this.current)) {
            return;
        }
        if (ViaCompat.setTargetVersion(version)) {
            this.current = version;
        } else {
            this.notice.accept(JelloText.t("screens.multiplayer.version.didntTake", "{0} didn't take {1}", ViaCompat.modName(), name(version)));
        }
    }

    /** What the selected server joins with, for the side panel: the pin, auto-detect, or the global choice. */
    static String joinsWith(TargetVersion current, @Nullable TargetVersion pin) {
        if (pin != null) {
            return pin.name();
        }
        return current.isAutoDetect() ? JelloText.t("screens.multiplayer.version.found", "found when you join") : current.name();
    }
}
