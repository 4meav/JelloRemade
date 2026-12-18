package com.mentalfrostbyte.jello.preview;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import org.newdawn.slick.TrueTypeFont;

import java.util.List;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * The Jello preview panel. Its look is the old client's ShulkerInfo container panel: the dark "floating" panel
 * (DEEP_TEAL at 94 %), the name in Light 25 at 80 %, items at vanilla size and stack
 * counts in a Light font over the soft {@code shadow.png} blob. New here: the panel and the slot cells take a tint
 * (the shulker's dye colour), slots keep their container positions (9x3) and an optional note sits on the title
 * row ("5m ago").
 * <p>
 * Drawn on UI 6 ({@link GuiUx}), so it follows the style: SF, a rounder card and rounder cells in Jello 6.
 * <p>
 * Everything is in Sigma units (window pixels). Three passes keep the layering right in the 26.x GUI render state:
 * panel and cells (a Sigma frame), items (vanilla), counts (a Sigma frame); see {@link GuiItems}.
 */
public final class PreviewPanel {
    /** Panel padding (old ShulkerInfo {@code var8}). */
    public static final int PAD = 12;
    /** Space between two slot cells. */
    public static final int GAP = 2;
    /** Cell border around the item. */
    public static final int INSET = 2;
    private static final int LIGHT = ClientColors.LIGHT_GREYISH_BLUE.getColor();
    private static final int DARK = ClientColors.DEEP_TEAL.getColor();
    /** TODO(release-remove): panels drawn so far; lets the dev harness check that a preview showed. */
    public static int panelsDrawn;

    public record Size(float width, float height) {
    }

    private PreviewPanel() {
    }

    /** Item size: 16 GUI units, the vanilla slot icon size. */
    public static float itemSize() {
        return Math.round(16.0F * GuiItems.sigmaPerGui());
    }

    public static float cellSize() {
        return itemSize() + INSET * 2;
    }

    public static float gridWidth(int columns) {
        return columns * cellSize() + (columns - 1) * GAP;
    }

    public static float gridHeight(int rows) {
        return rows * cellSize() + (rows - 1) * GAP;
    }

    private static float titleHeight() {
        return ResourceRegistry.JelloLightFont25.getHeight();
    }

    /** Map image size in Sigma units, capped so the panel fits the window. */
    public static float mapSize(PreviewContent content) {
        float size = content.mapSize() * GuiItems.sigmaPerGui();
        float max = SigmaFrame.getWindowHeight() - PAD * 2 - titleHeight() - 8;
        return Math.max(32.0F, Math.min(size, max));
    }

    /** The panel's size in Sigma units. */
    public static Size size(PreviewContent content) {
        float bodyWidth;
        float bodyHeight;
        if (content.isMap()) {
            bodyWidth = bodyHeight = mapSize(content);
        } else {
            bodyWidth = gridWidth(content.columns());
            bodyHeight = gridHeight(content.rows());
        }

        float titleWidth = GuiUx.width(ResourceRegistry.JelloLightFont25, content.title());
        if (content.subtitle() != null) {
            titleWidth += 16 + GuiUx.width(ResourceRegistry.JelloLightFont14, content.subtitle());
        }

        return new Size(Math.max(bodyWidth, Math.min(titleWidth, bodyWidth + 120)) + PAD * 2, bodyHeight + titleHeight() + PAD * 2);
    }

    /**
     * The dark floating panel with title, note and grid (or map) at {@code (x, y)}, for tooltips and the HUD.
     *
     * @param alpha fades the whole panel; items are only drawn above 40 % (vanilla items have no alpha)
     */
    public static void drawPanel(GuiGraphicsExtractor graphics, PreviewContent content, float x, float y, float alpha) {
        panelsDrawn++;
        Size size = size(content);
        int tint = content.tint();
        int panel = tint == PreviewContent.NO_TINT ? DARK : RenderUtil2.shiftTowardsOther(0xFF000000 | tint, DARK, 0.3F);
        float titleWidth = size.width() - PAD * 2;
        SigmaFrame.begin(graphics, false);
        try {
            GuiUx.floatingPanel(Math.round(x), Math.round(y), Math.round(size.width()), Math.round(size.height()),
                    RenderUtil2.applyAlpha(panel, 0.94F * alpha));
            String subtitle = content.subtitle();
            if (subtitle != null) {
                int subtitleWidth = GuiUx.width(ResourceRegistry.JelloLightFont14, subtitle);
                GuiUx.text(ResourceRegistry.JelloLightFont14, x + size.width() - PAD - subtitleWidth, y + PAD + 5, subtitle,
                        RenderUtil2.applyAlpha(LIGHT, 0.5F * alpha));
                titleWidth -= subtitleWidth + 16;
            }

            GuiUx.text(ResourceRegistry.JelloLightFont25, x + PAD, y + PAD - 3,
                    fit(ResourceRegistry.JelloLightFont25, content.title(), (int) titleWidth), RenderUtil2.applyAlpha(LIGHT, 0.8F * alpha));
        } finally {
            SigmaFrame.end();
        }

        float bodyY = y + PAD + titleHeight();
        if (content.isMap()) {
            if (alpha > 0.4F) {
                GuiItems.map(graphics, content.mapId(), content.mapData(), x + PAD, bodyY, mapSize(content));
            }
        } else {
            int cell = tint == PreviewContent.NO_TINT
                    ? RenderUtil2.applyAlpha(LIGHT, 0.07F * alpha)
                    : RenderUtil2.applyAlpha(RenderUtil2.adjustColorTowardsWhite(0xFF000000 | tint, 0.35F), 0.17F * alpha);
            drawGrid(graphics, content.slots(), content.columns(), x + PAD, bodyY, cell, cell, LIGHT, true, alpha, -1);
        }
    }

    /**
     * Slot cells, items and counts of a grid at {@code (x, y)}.
     *
     * @param cellColor    ARGB of a cell
     * @param hoveredColor ARGB of the cell at {@code hovered} (-1 for none)
     * @param countColor   RGB of the stack counts
     * @param countShadow  the soft dark blob behind counts (for light text)
     */
    public static void drawGrid(GuiGraphicsExtractor graphics, List<ItemStack> slots, int columns, float x, float y, int cellColor,
                                int hoveredColor, int countColor, boolean countShadow, float alpha, int hovered) {
        float item = itemSize();
        float cell = cellSize();
        SigmaFrame.begin(graphics, false);
        try {
            for (int i = 0; i < slots.size(); i++) {
                GuiUx.round(cellX(x, i, columns), cellY(y, i, columns), cell, cell, GuiUx.six() ? GuiUx.radius("checkbox") : 3.0F,
                        i == hovered ? hoveredColor : cellColor);
            }
        } finally {
            SigmaFrame.end();
        }

        if (alpha > 0.4F) {
            for (int i = 0; i < slots.size(); i++) {
                GuiItems.item(graphics, slots.get(i), cellX(x, i, columns) + INSET, cellY(y, i, columns) + INSET, item);
            }
        }

        TrueTypeFont font = item >= 28.0F ? ResourceRegistry.JelloLightFont20 : item >= 22.0F ? ResourceRegistry.JelloLightFont18 : ResourceRegistry.JelloLightFont14;
        float fontSize = item >= 28.0F ? 20.0F : item >= 22.0F ? 18.0F : 14.0F;
        SigmaFrame.begin(graphics, false);
        try {
            for (int i = 0; i < slots.size(); i++) {
                ItemStack stack = slots.get(i);
                if (stack.getCount() <= 1) {
                    continue;
                }

                String count = String.valueOf(stack.getCount());
                int width = GuiUx.width(font, count);
                float textX = cellX(x, i, columns) + INSET + item - width + 1.0F;
                float textY = cellY(y, i, columns) + INSET + item - fontSize * 0.9F + 1.0F;
                if (countShadow) {
                    float scale = fontSize / 20.0F;
                    GuiUx.image(textX - 17.0F * scale - width / 4.0F, textY - 6.0F * scale, 40.0F * scale + width, 40.0F * scale,
                            Resources.shadowPNG, RenderUtil2.applyAlpha(LIGHT, 0.7F * alpha));
                }

                GuiUx.text(font, textX, textY, count, RenderUtil2.applyAlpha(countColor, alpha));
            }
        } finally {
            SigmaFrame.end();
        }
    }

    public static float cellX(float gridX, int index, int columns) {
        return gridX + (index % columns) * (cellSize() + GAP);
    }

    public static float cellY(float gridY, int index, int columns) {
        return gridY + (float) (index / columns) * (cellSize() + GAP);
    }

    /** Cuts text to fit {@code maxWidth}, ending in an ellipsis. */
    public static String fit(TrueTypeFont font, String text, int maxWidth) {
        if (GuiUx.width(font, text) <= maxWidth) {
            return text;
        }

        String cut = text;
        while (!cut.isEmpty() && GuiUx.width(font, cut + "...") > maxWidth) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "...";
    }

    /** "now", "4m ago", "2h ago", "3d ago". */
    public static String ago(long atMillis) {
        long seconds = Math.max(0L, (System.currentTimeMillis() - atMillis) / 1000L);
        if (seconds < 60L) {
            return JelloText.t("preview.ago.now", "just now");
        } else if (seconds < 3600L) {
            return JelloText.t("preview.ago.minutes", "{0}m ago", seconds / 60L);
        } else if (seconds < 86400L) {
            return JelloText.t("preview.ago.hours", "{0}h ago", seconds / 3600L);
        }
        return JelloText.t("preview.ago.days", "{0}d ago", seconds / 86400L);
    }
}
