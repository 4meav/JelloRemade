package com.mentalfrostbyte.jello.ui6.widgets;

/**
 * The colours widgets draw with, so one widget set serves the white "paper" screens, the dark editor and the glass cards
 * over the world. The accent is not here: it is live, from {@code Ui6Theme}.
 *
 * @param surface  a card, a menu, a dialog
 * @param panel    a side column or a quiet block on a surface
 * @param field    text fields, number boxes, tonal buttons
 * @param hover    laid over whatever is under the pointer
 * @param selected the fill of a selected row
 * @param track    the empty part of a toggle, slider, segmented control or progress bar
 * @param raised   the chosen segment of a segmented control
 */
public record Ui6Palette(int surface, int panel, int field, int ink, int muted, int faint, int divider, int hover,
                         int selected, int track, int raised, int danger, boolean isDark) {
    /** White cards with dark ink. */
    public static Ui6Palette light() {
        return new Ui6Palette(0xFFFFFFFF, 0xFFF5F6F8, 0xFFEEF0F3, 0xFF1B1E23, 0xFF69707C, 0xFF9AA1AC, 0x14000000,
                0x0A000000, 0xFFE4F0FD, 0xFFE3E6EA, 0xFFFFFFFF, 0xFFE0524A, false);
    }

    /** The dark editor (Jello Studio). */
    public static Ui6Palette dark() {
        return new Ui6Palette(0xFF1A1E25, 0xFF14171D, 0xFF252A33, 0xFFF1F3F6, 0xFFA6AEBB, 0xFF6E7684, 0x1AFFFFFF,
                0x12FFFFFF, 0xFF24405F, 0xFF343A46, 0xFF3A4250, 0xFFFF6B63, true);
    }

    /** On dark glass over the world (HUD cards, toasts). */
    public static Ui6Palette glass() {
        return new Ui6Palette(0xE6151A22, 0x1FFFFFFF, 0x24FFFFFF, 0xFFFFFFFF, 0xBFFFFFFF, 0x80FFFFFF, 0x24FFFFFF,
                0x1AFFFFFF, 0x33FFFFFF, 0x38FFFFFF, 0x40FFFFFF, 0xFFFF7B73, true);
    }
}
