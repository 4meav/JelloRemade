package com.mentalfrostbyte.jello.music.hud;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.SpotifySource;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Device;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playback;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyArt;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyHub;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyMarks;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import net.minecraft.client.Minecraft;
import org.newdawn.slick.opengl.Texture;

/**
 * The bottom-left "now playing" corner when the player is Spotify (boards 13 and 14, always the Jello 5 look): the
 * cover art, still and with 4 px corners, the artist and title beside it, a "Paused" / other-device line when needed,
 * and the Spotify logo under the text. It has no bars of its own, no pulse and nothing over the art (Spotify's design
 * rules, and Jello never gets Spotify's audio). The music bars may stand on the same screen when the player lets them
 * follow the computer's sound; the corner is then drawn over them, and no bar shows through the art.
 */
public final class SpotifyCorner {
    private static final float ART = 100.0F;
    private static final float TEXT_X = 130.0F;
    /** The full logo's height: it is 70 px wide at this height, Spotify's smallest size for it. */
    private static final float LOGO_H = 70.0F / SpotifyMarks.LOGO_ASPECT;

    private SpotifyCorner() {
    }

    /** True when the corner shows (the chat moves up for it). */
    public static boolean showing() {
        SpotifyRemote r = SpotifyHub.showInHud() && !SpotifyHub.offCamera() ? SpotifyHub.active() : null;
        return r != null && r.playback().hasTrack();
    }

    /**
     * Called from the HUD render each frame while Spotify is the player: keeps the poll going and draws the corner.
     *
     * @param overBars music bars were drawn under it this frame
     */
    public static void render(boolean overBars) {
        SpotifyRemote r = SpotifyHub.showInHud() && !SpotifyHub.offCamera() ? SpotifyHub.active() : null;
        if (r == null) {
            return;
        }
        r.seen(SpotifyRemote.Surface.HUD);
        Playback p = r.playback();
        if (!p.hasTrack()) {
            return;
        }
        HudUx.frame(() -> paint(HudUx.canvas(), p, r.stale(), overBars));
    }

    private static void paint(Ui6Canvas c, Playback p, boolean stale, boolean overBars) {
        int h = Minecraft.getInstance().getWindow().getHeight();
        float a = stale ? 0.5F : 1.0F;

        float artY = h - 10 - ART;
        Texture art = SpotifyArt.texture(p.track().artUrl(300));
        if (art != null) {
            if (overBars && stale) {
                c.roundRect(10, artY, ART, ART, 4.0F, 0xFF191414); // the art is see-through while stale: no bars behind it
            }
            HudLook.image(c, art, 10, artY, ART, ART, 4.0F, HudLook.alpha(0xFFFFFFFF, a));
        } else {
            c.roundRect(10, artY, ART, ART, 4.0F, HudLook.alpha(0xFF2A2A30, 0.6F * a));
        }

        String artist = p.track().artistLine();
        String title = p.track().name();
        if (artist.isEmpty()) {
            line(c, HudLook.text(), title, h - 92, 18.0F, 0.5F, 0.7F * a);
        } else {
            line(c, HudLook.strong(), artist, h - 106, 20.0F, 0.4F, 0.6F * a);
            line(c, HudLook.text(), title, h - 80, 18.0F, 0.5F, 0.7F * a);
        }

        String device = otherDevice(p.device());
        if (!p.playing() || device != null) {
            status(c, h - 54, p.playing(), device, a);
        }
        SpotifyMarks.logo(c, HudLook.text(), TEXT_X, h - 31, LOGO_H, 0.8F * a, true);
    }

    /** The device's name when it isn't this computer's Spotify, else null. */
    private static String otherDevice(Device d) {
        return d == null || SpotifySource.thisComputer(d) ? null : d.name();
    }

    /** "|| Paused" and a small speaker mark with the device's name, 14 px. */
    private static void status(Ui6Canvas c, float y, boolean playing, String device, float a) {
        int color = HudLook.alpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.6F * a);
        float x = TEXT_X + 2;
        float mid = y + 9;
        if (!playing) {
            c.rect(x, mid - 4, 2, 8, color);
            c.rect(x + 4, mid - 4, 2, 8, color);
            x += 12;
            x += c.text(HudLook.text(), JelloText.t("spotify.paused", "Paused"), x, y, 14.0F, color) + 14;
        }
        if (device != null) {
            c.roundRect(x, mid - 5.5F, 7, 11, 1.5F, 0, 1.0F, color);
            c.circle(x + 3.5F, mid + 2, 1.5F, color);
            x += 12;
            c.text(HudLook.text(), device, x, y, 14.0F, color);
        }
    }

    /** White text over its own soft dark glow, as the Jello Music corner draws it. */
    private static void line(Ui6Canvas c, Ui6Font font, String text, float y, float size, float glow, float alpha) {
        c.textGlow(font, text, TEXT_X, y, size, HudLook.alpha(ClientColors.DEEP_TEAL.getColor(), glow * 0.35F), 3.0F, Ui6Canvas.Align.LEFT);
        c.text(font, text, TEXT_X, y, size, HudLook.alpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), alpha));
    }
}
