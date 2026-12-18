package com.mentalfrostbyte.jello.containersearch;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.preview.GuiItems;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.newdawn.slick.TrueTypeFont;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * ContainerSearch's field: vanilla {@link EditBox} editing (cursor, selection, clipboard) drawn as a small Jello
 * Spotlight field: the light rounded body, the search icon at 30 % deep teal, deep teal text, a "Ctrl+F" hint while
 * empty, and a "..." button at the right end that opens the menu ({@link #drawMenu}). Sizes are GUI units; drawing is
 * in Sigma units (window pixels).
 */
public final class SearchBar extends EditBox {
    public static final int WIDTH = 124;
    public static final int HEIGHT = 14;
    /** The "..." button at the right end. */
    public static final int MENU_BUTTON = 14;
    public static final int MENU_WIDTH = 124;
    public static final int MENU_ROW = 14;
    /** The menu's rows: Find nearby, Clear search. */
    public static final String[] MENU_LABELS = {"Find nearby", "Clear search"};

    private static String menuLabel(int row) {
        return row == 0 ? JelloText.t("containersearch.bar.findNearby", "Find nearby") : JelloText.t("containersearch.bar.clear", "Clear search");
    }

    private static final int LIGHT = ClientColors.LIGHT_GREYISH_BLUE.getColor();
    private static final int TEAL = ClientColors.DEEP_TEAL.getColor();
    /** The soft accent of matches, the caret and the open menu button. */
    public static final int ACCENT = 0x3DA5FF;

    public boolean menuOpen;
    /** Row under the mouse while the menu is open, or -1. */
    public int menuHover = -1;

    public SearchBar(Font font, int x, int y) {
        super(font, x, y, WIDTH, HEIGHT, Component.literal(JelloText.t("containersearch.bar.search", "Search")));
        this.setMaxLength(48);
        this.setBordered(false);
    }

    public boolean overMenuButton(double mouseX, double mouseY) {
        return this.visible && mouseX >= this.getRight() - MENU_BUTTON && mouseX < this.getRight() && mouseY >= this.getY() && mouseY < this.getBottom();
    }

    /** The menu row at the mouse, or -1. The menu hangs under the bar, right-aligned. */
    public int menuRowAt(double mouseX, double mouseY) {
        if (!this.menuOpen) {
            return -1;
        }
        int left = this.getRight() - MENU_WIDTH;
        int top = this.getBottom() + 2;
        if (mouseX < left || mouseX >= left + MENU_WIDTH || mouseY < top) {
            return -1;
        }
        int row = (int) ((mouseY - top) / MENU_ROW);
        return row < MENU_LABELS.length ? row : -1;
    }

    private static TrueTypeFont fontFor(float height) {
        TrueTypeFont[] fonts = {ResourceRegistry.JelloLightFont25, ResourceRegistry.JelloLightFont20, ResourceRegistry.JelloLightFont18,
                ResourceRegistry.JelloLightFont14, ResourceRegistry.JelloLightFont12};
        for (TrueTypeFont font : fonts) {
            if (font.getHeight() <= height * 0.72F) {
                return font;
            }
        }
        return ResourceRegistry.JelloLightFont12;
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
        float s = GuiItems.sigmaPerGui();
        float x = this.getX() * s;
        float y = this.getY() * s;
        float w = this.getWidth() * s;
        float h = this.getHeight() * s;
        TrueTypeFont font = fontFor(h);
        String value = this.getValue();

        SigmaFrame.begin(graphics, false);
        try {
            GuiUx.round(x, y, w, h, h / 2.0F, RenderUtil2.applyAlpha(LIGHT, this.isFocused() ? 0.97F : 0.88F));
            float icon = Math.round(h * 0.55F);
            float iconX = x + h * 0.4F;
            GuiUx.image(iconX, y + (h - icon) / 2.0F, icon, icon, Resources.searchPNG, RenderUtil2.applyAlpha(TEAL, 0.3F));

            float textX = iconX + icon + h * 0.3F;
            float menuX = x + w - MENU_BUTTON * s;
            float textWidth = menuX - textX - 2;
            float textY = y + (h - font.getHeight()) / 2.0F;
            if (value.isEmpty()) {
                if (!this.isFocused()) {
                    GuiUx.text(font, textX, textY, JelloText.t("containersearch.bar.search", "Search"), RenderUtil2.applyAlpha(TEAL, 0.35F));
                    String hint = com.mentalfrostbyte.jello.util.client.Shortcuts.label("F"); // ⌘F on a Mac
                    GuiUx.text(font, menuX - GuiUx.width(font, hint) - 2, textY, hint, RenderUtil2.applyAlpha(TEAL, 0.2F));
                }
            } else {
                // Keep the end (where one types) in view.
                int start = 0;
                while (start < value.length() && GuiUx.width(font, value.substring(start)) > textWidth) {
                    start++;
                }
                GuiUx.text(font, textX, textY, value.substring(start), RenderUtil2.applyAlpha(TEAL, 0.85F));
                if (this.isFocused() && (System.currentTimeMillis() / 500L) % 2L == 0L) {
                    int cursor = Math.max(start, Math.min(this.getCursorPosition(), value.length()));
                    float caretX = textX + GuiUx.width(font, value.substring(start, cursor));
                    GuiUx.rect(caretX, y + h * 0.25F, caretX + Math.max(1.0F, s * 0.5F), y + h * 0.75F, 0xFF000000 | ACCENT);
                }
            }
            if (value.isEmpty() && this.isFocused() && (System.currentTimeMillis() / 500L) % 2L == 0L) {
                GuiUx.rect(textX, y + h * 0.25F, textX + Math.max(1.0F, s * 0.5F), y + h * 0.75F, 0xFF000000 | ACCENT);
            }

            // "..." menu button.
            boolean hot = this.menuOpen || this.overMenuButton(mouseX, mouseY);
            int dotColor = hot ? 0xFF000000 | ACCENT : RenderUtil2.applyAlpha(TEAL, 0.45F);
            float dot = Math.max(2.0F, s * 1.5F);
            float centerX = menuX + MENU_BUTTON * s / 2.0F - h * 0.15F;
            for (int i = -1; i <= 1; i++) {
                float dx = centerX + i * dot * 2.0F - dot / 2.0F;
                GuiUx.round(dx, y + h / 2.0F - dot / 2.0F, dot, dot, dot / 2.0F, dotColor);
            }
        } finally {
            SigmaFrame.end();
        }
    }

    /** The open menu, under the bar. Call after the slots so it sits above them. */
    public void drawMenu(GuiGraphicsExtractor graphics, boolean canFind) {
        if (!this.menuOpen || !this.visible) {
            return;
        }
        float s = GuiItems.sigmaPerGui();
        float x = (this.getRight() - MENU_WIDTH) * s;
        float y = (this.getBottom() + 2) * s;
        float w = MENU_WIDTH * s;
        float row = MENU_ROW * s;
        TrueTypeFont font = fontFor(row);

        SigmaFrame.begin(graphics, false);
        try {
            GuiUx.image(x - 10, y - 6, w + 20, row * MENU_LABELS.length + 20, Resources.shadowPNG, RenderUtil2.applyAlpha(0xFF000000, 0.25F));
            GuiUx.round(x, y, w, row * MENU_LABELS.length, GuiUx.six() ? GuiUx.radius("menu") : 4.0F * s / 2.0F, RenderUtil2.applyAlpha(LIGHT, 0.97F));
            for (int i = 0; i < MENU_LABELS.length; i++) {
                boolean enabled = i != 0 || canFind;
                float rowY = y + i * row;
                if (i == this.menuHover && enabled) {
                    GuiUx.round(x + s, rowY + s, w - 2 * s, row - 2 * s, 3.0F * s / 2.0F, RenderUtil2.applyAlpha(ACCENT, 0.14F));
                }
                String label = i == 0 ? (canFind ? JelloText.t("containersearch.bar.findQuery", "Find “{0}” nearby", this.getValue().trim()) : JelloText.t("containersearch.bar.findType", "Find nearby: type an item")) : menuLabel(i);
                while (label.length() > 4 && GuiUx.width(font, label) > w - 12 * s) {
                    label = label.substring(0, label.length() - 2) + "…";
                    label = label.replace("……", "…");
                }
                GuiUx.text(font, x + 6 * s, rowY + (row - font.getHeight()) / 2.0F, label,
                        RenderUtil2.applyAlpha(TEAL, enabled ? 0.85F : 0.3F));
            }
        } finally {
            SigmaFrame.end();
        }
    }
}
