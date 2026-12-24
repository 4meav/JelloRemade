package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.SpotifySource;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.MusicManager;
import com.mentalfrostbyte.jello.music.bars.ComputerSound;
import com.mentalfrostbyte.jello.music.spotify.ClientIds;
import com.mentalfrostbyte.jello.music.spotify.PollPolicy;
import com.mentalfrostbyte.jello.music.spotify.SpotifyEndpoints;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Device;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyHub;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyMarks;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import org.newdawn.slick.TrueTypeFont;

import java.util.ArrayList;
import java.util.List;

/**
 * Jello Settings › Music (board 15): where the music player gets its songs. Two sources, Jello Music (the YouTube player
 * inside Jello) and Spotify, with Spotify's state and its Connect / Disconnect; the music bars ("Computer sound"); then
 * Spotify's own settings: the HUD, Minecraft's music, how often Jello asks Spotify, the player's own Spotify app (its
 * Client ID and redirect URI), and where the sign-in is kept.
 *
 * <p>Spotify is Experimental: its section says so. While it may not run (its switch is off) the page has no trace of it,
 * and Jello Music and the bars' setting stay.
 */
public final class MusicPage implements SettingsPage {
    private static final int INK = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.86F);
    private static final int SUB = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F);
    private static final int ACCENT = UxRender.ACCENT;
    private static final int GREEN = 0xFF2FB065;
    private static final int RED = 0xFFE5484D;
    private static final int HAIRLINE = 0xFFECEDF0;
    private static final int TRACK = 0xFFF0F1F4;
    private static final int TOGGLE_OFF = 0xFFD5D8DE;

    private static final int[] LIGHT_SIZES = {12, 14, 18, 20, 24, 25, 28, 36, 40, 50};
    private static final TrueTypeFont[] LIGHT = {ResourceRegistry.JelloLightFont12, ResourceRegistry.JelloLightFont14,
            ResourceRegistry.JelloLightFont18, ResourceRegistry.JelloLightFont20, ResourceRegistry.JelloLightFont24, ResourceRegistry.JelloLightFont25,
            ResourceRegistry.JelloLightFont28, ResourceRegistry.JelloLightFont36, ResourceRegistry.JelloLightFont40, ResourceRegistry.JelloLightFont50};

    /** The category's id in Jello Settings: the same in every language, unlike {@link #categoryName}. */
    static final String ID = "Music";

    /** The category's name, as the screen lists it. */
    public static String categoryName() {
        return JelloText.t("settings.music", "Music");
    }

    public static String categoryDescription() {
        return JelloText.t("settings.music.detail", "Where the Jello music player gets its songs, and what it shows.");
    }

    /** Whether Jello Settings lists the page: in Jello and Jello Legit, which have the music player. */
    static boolean available() {
        Client client = Client.getInstance();
        return client != null && client.clientMode != null && client.clientMode.isJello();
    }

    /** Opens Jello Settings at Music (the Now Playing screen's "Music settings…"). */
    public static void openSettings() {
        JelloSettingsScreen settings = new JelloSettingsScreen();
        int index = settings.categoryIndex(ID);
        if (index >= 0) {
            settings.showCategory(index);
        }
        SigmaScreenHost.open(settings);
    }

    // Sizes for this window (measure()).
    private float k;
    private int width;
    private TrueTypeFont headerFont;
    private TrueTypeFont titleFont;
    private TrueTypeFont labelFont;
    private TrueTypeFont subFont;
    private TrueTypeFont noteFont;
    private int headerH;
    private int sourceH;
    private int rowH;
    private int icon;
    private int gap;
    private int segH;
    private int togD;
    private int height;
    /** How far each row's check is on its way to on (0 to 1), -1 before the first draw: bars, HUD, Minecraft's music. */
    private final float[] knobs = {-1, -1, -1};
    /** Click areas from the last draw (window pixels): x, y, w, h and what they do. */
    private final List<Hit> hits = new ArrayList<>();

    private record Hit(float x, float y, float w, float h, Runnable action) {
        boolean in(int mx, int my) {
            return mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
        }
    }

    private int m(int compact, int full) {
        return Math.round(JelloSettingsScreen.size(compact, full, this.k));
    }

    private TrueTypeFont light(int compact, int full) {
        float size = JelloSettingsScreen.size(compact, full, this.k);
        int best = 0;
        for (int i = 1; i < LIGHT_SIZES.length; i++) {
            if (Math.abs(LIGHT_SIZES[i] - size) < Math.abs(LIGHT_SIZES[best] - size)) {
                best = i;
            }
        }
        return LIGHT[best];
    }

    @Override
    public int measure(float k, int width) {
        this.k = k;
        this.width = width;
        this.headerFont = this.light(12, 18);
        this.titleFont = this.light(14, 24);
        this.labelFont = this.light(14, 24);
        this.subFont = this.light(12, 18);
        this.noteFont = this.light(12, 18);
        this.headerH = this.m(22, 34);
        this.sourceH = this.m(48, 92);
        this.rowH = this.m(40, 76);
        this.icon = this.m(28, 52);
        this.gap = this.m(10, 20);
        this.segH = this.m(20, 34);
        this.togD = this.m(18, 34);
        boolean spotify = SpotifyHub.allowed();
        this.height = this.headerH + (spotify ? 2 : 1) * this.sourceH + this.gap + this.headerH + this.rowH;
        if (spotify) {
            int lines = 2;
            this.height += this.gap + this.headerH + 4 * this.rowH + this.gap + lines * (this.noteFont.getHeight() + this.m(2, 4));
        }
        return this.height;
    }

    @Override
    public int dot() {
        return SpotifyHub.allowed() ? ACCENT : 0; // Experimental: Spotify (board 15)
    }

    // =====================================================================================================
    // Drawing
    // =====================================================================================================

    @Override
    public void draw(int x, int top, float alpha, int mouseX, int mouseY, boolean hover) {
        this.hits.clear();
        SpotifyRemote r = SpotifyHub.active();
        int right = x + this.width;
        int y = top;
        this.header(x, y, JelloText.t("settings.music.sources", "SOURCES"), alpha);
        y += this.headerH;

        // Jello Music
        float iy = y + (this.sourceH - this.icon) / 2.0F;
        UxRender.round(x, iy, this.icon, this.icon, this.icon * 0.2F, UxRender.alpha(ACCENT, alpha));
        UxIcons.MUSIC.draw(x + this.icon / 2.0F, iy + this.icon / 2.0F, this.icon * 0.45F, UxRender.alpha(0xFFFFFFFF, alpha));
        int tx = x + this.icon + this.m(12, 20);
        String ready = JelloText.t("settings.music.ready", "Ready");
        int readyW = GuiUx.width(this.subFont, ready);
        this.sourceLines(tx, y, right - readyW - this.gap, JelloText.t("music.source.jello", "Jello Music"),
                JelloText.t("music.source.jello.detail", "YouTube channels, played inside Jello"),
                JelloText.t("settings.music.jello.line", "Needs yt-dlp · plays on this PC · live visualizer"), false, alpha);
        GuiUx.text(this.subFont, right - readyW, y + (this.sourceH - this.subFont.getHeight()) / 2.0F, ready, UxRender.alpha(SUB, alpha));
        y += this.sourceH;
        UxRender.hairline(x, y - 1, this.width, UxRender.alpha(HAIRLINE, alpha));

        if (r == null) {
            this.barsSection(x, y + this.gap, right, alpha);
            return;
        }

        // Spotify
        float sy = y + (this.sourceH - this.icon) / 2.0F;
        UxRender.round(x, sy, this.icon, this.icon, this.icon * 0.2F, UxRender.alpha(0xFFF1F2F4, alpha));
        float ix = x + this.icon / 2.0F, icy = sy + this.icon / 2.0F;
        float iconSize = this.icon * 0.6F;
        HudUx.frame(() -> SpotifyMarks.icon(HudUx.canvas(), ix, icy, iconSize, alpha, false));
        int actionsLeft = this.spotifyActions(r, right, y, alpha, mouseX, mouseY, hover);
        this.sourceLines(tx, y, actionsLeft - this.gap, "Spotify",
                JelloText.t("settings.music.spotify.detail", "controls the Spotify app on your PC, phone or speaker"), this.spotifyLine(r), r.connected(),
                alpha);
        y += this.sourceH;
        UxRender.hairline(x, y - 1, this.width, UxRender.alpha(HAIRLINE, alpha));
        y += this.gap;
        y = this.barsSection(x, y, right, alpha) + this.gap;

        // Spotify's own settings
        this.header(x, y, JelloText.t("settings.music.spotify.caps", "SPOTIFY · EXPERIMENTAL"), alpha);
        y += this.headerH;
        boolean hud = r.config().showInHud();
        this.rowText(x, y, right - this.togD - this.gap, JelloText.t("settings.music.hud", "Show Spotify in the HUD"),
                JelloText.t("settings.music.hud.detail", "Album art, song and artist in the corner, the status pill and the Now Playing toast"), alpha);
        this.check(right - this.togD, y + (this.rowH - this.togD) / 2.0F, 1, hud, alpha);
        int rowTop = y;
        this.hits.add(new Hit(x, rowTop, this.width, this.rowH, () -> {
            r.config().setShowInHud(!r.config().showInHud());
            changed();
        }));
        y += this.rowH;

        boolean quiet = r.config().stopGameMusic();
        this.rowText(x, y, right - this.togD - this.gap, JelloText.t("settings.music.gameMusic", "Stop Minecraft's music while Spotify plays"),
                JelloText.t("settings.music.gameMusic.detail", "The menu and game soundtrack return when Spotify stops; jukeboxes still play"),
                alpha);
        this.check(right - this.togD, y + (this.rowH - this.togD) / 2.0F, 2, quiet, alpha);
        this.hits.add(new Hit(x, y, this.width, this.rowH, () -> {
            r.config().setStopGameMusic(!r.config().stopGameMusic());
            changed();
        }));
        y += this.rowH;

        int segW = this.segments(r, right, y, alpha, mouseX, mouseY, hover);
        this.rowText(x, y, right - segW - this.gap, JelloText.t("settings.music.poll", "Check Spotify every"),
                JelloText.t("settings.music.poll.detail", "How quickly changes made in Spotify show up here. Slower uses less of your app's quota"),
                alpha);
        y += this.rowH;

        String change = r.clientId().isEmpty() ? JelloText.t("settings.music.setUp", "Set up") : JelloText.t("settings.music.change", "Change");
        int changeW = GuiUx.width(this.subFont, change);
        String app = r.clientId().isEmpty() ? JelloText.t("settings.music.app.none", "No Client ID yet")
                : JelloText.t("settings.music.app.line", "Client ID {0} · redirect URI {1}", ClientIds.mask(r.clientId()), SpotifyEndpoints.REDIRECT_URI);
        this.rowText(x, y, right - changeW - this.gap, JelloText.t("settings.music.app", "Your Spotify app"), app, alpha);
        this.link(right - changeW, y + (this.rowH - this.subFont.getHeight()) / 2.0F, change, ACCENT, alpha, mouseX, mouseY, hover,
                () -> SpotifyConnectScreen.open(SpotifyConnectScreen.View.SETUP));
        y += this.rowH;

        // where the sign-in lives
        y += this.gap / 2;
        String where = r.vault().persistent()
                ? JelloText.t("settings.music.privacy.saved",
                "Jello keeps your Spotify sign-in in {0}, not in its own files, and asks Spotify only for what is playing, your devices, playlists and Liked Songs. Disconnect deletes all of it from this PC.",
                r.vault().displayName())
                : JelloText.t("settings.music.privacy.memory",
                "Jello keeps your Spotify sign-in in memory only, so you sign in again each time Jello starts, and asks Spotify only for what is playing, your devices, playlists and Liked Songs. Disconnect deletes all of it.");
        int lockW = this.m(12, 20);
        drawLock(x + lockW / 2.0F - 2, y + this.noteFont.getHeight() / 2.0F, this.k, UxRender.alpha(SUB, alpha));
        String privacy = JelloText.t("settings.music.privacy", "Privacy");
        float ny = y;
        List<String> lines = wrap(this.noteFont, where, this.width - lockW);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            GuiUx.text(this.noteFont, x + lockW, ny, line, UxRender.alpha(SUB, alpha));
            if (i == lines.size() - 1) {
                int lx = x + lockW + GuiUx.width(this.noteFont, line + " ");
                if (lx + GuiUx.width(this.noteFont, privacy) > right) {
                    ny += this.noteFont.getHeight() + this.m(2, 4);
                    lx = x + lockW;
                }
                this.link(lx, ny, privacy, ACCENT, alpha, mouseX, mouseY, hover, () -> SpotifyConnectScreen.open(SpotifyConnectScreen.View.PRIVACY));
            }
            ny += this.noteFont.getHeight() + this.m(2, 4);
        }
    }

    /** The music bars' own setting, for any player; returns the bottom. */
    private int barsSection(int x, int y, int right, float alpha) {
        this.header(x, y, JelloText.t("settings.music.bars.caps", "MUSIC BARS"), alpha);
        y += this.headerH;
        ComputerSound sound = ComputerSound.get();
        float rowAlpha = sound.supported() ? alpha : alpha * 0.45F;
        this.rowText(x, y, right - this.togD - this.gap, JelloText.t("settings.music.computerSound", "Computer sound"), computerSoundLine(sound), rowAlpha);
        this.check(right - this.togD, y + (this.rowH - this.togD) / 2.0F, 0, sound.active(), rowAlpha);
        if (sound.supported()) {
            this.hits.add(new Hit(x, y, this.width, this.rowH, () -> {
                Client.getInstance().musicManager.setComputerSound(!sound.isOn());
                changed();
            }));
        }
        return y + this.rowH;
    }

    private static String computerSoundLine(ComputerSound sound) {
        if (!sound.supported()) {
            return JelloText.t("settings.music.computerSound.windowsOnly", "Windows only for now");
        }
        MusicManager music = Client.getInstance().musicManager;
        if (sound.isOn() && music != null && !music.isSpectrum()) {
            return JelloText.t("settings.music.computerSound.barsOff", "The bars are off: turn them on in the Click GUI's music panel");
        }
        return sound.leavesOutMinecraft()
                ? JelloText.t("settings.music.computerSound.detail", "The bars follow what this computer plays, not Minecraft. Nothing is saved")
                : JelloText.t("settings.music.computerSound.whole", "On this Windows the bars follow all sound, Minecraft's too. Nothing is saved");
    }

    private void header(int x, int y, String text, float alpha) {
        GuiUx.text(this.headerFont, x, y + (this.headerH - this.headerFont.getHeight()) / 2.0F, text, UxRender.alpha(SUB, alpha));
    }

    /** A source's name with what it is beside it, and its state under it. */
    private void sourceLines(int x, int y, int right, String name, String what, String line, boolean person, float alpha) {
        int lineGap = this.m(2, 6);
        int block = this.titleFont.getHeight() + lineGap + this.subFont.getHeight();
        float top = y + (this.sourceH - block) / 2.0F;
        GuiUx.text(this.titleFont, x, top, name, UxRender.alpha(INK, alpha));
        int nameW = GuiUx.width(this.titleFont, name + " ");
        GuiUx.text(this.subFont, x + nameW, top + this.titleFont.getHeight() - this.subFont.getHeight() - this.m(0, 2), fit(this.subFont, what,
                right - x - nameW), UxRender.alpha(SUB, alpha));
        float ly = top + this.titleFont.getHeight() + lineGap;
        int lx = x;
        if (person) {
            drawPerson(x + this.m(5, 8), ly + this.subFont.getHeight() / 2.0F, this.k, UxRender.alpha(SUB, alpha));
            lx += this.m(16, 26);
        }
        GuiUx.text(this.subFont, lx, ly, fit(this.subFont, line, right - lx), UxRender.alpha(SUB, alpha));
    }

    private void rowText(int x, int y, int right, String label, String sub, float alpha) {
        int lineGap = this.m(2, 6);
        int block = this.labelFont.getHeight() + lineGap + this.subFont.getHeight();
        float top = y + (this.rowH - block) / 2.0F;
        GuiUx.text(this.labelFont, x, top, fit(this.labelFont, label, right - x), UxRender.alpha(INK, alpha));
        GuiUx.text(this.subFont, x, top + this.labelFont.getHeight() + lineGap, fit(this.subFont, sub, right - x), UxRender.alpha(SUB, alpha));
    }

    /** "Connected as Juno · playing on This PC", or what is missing. */
    private static String spotifyLine(SpotifyRemote r) {
        return switch (r.state()) {
            case NEEDS_SETUP -> JelloText.t("settings.music.spotify.needsSetup", "Needs your own free Spotify app · about two minutes to set up");
            case SIGNED_OUT -> JelloText.t("settings.music.spotify.signedOut", "Signed out · your Client ID is kept");
            case SIGNING_IN -> JelloText.t("settings.music.spotify.signingIn", "Waiting for the browser…");
            default -> {
                String account = r.account().isEmpty() ? JelloText.t("settings.music.spotify.connected", "Connected")
                        : JelloText.t("settings.music.spotify.as", "Connected as {0}", r.account());
                Device d = r.playback().device();
                yield d == null ? account : JelloText.t("settings.music.spotify.on", "{0} · playing on {1}", account, SpotifySource.deviceLabel(d));
            }
        };
    }

    /** "✓ Connected  Disconnect", or a "Set up" / "Sign in" button; returns the left edge. */
    private int spotifyActions(SpotifyRemote r, int right, int y, float alpha, int mouseX, int mouseY, boolean hover) {
        float mid = y + this.sourceH / 2.0F;
        if (r.connected()) {
            String disconnect = JelloText.t("settings.music.disconnect", "Disconnect");
            int dw = GuiUx.width(this.subFont, disconnect);
            float ty = mid - this.subFont.getHeight() / 2.0F;
            this.link(right - dw, ty, disconnect, RED, alpha, mouseX, mouseY, hover, () -> {
                r.disconnect();
                changed();
            });
            String connected = JelloText.t("settings.music.connected", "Connected");
            int cw = GuiUx.width(this.subFont, connected);
            int cx = right - dw - this.gap - cw;
            GuiUx.text(this.subFont, cx, ty, connected, UxRender.alpha(GREEN, alpha));
            float s = this.m(8, 12);
            UxIcons.CHECK.draw(cx - s * 0.9F, mid, s, UxRender.alpha(GREEN, alpha));
            return (int) (cx - s * 1.6F);
        }
        boolean signedOut = r.state() == SpotifyRemote.State.SIGNED_OUT && !r.clientId().isEmpty();
        boolean waiting = r.state() == SpotifyRemote.State.SIGNING_IN;
        String label = waiting ? JelloText.t("settings.music.open", "Open") : signedOut ? JelloText.t("settings.music.signIn", "Sign in")
                : JelloText.t("settings.music.setUp", "Set up");
        int pad = this.m(10, 20);
        int bw = GuiUx.width(this.subFont, label) + 2 * pad;
        int bh = this.m(24, 40);
        int bx = right - bw;
        float by = mid - bh / 2.0F;
        boolean over = hover && mouseX >= bx && mouseX < right && mouseY >= by && mouseY < by + bh;
        UxRender.round(bx, by, bw, bh, bh / 2.0F, UxRender.alpha(over ? UxRender.mix(ACCENT, 0xFF000000, 0.08F) : ACCENT, alpha));
        GuiUx.text(this.subFont, bx + pad, mid - this.subFont.getHeight() / 2.0F, label, UxRender.alpha(0xFFFFFFFF, alpha));
        this.hits.add(new Hit(bx, by, bw, bh, () -> {
            if (signedOut) {
                r.beginSignIn(r.clientId());
                SpotifyConnectScreen.open(SpotifyConnectScreen.View.PROGRESS);
            } else {
                SpotifyConnectScreen.open(waiting ? SpotifyConnectScreen.View.PROGRESS : SpotifyConnectScreen.View.SETUP);
            }
        }));
        return bx;
    }

    /** 2 s / 4 s / 10 s at the row's right; returns its width. */
    private int segments(SpotifyRemote r, int right, int y, float alpha, int mouseX, int mouseY, boolean hover) {
        int pad = this.m(8, 14);
        int inset = this.m(2, 3);
        int[] choices = PollPolicy.HUD_CHOICES;
        String[] labels = new String[choices.length];
        int total = 2 * inset;
        for (int i = 0; i < choices.length; i++) {
            labels[i] = JelloText.t("settings.music.seconds", "{0} s", choices[i]);
            total += GuiUx.width(this.subFont, labels[i]) + 2 * pad;
        }
        int x = right - total;
        float ty = y + (this.rowH - this.segH) / 2.0F;
        UxRender.round(x, ty, total, this.segH, this.segH / 2.0F, UxRender.alpha(TRACK, alpha));
        int selected = r.config().pollSeconds();
        float ox = x + inset;
        float inner = this.segH - 2 * inset;
        for (int i = 0; i < choices.length; i++) {
            int ow = GuiUx.width(this.subFont, labels[i]) + 2 * pad;
            boolean on = choices[i] == selected;
            boolean over = hover && !on && mouseX >= ox && mouseX < ox + ow && mouseY >= ty && mouseY < ty + this.segH;
            if (on) {
                UxRender.shadow(ox, ty + inset, ow, inner, inner / 2, 4, 1, 0.12F * alpha);
                UxRender.round(ox, ty + inset, ow, inner, inner / 2.0F, UxRender.alpha(0xFFFFFFFF, alpha));
            } else if (over) {
                UxRender.round(ox, ty + inset, ow, inner, inner / 2.0F, UxRender.alpha(0x0F000000, alpha));
            }
            GuiUx.text(this.subFont, ox + pad, ty + (this.segH - this.subFont.getHeight()) / 2.0F, labels[i], UxRender.alpha(on ? INK : SUB, alpha));
            int seconds = choices[i];
            this.hits.add(new Hit(ox, ty, ow, this.segH, () -> {
                r.config().setPollSeconds(seconds);
                changed();
            }));
            ox += ow;
        }
        return total;
    }

    /** The round check of board 15: filled with a tick when on. */
    private void check(float x, float y, int row, boolean on, float alpha) {
        float target = on ? 1 : 0;
        float knob = this.knobs[row] < 0 ? target : this.knobs[row] + (target - this.knobs[row]) * 0.3F;
        this.knobs[row] = knob;
        float d = this.togD;
        UxRender.circle(x + d / 2, y + d / 2, d / 2, UxRender.alpha(UxRender.mix(TOGGLE_OFF, ACCENT, knob), alpha));
        if (knob > 0.02F) {
            UxIcons.CHECK.draw(x + d / 2, y + d / 2, d * 0.42F, UxRender.alpha(0xFFFFFFFF, alpha * knob));
        } else {
            UxRender.circle(x + d / 2, y + d / 2, d / 2 - 2, UxRender.alpha(0xFFFFFFFF, alpha));
        }
    }

    private void link(float x, float y, String text, int color, float alpha, int mouseX, int mouseY, boolean hover, Runnable action) {
        int w = GuiUx.width(this.subFont, text);
        int h = this.subFont.getHeight();
        boolean over = hover && mouseX >= x && mouseX < x + w && mouseY >= y - 4 && mouseY < y + h + 4;
        GuiUx.text(this.subFont, x, y, text, UxRender.alpha(over ? UxRender.mix(color, 0xFF000000, 0.15F) : color, alpha));
        this.hits.add(new Hit(x, y - 4, w, h + 8, action));
    }

    private static void drawPerson(float cx, float cy, float k, int color) {
        float s = 0.7F + 0.3F * k;
        UxRender.roundStroke(cx - 3 * s, cy - 6 * s, 6 * s, 6 * s, 3 * s, 1.2F, color);
        UxRender.polyline(new float[]{cx - 6 * s, cy + 6 * s, cx - 5 * s, cy + 2 * s, cx + 5 * s, cy + 2 * s, cx + 6 * s, cy + 6 * s}, 1.2F, color);
    }

    private static void drawLock(float cx, float cy, float k, int color) {
        float s = 0.7F + 0.3F * k;
        UxRender.roundStroke(cx - 5 * s, cy - 1 * s, 10 * s, 8 * s, 1.5F * s, 1.2F, color);
        UxRender.polyline(new float[]{cx - 3 * s, cy - 1 * s, cx - 3 * s, cy - 4 * s, cx, cy - 7 * s, cx + 3 * s, cy - 4 * s, cx + 3 * s, cy - 1 * s},
                1.2F, color);
    }

    private static List<String> wrap(TrueTypeFont font, String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (GuiUx.width(font, next) > width && !line.isEmpty()) {
                lines.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }

    private static String fit(TrueTypeFont font, String text, int width) {
        if (GuiUx.width(font, text) <= width) {
            return text;
        }
        int dots = GuiUx.width(font, "...");
        int end = text.length();
        while (end > 0 && GuiUx.width(font, text.substring(0, end)) + dots > width) {
            end--;
        }
        return text.substring(0, end).stripTrailing() + "...";
    }

    // =====================================================================================================
    // Input
    // =====================================================================================================

    @Override
    public boolean click(int mouseX, int mouseY) {
        for (Hit hit : List.copyOf(this.hits)) {
            if (hit.in(mouseX, mouseY)) {
                hit.action().run();
                return true;
            }
        }
        return false;
    }

    /** The click sound, and the client's settings saved, as on the screen's other pages (Spotify's own file saves itself). */
    private static void changed() {
        UxRender.sound("clicksound");
    }
}
