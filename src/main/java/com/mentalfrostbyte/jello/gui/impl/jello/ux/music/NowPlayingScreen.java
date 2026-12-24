package com.mentalfrostbyte.jello.gui.impl.jello.ux.music;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubContent;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.settings.MusicPage;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.tour.EmptyState;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Device;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playback;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyArt;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyHub;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyMarks;
import org.jspecify.annotations.Nullable;
import org.newdawn.slick.opengl.Texture;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * Now Playing, Apple Music style: the album art (or colours drawn from the song) washed across a frosted backdrop,
 * a card with the art, title, a seekable scrubber with tabular times, transport, repeat/shuffle and volume, and the
 * Up Next list beside it. Everything goes through {@link NowPlayingSource}. Keys: Space play/pause, Left/Right seek
 * 5 s, Up/Down volume, N/P next/previous, Esc close.
 *
 * <p>While Spotify may run ({@link SpotifyHub#allowed()}) a source chip sits over the art ("Play from", board 07), and
 * with Spotify playing a device chip beside it opens "Play on" in the Up Next column (board 09), so no menu ever
 * covers the cover art. Spotify's art is still, with 8 px corners and nothing on it; the backdrop takes the art's
 * colours; controls Spotify won't take are dimmed or hidden; the like "+" sits beside the title (board 05).
 */
public class NowPlayingScreen extends Screen implements HubContent {
    public static final String SCREEN_NAME = "Now Playing";
    private static final float CARD_W = 880;
    private static final float CARD_H = 540;
    private static final float LEFT_W = 380;
    private static final float ROW_H = 52;
    private static final float OPTION_H = 60;
    private static final int UP_NEXT = 6;
    private static final int DEVICES = 5;
    private static final String OPEN_SPOTIFY = "https://open.spotify.com/";

    private enum Drag {NONE, SCRUB, VOLUME}

    /** What the right-hand column shows. */
    private enum Column {UP_NEXT, DEVICES, SOURCES}

    private final Spring open = new Spring(0, Spring.BOUNCY_OMEGA);
    private final Spring progress = new Spring(0, Spring.FAST_OMEGA);
    private final Spring scrubHover = new Spring(0, Spring.FAST_OMEGA);
    private final Spring volumeHover = new Spring(0, Spring.FAST_OMEGA);
    private final Spring playMorph = new Spring(0, Spring.DEFAULT_OMEGA);
    private final Spring artScale = new Spring(1, Spring.BOUNCY_OMEGA);
    private final Map<String, Spring> hovers = new HashMap<>();
    private final float[] bands = new float[24];
    private final float[] shown = new float[24];
    private Drag drag = Drag.NONE;
    private float dragValue;
    private String lastTitle = "";
    private int mouseX = -1;
    private int mouseY = -1;
    private boolean closed;
    private Column column = Column.UP_NEXT;
    /** Jello Music's "Play from" menu under the source chip (board 07). */
    private boolean sourceMenu;
    private float @Nullable [] emptyButton;

    public NowPlayingScreen() {
        super(SCREEN_NAME);
        this.setListening(false);
        NowPlayingSource source = this.source();
        this.playMorph.snap(source.isPlaying() ? 1 : 0);
        this.artScale.snap(source.isPlaying() || source.strictArt() ? 1 : 0.86F);
        if (this.inHub()) {
            this.open.snap(1);
        } else {
            UxRender.blur();
            this.open.target(1);
        }
    }

    public static void open() {
        UxScreens.open(NowPlayingScreen::new);
    }

    /** The player now: it can change while the screen is open (the source chip). */
    private NowPlayingSource source() {
        return NowPlayingSource.get();
    }

    private @Nullable SpotifySource spotify() {
        return this.source() instanceof SpotifySource s ? s : null;
    }

    /** True when the screen offers the source switch. */
    private static boolean chips() {
        return SpotifyHub.allowed();
    }

    // ---- the Jello Hub ----

    @Override
    public boolean hubZooms() {
        return true;
    }

    @Override
    public HubPage hubPage() {
        return HubPage.MUSIC;
    }

    private boolean inHub() {
        return JelloHub.shown(this);
    }

    // ---- geometry ----

    /** The player's side of the card; the queue has the rest. */
    private float leftW() {
        return this.inHub() ? Math.round(this.cardW() * 0.42F) : LEFT_W;
    }

    private float cardW() {
        if (this.inHub()) {
            return JelloHub.zoomPane().w();
        }
        return Math.min(CARD_W, this.widthA - 60);
    }

    private float cardH() {
        if (this.inHub()) {
            return JelloHub.zoomPane().h();
        }
        return Math.min(CARD_H, this.heightA - 60);
    }

    private float cardX() {
        if (this.inHub()) {
            return JelloHub.zoomPane().x();
        }
        return (this.widthA - this.cardW()) / 2.0F;
    }

    private float cardY() {
        if (this.inHub()) {
            return JelloHub.zoomPane().y();
        }
        return (this.heightA - this.cardH()) / 2.0F;
    }

    private float artTop() {
        return this.cardY() + (chips() ? 66 : 30);
    }

    private float artSize() {
        if (this.inHub()) {
            return Math.max(120, Math.min(this.leftW() - 160, this.cardH() - 332));
        }
        return chips() ? Math.min(208, this.cardH() - 332) : Math.min(232, this.cardH() - 300);
    }

    private float[] scrubRect() {
        float x = this.cardX() + 36, y = this.artTop() + this.artSize() + 92;
        return new float[]{x, y - 8, this.leftW() - 72, 20};
    }

    private float transportY() {
        return this.scrubRect()[1] + 8 + 52 + (chips() ? 12 : 0);
    }

    private float[] volumeRect() {
        float[] s = this.scrubRect();
        return new float[]{s[0] + 30, this.transportY() + 56 - 8, s[2] - 60, 20};
    }

    private float centerX() {
        return this.cardX() + this.leftW() / 2.0F;
    }

    /** name to circle (cx, cy, r) for the round buttons. */
    private Map<String, float[]> buttons() {
        Map<String, float[]> b = new HashMap<>();
        float cx = this.centerX(), cy = this.transportY();
        b.put("prev", new float[]{cx - 68, cy, 22});
        b.put("play", new float[]{cx, cy, 30});
        b.put("next", new float[]{cx + 68, cy, 22});
        b.put("repeat", new float[]{cx - 136, cy, 17});
        if (this.source().supportsShuffle()) {
            b.put("shuffle", new float[]{cx + 136, cy, 17});
        }
        return b;
    }

    /** Whether a transport button takes clicks now (Spotify: Premium, a device that takes commands, and no disallow). */
    private boolean enabled(String name) {
        SpotifySource sp = this.spotify();
        if (sp == null) {
            return true;
        }
        if (!sp.canControl()) {
            return false;
        }
        SpotifyModels.Disallows d = sp.playback().disallows();
        return switch (name) {
            case "prev" -> !d.previous();
            case "next" -> !d.next();
            case "repeat" -> !d.repeat();
            case "shuffle" -> !d.shuffle();
            default -> true;
        };
    }

    /** Spotify hides the volume for devices that have none (phones). */
    private boolean showVolume() {
        SpotifySource sp = this.spotify();
        if (sp == null) {
            return true;
        }
        Device d = sp.playback().device();
        return d != null && d.supportsVolume();
    }

    private float[] likeButton() {
        return new float[]{this.cardX() + this.leftW() - 30 - 20, this.artTop() + this.artSize() + 20 + 14, 11};
    }

    private float[] sourceChip() {
        String label = this.spotify() != null ? "Spotify" : JelloText.t("music.source.jello", "Jello Music");
        float w = 12 + 16 + 6 + UxRender.width(UxRender.LIGHT14, label) + 8 + 8 + 12;
        return new float[]{this.cardX() + 22, this.cardY() + 21, w, 28};
    }

    private String deviceChipLabel() {
        SpotifySource sp = this.spotify();
        Device d = sp == null ? null : sp.playback().device();
        return d == null ? JelloText.t("spotify.device.pick", "Pick a device") : SpotifySource.deviceLabel(d);
    }

    private float[] deviceChip() {
        float w = 12 + 16 + 6 + UxRender.width(UxRender.LIGHT14, this.deviceChipLabel()) + 8 + 8 + 12;
        return new float[]{this.cardX() + this.leftW() - 22 - w, this.cardY() + 21, w, 28};
    }

    private float[] sourceMenuRect() {
        return new float[]{this.cardX() + 22, this.cardY() + 58, this.leftW(), 292};
    }

    private float upNextX() {
        return this.cardX() + this.leftW() + 8;
    }

    private float upNextY() {
        return this.cardY() + 86;
    }

    private float columnRight() {
        return this.cardX() + this.cardW() - 28;
    }

    /** "‹ Up Next" over the Play on / Play from columns. */
    private float[] backLink() {
        return new float[]{this.upNextX() + 20, this.cardY() + 36, 90, 22};
    }

    private float[] refreshLink() {
        return new float[]{this.columnRight() - 70, this.cardY() + 66, 70, 26};
    }

    private float optionsY() {
        return this.cardY() + 112;
    }

    private float[] openSpotifyLink() {
        float w = UxRender.width(UxRender.MEDIUM20, JelloText.t("music.openSpotify", "OPEN SPOTIFY")) * 0.75F + 22;
        return new float[]{this.columnRight() - w, this.cardY() + this.cardH() - 58, w, 28};
    }

    private boolean in(float[] r) {
        return r != null && this.mouseX >= r[0] && this.mouseX <= r[0] + r[2] && this.mouseY >= r[1] && this.mouseY <= r[1] + r[3];
    }

    private static boolean inCircle(float[] c, float x, float y) {
        float dx = x - c[0], dy = y - c[1];
        return dx * dx + dy * dy <= (c[2] + 4) * (c[2] + 4);
    }

    private Spring hover(String key) {
        return this.hovers.computeIfAbsent(key, k -> new Spring(0, Spring.FAST_OMEGA));
    }

    /** The column the right side shows now: with nothing playing on Spotify, the devices (or sources) take it. */
    private Column shownColumn() {
        SpotifySource sp = this.spotify();
        if (sp == null || sp.hasTrack() || this.column != Column.UP_NEXT) {
            return this.column;
        }
        SpotifyRemote r = SpotifyHub.active();
        return r != null && r.connected() ? Column.DEVICES : Column.SOURCES;
    }

    // ---- input ----

    @Override
    public void keyPressed(int key) {
        if (this.closed) {
            return;
        }
        NowPlayingSource source = this.source();
        switch (key) {
            case 256 -> {
                if (this.sourceMenu) {
                    this.sourceMenu = false;
                } else {
                    this.close();
                }
            }
            case 32 -> this.togglePlay();
            case 262 -> source.seek(Math.max(0, source.position()) + 5);
            case 263 -> source.seek(Math.max(0, source.position() - 5));
            case 265 -> source.setVolume(source.volume() + 5);
            case 264 -> source.setVolume(source.volume() - 5);
            case 78 -> source.next();
            case 80 -> source.previous();
            default -> {
            }
        }
    }

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (this.drag == Drag.SCRUB) {
            float[] s = this.scrubRect();
            this.dragValue = clamp01((mouseX - s[0]) / s[2]);
        } else if (this.drag == Drag.VOLUME) {
            float[] v = this.volumeRect();
            this.source().setVolume(Math.round(clamp01((mouseX - v[0]) / v[2]) * 100));
        }
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int button) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        if (this.closed || button != 0) {
            return true;
        }
        float cx = this.cardX(), cy = this.cardY();
        if (mouseX < cx || mouseX > cx + this.cardW() || mouseY < cy || mouseY > cy + this.cardH()) {
            if (this.sourceMenu) {
                this.sourceMenu = false;
            } else if (!this.inHub()) {
                this.close();
            }
            return true;
        }
        if (this.sourceMenu) {
            this.clickSourceMenu();
            return true;
        }
        SpotifySource sp = this.spotify();
        if (chips()) {
            if (this.in(this.sourceChip())) {
                UxRender.sound("click");
                if (sp != null) {
                    this.column = this.column == Column.SOURCES ? Column.UP_NEXT : Column.SOURCES;
                } else {
                    this.sourceMenu = true;
                }
                return true;
            }
            if (sp != null && this.in(this.deviceChip())) {
                UxRender.sound("click");
                this.showDevices(this.shownColumn() != Column.DEVICES);
                return true;
            }
        }
        if (mouseX > cx + this.leftW() && this.clickColumn(sp)) {
            return true;
        }
        NowPlayingSource source = this.source();
        if (!source.hasTrack()) {
            if (this.in(this.emptyButton)) {
                UxRender.sound("click");
                MusicPage.openSettings();
            }
            return true;
        }
        if (sp != null && inCircle(this.likeButton(), mouseX, mouseY)) {
            SpotifyRemote r = SpotifyHub.active();
            Playback p = sp.playback();
            if (r != null && p.hasTrack()) {
                UxRender.sound("click");
                r.setLiked(p.track(), !Boolean.TRUE.equals(r.liked()));
            }
            return true;
        }
        float[] s = this.scrubRect();
        if (this.in(s) && source.duration() > 0 && source.canSeek()) {
            this.drag = Drag.SCRUB;
            this.dragValue = clamp01((mouseX - s[0]) / s[2]);
            return true;
        }
        if (this.showVolume() && source.canSetVolume() && this.in(this.volumeRect())) {
            this.drag = Drag.VOLUME;
            this.updatePanelDimensions(mouseX, mouseY);
            return true;
        }
        for (Map.Entry<String, float[]> e : this.buttons().entrySet()) {
            if (inCircle(e.getValue(), mouseX, mouseY)) {
                if (this.enabled(e.getKey())) {
                    this.press(e.getKey());
                }
                return true;
            }
        }
        return true;
    }

    /** A click in the right-hand column; true when it was used. */
    private boolean clickColumn(@Nullable SpotifySource sp) {
        Column shown = this.shownColumn();
        if (shown != Column.UP_NEXT) {
            if (this.in(this.backLink()) && (sp == null || sp.hasTrack())) {
                UxRender.sound("click");
                this.column = Column.UP_NEXT;
                return true;
            }
            if (shown == Column.DEVICES) {
                SpotifyRemote r = SpotifyHub.active();
                if (this.in(this.refreshLink())) {
                    UxRender.sound("click");
                    if (r != null) {
                        r.refreshDevices();
                    }
                    return true;
                }
                int row = this.optionAt(r == null ? 0 : Math.min(DEVICES, r.devices().size()));
                if (row >= 0 && r != null) {
                    Device d = r.devices().get(row);
                    if (!d.restricted() && !d.active()) {
                        UxRender.sound("click");
                        r.transfer(d.id());
                    }
                    return true;
                }
            } else {
                int row = this.optionAt(2);
                if (row >= 0) {
                    this.pickSource(row == 0 ? MusicSources.JELLO : MusicSources.SPOTIFY);
                    return true;
                }
                if (this.in(this.settingsLink(this.optionsY() + 2 * OPTION_H + 14))) {
                    UxRender.sound("click");
                    MusicPage.openSettings();
                    return true;
                }
            }
            return false;
        }
        if (sp != null && this.in(this.openSpotifyLink())) {
            UxRender.sound("click");
            Playback p = sp.playback();
            String url = p.hasTrack() && !p.track().externalUrl().isEmpty() ? p.track().externalUrl() : OPEN_SPOTIFY;
            SpotifyHub.open(url);
            return true;
        }
        int row = this.upNextRowAt(this.mouseX, this.mouseY);
        if (row >= 0 && (sp == null || sp.canControl())) {
            UxRender.sound("click");
            this.source().playUpNext(row);
            return true;
        }
        return false;
    }

    private void showDevices(boolean show) {
        this.column = show ? Column.DEVICES : Column.UP_NEXT;
        SpotifyRemote r = SpotifyHub.active();
        if (show && r != null) {
            r.refreshDevices();
        }
    }

    private int optionAt(int count) {
        float x = this.upNextX(), y = this.optionsY();
        if (this.mouseX < x + 10 || this.mouseX > this.columnRight() + 18 || this.mouseY < y) {
            return -1;
        }
        int row = (int) ((this.mouseY - y) / OPTION_H);
        return row < count ? row : -1;
    }

    private float[] settingsLink(float y) {
        return new float[]{this.upNextX() + 20, y, 200, 24};
    }

    private void clickSourceMenu() {
        float[] m = this.sourceMenuRect();
        if (!this.in(m)) {
            this.sourceMenu = false;
            return;
        }
        float rowY = m[1] + 42;
        for (int i = 0; i < 2; i++) {
            if (this.in(new float[]{m[0] + 8, rowY + i * 62, m[2] - 16, 58})) {
                this.pickSource(i == 0 ? MusicSources.JELLO : MusicSources.SPOTIFY);
                return;
            }
        }
        if (this.in(new float[]{m[0] + 8, m[1] + 182, m[2] - 16, 30})) {
            UxRender.sound("click");
            this.sourceMenu = false;
            MusicPage.openSettings();
        }
    }

    /** Switches the player; Spotify before it is set up goes to Jello Settings › Music instead. */
    private void pickSource(String id) {
        UxRender.sound("click");
        this.sourceMenu = false;
        this.column = Column.UP_NEXT;
        if (MusicSources.SPOTIFY.equals(id)) {
            SpotifyRemote r = SpotifyHub.active();
            if (r == null || !r.connected()) {
                MusicPage.openSettings();
                return;
            }
        }
        MusicSources.use(id);
    }

    @Override
    public void onClick2(int mouseX, int mouseY, int button) {
        if (this.drag == Drag.SCRUB) {
            this.source().seek(this.dragValue * this.source().duration());
            this.progress.snap(this.dragValue);
        }
        this.drag = Drag.NONE;
        super.onClick2(mouseX, mouseY, button);
    }

    @Override
    public void voidEvent3(float scroll) {
        if (!this.showVolume()) {
            return;
        }
        if (this.in(this.volumeRect()) || this.mouseX < this.cardX() + this.leftW()) {
            this.source().setVolume(this.source().volume() + Math.round(scroll * 5));
        }
    }

    private int upNextRowAt(float x, float y) {
        float ux = this.upNextX(), uy = this.upNextY();
        if (x < ux || x > this.cardX() + this.cardW() - 20 || y < uy) {
            return -1;
        }
        int row = (int) ((y - uy) / ROW_H);
        return row < this.source().upNext(UP_NEXT).size() ? row : -1;
    }

    /** Runs a transport button by name; public for the dev harness. */
    public void press(String name) {
        UxRender.sound("click");
        NowPlayingSource source = this.source();
        switch (name) {
            case "prev" -> source.previous();
            case "next" -> source.next();
            case "play" -> this.togglePlay();
            case "repeat" -> source.setRepeat(switch (source.repeat()) {
                case OFF -> NowPlayingSource.Repeat.ALL;
                case ALL -> NowPlayingSource.Repeat.ONE;
                case ONE -> NowPlayingSource.Repeat.OFF;
            });
            case "shuffle" -> source.setShuffle(!source.shuffle());
            case "devices" -> this.showDevices(true);
            case "sources" -> {
                if (this.spotify() != null) {
                    this.column = Column.SOURCES;
                } else {
                    this.sourceMenu = true;
                }
            }
            default -> {
            }
        }
    }

    private void togglePlay() {
        NowPlayingSource source = this.source();
        if (source.canControl()) {
            source.setPlaying(!source.isPlaying());
        }
    }

    private void close() {
        if (this.inHub()) {
            JelloHub.close();
        } else if (!this.closed) {
            this.closed = true;
            UxScreens.beginClose(this.open);
        }
    }

    // ---- drawing ----

    @Override
    public void draw(float partialTicks) {
        if (this.closed && UxScreens.closeFinished(this, this.open)) {
            return;
        }
        NowPlayingSource source = this.source();
        SpotifySource sp = this.spotify();
        SpotifyRemote remote = sp != null ? SpotifyHub.active() : null;
        if (remote != null) {
            remote.seen(SpotifyRemote.Surface.FULL);
        }
        if (sp == null && this.column != Column.UP_NEXT) {
            this.column = Column.UP_NEXT; // devices and sources are Spotify's; Jello Music picks from the chip's menu
        }
        float o = this.open.get();
        float a = clamp01(o);
        boolean has = source.hasTrack();
        String title = has ? source.title() : "";
        if (!title.equals(this.lastTitle)) {
            this.lastTitle = title;
            this.progress.snap((float) this.fraction());
        }
        boolean playing = has && source.isPlaying();
        this.playMorph.target(playing ? 1 : 0);
        this.artScale.target(playing || sp != null ? 1 : 0.86F);

        if (!this.inHub()) {
            this.drawBackdrop(title, a);
        }

        float cx = this.cardX(), cy = this.cardY(), cw = this.cardW(), ch = this.cardH();
        GL11.glPushMatrix();
        float s = 0.94F + 0.06F * o;
        GL11.glTranslatef(cx + cw / 2, cy + ch / 2, 0);
        GL11.glScalef(s, s, 1);
        GL11.glTranslatef(-cx - cw / 2, -cy - ch / 2, 0);
        if (this.inHub()) {
            UxRender.round(cx, cy, cw, ch, 16, AiLook.tile());
        } else {
            UxRender.shadow(cx, cy, cw, ch, 20, 40, 10, 0.16F * a);
            UxRender.round(cx, cy, cw, ch, 20, alpha(UxRender.WHITE, 0.9F * a));
        }
        this.emptyButton = null;
        if (sp != null) {
            if (has) {
                this.drawPlayer(title, a);
            } else {
                this.drawSpotifyEmpty(remote, a);
            }
            UxRender.rect(cx + this.leftW(), cy + 28, 1, ch - 56, alpha(UxRender.TEXT, 0.07F * a));
            this.drawColumn(a);
        } else if (!has) {
            EmptyState.draw(cx, cy, cw, ch, UxIcons.MUSIC, JelloText.t("music.nowPlaying.empty", "Nothing playing"),
                    JelloText.t("music.nowPlaying.empty.detail", "Pick a playlist in the Jello music player and it will show up here."), null, 0, a);
        } else {
            this.drawPlayer(title, a);
            UxRender.rect(cx + this.leftW(), cy + 28, 1, ch - 56, alpha(UxRender.TEXT, 0.07F * a));
            this.drawColumn(a);
        }
        if (chips()) {
            this.drawChips(a);
        }
        if (this.sourceMenu && sp == null) {
            this.drawSourceMenu(a);
        }
        GL11.glPopMatrix();
    }

    private double fraction() {
        double d = this.source().duration(), p = this.source().position();
        return d > 0 && p >= 0 ? Math.max(0, Math.min(1, p / d)) : 0;
    }

    private static int[] palette(String title) {
        int h = title.hashCode();
        float base = ((h & 0xFFFF) / 65535.0F) * 360;
        return new int[]{hsv(base, 0.55F, 0.95F), hsv(base + 40, 0.5F, 0.9F), hsv(base - 50, 0.45F, 0.95F)};
    }

    private static int hsv(float hue, float sat, float val) {
        return 0xFF000000 | java.awt.Color.HSBtoRGB(((hue % 360) + 360) % 360 / 360.0F, sat, val) & 0xFFFFFF;
    }

    /**
     * Slow-drifting colour washes from the song (art-derived when the player gives art), under a frosted veil. Spotify:
     * colours taken from the art, and never the art itself blurred or stretched (Spotify's design rules).
     */
    private void drawBackdrop(String title, float a) {
        UxRender.rect(0, 0, this.widthA, this.heightA, alpha(UxRender.TEXT, 0.12F * a));
        SpotifySource sp = this.spotify();
        int[] fromArt = sp != null ? sp.palette() : null;
        int[] colors = fromArt != null ? fromArt : palette(title.isEmpty() ? "jello" : title);
        double t = SigmaClock.millis() / 1000.0;
        float w = this.widthA, h = this.heightA, r = Math.max(w, h) * 0.42F;
        for (int i = 0; i < 3; i++) {
            float bx = w * (0.25F + 0.25F * i) + (float) Math.sin(t * 0.13 + i * 2.1) * w * 0.08F;
            float by = h * (0.35F + 0.15F * (i % 2)) + (float) Math.cos(t * 0.11 + i * 1.3) * h * 0.1F;
            UxRender.glow(bx, by, r, alpha(colors[i], 0.5F * a));
        }
        Texture art = sp == null ? this.source().artwork() : null;
        if (art != null) {
            // nine offset, faint copies: a soft-focus art wash rather than an upscaled thumbnail
            float size = Math.max(w, h) * 1.1F;
            for (int i = 0; i < 9; i++) {
                float ox = (i % 3 - 1) * 40, oy = (i / 3 - 1) * 40;
                HudUx.frame(() -> HudUx.image(art, (w - size) / 2 + ox, (h - size) / 2 + oy, size, size, alpha(UxRender.WHITE, 0.05F * a)));
            }
        }
        UxRender.rect(0, 0, w, h, alpha(UxRender.WHITE, 0.28F * a));
    }

    private void drawPlayer(String title, float a) {
        NowPlayingSource source = this.source();
        SpotifySource sp = this.spotify();
        float cx = this.cardX();
        float art = this.artSize();
        float ax = this.centerX() - art / 2, ay = this.artTop();
        Texture texture = source.artwork();
        if (sp != null) {
            // still, 8 px corners, nothing on it
            UxRender.shadow(ax, ay, art, art, 8, 18, 6, 0.16F * a);
            if (texture != null) {
                HudUx.frame(() -> HudUx.image(texture, ax, ay, art, art, 8.0F, alpha(UxRender.WHITE, a)));
            } else {
                UxRender.round(ax, ay, art, art, 8, alpha(UxRender.TEXT, 0.08F * a));
            }
        } else {
            float sc = this.artScale.get();
            float sa = art * sc, sx = ax + (art - sa) / 2, sy = ay + (art - sa) / 2;
            UxRender.shadow(sx, sy, sa, sa, 12, 22 * sc, 8 * sc, (0.1F + 0.12F * sc) * a);
            if (texture != null) {
                UxRender.round(sx, sy, sa, sa, 12, alpha(UxRender.WHITE, a));
                HudUx.frame(() -> HudUx.image(texture, sx, sy, sa, sa, 0.0F, alpha(UxRender.WHITE, a)));
            } else {
                this.drawGeneratedArt(sx, sy, sa, title, a);
            }
        }

        float ty = ay + art + 20;
        int titleW = (int) this.leftW() - 72 - (sp != null ? 30 : 0);
        UxRender.textFit(UxRender.MEDIUM25, cx + 36, ty, title, titleW, alpha(UxRender.TEXT, 0.88F * a));
        String artist = source.artist();
        UxRender.textFit(UxRender.LIGHT20, cx + 36, ty + 30, artist.isEmpty() ? JelloText.t("music.source.jello", "Jello Music") : artist,
                (int) this.leftW() - 72, alpha(UxRender.ACCENT, 0.9F * a));
        if (sp != null) {
            this.drawLike(a);
        }

        // scrubber (Spotify: read-only where Spotify won't seek)
        float[] s = this.scrubRect();
        boolean seekable = source.duration() > 0 && source.canSeek();
        float hs = this.scrubHover.target(seekable && (this.in(s) || this.drag == Drag.SCRUB) ? 1 : 0).get();
        float f = this.drag == Drag.SCRUB ? this.dragValue : this.progress.target((float) this.fraction()).get();
        float barY = s[1] + 10, barH = 4 + 3 * hs;
        UxRender.round(s[0], barY - barH / 2, s[2], barH, barH / 2, alpha(UxRender.TEXT, 0.1F * a));
        UxRender.round(s[0], barY - barH / 2, Math.max(barH, s[2] * f), barH, barH / 2, alpha(UxRender.mix(UxRender.TEXT, UxRender.ACCENT, 0.3F + 0.7F * hs), 0.6F * a + 0.4F * a * hs));
        if (hs > 0.01F) {
            UxRender.circle(s[0] + s[2] * f, barY, 7 * hs, alpha(UxRender.WHITE, a * hs));
            UxRender.circle(s[0] + s[2] * f, barY, 4.5F * hs, alpha(UxRender.ACCENT, a * hs));
        }
        double d = source.duration();
        double pos = this.drag == Drag.SCRUB ? this.dragValue * d : source.position();
        UxRender.tabular(UxRender.LIGHT14, s[0], barY + 10, time(pos), alpha(UxRender.TEXT, 0.45F * a));
        UxRender.tabularRight(UxRender.LIGHT14, s[0] + s[2], barY + 10, d > 0 ? "-" + time(Math.max(0, d - pos)) : "--:--", alpha(UxRender.TEXT, 0.45F * a));

        // transport (Spotify: dimmed when Spotify won't take the command)
        for (Map.Entry<String, float[]> e : this.buttons().entrySet()) {
            float[] c = e.getValue();
            String name = e.getKey();
            boolean enabled = this.enabled(name);
            float dim = enabled ? 1 : 0.3F;
            float h = this.hover(name).target(enabled && inCircle(c, this.mouseX, this.mouseY) ? 1 : 0).get();
            if ("play".equals(name)) {
                UxRender.shadow(c[0] - c[2], c[1] - c[2], c[2] * 2, c[2] * 2, c[2], 12, 4, (0.18F + 0.08F * h) * a * dim);
                UxRender.circle(c[0], c[1], c[2] + 1.5F * h, alpha(UxRender.mix(UxRender.ACCENT, 0xFF000000, 0.08F * h), a * (enabled ? 1 : 0.4F)));
                float m = this.playMorph.get();
                if (m < 0.98F) {
                    UxIcons.PLAY.draw(c[0] + 1.5F, c[1], 26 * (1 - m), alpha(UxRender.WHITE, a * (1 - m)));
                }
                if (m > 0.02F) {
                    UxIcons.PAUSE.draw(c[0], c[1], 26 * m, alpha(UxRender.WHITE, a * m));
                }
                continue;
            }
            boolean on = switch (name) {
                case "repeat" -> source.repeat() != NowPlayingSource.Repeat.OFF;
                case "shuffle" -> source.shuffle();
                default -> false;
            };
            if (h > 0.01F || on) {
                UxRender.circle(c[0], c[1], c[2], alpha(on ? UxRender.ACCENT : UxRender.TEXT, (on ? 0.12F : 0.06F * h) * a * dim));
            }
            UxIcons icon = switch (name) {
                case "prev" -> UxIcons.PREV;
                case "next" -> UxIcons.NEXT;
                case "repeat" -> source.repeat() == NowPlayingSource.Repeat.ONE ? UxIcons.REPEAT_ONE : UxIcons.REPEAT;
                default -> UxIcons.SHUFFLE;
            };
            int color = on ? UxRender.ACCENT : UxRender.TEXT;
            float size = "prev".equals(name) || "next".equals(name) ? 24 : 17;
            icon.draw(c[0], c[1], size, alpha(color, (on ? 1 : 0.7F + 0.2F * h) * a * dim));
        }

        // volume (Spotify: hidden for devices without one)
        if (!this.showVolume()) {
            return;
        }
        float[] v = this.volumeRect();
        boolean vol = source.canSetVolume();
        float hv = this.volumeHover.target(vol && (this.in(v) || this.drag == Drag.VOLUME) ? 1 : 0).get();
        float vd = vol ? 1 : 0.4F;
        float vf = source.volume() / 100.0F;
        float vy = v[1] + 10, vh = 4 + 2 * hv;
        UxIcons.VOLUME.draw(v[0] - 20, vy, 15, alpha(UxRender.TEXT, 0.4F * a));
        UxRender.round(v[0], vy - vh / 2, v[2], vh, vh / 2, alpha(UxRender.TEXT, 0.1F * a));
        UxRender.round(v[0], vy - vh / 2, Math.max(vh, v[2] * vf), vh, vh / 2, alpha(UxRender.mix(UxRender.TEXT, UxRender.ACCENT, hv), (0.45F + 0.4F * hv) * a * vd));
        UxRender.circle(v[0] + v[2] * vf, vy, 6 + hv, alpha(UxRender.WHITE, a * vd));
        UxRender.roundStroke(v[0] + v[2] * vf - 6 - hv, vy - 6 - hv, 12 + 2 * hv, 12 + 2 * hv, 6 + hv, 1, alpha(UxRender.TEXT, 0.12F * a));
        UxRender.tabularRight(UxRender.LIGHT14, v[0] + v[2] + 32, vy - UxRender.height(UxRender.LIGHT14) / 2.0F, String.valueOf(source.volume()),
                alpha(UxRender.TEXT, 0.4F * a));
    }

    /** The "+" beside the title: adds the song to Liked Songs; a filled tick once it is there. */
    private void drawLike(float a) {
        SpotifyRemote r = SpotifyHub.active();
        Boolean liked = r == null ? null : r.liked();
        float[] b = this.likeButton();
        float h = this.hover("like").target(inCircle(b, this.mouseX, this.mouseY) ? 1 : 0).get();
        if (Boolean.TRUE.equals(liked)) {
            UxRender.circle(b[0], b[1], b[2], alpha(UxRender.ACCENT, a));
            UxIcons.CHECK.draw(b[0], b[1], 12, alpha(UxRender.WHITE, a));
        } else {
            float k = liked == null ? 0.35F : 0.7F + 0.3F * h;
            UxRender.roundStroke(b[0] - b[2], b[1] - b[2], b[2] * 2, b[2] * 2, b[2], 1.5F, alpha(UxRender.TEXT, k * a));
            UxIcons.PLUS.draw(b[0], b[1], 11, alpha(UxRender.TEXT, k * a));
        }
    }

    /** Spotify with nothing to show: why, in the left column; the devices (or sources) beside it. */
    private void drawSpotifyEmpty(@Nullable SpotifyRemote r, float a) {
        float cx = this.cardX(), cy = this.cardY() + 50;
        String title;
        String body;
        String button = null;
        SpotifyRemote.State state = r == null ? SpotifyRemote.State.NEEDS_SETUP : r.state();
        if (r == null || !r.connected()) {
            title = JelloText.t("spotify.empty.notConnected", "Spotify isn't connected");
            body = JelloText.t("spotify.empty.notConnected.detail", "Set it up in Jello Settings › Music.");
            button = JelloText.t("spotify.empty.openSettings", "Music settings");
        } else if (state == SpotifyRemote.State.OFFLINE) {
            title = JelloText.t("spotify.empty.offline", "Can't reach Spotify");
            body = JelloText.t("spotify.empty.offline.detail", "Jello tries again in a moment.");
        } else {
            title = JelloText.t("spotify.empty.nothing", "Nothing playing on Spotify");
            body = JelloText.t("spotify.empty.nothing.detail", "Start a song in Spotify on any device, or pick a device to play on.");
        }
        float hover = this.hover("empty").target(this.in(this.emptyButton) ? 1 : 0).get();
        this.emptyButton = EmptyState.draw(cx, cy, this.leftW(), this.cardH() - 80, UxIcons.MUSIC, title, body, button, hover, a);
    }

    /** No artwork: a gradient tile from the song's colours, a music glyph and a live spectrum along the bottom. */
    private void drawGeneratedArt(float x, float y, float size, String title, float a) {
        int[] c = palette(title);
        UxRender.round(x, y, size, size, 12, alpha(c[0], a));
        UxRender.clip(x, y, size, size);
        UxRender.circle(x + size * 0.85F, y + size * 0.2F, size * 0.55F, alpha(c[1], 0.7F * a));
        UxRender.circle(x + size * 0.1F, y + size * 0.95F, size * 0.5F, alpha(c[2], 0.65F * a));
        UxRender.unclip();
        UxIcons.MUSIC.draw(x + size / 2, y + size * 0.4F, size * 0.3F, alpha(UxRender.WHITE, 0.92F * a));
        boolean live = this.source().spectrum(this.bands);
        int n = this.bands.length;
        float gap = 3, bw = (size - 36 - gap * (n - 1)) / n;
        for (int i = 0; i < n; i++) {
            float target = live ? this.bands[i] : 0.04F;
            this.shown[i] += (target - this.shown[i]) * 0.35F;
            float bh = Math.max(3, this.shown[i] * size * 0.22F);
            UxRender.round(x + 18 + i * (bw + gap), y + size - 18 - bh, bw, bh, Math.min(bw / 2, 2), alpha(UxRender.WHITE, 0.75F * a));
        }
    }

    // ---- chips and menus ----

    private void drawChips(float a) {
        SpotifySource sp = this.spotify();
        float[] c = this.sourceChip();
        float h = this.hover("chip.source").target(this.in(c) || this.sourceMenu || this.column == Column.SOURCES ? 1 : 0).get();
        UxRender.round(c[0], c[1], c[2], c[3], c[3] / 2, alpha(UxRender.TEXT, (0.05F + 0.04F * h) * a));
        float iy = c[1] + c[3] / 2;
        if (sp != null) {
            HudUx.frame(() -> SpotifyMarks.drawIcon(HudUx.canvas(), c[0] + 12 + 8, iy, 16, a));
        } else {
            UxIcons.MUSIC.draw(c[0] + 12 + 8, iy, 14, alpha(UxRender.ACCENT, a));
        }
        String label = sp != null ? "Spotify" : JelloText.t("music.source.jello", "Jello Music");
        UxRender.text(UxRender.LIGHT14, c[0] + 34, iy - UxRender.height(UxRender.LIGHT14) / 2.0F, label, alpha(UxRender.TEXT, 0.85F * a));
        chevron(c[0] + c[2] - 16, iy, alpha(UxRender.TEXT, 0.5F * a));
        if (sp == null) {
            return;
        }
        float[] d = this.deviceChip();
        boolean open = this.shownColumn() == Column.DEVICES;
        float dh = this.hover("chip.device").target(this.in(d) || open ? 1 : 0).get();
        UxRender.round(d[0], d[1], d[2], d[3], d[3] / 2, alpha(open ? UxRender.ACCENT : UxRender.TEXT, (open ? 0.1F : 0.05F + 0.04F * dh) * a));
        Device device = sp.playback().device();
        int ink = open ? UxRender.ACCENT : UxRender.TEXT;
        deviceIcon(device == null ? "" : device.type(), d[0] + 12 + 8, d[1] + d[3] / 2, 0.75F, alpha(ink, 0.8F * a));
        UxRender.text(UxRender.LIGHT14, d[0] + 34, d[1] + d[3] / 2 - UxRender.height(UxRender.LIGHT14) / 2.0F, this.deviceChipLabel(),
                alpha(ink, 0.85F * a));
        chevron(d[0] + d[2] - 16, d[1] + d[3] / 2, alpha(ink, 0.5F * a));
    }

    /** "Play from" under the source chip, for Jello Music (board 07). Spotify's art is never covered: it uses the column. */
    private void drawSourceMenu(float a) {
        float[] m = this.sourceMenuRect();
        UxRender.shadow(m[0], m[1], m[2], m[3], 14, 24, 8, 0.18F * a);
        UxRender.round(m[0], m[1], m[2], m[3], 14, alpha(UxRender.WHITE, a));
        UxRender.text(UxRender.LIGHT12, m[0] + 18, m[1] + 16, JelloText.t("music.playFrom.caps", "PLAY FROM"), alpha(UxRender.TEXT, 0.5F * a));
        float rowY = m[1] + 42;
        for (int i = 0; i < 2; i++) {
            this.drawSourceOption(i, m[0] + 8, rowY + i * 62, m[2] - 16, 58, a);
        }
        UxRender.hairline(m[0] + 8, m[1] + 176, m[2] - 16, alpha(UxRender.TEXT, 0.08F * a));
        float[] link = {m[0] + 8, m[1] + 182, m[2] - 16, 30};
        float h = this.hover("menu.settings").target(this.in(link) ? 1 : 0).get();
        UxRender.text(UxRender.LIGHT18, m[0] + 18, m[1] + 188, JelloText.t("music.settings.link", "Music settings…"),
                alpha(UxRender.mix(UxRender.TEXT, UxRender.ACCENT, h), 0.85F * a));
        float ny = m[1] + 224;
        for (String line : EmptyState.wrap(note(), (int) m[2] - 36)) {
            UxRender.text(UxRender.LIGHT12, m[0] + 18, ny, line, alpha(UxRender.TEXT, 0.45F * a));
            ny += UxRender.height(UxRender.LIGHT12) + 4;
        }
    }

    private static String note() {
        return JelloText.t("music.playFrom.note",
                "One source plays at a time. Switching pauses the other one; nothing from Spotify is ever shown in a Jello Music list.");
    }

    /** One of the two sources, as a row: icon box, name, what it is or its state, and a tick on the one in use. */
    private void drawSourceOption(int index, float x, float y, float w, float h, float a) {
        boolean spotifyRow = index == 1;
        boolean chosen = spotifyRow == (this.spotify() != null);
        float hov = this.hover("source" + index).target(this.in(new float[]{x, y, w, h}) ? 1 : 0).get();
        if (chosen || hov > 0.01F) {
            UxRender.round(x, y, w, h, 10, alpha(UxRender.ACCENT, (chosen ? 0.1F : 0.05F * hov) * a));
        }
        float ix = x + 10, iy = y + (h - 38) / 2;
        if (spotifyRow) {
            UxRender.round(ix, iy, 38, 38, 9, alpha(UxRender.TEXT, 0.05F * a));
            HudUx.frame(() -> SpotifyMarks.drawIcon(HudUx.canvas(), ix + 19, iy + 19, 22, a));
        } else {
            UxRender.round(ix, iy, 38, 38, 9, alpha(UxRender.ACCENT, a));
            UxIcons.MUSIC.draw(ix + 19, iy + 19, 18, alpha(UxRender.WHITE, a));
        }
        String name = spotifyRow ? "Spotify" : JelloText.t("music.source.jello", "Jello Music");
        UxRender.text(UxRender.LIGHT20, x + 60, y + 8, name, alpha(UxRender.TEXT, 0.88F * a));
        UxRender.textFit(UxRender.LIGHT14, x + 60, y + 33, spotifyRow ? spotifyState() : JelloText.t("music.source.jello.detail",
                "YouTube channels, played inside Jello"), (int) w - 100, alpha(UxRender.TEXT, 0.5F * a));
        if (chosen) {
            UxIcons.CHECK.draw(x + w - 24, y + h / 2, 14, alpha(UxRender.ACCENT, a));
        }
    }

    /** "Connected · plays on This PC", "Not set up", "Signed out"... for the Spotify row. */
    private static String spotifyState() {
        SpotifyRemote r = SpotifyHub.active();
        if (r == null) {
            return "";
        }
        return switch (r.state()) {
            case NEEDS_SETUP -> JelloText.t("spotify.state.needsSetup", "Not set up yet · opens Music settings");
            case SIGNED_OUT -> JelloText.t("spotify.state.signedOut", "Signed out · opens Music settings");
            case SIGNING_IN -> JelloText.t("spotify.state.signingIn", "Signing in…");
            default -> {
                Device d = r.playback().device();
                yield d == null ? JelloText.t("spotify.state.connected", "Connected")
                        : JelloText.t("spotify.state.connectedOn", "Connected · plays on {0}", SpotifySource.deviceLabel(d));
            }
        };
    }

    // ---- the right-hand column ----

    private void drawColumn(float a) {
        switch (this.shownColumn()) {
            case DEVICES -> this.drawDevices(a);
            case SOURCES -> this.drawSources(a);
            default -> this.drawUpNext(a);
        }
        if (this.spotify() != null) {
            float x = this.upNextX() + 20, y = this.cardY() + this.cardH() - 58;
            HudUx.frame(() -> SpotifyMarks.logo(HudUx.canvas(), HudLook.text(), x, y, 28, 0.85F * a, false));
        }
    }

    /** "‹ Up Next" and the column's title. */
    private void drawColumnHead(String title, float a) {
        SpotifySource sp = this.spotify();
        float x = this.upNextX() + 20, y = this.cardY() + 34;
        if (sp == null || sp.hasTrack()) {
            float[] back = this.backLink();
            float h = this.hover("back").target(this.in(back) ? 1 : 0).get();
            int ink = alpha(UxRender.ACCENT, (0.85F + 0.15F * h) * a);
            UxIcons.CHEVRON_LEFT.draw(x + 4, back[1] + back[3] / 2, 11, ink);
            UxRender.text(UxRender.LIGHT14, x + 16, back[1] + (back[3] - UxRender.height(UxRender.LIGHT14)) / 2, JelloText.t("music.upNext", "Up Next"), ink);
        }
        UxRender.text(UxRender.MEDIUM25, x, y + 30, title, alpha(UxRender.TEXT, 0.88F * a));
    }

    /** "Play on": Spotify Connect devices; picking one moves the song there (board 09). */
    private void drawDevices(float a) {
        this.drawColumnHead(JelloText.t("spotify.playOn", "Play on"), a);
        SpotifyRemote r = SpotifyHub.active();
        float[] refresh = this.refreshLink();
        boolean busy = r != null && r.busy("devices");
        float rh = this.hover("refresh").target(this.in(refresh) ? 1 : 0).get();
        int ink = alpha(UxRender.ACCENT, (busy ? 0.5F : 0.85F + 0.15F * rh) * a);
        float ry = refresh[1] + refresh[3] / 2;
        String label = JelloText.t("spotify.refresh", "Refresh");
        float lw = UxRender.width(UxRender.LIGHT14, label);
        UxIcons.RESTART.draw(this.columnRight() - lw - 12, ry, 12, ink);
        UxRender.text(UxRender.LIGHT14, this.columnRight() - lw, ry - UxRender.height(UxRender.LIGHT14) / 2.0F, label, ink);

        List<Device> devices = r == null ? List.of() : r.devices();
        float x = this.upNextX() + 10, right = this.columnRight() + 18, y = this.optionsY();
        int shown = Math.min(DEVICES, devices.size());
        int hoverRow = this.optionAt(shown);
        for (int i = 0; i < shown; i++) {
            Device d = devices.get(i);
            float rowY = y + i * OPTION_H;
            float h = this.hover("device" + i).target(i == hoverRow && !d.restricted() ? 1 : 0).get();
            if (d.active() || h > 0.01F) {
                UxRender.round(x, rowY, right - x, OPTION_H - 4, 10, alpha(UxRender.ACCENT, (d.active() ? 0.1F : 0.05F * h) * a));
            }
            float dim = d.restricted() ? 0.45F : 1;
            int name = d.active() ? UxRender.ACCENT : UxRender.TEXT;
            deviceIcon(d.type(), x + 26, rowY + (OPTION_H - 4) / 2, 1, alpha(name, 0.7F * dim * a));
            UxRender.textFit(UxRender.LIGHT20, x + 54, rowY + 8, SpotifySource.deviceLabel(d), (int) (right - x - 100), alpha(name, 0.88F * dim * a));
            UxRender.textFit(UxRender.LIGHT14, x + 54, rowY + 32, deviceLine(d), (int) (right - x - 100), alpha(UxRender.TEXT, 0.5F * dim * a));
            if (d.active()) {
                UxIcons.CHECK.draw(right - 26, rowY + (OPTION_H - 4) / 2, 14, alpha(UxRender.ACCENT, a));
            }
            if (i < shown - 1 && !d.active() && !devices.get(i + 1).active()) {
                UxRender.hairline(x + 54, rowY + OPTION_H - 2, right - x - 64, alpha(UxRender.TEXT, 0.06F * a));
            }
        }
        float ty = y + Math.max(1, shown) * OPTION_H + 18;
        if (devices.isEmpty()) {
            UxRender.text(UxRender.LIGHT18, x + 10, y + 8, busy ? JelloText.t("spotify.devices.looking", "Looking for devices…")
                    : JelloText.t("spotify.devices.none", "No devices found"), alpha(UxRender.TEXT, 0.6F * a));
        }
        String help = JelloText.t("spotify.devices.help",
                "Don't see a device? Open Spotify on it, then press Refresh. Switching moves the song there; the music always plays in Spotify, never inside Jello.");
        for (String line : EmptyState.wrap(help, (int) (right - x - 20))) {
            UxRender.text(UxRender.LIGHT14, x + 10, ty, line, alpha(UxRender.TEXT, 0.55F * a));
            ty += UxRender.height(UxRender.LIGHT14) + 5;
        }
    }

    /** What kind of device it is, and whether it plays now (board 09). */
    private static String deviceLine(Device d) {
        if (d.restricted()) {
            return JelloText.t("spotify.device.restricted", "Can't be controlled from Jello");
        }
        String kind = switch (d.type().toLowerCase(java.util.Locale.ROOT)) {
            case "computer", "smartphone", "tablet" -> JelloText.t("spotify.device.app", "Spotify app");
            case "speaker" -> JelloText.t("spotify.device.speaker", "Spotify Connect speaker");
            case "tv", "castvideo", "stb" -> JelloText.t("spotify.device.tv", "Spotify Connect TV");
            default -> JelloText.t("spotify.device.connect", "Spotify Connect device");
        };
        SpotifyRemote r = SpotifyHub.active();
        boolean playingHere = d.active() && r != null && r.playback().hasTrack() && r.playback().playing();
        return playingHere ? JelloText.t("spotify.device.playingNow", "{0} · playing now", kind) : kind;
    }

    /** "Play from" in the column while Spotify plays, so the menu never covers Spotify's art. */
    private void drawSources(float a) {
        this.drawColumnHead(JelloText.t("music.playFrom", "Play from"), a);
        float x = this.upNextX() + 10, w = this.columnRight() + 18 - x, y = this.optionsY();
        for (int i = 0; i < 2; i++) {
            this.drawSourceOption(i, x, y + i * OPTION_H, w, OPTION_H - 4, a);
        }
        float ly = y + 2 * OPTION_H + 14;
        float[] link = this.settingsLink(ly);
        float h = this.hover("column.settings").target(this.in(link) ? 1 : 0).get();
        UxRender.text(UxRender.LIGHT18, x + 10, ly, JelloText.t("music.settings.link", "Music settings…"),
                alpha(UxRender.mix(UxRender.TEXT, UxRender.ACCENT, h), 0.85F * a));
        float ny = ly + 38;
        for (String line : EmptyState.wrap(note(), (int) w - 20)) {
            UxRender.text(UxRender.LIGHT14, x + 10, ny, line, alpha(UxRender.TEXT, 0.5F * a));
            ny += UxRender.height(UxRender.LIGHT14) + 5;
        }
    }

    private void drawUpNext(float a) {
        SpotifySource sp = this.spotify();
        float x = this.upNextX(), y = this.cardY() + 34;
        float right = this.columnRight();
        UxRender.text(UxRender.MEDIUM20, x + 20, y, JelloText.t("music.upNext", "Up Next"), alpha(UxRender.TEXT, 0.85F * a));
        List<NowPlayingSource.Track> next = this.source().upNext(UP_NEXT);
        String count;
        if (sp != null) {
            count = fromLine(sp.playback());
        } else {
            count = next.isEmpty() ? "" : next.size() == 1 ? JelloText.t("music.upNext.one", "1 song")
                    : JelloText.t("music.upNext.many", "{0} songs", next.size());
        }
        UxRender.tabularRight(UxRender.LIGHT14, right, y + 4, count, alpha(UxRender.TEXT, 0.4F * a));
        float ry = this.upNextY();
        if (sp != null) {
            this.drawOpenSpotify(a);
        }
        if (next.isEmpty()) {
            EmptyState.draw(x, ry, right - x, this.cardY() + this.cardH() - ry - (sp != null ? 80 : 30), UxIcons.LIST,
                    JelloText.t("music.upNext.empty", "Queue is empty"), JelloText.t("music.upNext.empty.detail", "Songs after this one appear here."),
                    null, 0, a);
            return;
        }
        List<SpotifyModels.Track> art = sp != null ? sp.upNextTracks(UP_NEXT) : List.of();
        boolean playable = sp == null || sp.canControl();
        int hoverRow = playable ? this.upNextRowAt(this.mouseX, this.mouseY) : -1;
        for (int i = 0; i < next.size(); i++) {
            NowPlayingSource.Track track = next.get(i);
            float h = this.hover("row" + i).target(i == hoverRow ? 1 : 0).get();
            float rowY = ry + i * ROW_H;
            if (h > 0.01F) {
                UxRender.round(x + 10, rowY + 2, right - x + 8, ROW_H - 4, 10, alpha(UxRender.TEXT, 0.045F * h * a));
            }
            String raw = track.title();
            int dash = sp != null ? -1 : raw.indexOf(" - ");
            String t = dash > 0 ? raw.substring(dash + 3) : raw;
            String artist = !track.artist().isEmpty() ? track.artist() : dash > 0 ? raw.substring(0, dash) : "";
            float chip = 36;
            float chipY = rowY + (ROW_H - chip) / 2;
            if (sp != null) {
                // the song's own art, 4 px corners; the hover "play" sits at the row's end, never on the art
                Texture texture = i < art.size() ? SpotifyArt.texture(art.get(i).artUrl(64)) : null;
                if (texture != null) {
                    HudUx.frame(() -> HudUx.image(texture, x + 20, chipY, chip, chip, 4.0F, alpha(UxRender.WHITE, a)));
                } else {
                    UxRender.round(x + 20, chipY, chip, chip, 4, alpha(UxRender.TEXT, 0.08F * a));
                }
            } else {
                int[] c = palette(t);
                UxRender.round(x + 20, chipY, chip, chip, 7, alpha(c[0], a));
                if (h > 0.01F) {
                    UxRender.round(x + 20, chipY, chip, chip, 7, alpha(0xFF000000, 0.25F * h * a));
                    UxIcons.PLAY.draw(x + 20 + chip / 2 + 1, rowY + ROW_H / 2, 14, alpha(UxRender.WHITE, h * a));
                } else {
                    UxIcons.MUSIC.draw(x + 20 + chip / 2, rowY + ROW_H / 2, 15, alpha(UxRender.WHITE, 0.9F * a));
                }
            }
            float tx = x + 20 + chip + 14;
            int maxW = (int) (right - tx - 60);
            UxRender.textFit(UxRender.LIGHT18, tx, rowY + 8, t, maxW, alpha(UxRender.TEXT, 0.8F * a));
            UxRender.textFit(UxRender.LIGHT14, tx, rowY + 28, artist, maxW, alpha(UxRender.TEXT, 0.45F * a));
            if (sp != null && h > 0.01F) {
                UxIcons.PLAY.draw(right - 10, rowY + ROW_H / 2, 14, alpha(UxRender.ACCENT, h * a));
            } else if (track.durationSeconds() > 0) {
                UxRender.tabularRight(UxRender.LIGHT14, right, rowY + 18, time(track.durationSeconds()), alpha(UxRender.TEXT, 0.4F * a));
            }
            if (i < next.size() - 1) {
                UxRender.hairline(tx, rowY + ROW_H - 0.5F, right - tx, alpha(UxRender.TEXT, 0.06F * a));
            }
        }
    }

    /** "From Liked Songs", "From Harbour Hours"... over Spotify's Up Next. */
    private static String fromLine(Playback p) {
        if (!p.hasTrack()) {
            return "";
        }
        String type = p.contextType() == null ? "" : p.contextType();
        String uri = p.contextUri() == null ? "" : p.contextUri();
        if (type.equals("collection") || uri.endsWith(":collection")) {
            return JelloText.t("spotify.from.liked", "From Liked Songs");
        }
        return switch (type) {
            case "album" -> JelloText.t("spotify.from", "From {0}", p.track().album());
            case "artist" -> JelloText.t("spotify.from", "From {0}", p.track().artistLine());
            case "playlist" -> JelloText.t("spotify.from.playlist", "From a playlist");
            case "show" -> JelloText.t("spotify.from", "From {0}", p.track().artistLine());
            default -> "";
        };
    }

    /** "OPEN SPOTIFY ↗" at the column's foot: opens the song in Spotify (Spotify's attribution rules). */
    private void drawOpenSpotify(float a) {
        float[] l = this.openSpotifyLink();
        float h = this.hover("open").target(this.in(l) ? 1 : 0).get();
        int ink = alpha(UxRender.mix(UxRender.ACCENT, 0xFF000000, 0.12F * h), a);
        float ty = l[1] + (l[3] - UxRender.height(UxRender.LIGHT14)) / 2;
        String label = JelloText.t("music.openSpotify", "OPEN SPOTIFY");
        float x = l[0];
        for (int i = 0; i < label.length(); i++) {
            // letter-spaced capitals, as Spotify's link text is shown
            String ch = String.valueOf(label.charAt(i));
            UxRender.text(UxRender.LIGHT14, x, ty, ch, ink);
            UxRender.text(UxRender.LIGHT14, x + 0.4F, ty, ch, ink);
            x += UxRender.width(UxRender.LIGHT14, ch) + 1.6F;
        }
        float ex = x + 10, ey = l[1] + l[3] / 2;
        UxRender.roundStroke(ex - 5, ey - 4, 9, 9, 1.5F, 1.3F, ink);
        UxRender.line(ex, ey, ex + 6, ey - 6, 1.4F, ink, true);
        UxRender.polyline(new float[]{ex + 2, ey - 6, ex + 6, ey - 6, ex + 6, ey - 2}, 1.4F, ink);
    }

    // ---- small drawings ----

    private static void chevron(float cx, float cy, int color) {
        UxRender.polyline(new float[]{cx - 4, cy - 2, cx, cy + 2, cx + 4, cy - 2}, 1.5F, color);
    }

    /** A line drawing of a Spotify Connect device by its type, about 20 px at scale 1. */
    private static void deviceIcon(String type, float cx, float cy, float s, int color) {
        float t = 1.5F;
        switch (type.toLowerCase(java.util.Locale.ROOT)) {
            case "computer" -> {
                UxRender.roundStroke(cx - 9 * s, cy - 7 * s, 18 * s, 12 * s, 2 * s, t, color);
                UxRender.line(cx - 11 * s, cy + 7 * s, cx + 11 * s, cy + 7 * s, t, color, true);
            }
            case "smartphone", "tablet" -> {
                UxRender.roundStroke(cx - 5 * s, cy - 9 * s, 10 * s, 18 * s, 2.5F * s, t, color);
                UxRender.line(cx - 1.5F * s, cy + 6 * s, cx + 1.5F * s, cy + 6 * s, t, color, true);
            }
            case "speaker" -> {
                UxRender.roundStroke(cx - 6 * s, cy - 9 * s, 12 * s, 18 * s, 2.5F * s, t, color);
                UxRender.roundStroke(cx - 3 * s, cy - 1 * s, 6 * s, 6 * s, 3 * s, t, color);
                UxRender.circle(cx, cy - 5 * s, 1.2F * s, color);
            }
            default -> {
                UxRender.roundStroke(cx - 10 * s, cy - 8 * s, 20 * s, 13 * s, 2 * s, t, color);
                UxRender.line(cx - 5 * s, cy + 8 * s, cx + 5 * s, cy + 8 * s, t, color, true);
            }
        }
    }

    static String time(double seconds) {
        if (seconds < 0) {
            return "--:--";
        }
        int s = (int) seconds;
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }

    private static float clamp01(float v) {
        return Math.max(0, Math.min(1, v));
    }

    @Override
    public int getFPS() {
        return 60;
    }
}
