package com.mentalfrostbyte.jello.ui6.widgets;

import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import org.jspecify.annotations.Nullable;

/**
 * The colours widgets draw with, so one widget set serves the white "paper" screens, the dark editor and the glass cards
 * over the world. The three palettes are the active style's {@code palette.light|dark|glass} tokens; the accent is not
 * here: it is live, from {@code Ui6Theme}.
 *
 * @param surface  a card, a menu, a dialog
 * @param panel    a side column or a quiet block on a surface
 * @param field    text fields, number boxes, tonal buttons
 * @param hover    laid over whatever is under the pointer
 * @param selected the fill of a selected row
 * @param track    the empty part of a toggle, slider, segmented control or progress bar
 * @param raised   the chosen segment of a segmented control
 * @param set      the token palette this came from, or null for one built by hand
 */
public record Ui6Palette(int surface, int panel, int field, int ink, int muted, int faint, int divider, int hover,
                         int selected, int track, int raised, int danger, boolean isDark, @Nullable String set) {
    /** Light cards with dark ink. */
    public static Ui6Palette light() {
        return token("light", false);
    }

    /** The dark editor (Jello Studio). */
    public static Ui6Palette dark() {
        return token("dark", true);
    }

    /** On dark glass over the world (HUD cards, toasts). */
    public static Ui6Palette glass() {
        return token("glass", true);
    }

    /** The same palette in the style that is active now. */
    public Ui6Palette current() {
        return this.set == null ? this : token(this.set, this.isDark);
    }

    private static Ui6Palette token(String name, boolean dark) {
        return Ui6Tokens.derived("palette." + name, () -> {
            String p = "palette." + name + ".";
            return new Ui6Palette(color(p, "surface"), color(p, "panel"), color(p, "field"), color(p, "ink"), color(p, "muted"),
                    color(p, "faint"), color(p, "divider"), color(p, "hover"), color(p, "selected"), color(p, "track"),
                    color(p, "raised"), color(p, "danger"), dark, name);
        });
    }

    private static int color(String prefix, String name) {
        return Ui6Tokens.color(prefix + name, 0xFFFF00FF);
    }
}
