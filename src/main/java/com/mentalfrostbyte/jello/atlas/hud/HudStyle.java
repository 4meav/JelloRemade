package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.atlas.hud.gfx.HudPainter;
import com.mentalfrostbyte.jello.ui6.GlassStyle;
import com.mentalfrostbyte.jello.ui6.ShadowStyle;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;

/**
 * Every colour, font, text size, radius, shadow and glass value of the Atlas HUD, read from {@link Ui6Theme} and the
 * UI 6 tokens each time it is asked for, so a change of style restyles the HUD on the next frame.
 *
 * <p>The tokens do not have everything the HUD boards use. Those values are the constants below; each is looked up in
 * the tokens first under the path named beside it, so adding it to {@code tokens.json} overrides it with no code
 * change. Colours that are map content (terrain, waypoint colours) are data and are not here.
 */
final class HudStyle {
    /** {@code color.atlas.party}: party members' marks on the map and in the world. */
    private static final int PARTY = 0xFF1FA463;
    /** {@code color.atlas.mapVignette}: the shade toward the minimap's edge. */
    private static final int VIGNETTE = 0x47080E1C;
    /** {@code color.atlas.switchOff}: the track of a switch that is off. */
    private static final int SWITCH_OFF = 0xFFC9CCD3;
    /** {@code shadow.marker}: the small shadow under a marker, an arrow or a knob. */
    private static final float MARKER_SHADOW_DY = 2.0F;
    private static final float MARKER_SHADOW_BLUR = 5.0F;
    private static final int MARKER_SHADOW_COLOR = 0x73000000;
    /** {@code glass.panel.tintStrength}: how solid a card of ink text over the world is (tint: the card colour). */
    private static final float PANEL_TINT = 0.7F;

    private HudStyle() {
    }

    // ---- colours

    /** Marker rims, the minimap's ring, knobs and the selected segment. */
    static int surface() {
        return Ui6Theme.card();
    }

    static int surface(float alpha) {
        return Ui6Color.mulAlpha(surface(), alpha);
    }

    /** Text and glyphs on dark glass and on coloured fills. */
    static int onDark() {
        return Ui6Theme.inkInverse();
    }

    static int onDark(float alpha) {
        return Ui6Color.mulAlpha(onDark(), alpha);
    }

    static int accent() {
        return Ui6Theme.accent();
    }

    static int party() {
        return Ui6Tokens.color("color.atlas.party", PARTY);
    }

    static int ink() {
        return Ui6Theme.ink();
    }

    static int inkMuted() {
        return Ui6Theme.inkMuted();
    }

    static int divider() {
        return Ui6Theme.divider();
    }

    static int switchOff() {
        return Ui6Tokens.color("color.atlas.switchOff", SWITCH_OFF);
    }

    /** An error message on dark glass. */
    static int danger() {
        return Ui6Color.lerp(Ui6Tokens.color("danger"), onDark(), 0.35F);
    }

    static int vignette() {
        return Ui6Tokens.color("color.atlas.mapVignette", VIGNETTE);
    }

    /** The shadows' colour at the given strength, for shapes that shade themselves. */
    static int shade(float alpha) {
        return Ui6Color.withAlpha(markerShadow().color(), alpha);
    }

    // ---- fonts and text sizes

    static Ui6Font light() {
        return Ui6Font.get(Ui6Tokens.type("body").fontKey());
    }

    static Ui6Font medium() {
        return Ui6Font.get("bodyMedium");
    }

    /** 12: coordinates, section headings, compass letters between the points. */
    static float caption() {
        return Ui6Tokens.type("caption").size();
    }

    /** 14: rows of the options card. */
    static float body() {
        return Ui6Tokens.type("body").size();
    }

    /** 13: headings, party names, the look card's lines. */
    static float text() {
        return body() - 1.0F;
    }

    /** 11: the N, key names. */
    static float small() {
        return caption() - 1.0F;
    }

    /** 18: the look card's title. */
    static float large() {
        return Ui6Tokens.type("bodyLarge").size();
    }

    /** 22: titles; the world pills' names are a step under it. */
    static float title() {
        return Ui6Tokens.type("title").size();
    }

    // ---- radii

    static float cardRadius() {
        return Ui6Tokens.radius("card");
    }

    /** The square minimap's corner. */
    static float mapRadius() {
        return Ui6Tokens.radius("glass");
    }

    static float pillRadius(float height) {
        return Math.min(Ui6Tokens.radius("pill"), height / 2.0F);
    }

    /** A party head's tile of the given size. */
    static float headRadius(float size) {
        return Ui6Tokens.radius("control") * size / 32.0F;
    }

    // ---- shadows and glass

    static ShadowStyle mapShadow() {
        return Ui6Tokens.shadow("glass");
    }

    static ShadowStyle markerShadow() {
        return new ShadowStyle(Ui6Tokens.number("shadow.marker.dx", 0.0F),
                Ui6Tokens.number("shadow.marker.dy", MARKER_SHADOW_DY),
                Ui6Tokens.number("shadow.marker.blur", MARKER_SHADOW_BLUR),
                Ui6Tokens.number("shadow.marker.spread", 0.0F),
                Ui6Tokens.color("shadow.marker.color", MARKER_SHADOW_COLOR));
    }

    /** Dark glass: the compass, pills, coordinates and the look card. */
    static GlassStyle dark() {
        return Ui6Theme.glassDark();
    }

    /** The light glass of a card with ink text on it (the options card). */
    static GlassStyle panel() {
        // the whole entry (border, saturation and all) once the style's token set has one
        if (Ui6Tokens.number("glass.panel.tintStrength", -1.0F) >= 0.0F) {
            return Ui6Tokens.glass("panel");
        }
        return Ui6Theme.glass()
                .withTint(Ui6Tokens.color("glass.panel.tint", surface()))
                .withTintStrength(Ui6Tokens.number("glass.panel.tintStrength", PANEL_TINT));
    }

    // ---- drawing

    /** Text with its line box's top at {@code y}, centred on {@code cx}, with a soft text shadow. */
    static void shadowText(HudPainter painter, Ui6Font font, String text, float cx, float y, float size, int color) {
        painter.text(font, text, cx, y + 1.0F, size, Ui6Color.mulAlpha(shade(0.6F), Ui6Color.alpha(color) / 255.0F),
                Ui6Canvas.Align.CENTER);
        painter.text(font, text, cx, y, size, color, Ui6Canvas.Align.CENTER);
    }

    /** The marker shadow of a disc (the painter's own shapes; {@code Ui6Canvas.shadow} serves the rest). */
    static void discShadow(HudPainter painter, float cx, float cy, float radius) {
        ShadowStyle shadow = markerShadow();
        float soft = shadow.blur() * 0.5F;
        float inner = Math.max(0.0F, radius - soft);
        int core = shadow.color();
        painter.ring(cx + shadow.dx(), cy + shadow.dy(), 0.0F, inner, core, core, false);
        painter.ring(cx + shadow.dx(), cy + shadow.dy(), inner, radius + soft, core, Ui6Color.withAlpha(core, 0.0F),
                false);
    }

    /** A value that eases toward its target, frame-rate independently. */
    static final class Smooth {
        private final float speed;
        private float value;
        private boolean started;
        private long at;

        Smooth(float speed) {
            this.speed = speed;
        }

        float to(float target) {
            long now = System.nanoTime();
            if (!this.started) {
                this.started = true;
                this.value = target;
            } else {
                float dt = Math.min(0.25F, (now - this.at) / 1.0E9F);
                this.value += (target - this.value) * (1.0F - (float) Math.exp(-this.speed * dt));
            }
            this.at = now;
            return this.value;
        }
    }
}
