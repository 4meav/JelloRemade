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
 * @param scale   the user's size in the HUD editor, {@link #MIN_SCALE} to {@link #MAX_SCALE}; 1 until resized. The
 *                element draws scaled about its anchor: offsets and the anchor maths use the scaled size.
 */
public record HudLayout(Anchor anchor, int offsetX, int offsetY, int layer, boolean shown, float scale) {
    public static final float MIN_SCALE = 0.5F;
    public static final float MAX_SCALE = 2.0F;

    public HudLayout {
        scale = clampScale(scale);
    }

    /** A layout at 100 % (every layout before the editor could resize, and hud.json entries without a scale). */
    public HudLayout(Anchor anchor, int offsetX, int offsetY, int layer, boolean shown) {
        this(anchor, offsetX, offsetY, layer, shown, 1.0F);
    }

    public static float clampScale(float scale) {
        if (!(scale > 0.0F) || Float.isInfinite(scale)) {
            return 1.0F;
        }
        return Math.max(MIN_SCALE, Math.min(MAX_SCALE, Math.round(scale * 100.0F) / 100.0F));
    }

    public HudLayout withScale(float scale) {
        return new HudLayout(this.anchor, this.offsetX, this.offsetY, this.layer, this.shown, scale);
    }

    public HudLayout withShown(boolean shown) {
        return new HudLayout(this.anchor, this.offsetX, this.offsetY, this.layer, shown, this.scale);
    }

    public HudLayout withLayer(int layer) {
        return new HudLayout(this.anchor, this.offsetX, this.offsetY, layer, this.shown, this.scale);
    }

    /** A length of the element as drawn on screen. */
    public int scaled(int length) {
        return Math.round(length * this.scale);
    }

    /** Where an element sits until the user moves it: its default anchor, inset, layer and shown state (C8). */
    public static HudLayout defaultsOf(SigmaHudElement element) {
        return new HudLayout(element.defaultAnchor(), element.defaultOffsetX(), element.defaultOffsetY(), element.defaultLayer(), element.defaultShown());
    }

    /** 0 = left, 1 = centre, 2 = right ({@code Anchor} is declared row by row). */
    public static int column(Anchor anchor) {
        return anchor.ordinal() % 3;
    }

    /** 0 = top, 1 = middle, 2 = bottom. */
    public static int row(Anchor anchor) {
        return anchor.ordinal() / 3;
    }

    /**
     * Left edge on screen of an element {@code elementWidth} wide (unscaled), drawn at this layout's scale and kept
     * inside the window: a layout made in a larger window, or a resize, never leaves an element hanging off screen.
     */
    public int resolveX(int screenWidth, int elementWidth) {
        int width = this.scaled(elementWidth);
        int x = switch (column(this.anchor)) {
            case 0 -> this.offsetX;
            case 1 -> (screenWidth - width) / 2 + this.offsetX;
            default -> screenWidth - width - this.offsetX;
        };
        return Math.max(0, Math.min(screenWidth - width, x));
    }

    /** Top edge on screen; see {@link #resolveX}. */
    public int resolveY(int screenHeight, int elementHeight) {
        int height = this.scaled(elementHeight);
        int y = switch (row(this.anchor)) {
            case 0 -> this.offsetY;
            case 1 -> (screenHeight - height) / 2 + this.offsetY;
            default -> screenHeight - height - this.offsetY;
        };
        return Math.max(0, Math.min(screenHeight - height, y));
    }

    /** The anchor whose third of the window contains (x, y). */
    public static Anchor nearestAnchor(int x, int y, int screenWidth, int screenHeight) {
        int column = Math.min(2, Math.max(0, x * 3 / Math.max(1, screenWidth)));
        int row = Math.min(2, Math.max(0, y * 3 / Math.max(1, screenHeight)));
        return Anchor.values()[row * 3 + column];
    }

    /** The layout that puts an element of this size with its top-left at (x, y), anchored to the nearest third. */
    public static HudLayout placedAt(int x, int y, int width, int height, int screenWidth, int screenHeight, int layer, boolean shown) {
        return placedAt(x, y, width, height, screenWidth, screenHeight, layer, shown, 1.0F);
    }

    /** As above for an element drawn at {@code scale}; {@code width} and {@code height} are its size on screen. */
    public static HudLayout placedAt(int x, int y, int width, int height, int screenWidth, int screenHeight, int layer, boolean shown, float scale) {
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
        return new HudLayout(anchor, offsetX, offsetY, layer, shown, scale);
    }
}
