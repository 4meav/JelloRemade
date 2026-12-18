package com.mentalfrostbyte.jello.music.spotify.client;

import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;

/**
 * The Spotify logo and icon, as Spotify's Design &amp; Branding Guidelines require next to Spotify content. Jello never
 * redraws them: the official files go, unmodified, in {@code src/main/resources/assets/sigma/gui/music/spotify/}
 * ({@link #ICON_WHITE}, {@link #ICON_BLACK}, {@link #LOGO_WHITE}, {@link #LOGO_BLACK}; the user downloads them from
 * Spotify's design page, plan step U3). Until they are there, a plain placeholder marks the place: a thin ring for the
 * icon and a thin outlined box for the full logo.
 */
public final class SpotifyMarks {
    public static final String DIR = "assets/sigma/gui/music/spotify/";
    public static final String ICON_WHITE = DIR + "icon-white.png";
    public static final String ICON_BLACK = DIR + "icon-black.png";
    public static final String LOGO_WHITE = DIR + "logo-white.png";
    public static final String LOGO_BLACK = DIR + "logo-black.png";
    /** The full logo's width for its height (Spotify's full logo is about 3.3 times as wide as tall). */
    public static final float LOGO_ASPECT = 3.3F;

    private SpotifyMarks() {
    }

    /** True once the official files are in the jar. */
    public static boolean official() {
        return Ui6Texture.resource(ICON_WHITE) != null;
    }

    /** The icon, centred on (cx, cy), {@code size} across, white (for dark surfaces). */
    public static void drawIcon(Ui6Canvas c, float cx, float cy, float size, float alpha) {
        icon(c, cx, cy, size, alpha, true);
    }

    /** The icon; {@code light} picks the white file for dark surfaces, the black one for light surfaces. */
    public static void icon(Ui6Canvas c, float cx, float cy, float size, float alpha, boolean light) {
        Ui6Texture t = Ui6Texture.resource(light ? ICON_WHITE : ICON_BLACK);
        int tint = HudLook.alpha(0xFFFFFFFF, alpha);
        if (t != null) {
            c.image(t, cx - size / 2, cy - size / 2, size, size, 0.0F, Ui6Canvas.Fit.CONTAIN, tint);
            return;
        }
        int ink = HudLook.alpha(light ? 0xFFFFFFFF : 0xFF1C1C22, 0.55F * alpha);
        c.ring(cx, cy, size / 2 - 0.75F, 1.2F, ink);
    }

    /** The full logo with its top-left at (x, y), {@code h} tall. Returns its width. */
    public static float logo(Ui6Canvas c, Ui6Font font, float x, float y, float h, float alpha, boolean light) {
        float w = h * LOGO_ASPECT;
        Ui6Texture t = Ui6Texture.resource(light ? LOGO_WHITE : LOGO_BLACK);
        if (t != null) {
            c.image(t, x, y, w, h, 0.0F, Ui6Canvas.Fit.CONTAIN, HudLook.alpha(0xFFFFFFFF, alpha));
            return w;
        }
        int ink = HudLook.alpha(light ? 0xFFFFFFFF : 0xFF1C1C22, 0.5F * alpha);
        float[] box = {x, y, x + w, y, x + w, y + h, x, y + h, x, y};
        c.polyline(box, 1.0F, 3.0F, 2.5F, ink);
        float size = Math.max(8, h * 0.42F);
        c.text(font, "logo", x + w / 2, y + (h - c.lineHeight(font, size)) / 2, size, ink, Ui6Canvas.Align.CENTER);
        return w;
    }
}
