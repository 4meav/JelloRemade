package com.mentalfrostbyte.jello.hud;

/**
 * The user's placement of one HUD element, saved in {@code sigma5/hud.json}. M6-internal (not part of C8).
 *
 * @param anchor  screen point the offsets are measured from
 * @param offsetX inward horizontal distance from the anchor, Sigma units
 * @param offsetY inward vertical distance from the anchor, Sigma units
 * @param layer   draw order, higher on top
 * @param shown   false when the user hid the element in the editor
 */
public record HudLayout(HudAnchor anchor, int offsetX, int offsetY, int layer, boolean shown) {
    public static HudLayout defaultsOf(SigmaHudElement element) {
        return new HudLayout(element.defaultAnchor(), element.defaultOffsetX(), element.defaultOffsetY(), element.defaultLayer(), true);
    }

    public int resolveX(int screenWidth, int elementWidth) {
        return this.anchor.resolveX(screenWidth, elementWidth, this.offsetX);
    }

    public int resolveY(int screenHeight, int elementHeight) {
        return this.anchor.resolveY(screenHeight, elementHeight, this.offsetY);
    }

    /** The layout that puts an element of this size with its top-left at (x, y), anchored to the nearest third. */
    public static HudLayout placedAt(int x, int y, int width, int height, int screenWidth, int screenHeight, int layer, boolean shown) {
        HudAnchor anchor = HudAnchor.nearest(x + width / 2, y + height / 2, screenWidth, screenHeight);
        int offsetX = switch (anchor.column) {
            case 0 -> x;
            case 1 -> x - (screenWidth - width) / 2;
            default -> screenWidth - width - x;
        };
        int offsetY = switch (anchor.row) {
            case 0 -> y;
            case 1 -> y - (screenHeight - height) / 2;
            default -> screenHeight - height - y;
        };
        return new HudLayout(anchor, offsetX, offsetY, layer, shown);
    }
}
