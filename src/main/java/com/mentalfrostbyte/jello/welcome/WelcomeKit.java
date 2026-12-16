package com.mentalfrostbyte.jello.welcome;

import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Controls;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Icon;
import com.mojang.blaze3d.platform.cursor.CursorTypes;

import java.util.List;

/**
 * The tour's parts: its colours, radii and fonts (the {@code welcome} group of the style's tokens), and the rows,
 * buttons, keycaps and text of its board.
 */
final class WelcomeKit {
    static final float BUTTON_HEIGHT = 46.0F;

    enum Button {
        PRIMARY, OUTLINE, TEXT
    }

    private static final ShadowStyle TILE_SHADOW = new ShadowStyle(0.0F, 1.0F, 3.0F, 0.0F, 0x14000000);

    private WelcomeKit() {
    }

    static int color(String name) {
        return Ui6Tokens.color("welcome." + name, 0xFFFF00FF);
    }

    static float radius(String name) {
        return Ui6Tokens.number("welcome." + name + "Radius", 0.0F);
    }

    static Ui6Font title() {
        return Ui6Font.get(Ui6Tokens.string("welcome.titleFont", "bodyMedium"));
    }

    static Ui6Font body() {
        return Ui6Font.get(Ui6Tokens.string("welcome.bodyFont", "uiRegular"));
    }

    static Ui6Font light() {
        return Ui6Font.get("body");
    }

    // ------------------------------------------------------------------------------------------------ text

    /** One line, centred in a line box {@code lineHeight} high whose top is {@code y}. */
    static void text(Ui6Context ui, Ui6Font font, String text, float x, float y, float lineHeight, float size, int color) {
        ui.textMiddle(font, text, x, y + lineHeight * 0.5F, size, color);
    }

    /** Wrapped text at a fixed line height. Returns the height used. */
    static float lines(Ui6Context ui, Ui6Font font, String text, float x, float y, float w, float size, float lineHeight,
                       int color, int maxLines) {
        List<String> wrapped = ui.canvas().wrap(font, text, size, w, maxLines);
        for (int i = 0; i < wrapped.size(); i++) {
            text(ui, font, wrapped.get(i), x, y + i * lineHeight, lineHeight, size, color);
        }

        return wrapped.size() * lineHeight;
    }

    /** Letter-spaced capitals, as over the step titles. */
    static void spaced(Ui6Context ui, Ui6Font font, String text, float x, float centerY, float size, int color) {
        float at = x;
        for (int i = 0; i < text.length(); i++) {
            String letter = text.substring(i, i + 1);
            ui.textMiddle(font, letter, at, centerY, size, color);
            at += ui.textWidth(font, letter, size) + 1.2F;
        }
    }

    // ------------------------------------------------------------------------------------------------ surfaces

    static void card(Ui6Context ui, float x, float y, float w, float h) {
        ui.canvas().roundRect(x, y, w, h, radius("row"), color("card"));
    }

    /** The white square an icon sits on. */
    static void tile(Ui6Context ui, float x, float y, float size) {
        Ui6Canvas c = ui.canvas();
        c.shadow(x, y, size, size, radius("tile"), TILE_SHADOW);
        c.roundRect(x, y, size, size, radius("tile"), color("tile"));
    }

    static void tile(Ui6Context ui, float x, float y, float size, Ui6Icon icon) {
        tile(ui, x, y, size);
        icon.draw(ui.canvas(), x + size * 0.5F, y + size * 0.5F, size * 0.52F, color("accent"));
    }

    /** A white note box with an icon; {@code bottom} is its lower edge. Returns its height. */
    static float note(Ui6Context ui, Ui6Icon icon, String text, float x, float bottom, float w) {
        Ui6Font font = body();
        List<String> wrapped = ui.canvas().wrap(font, text, 14.0F, w - 62.0F, 5);
        float h = 28.0F + wrapped.size() * 19.6F;
        float y = bottom - h;
        ui.canvas().roundRect(x, y, w, h, radius("row"), color("note"));
        icon.draw(ui.canvas(), x + 25.0F, y + 24.0F, 17.0F, color("accent"));
        for (int i = 0; i < wrapped.size(); i++) {
            text(ui, font, wrapped.get(i), x + 46.0F, y + 14.0F + i * 19.6F, 19.6F, 14.0F, color("muted"));
        }

        return h;
    }

    // ------------------------------------------------------------------------------------------------ buttons

    static float buttonWidth(Ui6Context ui, String label, Button kind, float minimum, boolean arrow) {
        float w = ui.textWidth(kind == Button.TEXT ? body() : title(), label, 16.0F) + 48.0F + (arrow ? 24.0F : 0.0F);
        return Math.max(minimum, (float) Math.ceil(w));
    }

    /** A 46 high button of the board's footer. Returns true when it was pressed. */
    static boolean button(Ui6Context ui, Object id, String label, float x, float y, float w, Button kind, boolean arrow) {
        float h = BUTTON_HEIGHT;
        Ui6Input.State state = ui.input.widget(id, x, y, w, h, true);
        if (state.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        Ui6Canvas c = ui.canvas();
        float r = radius("button");
        int ink;
        switch (kind) {
            case PRIMARY -> {
                int fill = color("accent");
                if (state.pressed()) {
                    fill = Ui6Color.darken(fill, 0.12F);
                } else if (state.hovered()) {
                    fill = Ui6Color.lighten(fill, 0.08F);
                }

                c.shadow(x, y, w, h, r, new ShadowStyle(0.0F, 4.0F, 14.0F, 0.0F, color("buttonShadow")));
                c.roundRect(x, y, w, h, r, fill);
                ink = 0xFFFFFFFF;
            }
            case OUTLINE -> {
                c.roundRect(x, y, w, h, r, state.hovered() ? 0xFFF4F5F7 : 0xFFFFFFFF, 1.0F, color("outline"));
                ink = color("ink");
            }
            default -> {
                if (state.hovered()) {
                    c.roundRect(x, y, w, h, r, 0x0D000000);
                }

                ink = color("muted");
            }
        }

        focusRing(ui, state, x, y, w, h, r);

        Ui6Font font = kind == Button.TEXT ? body() : title();
        float textWidth = ui.textWidth(font, label, 16.0F);
        float left = x + (w - textWidth - (arrow ? 24.0F : 0.0F)) * 0.5F;
        ui.textMiddle(font, label, left, y + h * 0.5F, 16.0F, ink);
        if (arrow) {
            Ui6Icon.ARROW_RIGHT.draw(c, left + textWidth + 16.0F, y + h * 0.5F, 16.0F, ink);
        }

        return state.clicked();
    }

    /** An accent text link whose right or left edge is at {@code x}. */
    static boolean link(Ui6Context ui, Object id, String label, float x, float centerY, float size, boolean rightAligned) {
        Ui6Font font = title();
        float w = ui.textWidth(font, label, size);
        float left = rightAligned ? x - w : x;
        Ui6Input.State state = ui.input.widget(id, left - 6.0F, centerY - 14.0F, w + 12.0F, 28.0F, true);
        if (state.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
            ui.canvas().rect(left, centerY + size * 0.6F, w, 1.0F, color("accent"));
        }

        focusRing(ui, state, left - 6.0F, centerY - 14.0F, w + 12.0F, 28.0F, 6.0F);
        ui.textMiddle(font, label, left, centerY, size, color("accent"));
        return state.clicked();
    }

    static void focusRing(Ui6Context ui, Ui6Input.State state, float x, float y, float w, float h, float r) {
        if (state.focusVisible()) {
            ui.canvas().roundRect(x - 3.0F, y - 3.0F, w + 6.0F, h + 6.0F, r > 0.0F ? r + 3.0F : 0.0F, 0, 2.0F,
                    color("accent"));
        }
    }

    // ------------------------------------------------------------------------------------------------ controls

    /** The engine's switch at the board's size, its right edge at {@code right}. Returns the new value. */
    static boolean toggle(Ui6Context ui, Object id, boolean on, float right, float centerY) {
        float w = Ui6Controls.toggleWidth();
        float h = Ui6Controls.toggleHeight();
        Ui6Canvas c = ui.canvas();
        c.push();
        c.scaleAbout(1.18F, right, centerY);
        boolean value = Ui6Controls.toggle(ui, id, on, right - w, centerY - h * 0.5F);
        c.pop();
        return value;
    }

    /** A key as printed on a keyboard, its left edge at {@code x}. Returns its width. */
    static float keycap(Ui6Context ui, String label, float x, float centerY, float size) {
        float w = keycapWidth(ui, label, size);
        float h = 34.0F;
        float y = centerY - h * 0.5F;
        float r = radius("key");
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, w, h, r, 0x33000000);
        c.roundRect(x + 1.0F, y + 1.0F, w - 2.0F, h - 4.0F, Math.max(0.0F, r - 1.0F), 0xFFFFFFFF);
        boolean backtick = "`".equals(label);
        float text = backtick ? 30.0F : size;
        ui.textMiddle(title(), label, x + (w - ui.textWidth(title(), label, text)) * 0.5F,
                centerY + (backtick ? 6.0F : -1.0F), text, 0xFF1B1E23);
        return w;
    }

    static float keycapWidth(Ui6Context ui, String label, float size) {
        return Math.max(36.0F, ui.textWidth(title(), label, size) + 20.0F);
    }
}
