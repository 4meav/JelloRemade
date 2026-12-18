package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.anim.Ui6Anim;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets;
import org.jspecify.annotations.Nullable;

/**
 * The Network screens' look, read from the UI 6 tokens while drawing, so a style switch restyles them on the next frame:
 * colours, fonts, text sizes, corner radii, shadows and glass come from {@link Ui6Theme} and {@link Ui6Tokens}. Positions
 * and box sizes are the boards' pixels, drawn at {@link #BOARD} like the kit's own widgets. Controls are the kit's
 * ({@code ui6.widgets}); here is only what it has no piece for. Shades the tokens have no name for are mixed from them
 * here and nowhere else.
 */
public final class NetStyle {
    /** Logical units per board pixel: the boards are 1280 x 720, the logical screen 1920 x 1080. */
    public static final float BOARD = 1.5F;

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

    public static int divider() {
        return mix(Ui6Theme.card(), Ui6Theme.ink(), 0.09F);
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
        return Ui6Tokens.glass(dialog ? "scrim" : "sheet");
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
        return Ui6Tokens.radius("toast");
    }

    /** A button or field of height {@code h}. */
    public static float buttonRadius(float h) {
        return Math.min(h / 2.0F, Ui6Tokens.radius("button"));
    }

    /** A chip or name tag of height {@code h}. */
    public static float chipRadius(float h) {
        return Math.min(h / 2.0F, Ui6Tokens.radius("chip"));
    }

    public static float avatarRadius(float size) {
        return size * Ui6Tokens.size("avatarRounding");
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

    /** As drawn on this canvas: over the game its density is not the UI scale's. */
    public static float width(Ui6Canvas c, Ui6Font font, String text, float board) {
        return c.textWidth(font, text, size(board));
    }

    /** The density over the game: boards at the size of the old HUD around them, which is window pixels at any GUI scale. */
    public static float hudDensity() {
        return BOARD / Ui6Hud.windowPxPerUnit();
    }

    /**
     * A frame's canvas and springs, and for a screen the kit's context. {@code kit} is null for things that cannot be
     * clicked (the name tags).
     */
    public record Ui(Ui6Canvas c, @Nullable Ui6Context kit, Ui6Anim anim) {
        private static final Ui6Input.State IDLE =
                new Ui6Input.State(false, false, false, false, false, false, false, false, false);

        /** A hit area for what the kit has no widget for: a row, a text link. */
        public Ui6Input.State widget(Object id, float x, float y, float w, float h) {
            return this.kit == null ? IDLE : this.kit.input.widget(id, x, y, w, h, true);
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
        return c.text(font, text, x, centreY - c.lineHeight(font, scaled) / 2.0F, scaled, color, align);
    }

    public static float line(Ui6Canvas c, Ui6Font font, String text, float x, float centreY, float size, int color) {
        return line(c, font, text, x, centreY, size, color, Ui6Canvas.Align.LEFT);
    }

    /** A kit button with one of the boards' icons on it; true when it was clicked. */
    public static boolean iconButton(Ui6Context kit, Object id, float x, float y, float size, NetIcons icon, float iconSize,
                                     Ui6Widgets.ButtonKind kind, int color) {
        boolean clicked = Ui6Widgets.button(kit, id, null, "", x, y, size, size, kind);
        icon.draw(kit.canvas(), x + (size - iconSize) / 2.0F, y + (size - iconSize) / 2.0F, iconSize, color);
        return clicked;
    }

    /** The Jello "J" badge: a rounded accent square with the J. */
    public static void badge(Ui6Canvas c, float x, float y, float size) {
        c.roundRect(x, y, size, size, avatarRadius(size) * 1.3F, accent());
        NetIcons.J.draw(c, x, y, size, onDark());
    }

    /** The Orbit tile: a rounded accent square with the planet in white. It stands for Orbit wherever the J tile did. */
    public static void orbitTile(Ui6Canvas c, float x, float y, float size) {
        c.roundRect(x, y, size, size, avatarRadius(size) * 1.3F, accent());
        float inset = size * 0.12F;
        NetIcons.ORBIT.draw(c, x + inset, y + inset, size - inset * 2.0F, onDark());
    }

    /** The "Jello user" chip, 20 high; returns its width. */
    public static float userChip(Ui6Canvas c, float x, float y, int fill, int textColor) {
        String label = JelloText.t("orbit.userChip", "Jello user");
        float width = 4.0F + 12.0F + 5.0F + width(c, medium(), label, 12.0F) + 8.0F;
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
}
