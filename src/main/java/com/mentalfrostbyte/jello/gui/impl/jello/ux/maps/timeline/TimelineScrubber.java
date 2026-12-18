package com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.timeline;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.Spring;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.MapView;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.RouteOverlay;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.module.impl.world.Timeline;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.preview.ContainerMemory;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.waypoint.timeline.TimelineEvent;
import com.mentalfrostbyte.jello.waypoint.timeline.TimelineRecorder;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.lwjgl.sdl.SDLMouse;

import java.nio.FloatBuffer;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * The timeline scrubber of Jello Maps: a slim bar along the bottom of the map (above the coordinates) with an hour
 * scale, event pins, play/pause at ×1, ×10 or ×60, range chips (1 h, 6 h, 24 h) and a menu (clear, off on this
 * server). Dragging the handle draws your trail up to that moment on the map, older parts fading, with a ghost marker
 * "You at 14:32"; hovering a pin shows its card, clicking one jumps the map there, and the card and the ghost offer
 * "Go here" (PathingService.goTo, guide mode in Legit). When the Timeline module is off, Maps offers it once.
 * <p>UxMapFrame owns one and forwards: {@link #drawOnMap}, {@link #drawBar}, {@link #mouse}, {@link #click},
 * {@link #contains}; all coordinates are the frame's local pixels.
 */
public final class TimelineScrubber {
    private static final long[] RANGES = {3_600_000L, 6 * 3_600_000L, 24 * 3_600_000L};
    private static final String[] RANGE_LABELS = {"1 h", "6 h", "24 h"};
    private static final int[] SPEEDS = {1, 10, 60};
    private static final long[] STEPS_MIN = {5, 10, 15, 30, 60, 120, 180, 360};
    private static final float PANEL_H = 62;
    private static final float BUTTONS_W = 36 + 12;
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter HMS = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    private static float[] xy = new float[256];

    private static @Nullable TimelineScrubber last;
    private long devSpan;
    private int range = 2;
    private int speed;
    private boolean live = true;
    private boolean playing;
    private boolean dragging;
    private long time;
    private long lastFrameMs;
    private float mouseX = -1;
    private float mouseY = -1;
    private @Nullable TimelineEvent selected;
    private @Nullable TimelineEvent hovered;
    private boolean menuOpen;
    private boolean confirmClear;
    private @Nullable Boolean offeredCache;
    private boolean offerDismissed;
    private @Nullable MapView view;
    private final Map<String, Spring> hovers = new LinkedHashMap<>();
    private final Spring cardPop = new Spring(0, Spring.FAST_OMEGA);

    // layout (frame-local), refreshed by drawBar
    private float width;
    private float height;
    private final float[] panel = new float[4];
    private final float[] play = new float[4];
    private final float[] speedChip = new float[4];
    private final float[][] rangeChips = new float[3][4];
    private final float[] more = new float[4];
    private final float[] menu = new float[4];
    private final float[] card = new float[4];
    private final float[] cardGo = new float[4];
    private final float[] ghostChip = new float[4];
    private final float[] offer = new float[4];
    private final float[] offerYes = new float[4];
    private final float[] offerNo = new float[4];
    private float trackX0;
    private float trackX1;
    private float trackY;
    private boolean cardShown;
    private boolean ghostShown;

    public TimelineScrubber() {
        last = this;
    }

    // ---- dev harness (PathingDevHarness "timeline"; remove with it in Phase 2) ----

    /** The scrubber of the last Maps opened. */
    public static @Nullable TimelineScrubber devLast() {
        return last;
    }

    /** A shorter span than the 1 h chip, so a two-minute test walk fills the bar in screenshots. */
    public void devSpan(long ms) {
        this.devSpan = ms;
    }

    /** As a click on {@code event}'s pin: the card, the moment, the map flies there. */
    public void devSelect(TimelineEvent event) {
        this.selected = event;
        this.live = false;
        this.playing = false;
        this.time = event.t();
        if (this.view != null) {
            this.view.flyTo(event.x(), event.z());
        }
    }

    /** The handle at {@code t}, shown as held. */
    public void devDrag(long t) {
        this.live = false;
        this.playing = false;
        this.time = t;
        this.dragging = false;
        this.hovers.computeIfAbsent("handle", k -> new Spring(0, Spring.FAST_OMEGA)).target(1);
    }

    /** Play from {@code t} at speed {@code index} (0 ×1, 1 ×10, 2 ×60). */
    public void devPlay(long t, int index) {
        this.selected = null;
        this.speed = index;
        this.live = false;
        this.time = t;
        this.playing = true;
        this.lastFrameMs = 0;
    }

    // ---- state ----

    private boolean shown() {
        Timeline module = Timeline.get();
        return module != null && module.isEnabled();
    }

    private boolean offering() {
        if (this.shown() || this.offerDismissed || Timeline.get() == null) {
            return false;
        }
        if (this.offeredCache == null) {
            this.offeredCache = TimelineRecorder.offered();
        }
        return !this.offeredCache;
    }

    private long span() {
        return this.devSpan > 0 ? this.devSpan : RANGES[this.range];
    }

    private long now() {
        return System.currentTimeMillis();
    }

    /** The moment shown: now while live. */
    private long moment() {
        return this.live ? this.now() : this.time;
    }

    private float xOf(long t) {
        long end = this.now(), start = end - this.span();
        return this.trackX0 + (float) (t - start) / (end - start) * (this.trackX1 - this.trackX0);
    }

    private long timeAt(float x) {
        long end = this.now(), start = end - this.span();
        float f = Math.max(0, Math.min(1, (x - this.trackX0) / (this.trackX1 - this.trackX0)));
        return start + (long) (f * (end - start));
    }

    private void seek(float x) {
        if (x >= this.trackX1 - 3) {
            this.live = true;
        } else {
            this.live = false;
            this.time = this.timeAt(x);
        }
    }

    private void advance() {
        long nowMs = this.now();
        long dt = this.lastFrameMs == 0 ? 0 : Math.min(250, nowMs - this.lastFrameMs);
        this.lastFrameMs = nowMs;
        if (!this.live) {
            this.time = Math.max(this.time, nowMs - this.span());
        }
        if (this.playing && !this.live && !this.dragging) {
            this.time += dt * SPEEDS[this.speed];
            if (this.time >= nowMs) {
                this.live = true;
                this.playing = false;
            }
        }
    }

    // ---- map ----

    /** Under the pins: the trail up to the moment, fading with age, event dots, and the ghost "you". */
    public void drawOnMap(MapView view, float ox, float oy, float a) {
        this.view = view;
        if (!this.shown()) {
            return;
        }
        this.advance();
        List<TimelineRecorder.Point> points = TimelineRecorder.points();
        long t = this.moment(), start = this.now() - this.span();
        int first = firstAtOrAfter(points, start);
        int last = firstAtOrAfter(points, t + 1) - 1;
        int accent = UxRender.ACCENT;
        if (last > first) {
            // pieces of 24 points, each as faded as its middle; a gap (teleport, respawn) ends a piece
            int from = first;
            while (from < last) {
                int to = Math.min(last, from + 24);
                int count = 0;
                for (int i = from; i <= to; i++) {
                    if (i > from && TimelineRecorder.gap(points.get(i - 1), points.get(i))) {
                        to = i - 1;
                        break;
                    }
                    TimelineRecorder.Point p = points.get(i);
                    count = put(count, ox + view.screenX(p.x()), oy + view.screenY(p.z()));
                }
                if (count >= 4) {
                    float age = (float) (t - points.get((from + to) / 2).t()) / this.span();
                    float fade = 0.18F + 0.82F * (1 - age) * (1 - age);
                    UxRender.polyline(xy, count, 6.0F, alpha(UxRender.WHITE, 0.85F * fade * a));
                    UxRender.polyline(xy, count, 3.0F, alpha(accent, fade * a));
                }
                from = Math.max(to, from + 1);
            }
        }
        for (TimelineEvent event : TimelineRecorder.events()) {
            if (event.t() < start || event.t() > t) {
                continue;
            }
            float ex = ox + view.screenX(event.x()), ey = oy + view.screenY(event.z());
            boolean hot = event == this.selected || event == this.hovered;
            UxRender.circle(ex, ey, hot ? 6.5F : 4.5F, alpha(UxRender.WHITE, a));
            UxRender.circle(ex, ey, hot ? 4.5F : 3.0F, alpha(color(event.kind()), a));
        }
        this.ghostShown = false;
        if (!this.live) {
            double[] at = TimelineRecorder.positionAt(t);
            if (at != null) {
                float gx = ox + view.screenX(at[0]), gy = oy + view.screenY(at[2]);
                UxRender.glow(gx, gy, 20, alpha(accent, 0.35F * a));
                UxRender.circle(gx, gy, 7.5F, alpha(UxRender.WHITE, 0.95F * a));
                UxRender.circle(gx, gy, 5.0F, alpha(UxRender.mix(accent, UxRender.TEXT, 0.25F), 0.9F * a));
                String text = JelloText.t("maps.timeline.youAt", "You at {0}", HM.format(Instant.ofEpochMilli(t))) + "   " + JelloText.t("maps.timeline.goHere", "Go here");
                float w = UxRender.width(UxRender.LIGHT12, text) + 18;
                float[] at2 = this.placeGhostChip(view, ox, oy, gx, gy, w, 22);
                if (at2 == null) {
                    set(this.ghostChip, 0, 0, 0, 0); // no clear spot beside the open card: no chip rather than one tucked behind it
                    return;
                }
                float cx = at2[0], cy = at2[1];
                float hv = this.hover("ghost", inRect(this.ghostChip, this.mouseX, this.mouseY));
                UxRender.shadow(cx, cy, w, 22, 11, 8, 2, 0.14F * a);
                UxRender.round(cx, cy, w, 22, 11, alpha(UxRender.mix(UxRender.WHITE, accent, 0.08F * hv), 0.96F * a));
                float tw = UxRender.width(UxRender.LIGHT12, JelloText.t("maps.timeline.youAt", "You at {0}", HM.format(Instant.ofEpochMilli(t))) + "   ");
                UxRender.text(UxRender.LIGHT12, cx + 9, cy + (22 - UxRender.height(UxRender.LIGHT12)) / 2.0F, JelloText.t("maps.timeline.youAt", "You at {0}", HM.format(Instant.ofEpochMilli(t))), alpha(UxRender.TEXT, 0.75F * a));
                UxRender.text(UxRender.LIGHT12, cx + 9 + tw, cy + (22 - UxRender.height(UxRender.LIGHT12)) / 2.0F, JelloText.t("maps.timeline.goHere", "Go here"), alpha(accent, a));
                set(this.ghostChip, cx - this.originX, cy - this.originY, w, 22);
                this.ghostShown = true;
            }
        }
    }

    private final float[] chipAt = new float[2];
    private final List<float[]> avoid = new ArrayList<>();

    /**
     * Where the ghost's "You at" chip goes: above the ghost unless that covers the open card (last frame's), the bar or
     * a waypoint pin or its name label nearby, then below, right, left; with no clear spot, the least covered one off
     * the card, or {@code null} (no chip) when every spot would sit under the open card.
     */
    private float @Nullable [] placeGhostChip(MapView view, float ox, float oy, float gx, float gy, float w, float h) {
        this.avoid.clear();
        if (this.cardShown) {
            this.avoid.add(new float[]{this.originX + this.card[0] - 4, this.originY + this.card[1] - 4, this.card[2] + 8, this.card[3] + 8});
        }
        this.avoid.add(new float[]{this.originX + this.panel[0], this.originY + this.panel[1] - 4, this.panel[2], PANEL_H + 4});
        WaypointStore store = WaypointStore.current();
        for (Waypoint wp : store.inDimension(store.currentDimension())) {
            if (!wp.visible()) {
                continue;
            }
            float tx = ox + view.screenX(wp.pos().getX() + 0.5), ty = oy + view.screenY(wp.pos().getZ() + 0.5);
            if (Math.abs(tx - gx) > w + 160 || Math.abs(ty - gy) > 120) {
                continue;
            }
            // UxMapFrame's pin (a drop above the point) and its name label under it
            float lw = UxRender.width(UxRender.LIGHT14, wp.name()) + 14;
            this.avoid.add(new float[]{tx - 16, ty - 36, 32, 38});
            this.avoid.add(new float[]{tx - lw / 2 - 2, ty + 3, lw + 4, 22});
        }
        float[][] spots = {
                {gx - w / 2, gy - 34}, {gx - w / 2, gy + 12}, {gx + 14, gy - h / 2}, {gx - 14 - w, gy - h / 2},
                {gx - w / 2, gy - 58}, {gx - w / 2, gy + 36}};
        float minX = this.originX + 4, minY = this.originY + 4, maxX = this.originX + this.width - 4, maxY = this.originY + this.height - 4;
        float best = Float.MAX_VALUE, bestCard = 0;
        this.chipAt[0] = spots[0][0];
        this.chipAt[1] = spots[0][1];
        for (float[] s : spots) {
            float cover = 0, onCard = 0;
            for (int i = 0; i < this.avoid.size(); i++) {
                float[] r = this.avoid.get(i);
                float ix = Math.min(s[0] + w, r[0] + r[2]) - Math.max(s[0], r[0]), iy = Math.min(s[1] + h, r[1] + r[3]) - Math.max(s[1], r[1]);
                if (ix > 0 && iy > 0) {
                    cover += ix * iy;
                    if (i == 0 && this.cardShown) {
                        onCard = ix * iy;
                    }
                }
            }
            if (s[0] < minX || s[1] < minY || s[0] + w > maxX || s[1] + h > maxY) {
                cover += w * h; // off the frame
            }
            if (onCard > 0) {
                cover += 1e6F; // any spot off the card beats every spot on it
            }
            if (cover < best) {
                best = cover;
                bestCard = onCard;
                this.chipAt[0] = s[0];
                this.chipAt[1] = s[1];
                if (cover == 0) {
                    break;
                }
            }
        }
        return bestCard > 0 ? null : this.chipAt;
    }

    // ---- bar ----

    private float originX;
    private float originY;

    /** Over the map: the bar (or the one-time offer), the pin card and the menu. {@code x, y} is the frame's origin. */
    public void drawBar(float x, float y, float w, float h, float a) {
        this.originX = x;
        this.originY = y;
        this.width = w;
        this.height = h;
        this.cardShown = false;
        this.layout();
        if (this.offering()) {
            this.drawOffer(a);
            return;
        }
        if (!this.shown()) {
            return;
        }
        float px = x + this.panel[0], py = y + this.panel[1], pw = this.panel[2];
        UxRender.shadow(px, py, pw, PANEL_H, 14, 12, 3, 0.14F * a);
        UxRender.round(px, py, pw, PANEL_H, 14, alpha(UxRender.WHITE, 0.96F * a));

        // top row: play, speed, the moment, ranges, more
        float hp = this.hover("play", inRect(this.play, this.mouseX, this.mouseY));
        UxRender.circle(x + this.play[0] + 11, y + this.play[1] + 11, 11, alpha(UxRender.mix(UxRender.ACCENT, UxRender.TEXT, 0.15F * hp), a));
        (this.playing ? UxIcons.PAUSE : UxIcons.PLAY).draw(x + this.play[0] + 11, y + this.play[1] + 11, 12, alpha(UxRender.WHITE, a));
        this.chip(this.speedChip, "speed", "×" + SPEEDS[this.speed], false, a);
        String when = this.momentLabel();
        UxRender.text(UxRender.LIGHT14, x + this.speedChip[0] + this.speedChip[2] + 10, y + this.play[1] + (22 - UxRender.height(UxRender.LIGHT14)) / 2.0F,
                when, alpha(UxRender.TEXT, 0.8F * a));
        for (int i = 0; i < 3; i++) {
            this.chip(this.rangeChips[i], "range" + i, RANGE_LABELS[i], i == this.range, a);
        }
        float hm = this.hover("more", inRect(this.more, this.mouseX, this.mouseY) || this.menuOpen);
        if (hm > 0.01F) {
            UxRender.round(x + this.more[0], y + this.more[1], this.more[2], this.more[3], 11, alpha(UxRender.TEXT, 0.06F * hm * a));
        }
        UxIcons.MORE.draw(x + this.more[0] + this.more[2] / 2, y + this.more[1] + this.more[3] / 2, 14, alpha(UxRender.TEXT, 0.6F * a));

        this.drawTrack(x, y, a);
        this.drawCard(x, y, a);
        if (this.menuOpen) {
            this.drawMenu(x, y, a);
        }
    }

    private String momentLabel() {
        String world = TimelineRecorder.world();
        if (TimelineRecorder.isWorldOff(world)) {
            return JelloText.t("maps.timeline.offHere", "Off on this server");
        }
        if (this.live) {
            return this.playing ? JelloText.t("maps.timeline.live", "Live") : TimelineRecorder.points().isEmpty() ? JelloText.t("maps.timeline.recording", "Recording…") : JelloText.t("maps.timeline.live", "Live");
        }
        long ago = (this.now() - this.time) / 60_000;
        String rel = ago < 1 ? JelloText.t("maps.timeline.justNow", "just now") : ago < 60 ? JelloText.t("maps.timeline.minAgo", "{0} min ago", ago) : JelloText.t("maps.timeline.hAgo", "{0} h {1} min ago", ago / 60, ago % 60);
        return HMS.format(Instant.ofEpochMilli(this.time)) + "  ·  " + rel;
    }

    private void drawTrack(float x, float y, float a) {
        float x0 = x + this.trackX0, x1 = x + this.trackX1, ty = y + this.trackY;
        long end = this.now(), start = end - this.span();
        // hour scale
        long step = STEPS_MIN[STEPS_MIN.length - 1] * 60_000L;
        for (long minutes : STEPS_MIN) {
            if ((this.trackX1 - this.trackX0) * minutes * 60_000L / this.span() >= 52) {
                step = minutes * 60_000L;
                break;
            }
        }
        long offset = TimeZone.getDefault().getOffset(start);
        for (long tick = ((start + offset) / step + 1) * step - offset; tick < end; tick += step) {
            float tx = x + this.xOf(tick);
            UxRender.rect(tx, ty + 5, 1, 4, alpha(UxRender.TEXT, 0.2F * a));
            String label = HM.format(Instant.ofEpochMilli(tick));
            float lw = UxRender.tabularWidth(UxRender.LIGHT12, label);
            if (tx - lw / 2 > x0 - 4 && tx + lw / 2 < x1 + 4) {
                UxRender.tabular(UxRender.LIGHT12, tx - lw / 2, ty + 9, label, alpha(UxRender.TEXT, 0.4F * a));
            }
        }
        // the track: recorded spans darker, the part up to the handle in the accent
        UxRender.round(x0, ty - 2, x1 - x0, 4, 2, alpha(UxRender.TEXT, 0.08F * a));
        List<TimelineRecorder.Point> points = TimelineRecorder.points();
        int i = firstAtOrAfter(points, start);
        while (i < points.size()) {
            int j = i;
            while (j + 1 < points.size() && points.get(j + 1).t() - points.get(j).t() < 5 * 60_000) {
                j++;
            }
            float sx = x + this.xOf(points.get(i).t()), ex = Math.max(sx + 2, x + this.xOf(points.get(j).t()));
            UxRender.round(sx, ty - 2, ex - sx, 4, 2, alpha(UxRender.TEXT, 0.16F * a));
            i = j + 1;
        }
        float hx = this.live ? x1 : x + this.xOf(this.time);
        UxRender.round(x0, ty - 2, Math.max(4, hx - x0), 4, 2, alpha(UxRender.ACCENT, 0.55F * a));
        if (points.isEmpty() && TimelineRecorder.events().isEmpty()) {
            String text = JelloText.t("maps.timeline.nothing", "Nothing recorded here yet");
            UxRender.text(UxRender.LIGHT12, (x0 + x1) / 2 - UxRender.width(UxRender.LIGHT12, text) / 2.0F, ty - 15, text, alpha(UxRender.TEXT, 0.4F * a));
        }
        // pins
        this.hovered = this.pinAt(this.mouseX, this.mouseY);
        for (TimelineEvent event : TimelineRecorder.events()) {
            if (event.t() < start) {
                continue;
            }
            float ex = x + this.xOf(event.t());
            boolean hot = event == this.hovered || event == this.selected;
            UxRender.circle(ex, ty, hot ? 5.5F : 4.0F, alpha(UxRender.WHITE, a));
            UxRender.circle(ex, ty, hot ? 4.0F : 2.8F, alpha(color(event.kind()), a));
        }
        // handle
        float hh = this.hover("handle", this.dragging || Math.abs(this.mouseX - (hx - x)) < 8 && Math.abs(this.mouseY - this.trackY) < 10);
        UxRender.shadow(hx - 7, ty - 7, 14, 14, 7, 6, 1, 0.2F * a);
        UxRender.circle(hx, ty, 7 + hh, alpha(UxRender.WHITE, a));
        UxRender.circle(hx, ty, 4, alpha(UxRender.ACCENT, a));
    }

    private void drawCard(float x, float y, float a) {
        TimelineEvent event = this.hovered != null ? this.hovered : this.selected;
        float pop = this.cardPop.target(event != null ? 1 : 0).get();
        if (event == null || pop < 0.02F) {
            return;
        }
        String title = event.label();
        String when = HM.format(Instant.ofEpochMilli(event.t())) + "  ·  " + event.kind().titleText();
        String detail = this.detail(event);
        String coords = (int) Math.floor(event.x()) + ", " + (int) Math.floor(event.y()) + ", " + (int) Math.floor(event.z());
        float w = 230;
        List<String> lines = detail == null ? List.of() : wrap(detail, w - 28, 3);
        boolean go = event == this.selected;
        float h = 14 + 18 + 16 + lines.size() * 15 + 16 + (go ? 36 : 6) + 8;
        float cx = Math.max(this.panel[0], Math.min(this.panel[0] + this.panel[2] - w, this.xOf(event.t()) - w / 2));
        float cy = this.panel[1] - 10 - h;
        set(this.card, cx, cy, w, h);
        this.cardShown = true;
        float ax = x + cx, ay = y + cy + (1 - pop) * 6;
        float o = a * Math.min(1, pop);
        UxRender.shadow(ax, ay, w, h, 14, 12, 3, 0.16F * o);
        UxRender.round(ax, ay, w, h, 14, alpha(UxRender.WHITE, 0.97F * o));
        UxRender.round(ax, ay + 14, 3, 18, 1.5F, alpha(color(event.kind()), o));
        float ty = ay + 14;
        UxRender.textFit(UxRender.LIGHT18, ax + 14, ty, title, (int) (w - 28), alpha(UxRender.TEXT, o));
        ty += 20;
        UxRender.text(UxRender.LIGHT12, ax + 14, ty, when, alpha(UxRender.TEXT, 0.5F * o));
        ty += 16;
        for (String line : lines) {
            UxRender.text(UxRender.LIGHT14, ax + 14, ty, line, alpha(UxRender.TEXT, 0.75F * o));
            ty += 15;
        }
        UxRender.tabular(UxRender.LIGHT12, ax + 14, ty + 2, coords, alpha(UxRender.TEXT, 0.45F * o));
        if (go) {
            set(this.cardGo, cx + 14, cy + h - 8 - 28, 96, 28);
            float hg = this.hover("cardgo", inRect(this.cardGo, this.mouseX, this.mouseY));
            UxRender.round(x + this.cardGo[0], y + this.cardGo[1], 96, 28, 14, alpha(UxRender.mix(UxRender.ACCENT, UxRender.TEXT, 0.12F * hg), o));
            UxRender.textCentered(UxRender.LIGHT14, x + this.cardGo[0] + 48, y + this.cardGo[1] + (28 - UxRender.height(UxRender.LIGHT14)) / 2.0F, JelloText.t("maps.timeline.goHere", "Go here"), alpha(UxRender.WHITE, o));
        } else {
            set(this.cardGo, 0, 0, 0, 0);
        }
    }

    /** The event's detail; for a container with none saved, what the container cache remembers of it. */
    private @Nullable String detail(TimelineEvent event) {
        if (event.detail() != null) {
            return event.kind() == TimelineEvent.Kind.CHAT ? "“" + event.detail() + "”" : event.detail();
        }
        Minecraft mc = Minecraft.getInstance();
        if (event.kind() == TimelineEvent.Kind.CONTAINER && mc.level != null) {
            ContainerMemory.Entry entry = ContainerMemory.get(GlobalPos.of(mc.level.dimension(), BlockPos.containing(event.x(), event.y(), event.z())));
            if (entry != null) {
                Map<String, Integer> counts = new LinkedHashMap<>();
                for (ItemStack stack : entry.slots()) {
                    if (!stack.isEmpty()) {
                        counts.merge(stack.getHoverName().getString(), stack.getCount(), Integer::sum);
                    }
                }
                List<String> parts = new ArrayList<>();
                counts.forEach((name, count) -> parts.add(count + " " + name));
                return parts.isEmpty() ? JelloText.t("maps.timeline.empty", "Empty") : String.join(", ", parts);
            }
        }
        return null;
    }

    private void drawMenu(float x, float y, float a) {
        String world = TimelineRecorder.world();
        boolean off = TimelineRecorder.isWorldOff(world);
        String[] rows = {this.confirmClear ? JelloText.t("maps.timeline.clickAgain", "Click again to clear") : JelloText.t("maps.timeline.clear", "Clear timeline"), off ? JelloText.t("maps.timeline.turnOnHere", "Turn on for this server") : JelloText.t("maps.timeline.turnOffHere", "Turn off for this server")};
        float w = 190, h = 8 + rows.length * 30 + 8;
        set(this.menu, this.more[0] + this.more[2] - w, this.panel[1] - 8 - h, w, h);
        float mx = x + this.menu[0], my = y + this.menu[1];
        UxRender.shadow(mx, my, w, h, 12, 12, 3, 0.16F * a);
        UxRender.round(mx, my, w, h, 12, alpha(UxRender.WHITE, 0.97F * a));
        for (int i = 0; i < rows.length; i++) {
            float ry = my + 8 + i * 30;
            boolean over = this.menuRow(this.mouseX, this.mouseY) == i;
            if (over) {
                UxRender.round(mx + 6, ry, w - 12, 30, 8, alpha(UxRender.TEXT, 0.05F * a));
            }
            int color = i == 0 && this.confirmClear ? UxRender.RED : UxRender.TEXT;
            UxRender.text(UxRender.LIGHT14, mx + 16, ry + (30 - UxRender.height(UxRender.LIGHT14)) / 2.0F, rows[i], alpha(color, 0.85F * a));
        }
    }

    private void drawOffer(float a) {
        float x = this.originX, y = this.originY;
        float w = Math.min(330, this.panel[2]), h = 74;
        set(this.offer, this.panel[0], this.panel[1] + PANEL_H - h, w, h);
        float ox = x + this.offer[0], oy = y + this.offer[1];
        UxRender.shadow(ox, oy, w, h, 14, 12, 3, 0.14F * a);
        UxRender.round(ox, oy, w, h, 14, alpha(UxRender.WHITE, 0.96F * a));
        UxIcons.CLOCK.draw(ox + 24, oy + 22, 18, alpha(UxRender.ACCENT, a));
        UxRender.text(UxRender.LIGHT14, ox + 42, oy + 12, JelloText.t("maps.timeline.offerTitle", "Keep a timeline of where you've been?"), alpha(UxRender.TEXT, 0.9F * a));
        UxRender.text(UxRender.LIGHT12, ox + 42, oy + 28, JelloText.t("maps.timeline.offerDetail", "Saved on this computer, the last 24 hours."), alpha(UxRender.TEXT, 0.5F * a));
        set(this.offerYes, this.offer[0] + 42, this.offer[1] + h - 30, 80, 22);
        set(this.offerNo, this.offer[0] + 42 + 88, this.offer[1] + h - 30, 72, 22);
        float hy = this.hover("yes", inRect(this.offerYes, this.mouseX, this.mouseY)), hn = this.hover("no", inRect(this.offerNo, this.mouseX, this.mouseY));
        UxRender.round(x + this.offerYes[0], y + this.offerYes[1], 80, 22, 11, alpha(UxRender.mix(UxRender.ACCENT, UxRender.TEXT, 0.12F * hy), a));
        UxRender.textCentered(UxRender.LIGHT12, x + this.offerYes[0] + 40, y + this.offerYes[1] + (22 - UxRender.height(UxRender.LIGHT12)) / 2.0F, JelloText.t("maps.timeline.turnOn", "Turn on"), alpha(UxRender.WHITE, a));
        UxRender.round(x + this.offerNo[0], y + this.offerNo[1], 72, 22, 11, alpha(UxRender.TEXT, (0.06F + 0.05F * hn) * a));
        UxRender.textCentered(UxRender.LIGHT12, x + this.offerNo[0] + 36, y + this.offerNo[1] + (22 - UxRender.height(UxRender.LIGHT12)) / 2.0F, JelloText.t("maps.timeline.notNow", "Not now"), alpha(UxRender.TEXT, 0.7F * a));
    }

    private void chip(float[] r, String key, String text, boolean active, float a) {
        float hv = this.hover(key, inRect(r, this.mouseX, this.mouseY));
        float x = this.originX + r[0], y = this.originY + r[1];
        int fill = active ? alpha(UxRender.ACCENT, 0.14F * a) : alpha(UxRender.TEXT, (0.04F + 0.04F * hv) * a);
        UxRender.round(x, y, r[2], r[3], r[3] / 2, fill);
        UxRender.textCentered(UxRender.LIGHT12, x + r[2] / 2, y + (r[3] - UxRender.height(UxRender.LIGHT12)) / 2.0F, text,
                alpha(active ? UxRender.ACCENT : UxRender.TEXT, (active ? 1 : 0.7F) * a));
    }

    private void layout() {
        float pw = Math.max(260, this.width - 16 - BUTTONS_W - 16);
        float py = this.height - 16 - 26 - 10 - PANEL_H;
        set(this.panel, 16, py, pw, PANEL_H);
        set(this.play, 16 + 10, py + 8, 22, 22);
        set(this.speedChip, 16 + 38, py + 9, 34, 20);
        float rx = 16 + pw - 10 - 22;
        set(this.more, rx, py + 8, 22, 22);
        for (int i = 2; i >= 0; i--) {
            float cw = UxRender.width(UxRender.LIGHT12, RANGE_LABELS[i]) + 18;
            rx -= 6 + cw;
            set(this.rangeChips[i], rx, py + 9, cw, 20);
        }
        this.trackX0 = 16 + 16;
        this.trackX1 = 16 + pw - 16;
        this.trackY = py + 40;
    }

    // ---- input (frame-local) ----

    /** Every frame with the cursor; drags the handle while the left button stays down. */
    public void mouse(float x, float y) {
        this.mouseX = x;
        this.mouseY = y;
        if (this.dragging) {
            // 26.4 removed MouseHandler.isLeftPressed(); SDL button 1 (left) held, as it tracked.
            if ((SDLMouse.SDL_GetMouseState((FloatBuffer) null, (FloatBuffer) null) & 1) != 0) {
                this.seek(x);
            } else {
                this.dragging = false;
            }
        }
    }

    /** True over anything of the scrubber, so the map neither pans nor shows pin hovers under it. */
    public boolean contains(float x, float y) {
        if (this.offering()) {
            return inRect(this.offer, x, y);
        }
        if (!this.shown()) {
            return false;
        }
        return inRect(this.panel, x, y) || (this.cardShown && inRect(this.card, x, y)) || (this.menuOpen && inRect(this.menu, x, y))
                || (this.ghostShown && inRect(this.ghostChip, x, y));
    }

    /** A left click; true when the scrubber took it. */
    public boolean click(float x, float y) {
        if (this.offering()) {
            if (inRect(this.offerYes, x, y)) {
                UxRender.sound("click");
                this.answerOffer(true);
                return true;
            }
            if (inRect(this.offerNo, x, y)) {
                UxRender.sound("click");
                this.answerOffer(false);
                return true;
            }
            return inRect(this.offer, x, y);
        }
        if (!this.shown()) {
            return false;
        }
        if (this.menuOpen) {
            int row = this.menuRow(x, y);
            if (row == 0) {
                UxRender.sound("click");
                if (this.confirmClear) {
                    TimelineRecorder.clearWorld();
                    this.selected = null;
                    this.live = true;
                    this.menuOpen = false;
                    this.confirmClear = false;
                    StatusPill.post(UxIcons.CHECK, JelloText.t("maps.timeline.cleared", "Timeline cleared"), null);
                } else {
                    this.confirmClear = true;
                }
                return true;
            }
            if (row == 1) {
                UxRender.sound("click");
                String world = TimelineRecorder.world();
                if (world != null) {
                    boolean off = !TimelineRecorder.isWorldOff(world);
                    TimelineRecorder.setWorldOff(world, off);
                    StatusPill.post(UxIcons.CLOCK, off ? JelloText.t("maps.timeline.offToast", "Timeline off on this server") : JelloText.t("maps.timeline.onToast", "Timeline on for this server"), null);
                }
                this.menuOpen = false;
                return true;
            }
            this.menuOpen = false;
            this.confirmClear = false;
            if (!inRect(this.panel, x, y)) {
                return true;
            }
        }
        if (this.cardShown && this.selected != null && inRect(this.cardGo, x, y)) {
            UxRender.sound("click");
            TimelineEvent event = this.selected;
            goHere(event.x(), event.y(), event.z(), event.label());
            return true;
        }
        if (this.cardShown && inRect(this.card, x, y)) {
            return true;
        }
        if (this.ghostShown && inRect(this.ghostChip, x, y)) {
            double[] at = TimelineRecorder.positionAt(this.time);
            if (at != null) {
                UxRender.sound("click");
                goHere(at[0], at[1], at[2], JelloText.t("maps.timeline.youAtLower", "you at {0}", HM.format(Instant.ofEpochMilli(this.time))));
            }
            return true;
        }
        if (!inRect(this.panel, x, y)) {
            this.selected = null;
            return false;
        }
        if (inRect(this.play, x, y)) {
            UxRender.sound("click");
            if (this.playing) {
                this.playing = false;
            } else {
                if (this.live) {
                    List<TimelineRecorder.Point> points = TimelineRecorder.points();
                    long start = this.now() - this.span();
                    int first = firstAtOrAfter(points, start);
                    this.time = first < points.size() ? points.get(first).t() : start;
                    this.live = false;
                }
                this.playing = true;
                this.lastFrameMs = 0;
            }
            return true;
        }
        if (inRect(this.speedChip, x, y)) {
            UxRender.sound("click");
            this.speed = (this.speed + 1) % SPEEDS.length;
            return true;
        }
        for (int i = 0; i < 3; i++) {
            if (inRect(this.rangeChips[i], x, y)) {
                UxRender.sound("click");
                this.range = i;
                return true;
            }
        }
        if (inRect(this.more, x, y)) {
            UxRender.sound("click");
            this.menuOpen = true;
            this.confirmClear = false;
            return true;
        }
        TimelineEvent pin = this.pinAt(x, y);
        if (pin != null) {
            UxRender.sound("click");
            this.selected = pin;
            this.live = false;
            this.playing = false;
            this.time = pin.t();
            if (this.view != null) {
                this.view.flyTo(pin.x(), pin.z());
            }
            return true;
        }
        if (Math.abs(y - this.trackY) < 14 && x >= this.trackX0 - 8 && x <= this.trackX1 + 8) {
            this.selected = null;
            this.dragging = true;
            this.playing = false;
            this.seek(x);
        }
        return true;
    }

    private void answerOffer(boolean yes) {
        this.offerDismissed = true;
        this.offeredCache = true;
        TimelineRecorder.markOffered();
        if (yes && Timeline.get() != null) {
            Timeline.get().setState(true);
            StatusPill.post(UxIcons.CLOCK, JelloText.t("maps.timeline.onTitle", "Timeline on"), JelloText.t("maps.timeline.onDetail", "Maps will show where you've been"));
        }
    }

    private @Nullable TimelineEvent pinAt(float x, float y) {
        if (Math.abs(y - this.trackY) > 9) {
            return null;
        }
        long start = this.now() - this.span();
        TimelineEvent best = null;
        float bestDx = 7;
        for (TimelineEvent event : TimelineRecorder.events()) {
            if (event.t() < start) {
                continue;
            }
            float dx = Math.abs(this.xOf(event.t()) - x);
            if (dx <= bestDx) {
                bestDx = dx;
                best = event;
            }
        }
        return best;
    }

    private int menuRow(float x, float y) {
        if (!this.menuOpen || x < this.menu[0] + 6 || x > this.menu[0] + this.menu[2] - 6) {
            return -1;
        }
        int row = (int) Math.floor((y - this.menu[1] - 8) / 30);
        return row >= 0 && row < 2 ? row : -1;
    }

    // ---- mini-map ----

    /** The mini-map's breadcrumb trail: the last "Trail minutes" (Timeline module), when that is on. */
    public static void drawOnMiniMap(RouteOverlay.Projection projection) {
        int minutes = Timeline.miniMapMinutes();
        if (minutes <= 0) {
            return;
        }
        List<TimelineRecorder.Point> points = TimelineRecorder.points();
        long now = System.currentTimeMillis(), span = minutes * 60_000L;
        int from = firstAtOrAfter(points, now - span);
        while (from < points.size() - 1) {
            int to = Math.min(points.size() - 1, from + 12);
            int count = 0;
            for (int i = from; i <= to; i++) {
                if (i > from && TimelineRecorder.gap(points.get(i - 1), points.get(i))) {
                    to = i - 1;
                    break;
                }
                TimelineRecorder.Point p = points.get(i);
                count = put(count, projection.x(p.x(), p.z()), projection.y(p.x(), p.z()));
            }
            if (count >= 4) {
                float age = (float) (now - points.get((from + to) / 2).t()) / span;
                UxRender.polyline(xy, count, 2.0F, alpha(UxRender.WHITE, (0.2F + 0.7F * (1 - age)) * 0.9F));
            }
            from = Math.max(to, from + 1);
        }
    }

    // ---- helpers ----

    private static int put(int count, float x, float y) {
        if (xy.length < count + 2) {
            xy = java.util.Arrays.copyOf(xy, xy.length * 2);
        }
        xy[count] = x;
        xy[count + 1] = y;
        return count + 2;
    }

    private static int firstAtOrAfter(List<TimelineRecorder.Point> points, long t) {
        int lo = 0, hi = points.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (points.get(mid).t() < t) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    private static List<String> wrap(String text, float width, int maxLines) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (UxRender.width(UxRender.LIGHT14, next) > width && !line.isEmpty()) {
                lines.add(line.toString());
                line = new StringBuilder(word);
                if (lines.size() == maxLines) {
                    break;
                }
            } else {
                line = new StringBuilder(next);
            }
        }
        if (lines.size() < maxLines && !line.isEmpty()) {
            lines.add(line.toString());
        } else if (lines.size() == maxLines) {
            String last = lines.get(maxLines - 1);
            lines.set(maxLines - 1, last + "…");
        }
        return lines;
    }

    private static void goHere(double x, double y, double z, String label) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        GotoHandle handle = PathingService.get().goTo(BlockPos.containing(x, y, z), mc.level.dimension(),
                new GotoOptions(GotoOptions.Precision.NEAR, 2, false, false, label));
        if (!handle.accepted()) {
            StatusPill.post(UxIcons.ALERT, JelloText.t("maps.cantGoTo", "Can't go to {0}", label), handle.failureReason(), UxRender.RED, 3200L);
        }
    }

    static int color(TimelineEvent.Kind kind) {
        return switch (kind) {
            case DEATH -> UxRender.RED;
            case CONTAINER -> UxRender.ORANGE;
            case WAYPOINT -> UxRender.ACCENT;
            case JOB, CHAIN -> UxRender.GREEN;
            case CHAT -> 0xFF8E7CF0;
            case MET -> 0xFF4FB3F0;
            case DIMENSION -> 0xFFA03CFF;
            case JOIN, LEAVE -> 0xFF9AA5AD;
        };
    }

    private float hover(String key, boolean on) {
        return this.hovers.computeIfAbsent(key, k -> new Spring(0, Spring.FAST_OMEGA)).target(on ? 1 : 0).get();
    }

    private static void set(float[] r, float x, float y, float w, float h) {
        r[0] = x;
        r[1] = y;
        r[2] = w;
        r[3] = h;
    }

    private static boolean inRect(float[] r, float x, float y) {
        return r[2] > 0 && x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3];
    }
}
