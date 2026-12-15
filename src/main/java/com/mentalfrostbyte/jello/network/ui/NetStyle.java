package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import org.jspecify.annotations.Nullable;

/**
 * The Network screens' look, read from the UI 6 tokens while drawing, so a style switch restyles them on the next frame:
 * colours, fonts, text sizes, corner radii, shadows and glass come from {@link Ui6Theme} and {@link Ui6Tokens}. Positions
 * and box sizes are the boards' pixels, as logical units. Shades the tokens have no name for are mixed from them here and
 * nowhere else; a number with a fallback is a token the style files may not have yet.
 */
public final class NetStyle {
    // ------------------------------------------------------------------------------------------------ colours

    public static int text() {
        return Ui6Theme.ink();
    }

    public static int sub() {
        return mix(Ui6Theme.card(), Ui6Theme.ink(), 0.64F);
    }

    public static int bodyText() {
        return mix(Ui6Theme.card(), Ui6Theme.ink(), 0.77F);
    }

    /** A card's surface, and the lightest fill there is. */
    public static int white() {
        return Ui6Theme.card();
    }

    /** Text and marks on dark glass or on the accent, at {@code alpha}. */
    public static int onDark(float alpha) {
        return Ui6Color.withAlpha(Ui6Tokens.color("color.onDark", 0xFFFFFFFF), alpha);
    }

    public static int onDark() {
        return onDark(1.0F);
    }

    public static int accent() {
        return Ui6Theme.accent();
    }

    /** The fill of a primary button. */
    public static int primary() {
        return Ui6Theme.accentPressed();
    }

    /** Accent-coloured text and icons on a light surface. */
    public static int accentInk() {
        return Ui6Color.darken(accent(), 0.25F);
    }

    /** A light accent for marks on dark glass. */
    public static int accentBright(float amount) {
        return Ui6Color.lighten(accent(), amount);
    }

    public static int online() {
        return Ui6Tokens.color("success");
    }

    public static int warning() {
        return Ui6Tokens.color("warning");
    }

    /** A warning colour lightened for dark glass. */
    public static int warningBright(float amount) {
        return Ui6Color.lighten(warning(), amount);
    }

    public static int danger() {
        return Ui6Color.darken(Ui6Tokens.color("danger"), 0.3F);
    }

    public static int dangerWash() {
        return mix(Ui6Theme.card(), Ui6Tokens.color("danger"), 0.1F);
    }

    public static int offlineRing() {
        return mix(Ui6Theme.card(), Ui6Theme.ink(), 0.48F);
    }

    public static int field() {
        return Ui6Theme.panel();
    }

    public static int soft() {
        return mix(Ui6Theme.panel(), Ui6Theme.ink(), 0.04F);
    }

    public static int softHover() {
        return mix(Ui6Theme.panel(), Ui6Theme.ink(), 0.09F);
    }

    public static int outline() {
        return mix(Ui6Theme.card(), Ui6Theme.ink(), 0.22F);
    }

    public static int divider() {
        return mix(Ui6Theme.card(), Ui6Theme.ink(), 0.09F);
    }

    /** A hovered or selected row on a light surface. */
    public static int hoverRow() {
        return mix(Ui6Theme.card(), accent(), 0.13F);
    }

    public static int accentWash() {
        return mix(Ui6Theme.card(), accent(), 0.1F);
    }

    /** The dark glass' own colour, for rings around avatars and dots that sit on it. */
    public static int darkTint(float alpha) {
        return Ui6Color.withAlpha(Ui6Theme.glassDark().tint(), alpha);
    }

    private static int mix(int from, int to, float amount) {
        return Ui6Color.lerp(from, to, amount) | 0xFF000000;
    }

    // ------------------------------------------------------------------------------------------------ glass and depth

    public static GlassStyle darkGlass() {
        return Ui6Theme.glassDark();
    }

    /** The world behind an open screen: {@code glass.sheet}, or {@code glass.scrim} for the darker one behind a dialog. */
    public static GlassStyle backdrop(boolean dialog) {
        String key = dialog ? "glass.scrim." : "glass.sheet.";
        return new GlassStyle(Ui6Tokens.color(key + "tint", 0xFF0B1220),
                Ui6Tokens.number(key + "tintStrength", dialog ? 0.45F : 0.25F),
                Ui6Tokens.number(key + "saturation", 1.2F), 0.0F, 0.0F, null);
    }

    public static ShadowStyle panelShadow() {
        return Ui6Tokens.shadow("glass");
    }

    // ------------------------------------------------------------------------------------------------ corners

    /** A light card or panel. */
    public static float cardRadius() {
        return Ui6Tokens.radius("card");
    }

    /** A dark glass panel or toast. */
    public static float toastRadius() {
        return Ui6Tokens.number("radius.toast", 14.0F);
    }

    /** A button or field of height {@code h}. */
    public static float buttonRadius(float h) {
        return Math.min(h / 2.0F, Ui6Tokens.number("radius.button", 9999.0F));
    }

    /** A chip or name tag of height {@code h}. */
    public static float chipRadius(float h) {
        return Math.min(h / 2.0F, Ui6Tokens.number("radius.chip", 9999.0F));
    }

    /** A list row. */
    public static float rowRadius() {
        return Ui6Tokens.number("radius.row", 8.0F) * 1.5F;
    }

    public static float avatarRadius(float size) {
        return size * Ui6Tokens.number("size.avatarRounding", 0.24F);
    }

    // ------------------------------------------------------------------------------------------------ type

    /**
     * A board's text size in the active style's type ramp. The boards are drawn to the Jello 6 ramp, so there it is the
     * board's own size; another style scales it as it scales that step of the ramp.
     */
    public static float size(float board) {
        String step;
        float drawn;
        if (board <= 10.0F) {
            step = "micro";
            drawn = 10.0F;
        } else if (board < 12.0F) {
            step = "small";
            drawn = 11.0F;
        } else if (board < 13.0F) {
            step = "caption";
            drawn = 12.0F;
        } else if (board < 14.0F) {
            step = "button";
            drawn = 13.0F;
        } else if (board < 20.0F) {
            step = "body";
            drawn = 14.0F;
        } else if (board < 26.0F) {
            step = "title";
            drawn = 22.0F;
        } else {
            step = "headline";
            drawn = 28.0F;
        }

        return board * Ui6Tokens.type(step).size() / drawn;
    }

    /** The width of {@code text} as {@link #line} draws it. */
    public static float width(Ui6Font font, String text, float board) {
        return font.width(text, size(board));
    }

    /** Kinds of pill button. */
    public enum Kind {
        PRIMARY, SOFT, OUTLINE, GLASS, PLAIN
    }

    /** A frame's canvas, pointer and springs. {@code in} is null for things that cannot be clicked (the HUD). */
    public record Ui(Ui6Canvas c, @Nullable Ui6Input in, Ui6Anim anim) {
        public Ui6Input.State widget(Object id, float x, float y, float w, float h) {
            return this.in == null ? new Ui6Input.State(false, false, false, false, false)
                    : this.in.widget(id, x, y, w, h, true);
        }

        public float hover(Object id, boolean hovered) {
            return this.anim.value01(id, 0, hovered ? 1.0F : 0.0F, Ui6Tokens.spring("quick"));
        }
    }

    private NetStyle() {
    }

    public static Ui6Font body() {
        return Ui6Font.get("body");
    }

    public static Ui6Font medium() {
        return Ui6Font.get("bodyMedium");
    }

    /** Text whose line box is centred on {@code centreY}. Returns its width. */
    public static float line(Ui6Canvas c, Ui6Font font, String text, float x, float centreY, float size, int color,
                             Ui6Canvas.Align align) {
        float scaled = size(size);
        return c.text(font, text, x, centreY - font.lineHeight(scaled) / 2.0F, scaled, color, align);
    }

    public static float line(Ui6Canvas c, Ui6Font font, String text, float x, float centreY, float size, int color) {
        return line(c, font, text, x, centreY, size, color, Ui6Canvas.Align.LEFT);
    }

    /** A pill button; true when it was clicked this frame. */
    public static boolean pill(Ui ui, Object id, float x, float y, float w, float h, String label, float size,
                               Kind kind, @Nullable NetIcons icon) {
        Ui6Canvas c = ui.c();
        Ui6Input.State state = ui.widget(id, x, y, w, h);
        float hover = ui.hover(id, state.hovered());
        int text = text();
        float radius = buttonRadius(h);
        Ui6Font font = body();
        switch (kind) {
            case PRIMARY -> {
                c.roundRect(x, y, w, h, radius, Ui6Color.lerp(primary(), accent(), hover));
                text = onDark();
                font = medium();
            }
            case SOFT -> c.roundRect(x, y, w, h, radius, Ui6Color.lerp(soft(), softHover(), hover));
            case OUTLINE -> c.roundRect(x, y, w, h, radius, Ui6Color.lerp(white(), field(), hover), 1.0F, outline());
            case GLASS -> {
                c.roundRect(x, y, w, h, radius, Ui6Color.lerp(onDark(0.08F), onDark(0.18F), hover), 1.0F, onDark(0.45F));
                text = onDark();
            }
            case PLAIN -> {
                c.roundRect(x, y, w, h, radius, Ui6Color.mulAlpha(field(), hover));
                text = sub();
            }
        }

        if (state.focusVisible()) {
            c.roundRect(x - 2.0F, y - 2.0F, w + 4.0F, h + 4.0F, radius + 2.0F, 0, 2.0F, accent());
        }

        float textWidth = width(font, label, size);
        float iconSize = icon == null ? 0.0F : size(size) + 1.0F;
        float left = x + (w - textWidth - (icon == null ? 0.0F : iconSize + 7.0F)) / 2.0F;
        if (icon != null) {
            icon.draw(c, left, y + (h - iconSize) / 2.0F, iconSize, text);
            left += iconSize + 7.0F;
        }

        line(c, font, label, left, y + h / 2.0F, size, text);
        return state.clicked();
    }

    /** The width of a pill holding {@code label} with {@code padding} either side. */
    public static float pillWidth(String label, float size, Kind kind, float padding, boolean icon) {
        Ui6Font font = kind == Kind.PRIMARY ? medium() : body();
        return width(font, label, size) + padding * 2.0F + (icon ? size(size) + 8.0F : 0.0F);
    }

    public static boolean roundButton(Ui ui, Object id, float x, float y, float size, NetIcons icon, float iconSize,
                                      int fill, int color) {
        Ui6Input.State state = ui.widget(id, x, y, size, size);
        float hover = ui.hover(id, state.hovered());
        float radius = buttonRadius(size);
        ui.c().roundRect(x, y, size, size, radius, Ui6Color.lerp(fill, Ui6Color.lerp(fill, offlineRing(), 0.25F), hover));
        if (state.focusVisible()) {
            ui.c().roundRect(x - 3.0F, y - 3.0F, size + 6.0F, size + 6.0F, radius + 3.0F, 0, 2.0F, accent());
        }

        icon.draw(ui.c(), x + (size - iconSize) / 2.0F, y + (size - iconSize) / 2.0F, iconSize, color);
        return state.clicked();
    }

    /** The 46 x 28 switch; true when it was clicked (the owner flips the value). */
    public static boolean toggle(Ui ui, Object id, float x, float y, boolean on) {
        Ui6Input.State state = ui.widget(id, x, y, 46.0F, 28.0F);
        float t = ui.anim().value01(id, 1, on ? 1.0F : 0.0F, Ui6Tokens.spring("quick"));
        Ui6Canvas c = ui.c();
        c.roundRect(x, y, 46.0F, 28.0F, 14.0F, Ui6Color.lerp(offlineRing(), Ui6Theme.accentPressed(), t));
        if (state.focusVisible()) {
            c.roundRect(x - 2.0F, y - 2.0F, 50.0F, 32.0F, 16.0F, 0, 2.0F, accent());
        }

        float knob = x + 3.0F + 18.0F * t;
        c.shadow(knob, y + 3.0F, 22.0F, 22.0F, 11.0F, Ui6Tokens.shadow("knob"));
        c.circle(knob + 11.0F, y + 14.0F, 11.0F, Ui6Tokens.color("color.knob", 0xFFFFFFFF));
        return state.clicked();
    }

    /** The Jello "J" badge: a rounded accent square with the J. */
    public static void badge(Ui6Canvas c, float x, float y, float size) {
        c.roundRect(x, y, size, size, size * Ui6Tokens.number("size.avatarRounding", 0.24F) * 1.3F, accent());
        NetIcons.J.draw(c, x, y, size, onDark());
    }

    /** The "Jello user" chip, 20 high; returns its width. */
    public static float userChip(Ui6Canvas c, float x, float y, int fill, int textColor) {
        String label = "Jello user";
        float width = 4.0F + 12.0F + 5.0F + width(medium(), label, 12.0F) + 8.0F;
        c.roundRect(x, y, width, 20.0F, chipRadius(20.0F), fill);
        badge(c, x + 4.0F, y + 4.0F, 12.0F);
        line(c, medium(), label, x + 21.0F, y + 10.0F, 12.0F, textColor);
        return width;
    }

    /** The presence dot: in game (blue), online (green) or offline (a white dot with a grey ring), with a border. */
    public static void statusDot(Ui6Canvas c, float centreX, float centreY, float diameter, NetModels.State state,
                                 int border) {
        c.circle(centreX, centreY, diameter / 2.0F + 2.0F, border);
        switch (state) {
            case IN_GAME -> c.circle(centreX, centreY, diameter / 2.0F, accent());
            case ONLINE -> c.circle(centreX, centreY, diameter / 2.0F, online());
            case OFFLINE -> {
                c.circle(centreX, centreY, diameter / 2.0F, offlineRing());
                c.circle(centreX, centreY, diameter / 2.0F - 2.0F, white());
            }
        }
    }

    /** A key cap on dark glass, 24 high; returns its width. */
    public static float keycap(Ui6Canvas c, float x, float y, String key) {
        float width = Math.max(24.0F, width(medium(), key, 12.0F) + 14.0F);
        c.roundRect(x, y, width, 24.0F, Math.min(12.0F, Ui6Tokens.number("radius.keycap", 7.0F)), onDark(0.18F), 1.0F,
                onDark(0.3F));
        line(c, medium(), key, x + width / 2.0F, y + 12.0F, 12.0F, onDark(), Ui6Canvas.Align.CENTER);
        return width;
    }
}
