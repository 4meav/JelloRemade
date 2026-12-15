package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;

/**
 * Every style value of the Atlas screens, read from the UI 6 tokens on each call, so a style switch restyles them while
 * they are open.
 *
 * <p>Token names the files do not have yet ({@code color.atlas.*}, {@code color.onDark}, {@code radius.button},
 * {@code shadow.knob}) are asked for with a fallback; those fallbacks are the only literal style values, and they live
 * here. Map content (terrain, relief, waypoint and member colours, poster styles) is data and stays where it is drawn.
 */
public final class Style {
    /** How high something floats, for its shadow. */
    public enum Elevation {
        KNOB, CARD, POPOVER, WINDOW, ACCENT
    }

    private Style() {
    }

    // ------------------------------------------------------------------------------------------------ accent

    public static int accent() {
        return Ui6Theme.accent();
    }

    public static int accent(float alpha) {
        return Ui6Color.withAlpha(accent(), alpha);
    }

    public static int accentHover() {
        return Ui6Theme.accentHover();
    }

    /** Accent text on a light surface. */
    public static int accentText() {
        return Ui6Color.darken(accent(), 0.25F);
    }

    /** Something accent coloured that is spent or busy. */
    public static int accentMuted() {
        return Ui6Color.lerp(accent(), card(), 0.4F);
    }

    public static int accentDeep() {
        return Ui6Color.darken(accent(), 0.55F);
    }

    // ------------------------------------------------------------------------------------------------ ink

    public static int ink() {
        return Ui6Theme.ink();
    }

    public static int ink2() {
        return Ui6Color.withAlpha(ink(), 0.74F);
    }

    public static int ink3() {
        return Ui6Theme.inkMuted();
    }

    /** A see-through shade of the ink: field fills, hover washes. */
    public static int wash(float alpha) {
        return Ui6Color.withAlpha(ink(), alpha);
    }

    public static int divider() {
        return Ui6Tokens.color("divider");
    }

    // ------------------------------------------------------------------------------------------------ surfaces

    public static int card() {
        return Ui6Theme.card();
    }

    public static int card(float alpha) {
        return Ui6Color.withAlpha(card(), alpha);
    }

    public static int panel() {
        return Ui6Theme.panel();
    }

    public static int panel(float alpha) {
        return Ui6Color.withAlpha(panel(), alpha);
    }

    public static int knob() {
        return Ui6Tokens.color("color.knob", card());
    }

    public static int onAccent() {
        return Ui6Theme.onAccent();
    }

    public static int onDark() {
        return Ui6Tokens.color("color.onDark", Ui6Tokens.color("inkOnAccent"));
    }

    public static int onDark(float alpha) {
        return Ui6Color.withAlpha(onDark(), alpha);
    }

    /** A dark see-through fill for pills and toasts over the map. */
    public static int darkFill(float alpha) {
        return Ui6Color.withAlpha(Ui6Tokens.glass("dark").tint(), alpha);
    }

    /** The dimming behind the window: the dark glass of the style, over the blurred world. */
    public static GlassStyle backdrop() {
        return Ui6Tokens.glass("dark").withShadow(null);
    }

    // ------------------------------------------------------------------------------------------------ meanings

    public static int danger() {
        return Ui6Tokens.color("danger");
    }

    public static int danger(float alpha) {
        return Ui6Color.withAlpha(danger(), alpha);
    }

    public static int success() {
        return Ui6Tokens.color("success");
    }

    public static int success(float alpha) {
        return Ui6Color.withAlpha(success(), alpha);
    }

    public static int successText() {
        return Ui6Color.darken(success(), 0.4F);
    }

    public static int warning() {
        return Ui6Tokens.color("warning");
    }

    public static int portal() {
        return Ui6Tokens.color("color.atlas.portal", 0xFF8E3FE0);
    }

    public static int portal(float alpha) {
        return Ui6Color.withAlpha(portal(), alpha);
    }

    public static int portalText() {
        return Ui6Color.darken(portal(), 0.2F);
    }

    public static int pink() {
        return Ui6Tokens.color("color.atlas.pink", 0xFFE8508F);
    }

    public static int teal() {
        return Ui6Tokens.color("color.atlas.teal", 0xFF14998A);
    }

    public static int yellow() {
        return Ui6Tokens.color("color.atlas.yellow", 0xFFD9A21B);
    }

    // ------------------------------------------------------------------------------------------------ map stage

    /** Behind the map where nothing has been explored. */
    public static int voidColor() {
        return Ui6Tokens.color("color.atlas.void", 0xFF101A2C);
    }

    public static int skyTop() {
        return Ui6Tokens.color("color.atlas.skyTop", 0xFF26406A);
    }

    public static int skyMiddle() {
        return Ui6Tokens.color("color.atlas.skyMiddle", 0xFF14233D);
    }

    public static int skyBottom() {
        return Ui6Tokens.color("color.atlas.skyBottom", 0xFF0B1424);
    }

    public static int stageTop() {
        return Ui6Tokens.color("color.atlas.stageTop", 0xFF1F2431);
    }

    public static int stageBottom() {
        return Ui6Tokens.color("color.atlas.stageBottom", 0xFF12141B);
    }

    // ------------------------------------------------------------------------------------------------ shape

    /**
     * The corner radius for a shape the boards draw with radius {@code r}: pills follow the style's button radius,
     * circles stay circles, everything else scales with the style's card or control radius.
     */
    public static float corner(float w, float h, float r) {
        if (r <= 0) {
            return 0;
        }
        if (r >= Math.min(w, h) / 2 - 0.5F) {
            return Math.abs(w - h) < 1 ? r : Math.min(r, Ui6Tokens.number("radius.button", Ui6Tokens.radius("pill")));
        }
        return r >= 12 ? r * Ui6Tokens.radius("card") / 14 : r * Ui6Tokens.radius("control") / 10;
    }

    public static ShadowStyle shadow(Elevation elevation) {
        return switch (elevation) {
            case CARD -> Ui6Tokens.shadow("card");
            case POPOVER -> Ui6Tokens.shadow("popover");
            case WINDOW -> Ui6Tokens.shadow("glass");
            case ACCENT -> Ui6Tokens.shadow("accent");
            case KNOB -> Ui6Tokens.number("shadow.knob.blur", -1) >= 0 ? Ui6Tokens.shadow("knob")
                    : new ShadowStyle(0, 1, 5, 0, Ui6Tokens.shadow("popover").color());
        };
    }

    // ------------------------------------------------------------------------------------------------ type

    /** A text size from the boards, scaled by how far the style's type differs from the one they were drawn with. */
    public static float type(float size) {
        if (size >= 30) {
            return size * Ui6Tokens.type("display").size() / 40;
        }
        return size >= 18 ? size * Ui6Tokens.type("title").size() / 22 : size * Ui6Tokens.type("body").size() / 14;
    }
}
