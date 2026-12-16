package com.mentalfrostbyte.jello.gui.impl.jello.ux.music;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.elements.impl.critical.Screen;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.tour.EmptyState;
import org.newdawn.slick.opengl.Texture;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;

/**
 * Now Playing, Apple Music style: the album art (or colours drawn from the song) washed across a frosted backdrop,
 * a card with the art, title, a seekable scrubber with tabular times, transport, repeat/shuffle and volume, and the
 * Up Next list beside it. Everything goes through {@link NowPlayingSource}. Keys: Space play/pause, Left/Right seek
 * 5 s, Up/Down volume, N/P next/previous, Esc close.
 */
public class NowPlayingScreen extends Screen {
    public static final String SCREEN_NAME = "Now Playing";
    private static final float CARD_W = 880;
    private static final float CARD_H = 540;
    private static final float LEFT_W = 380;
    private static final float ROW_H = 52;
    private static final int UP_NEXT = 6;

    private enum Drag {NONE, SCRUB, VOLUME}

    private final NowPlayingSource source = NowPlayingSource.get();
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

    public NowPlayingScreen() {
        super(SCREEN_NAME);
        this.setListening(false);
        this.playMorph.snap(this.source.isPlaying() ? 1 : 0);
        this.artScale.snap(this.source.isPlaying() ? 1 : 0.86F);
        UxRender.blur();
        this.open.target(1);
    }

    public static void open() {
        UxScreens.open(NowPlayingScreen::new);
    }

    // ---- geometry ----

    private float cardW() {
        return Math.min(CARD_W, this.widthA - 60);
    }

    private float cardH() {
        return Math.min(CARD_H, this.heightA - 60);
    }

    private float cardX() {
        return (this.widthA - this.cardW()) / 2.0F;
    }

    private float cardY() {
        return (this.heightA - this.cardH()) / 2.0F;
    }

    private float artSize() {
        return Math.min(232, this.cardH() - 300);
    }

    private float[] scrubRect() {
        float x = this.cardX() + 36, y = this.cardY() + 30 + this.artSize() + 92;
        return new float[]{x, y - 8, LEFT_W - 72, 20};
    }

    private float transportY() {
        return this.scrubRect()[1] + 8 + 52;
    }

    private float[] volumeRect() {
        float[] s = this.scrubRect();
        return new float[]{s[0] + 30, this.transportY() + 56 - 8, s[2] - 60, 20};
    }

    private float centerX() {
        return this.cardX() + LEFT_W / 2.0F;
    }

    /** name to circle (cx, cy, r) for the round buttons. */
    private Map<String, float[]> buttons() {
        Map<String, float[]> b = new HashMap<>();
        float cx = this.centerX(), cy = this.transportY();
        b.put("prev", new float[]{cx - 68, cy, 22});
        b.put("play", new float[]{cx, cy, 30});
        b.put("next", new float[]{cx + 68, cy, 22});
        b.put("repeat", new float[]{cx - 136, cy, 17});
        if (this.source.supportsShuffle()) {
            b.put("shuffle", new float[]{cx + 136, cy, 17});
        }
        return b;
    }

    private float upNextX() {
        return this.cardX() + LEFT_W + 8;
    }

    private float upNextY() {
        return this.cardY() + 86;
    }

    private boolean in(float[] r) {
        return this.mouseX >= r[0] && this.mouseX <= r[0] + r[2] && this.mouseY >= r[1] && this.mouseY <= r[1] + r[3];
    }

    private static boolean inCircle(float[] c, float x, float y) {
        float dx = x - c[0], dy = y - c[1];
        return dx * dx + dy * dy <= (c[2] + 4) * (c[2] + 4);
    }

    private Spring hover(String key) {
        return this.hovers.computeIfAbsent(key, k -> new Spring(0, Spring.FAST_OMEGA));
    }

    // ---- input ----

    @Override
    public void keyPressed(int key) {
        if (this.closed) {
            return;
        }
        switch (key) {
            case 256 -> this.close();
            case 32 -> this.togglePlay();
            case 262 -> this.source.seek(Math.max(0, this.source.position()) + 5);
            case 263 -> this.source.seek(Math.max(0, this.source.position() - 5));
            case 265 -> this.source.setVolume(this.source.volume() + 5);
            case 264 -> this.source.setVolume(this.source.volume() - 5);
            case 78 -> this.source.next();
            case 80 -> this.source.previous();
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
            this.source.setVolume(Math.round(clamp01((mouseX - v[0]) / v[2]) * 100));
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
            this.close();
            return true;
        }
        if (!this.source.hasTrack()) {
            return true;
        }
        float[] s = this.scrubRect();
        if (this.in(s) && this.source.duration() > 0) {
            this.drag = Drag.SCRUB;
            this.dragValue = clamp01((mouseX - s[0]) / s[2]);
            return true;
        }
        if (this.in(this.volumeRect())) {
            this.drag = Drag.VOLUME;
            this.updatePanelDimensions(mouseX, mouseY);
            return true;
        }
        for (Map.Entry<String, float[]> e : this.buttons().entrySet()) {
            if (inCircle(e.getValue(), mouseX, mouseY)) {
                this.press(e.getKey());
                return true;
            }
        }
        int row = this.upNextRowAt(mouseX, mouseY);
        if (row >= 0) {
            UxRender.sound("click");
            this.source.playUpNext(row);
        }
        return true;
    }

    @Override
    public void onClick2(int mouseX, int mouseY, int button) {
        if (this.drag == Drag.SCRUB) {
            this.source.seek(this.dragValue * this.source.duration());
            this.progress.snap(this.dragValue);
        }
        this.drag = Drag.NONE;
        super.onClick2(mouseX, mouseY, button);
    }

    @Override
    public void voidEvent3(float scroll) {
        if (this.in(this.volumeRect()) || this.mouseX < this.cardX() + LEFT_W) {
            this.source.setVolume(this.source.volume() + Math.round(scroll * 5));
        }
    }

    private int upNextRowAt(float x, float y) {
        float ux = this.upNextX(), uy = this.upNextY();
        if (x < ux || x > this.cardX() + this.cardW() - 20 || y < uy) {
            return -1;
        }
        int row = (int) ((y - uy) / ROW_H);
        return row < this.source.upNext(UP_NEXT).size() ? row : -1;
    }

    /** Runs a transport button by name; public for the dev harness. */
    public void press(String name) {
        UxRender.sound("click");
        switch (name) {
            case "prev" -> this.source.previous();
            case "next" -> this.source.next();
            case "play" -> this.togglePlay();
            case "repeat" -> this.source.setRepeat(switch (this.source.repeat()) {
                case OFF -> NowPlayingSource.Repeat.ALL;
                case ALL -> NowPlayingSource.Repeat.ONE;
                case ONE -> NowPlayingSource.Repeat.OFF;
            });
            case "shuffle" -> this.source.setShuffle(!this.source.shuffle());
            default -> {
            }
        }
    }

    private void togglePlay() {
        this.source.setPlaying(!this.source.isPlaying());
    }

    private void close() {
        if (!this.closed) {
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
        float o = this.open.get();
        float a = clamp01(o);
        boolean has = this.source.hasTrack();
        String title = has ? this.source.title() : "";
        if (!title.equals(this.lastTitle)) {
            this.lastTitle = title;
            this.progress.snap((float) this.fraction());
        }
        boolean playing = has && this.source.isPlaying();
        this.playMorph.target(playing ? 1 : 0);
        this.artScale.target(playing ? 1 : 0.86F);

        this.drawBackdrop(title, a);

        float cx = this.cardX(), cy = this.cardY(), cw = this.cardW(), ch = this.cardH();
        GL11.glPushMatrix();
        float s = 0.94F + 0.06F * o;
        GL11.glTranslatef(cx + cw / 2, cy + ch / 2, 0);
        GL11.glScalef(s, s, 1);
        GL11.glTranslatef(-cx - cw / 2, -cy - ch / 2, 0);
        if (HudLook.six()) {
            UxRender.panel(cx, cy, cw, ch, 20, a);
        } else {
            UxRender.shadow(cx, cy, cw, ch, 20, 40, 10, 0.16F * a);
            UxRender.round(cx, cy, cw, ch, 20, alpha(UxRender.WHITE, 0.9F * a));
        }
        if (!has) {
            EmptyState.draw(cx, cy, cw, ch, UxIcons.MUSIC, "Nothing playing",
                    "Pick a playlist in the Jello music player and it will show up here.", null, 0, a);
        } else {
            this.drawPlayer(title, a);
            UxRender.rect(cx + LEFT_W, cy + 28, 1, ch - 56, alpha(UxRender.TEXT, 0.07F * a));
            this.drawUpNext(a);
        }
        GL11.glPopMatrix();
    }

    private double fraction() {
        double d = this.source.duration(), p = this.source.position();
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

    /** Slow-drifting colour washes from the song (art-derived when the player gives art), under a frosted veil. */
    private void drawBackdrop(String title, float a) {
        UxRender.rect(0, 0, this.widthA, this.heightA, alpha(UxRender.TEXT, 0.12F * a));
        int[] colors = palette(title.isEmpty() ? "jello" : title);
        double t = SigmaClock.millis() / 1000.0;
        float w = this.widthA, h = this.heightA, r = Math.max(w, h) * 0.42F;
        for (int i = 0; i < 3; i++) {
            float bx = w * (0.25F + 0.25F * i) + (float) Math.sin(t * 0.13 + i * 2.1) * w * 0.08F;
            float by = h * (0.35F + 0.15F * (i % 2)) + (float) Math.cos(t * 0.11 + i * 1.3) * h * 0.1F;
            UxRender.glow(bx, by, r, alpha(colors[i], 0.5F * a));
        }
        Texture art = this.source.artwork();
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
        float cx = this.cardX(), cy = this.cardY();
        float art = this.artSize();
        float ax = this.centerX() - art / 2, ay = cy + 30;
        float sc = this.artScale.get();
        float sa = art * sc, sx = ax + (art - sa) / 2, sy = ay + (art - sa) / 2;
        UxRender.shadow(sx, sy, sa, sa, 12, 22 * sc, 8 * sc, (0.1F + 0.12F * sc) * a);
        Texture texture = this.source.artwork();
        if (texture != null) {
            UxRender.round(sx, sy, sa, sa, 12, alpha(UxRender.WHITE, a));
            // Jello 6 rounds the cover with its backing
            float corner = HudLook.six() ? 12 : 0;
            HudUx.frame(() -> HudUx.image(texture, sx, sy, sa, sa, corner, alpha(UxRender.WHITE, a)));
        } else {
            this.drawGeneratedArt(sx, sy, sa, title, a);
        }

        float ty = ay + art + 20;
        UxRender.textFit(UxRender.MEDIUM25, cx + 36, ty, title, (int) LEFT_W - 72, alpha(UxRender.TEXT, 0.88F * a));
        String artist = this.source.artist();
        UxRender.textFit(UxRender.LIGHT20, cx + 36, ty + 30, artist.isEmpty() ? "Jello Music" : artist, (int) LEFT_W - 72,
                alpha(UxRender.ACCENT, 0.9F * a));

        // scrubber
        float[] s = this.scrubRect();
        boolean seekable = this.source.duration() > 0;
        float hs = this.scrubHover.target(seekable && (this.in(s) || this.drag == Drag.SCRUB) ? 1 : 0).get();
        float f = this.drag == Drag.SCRUB ? this.dragValue : this.progress.target((float) this.fraction()).get();
        float barY = s[1] + 10, barH = 4 + 3 * hs;
        UxRender.round(s[0], barY - barH / 2, s[2], barH, barH / 2, alpha(UxRender.TEXT, 0.1F * a));
        UxRender.round(s[0], barY - barH / 2, Math.max(barH, s[2] * f), barH, barH / 2, alpha(UxRender.mix(UxRender.TEXT, UxRender.ACCENT, 0.3F + 0.7F * hs), 0.6F * a + 0.4F * a * hs));
        if (hs > 0.01F) {
            UxRender.circle(s[0] + s[2] * f, barY, 7 * hs, alpha(UxRender.WHITE, a * hs));
            UxRender.circle(s[0] + s[2] * f, barY, 4.5F * hs, alpha(UxRender.ACCENT, a * hs));
        }
        double d = this.source.duration();
        double pos = this.drag == Drag.SCRUB ? this.dragValue * d : this.source.position();
        UxRender.tabular(UxRender.LIGHT14, s[0], barY + 10, time(pos), alpha(UxRender.TEXT, 0.45F * a));
        UxRender.tabularRight(UxRender.LIGHT14, s[0] + s[2], barY + 10, d > 0 ? "-" + time(Math.max(0, d - pos)) : "--:--", alpha(UxRender.TEXT, 0.45F * a));

        // transport
        for (Map.Entry<String, float[]> e : this.buttons().entrySet()) {
            float[] c = e.getValue();
            String name = e.getKey();
            float h = this.hover(name).target(inCircle(c, this.mouseX, this.mouseY) ? 1 : 0).get();
            if ("play".equals(name)) {
                UxRender.shadow(c[0] - c[2], c[1] - c[2], c[2] * 2, c[2] * 2, c[2], 12, 4, (0.18F + 0.08F * h) * a);
                UxRender.circle(c[0], c[1], c[2] + 1.5F * h, alpha(UxRender.mix(UxRender.ACCENT, 0xFF000000, 0.08F * h), a));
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
                case "repeat" -> this.source.repeat() != NowPlayingSource.Repeat.OFF;
                case "shuffle" -> this.source.shuffle();
                default -> false;
            };
            if (h > 0.01F || on) {
                UxRender.circle(c[0], c[1], c[2], alpha(on ? UxRender.ACCENT : UxRender.TEXT, (on ? 0.12F : 0.06F * h) * a));
            }
            UxIcons icon = switch (name) {
                case "prev" -> UxIcons.PREV;
                case "next" -> UxIcons.NEXT;
                case "repeat" -> this.source.repeat() == NowPlayingSource.Repeat.ONE ? UxIcons.REPEAT_ONE : UxIcons.REPEAT;
                default -> UxIcons.SHUFFLE;
            };
            int color = on ? UxRender.ACCENT : UxRender.TEXT;
            float size = "prev".equals(name) || "next".equals(name) ? 24 : 17;
            icon.draw(c[0], c[1], size, alpha(color, (on ? 1 : 0.7F + 0.2F * h) * a));
        }

        // volume
        float[] v = this.volumeRect();
        float hv = this.volumeHover.target(this.in(v) || this.drag == Drag.VOLUME ? 1 : 0).get();
        float vf = this.source.volume() / 100.0F;
        float vy = v[1] + 10, vh = 4 + 2 * hv;
        UxIcons.VOLUME.draw(v[0] - 20, vy, 15, alpha(UxRender.TEXT, 0.4F * a));
        UxRender.round(v[0], vy - vh / 2, v[2], vh, vh / 2, alpha(UxRender.TEXT, 0.1F * a));
        UxRender.round(v[0], vy - vh / 2, Math.max(vh, v[2] * vf), vh, vh / 2, alpha(UxRender.mix(UxRender.TEXT, UxRender.ACCENT, hv), (0.45F + 0.4F * hv) * a));
        UxRender.circle(v[0] + v[2] * vf, vy, 6 + hv, alpha(UxRender.WHITE, a));
        UxRender.roundStroke(v[0] + v[2] * vf - 6 - hv, vy - 6 - hv, 12 + 2 * hv, 12 + 2 * hv, 6 + hv, 1, alpha(UxRender.TEXT, 0.12F * a));
        UxRender.tabularRight(UxRender.LIGHT14, v[0] + v[2] + 32, vy - UxRender.height(UxRender.LIGHT14) / 2.0F, String.valueOf(this.source.volume()),
                alpha(UxRender.TEXT, 0.4F * a));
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
        boolean live = this.source.spectrum(this.bands);
        int n = this.bands.length;
        float gap = 3, bw = (size - 36 - gap * (n - 1)) / n;
        for (int i = 0; i < n; i++) {
            float target = live ? this.bands[i] : 0.04F;
            this.shown[i] += (target - this.shown[i]) * 0.35F;
            float bh = Math.max(3, this.shown[i] * size * 0.22F);
            UxRender.round(x + 18 + i * (bw + gap), y + size - 18 - bh, bw, bh, Math.min(bw / 2, 2), alpha(UxRender.WHITE, 0.75F * a));
        }
    }

    private void drawUpNext(float a) {
        float x = this.upNextX(), y = this.cardY() + 34;
        float right = this.cardX() + this.cardW() - 28;
        UxRender.text(UxRender.MEDIUM20, x + 20, y, "Up Next", alpha(UxRender.TEXT, 0.85F * a));
        List<NowPlayingSource.Track> next = this.source.upNext(UP_NEXT);
        String count = next.isEmpty() ? "" : next.size() + (next.size() == 1 ? " song" : " songs");
        UxRender.tabularRight(UxRender.LIGHT14, right, y + 4, count, alpha(UxRender.TEXT, 0.4F * a));
        float ry = this.upNextY();
        if (next.isEmpty()) {
            EmptyState.draw(x, ry, right - x, this.cardY() + this.cardH() - ry - 30, UxIcons.LIST, "Queue is empty",
                    "Songs after this one appear here.", null, 0, a);
            return;
        }
        int hoverRow = this.upNextRowAt(this.mouseX, this.mouseY);
        for (int i = 0; i < next.size(); i++) {
            NowPlayingSource.Track track = next.get(i);
            float h = this.hover("row" + i).target(i == hoverRow ? 1 : 0).get();
            float rowY = ry + i * ROW_H;
            if (h > 0.01F) {
                UxRender.round(x + 10, rowY + 2, right - x + 8, ROW_H - 4, 10, alpha(UxRender.TEXT, 0.045F * h * a));
            }
            String raw = track.title();
            int dash = raw.indexOf(" - ");
            String t = dash > 0 ? raw.substring(dash + 3) : raw;
            String artist = !track.artist().isEmpty() ? track.artist() : dash > 0 ? raw.substring(0, dash) : "";
            int[] c = palette(t);
            float chip = 36;
            UxRender.round(x + 20, rowY + (ROW_H - chip) / 2, chip, chip, 7, alpha(c[0], a));
            if (h > 0.01F) {
                UxRender.round(x + 20, rowY + (ROW_H - chip) / 2, chip, chip, 7, alpha(0xFF000000, 0.25F * h * a));
                UxIcons.PLAY.draw(x + 20 + chip / 2 + 1, rowY + ROW_H / 2, 14, alpha(UxRender.WHITE, h * a));
            } else {
                UxIcons.MUSIC.draw(x + 20 + chip / 2, rowY + ROW_H / 2, 15, alpha(UxRender.WHITE, 0.9F * a));
            }
            float tx = x + 20 + chip + 14;
            int maxW = (int) (right - tx - 60);
            UxRender.textFit(UxRender.LIGHT18, tx, rowY + 8, t, maxW, alpha(UxRender.TEXT, 0.8F * a));
            UxRender.textFit(UxRender.LIGHT14, tx, rowY + 28, artist, maxW, alpha(UxRender.TEXT, 0.45F * a));
            if (track.durationSeconds() > 0) {
                UxRender.tabularRight(UxRender.LIGHT14, right, rowY + 18, time(track.durationSeconds()), alpha(UxRender.TEXT, 0.4F * a));
            }
            if (i < next.size() - 1) {
                UxRender.hairline(tx, rowY + ROW_H - 0.5F, right - tx, alpha(UxRender.TEXT, 0.06F * a));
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
