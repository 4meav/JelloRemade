package com.mentalfrostbyte.jello.hud;

import com.mentalfrostbyte.compat.gl.SigmaFrame;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The left module column (watermark, TabGUI, KeyStrokes, CPS, Coords...) for registry-drawn elements. Module HUDs
 * stack there through {@code EventRender2DOffset}; a {@link Member} that the user has not moved takes the next free
 * place below them instead of a fixed default, so enabling several boxes never piles them on top of each other.
 * Once moved in the HUD editor, the element keeps the user's place and leaves the column. When the column reaches the
 * bottom of the window it wraps into another column to the right, starting under the watermark.
 */
public final class HudColumn {
    public static final int X = 10;
    public static final int GAP = 10;

    /** Top of a wrapped column: just under the 99-px watermark, beside TabGUI. */
    private static final int WRAP_TOP = 99;
    /** Width of the module column the first column shares (TabGUI, KeyStrokes, CPS are 150 px wide). */
    private static final int MODULE_COLUMN_WIDTH = 150;

    private static final Map<SigmaHudElement, int[]> PLACES = new IdentityHashMap<>();
    /** The lowest edge reserved this frame by a stack line that does not advance the module offset; 0 for none. */
    private static int reserved;

    private HudColumn() {
    }

    /** An element whose default place is the next free slot of the left column. */
    public interface Member extends SigmaHudElement {
        /** False keeps the element's own default place (for classes shared by column and non-column elements). */
        default boolean inColumn() {
            return true;
        }

        @Override
        default Anchor defaultAnchor() {
            return Anchor.TOP_LEFT;
        }

        @Override
        default int defaultOffsetX() {
            return HudColumn.place(this)[0];
        }

        @Override
        default int defaultOffsetY() {
            return HudColumn.place(this)[1];
        }
    }

    /**
     * For a line drawn at the module stack's offset without advancing it (Coords, Server Info): the column's members
     * start below {@code bottom} instead of on top of it. Only their default place moves.
     */
    public static void reserve(int bottom) {
        reserved = Math.max(reserved, bottom);
    }

    static int[] place(SigmaHudElement element) {
        int[] place = PLACES.get(element);
        return place != null ? place : new int[] {X, WRAP_TOP};
    }

    /** Drops a replaced or removed element's place, so the column does not keep its module alive. */
    static void forget(SigmaHudElement element) {
        PLACES.remove(element);
    }

    /** Called by the HUD pass after {@code EventRender2DOffset}, with the column's final offset. */
    static void layout(int startY) {
        int bottom = SigmaFrame.getWindowHeight() - GAP;
        int x = X;
        int y = reserved > 0 ? Math.max(startY, reserved + GAP) : startY;
        reserved = 0;
        int columnWidth = MODULE_COLUMN_WIDTH;
        for (SigmaHudElement element : HudRegistry.all()) {
            if (!(element instanceof Member member) || !member.inColumn() || !element.isVisible()) {
                continue;
            }
            if (HudLayoutStore.getOverride(element.id()) != null) {
                continue; // moved, hidden or re-layered in the editor: it sits at its saved place
            }
            SigmaHudElement.Size raw = element.size();
            float scale = HudLayoutStore.scaleOf(element.id());
            // a resized member keeps its slot, at its size on screen
            SigmaHudElement.Size size = scale == 1.0F ? raw : new SigmaHudElement.Size(Math.round(raw.width() * scale), Math.round(raw.height() * scale));
            if (y + size.height() > bottom && y > WRAP_TOP) {
                x += columnWidth + GAP;
                y = WRAP_TOP;
                columnWidth = 0;
            }
            PLACES.put(element, new int[] {x, y});
            y += size.height() + GAP;
            columnWidth = Math.max(columnWidth, size.width());
        }
    }
}
