package com.mentalfrostbyte.jello.hud;

import com.mentalfrostbyte.jello.hud.SigmaHudElement.Anchor;

/**
 * The user's placement of one HUD element, saved in {@code sigma5/hud.json}. M6-internal (not part of C8).
 * <p>
 * Offsets are measured inward from the anchor point in Sigma units, so an element anchored {@code TOP_RIGHT} with
 * offset (10, 10) keeps its top-right corner 10 units from the window's top-right corner across resizes. For the
 * centre column/row the offset shifts right/down from centred.
 *
 * @param anchor  screen point the offsets are measured from
 * @param offsetX inward horizontal distance from the anchor
 * @param offsetY inward vertical distance from the anchor
 * @param layer   draw order, higher on top
 * @param shown   false when the user hid the element in the editor
 */
public record HudLayout(Anchor anchor, int offsetX, int offsetY, int layer, boolean shown) {
    /** Inward margin for elements placed at their default anchor (until C8 has defaultOffsetX/Y, CR-M6-1). */
    public static final int DEFAULT_MARGIN = 10;

    public static HudLayout defaultsOf(SigmaHudElement element) {
        return new HudLayout(element.defaultAnchor(), DEFAULT_MARGIN, DEFAULT_MARGIN, 0, true);
    }

    /** 0 = left, 1 = centre, 2 = right ({@code Anchor} is declared row by row). */
    public static int column(Anchor anchor) {
        return anchor.ordinal() % 3;
    }

    /** 0 = top, 1 = middle, 2 = bottom. */
    public static int row(Anchor anchor) {
        return anchor.ordinal() / 3;
    }

    public int resolveX(int screenWidth, int elementWidth) {
        return switch (column(this.anchor)) {
            case 0 -> this.offsetX;
            case 1 -> (screenWidth - elementWidth) / 2 + this.offsetX;
            default -> screenWidth - elementWidth - this.offsetX;
        };
    }

    public int resolveY(int screenHeight, int elementHeight) {
        return switch (row(this.anchor)) {
            case 0 -> this.offsetY;
            case 1 -> (screenHeight - elementHeight) / 2 + this.offsetY;
            default -> screenHeight - elementHeight - this.offsetY;
        };
    }

    /** The anchor whose third of the window contains (x, y). */
    public static Anchor nearestAnchor(int x, int y, int screenWidth, int screenHeight) {
        int column = Math.min(2, Math.max(0, x * 3 / Math.max(1, screenWidth)));
        int row = Math.min(2, Math.max(0, y * 3 / Math.max(1, screenHeight)));
        return Anchor.values()[row * 3 + column];
    }

    /** The layout that puts an element of this size with its top-left at (x, y), anchored to the nearest third. */
    public static HudLayout placedAt(int x, int y, int width, int height, int screenWidth, int screenHeight, int layer, boolean shown) {
        Anchor anchor = nearestAnchor(x + width / 2, y + height / 2, screenWidth, screenHeight);
        int offsetX = switch (column(anchor)) {
            case 0 -> x;
            case 1 -> x - (screenWidth - width) / 2;
            default -> screenWidth - width - x;
        };
        int offsetY = switch (row(anchor)) {
            case 0 -> y;
            case 1 -> y - (screenHeight - height) / 2;
            default -> screenHeight - height - y;
        };
        return new HudLayout(anchor, offsetX, offsetY, layer, shown);
    }
}
