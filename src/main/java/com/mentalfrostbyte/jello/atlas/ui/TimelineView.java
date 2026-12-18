package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.data.Snapshots;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** How the base grew: the stored snapshots, what each added and a scrubber to play them. */
final class TimelineView extends View {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "atlas-timeline");
        thread.setDaemon(true);
        return thread;
    });
    private static final long STEP_MS = 1600;
    private static final long FADE_MS = 450;

    /** A row: a stored snapshot, or today when {@code snapshot} is null. */
    private record Entry(int day, double km2, String title, String note, Snapshots.@Nullable Snapshot snapshot) {
    }

    private int selected = -1;
    private int shown = -1;
    private int before = -1;
    private long shownAt;
    private boolean playing;
    private long steppedAt;
    private float scroll;

    /** The last pictures looked at (each 1.5 MB): kept up to {@link #PICTURES}. */
    private static final int PICTURES = 4;
    private final Map<String, BufferedImage> pictures = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<>(8, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> eldest) {
                    return this.size() > PICTURES;
                }
            });
    private final Set<String> loading = ConcurrentHashMap.newKeySet();
    private final Map<String, Ui6Texture> textures = new java.util.LinkedHashMap<>(8, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Ui6Texture> eldest) {
            if (this.size() > PICTURES) {
                eldest.getValue().release();
                return true;
            }
            return false;
        }
    };
    private final Map<String, Ui6Texture> thumbnails = new HashMap<>();

    private volatile List<Snapshots.Feature> todayAdded = List.of();
    private long scannedAt;

    TimelineView(AtlasScreen screen) {
        super(screen);
    }

    @Override
    String subtitle() {
        return JelloText.t("atlas.timeline.subtitle", "Timeline");
    }

    @Override
    void opened() {
        this.selected = -1;
        this.shown = -1;
        this.before = -1;
        this.playing = false;
        this.screen.showDimension(Level.OVERWORLD);
        Snapshots snapshots = this.screen.atlas.snapshots();
        Minecraft mc = Minecraft.getInstance();
        BlockPos home = snapshots != null && snapshots.latest() != null
                ? new BlockPos(snapshots.latest().homeX(), 64, snapshots.latest().homeZ())
                : mc.player == null ? BlockPos.ZERO : Atlas.home(mc.player.blockPosition());
        this.screen.camera.center(home.getX(), home.getZ());
    }

    void release() {
        this.textures.values().forEach(Ui6Texture::release);
        this.thumbnails.values().forEach(Ui6Texture::release);
        this.textures.clear();
        this.thumbnails.clear();
        this.pictures.clear();
    }

    private int today() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 1 : Atlas.day(mc.level);
    }

    private List<Entry> entries() {
        List<Entry> out = new ArrayList<>();
        Snapshots snapshots = this.screen.atlas.snapshots();
        int today = this.today();
        if (snapshots != null) {
            for (Snapshots.Snapshot snapshot : snapshots.all()) {
                if (snapshot.day() < today) {
                    out.add(new Entry(snapshot.day(), snapshot.km2(), snapshot.title(), snapshot.note(), snapshot));
                }
            }
        }
        TerrainStore store = this.screen.store();
        double km2 = store == null ? 0 : store.chunkCount(RouteSession.dimensionId(Level.OVERWORLD)) * 256.0 / 1.0E6;
        this.scanToday(out);
        out.add(new Entry(today, km2, JelloText.t("atlas.timeline.today", "Today"), todayNote(), null));
        return out;
    }

    private String todayNote() {
        List<String> names = new ArrayList<>();
        for (Snapshots.Feature feature : this.todayAdded) {
            String name = feature.label().toLowerCase(java.util.Locale.ROOT);
            if (!names.contains(name)) {
                names.add(name);
            }
        }
        if (names.isEmpty()) {
            return JelloText.t("atlas.timeline.nothingNew", "Nothing new since the last snapshot");
        }
        String out = "+ " + String.join(", + ", names.subList(0, Math.min(2, names.size())));
        return names.size() > 2 ? JelloText.t("atlas.timeline.more", "{0}, + {1} more", out, names.size() - 2) : out;
    }

    /** What has been built since the last snapshot, looked for now and then. */
    private void scanToday(List<Entry> stored) {
        TerrainStore store = this.screen.store();
        long now = System.currentTimeMillis();
        if (store == null || stored.isEmpty() || now - this.scannedAt < 5000) {
            return;
        }
        this.scannedAt = now;
        Snapshots.Snapshot last = stored.get(stored.size() - 1).snapshot();
        WORKER.execute(() -> {
            try {
                List<Snapshots.Feature> added = Snapshots.added(last.features(),
                        Snapshots.features(store, RouteSession.dimensionId(Level.OVERWORLD), last.homeX() - Snapshots.WIDTH / 2,
                                last.homeZ() - Snapshots.HEIGHT / 2, Snapshots.WIDTH, Snapshots.HEIGHT));
                this.todayAdded = added;
            } catch (RuntimeException e) {
                Client.logger.warn("Atlas: could not look for new buildings", e);
            }
        });
    }

    private @Nullable BufferedImage picture(Snapshots.Snapshot snapshot) {
        BufferedImage picture = this.pictures.get(snapshot.key());
        Snapshots snapshots = this.screen.atlas.snapshots();
        if (picture == null && snapshots != null && this.loading.add(snapshot.key())) {
            WORKER.execute(() -> {
                BufferedImage read = snapshots.image(snapshot);
                if (read != null) {
                    this.pictures.put(snapshot.key(), read);
                }
                this.loading.remove(snapshot.key());
            });
        }
        return picture;
    }

    private @Nullable Ui6Texture texture(Snapshots.Snapshot snapshot) {
        Ui6Texture texture = this.textures.get(snapshot.key());
        if (texture == null) {
            BufferedImage picture = this.picture(snapshot);
            if (picture != null) {
                texture = Ui6Texture.of("atlas snapshot", picture);
                this.textures.put(snapshot.key(), texture);
            }
        }
        return texture;
    }

    private @Nullable Ui6Texture thumbnail(Snapshots.Snapshot snapshot) {
        Ui6Texture texture = this.thumbnails.get(snapshot.key());
        if (texture == null) {
            BufferedImage picture = this.picture(snapshot);
            if (picture != null) {
                // the middle of the picture, where the base is
                BufferedImage small = new BufferedImage(160, 108, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = small.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                int cx = picture.getWidth() / 2;
                int cy = picture.getHeight() / 2;
                g.drawImage(picture, 0, 0, 160, 108, cx - 160, cy - 108, cx + 160, cy + 108, null);
                g.dispose();
                texture = Ui6Texture.of("atlas thumbnail", small);
                this.thumbnails.put(snapshot.key(), texture);
            }
        }
        return texture;
    }

    private void select(int index) {
        this.selected = index;
    }

    private int index(List<Entry> entries) {
        return this.selected < 0 || this.selected >= entries.size() ? entries.size() - 1 : this.selected;
    }

    @Override
    void side(Paint p, float x, float y, float w, float h) {
        List<Entry> entries = this.entries();
        int current = this.index(entries);
        SideParts.title(p, x, y, JelloText.t("atlas.timeline.title", "Timeline"),
                entries.size() == 1 ? JelloText.t("atlas.timeline.snapshotOne", "1 snapshot") : JelloText.t("atlas.timeline.snapshotMany", "{0} snapshots", entries.size()), Style.success(0.14F), Style.successText());
        p.mid(JelloText.t("atlas.timeline.lead1", "The Atlas keeps a snapshot every few in-game"), x + 20, y + 67, 13, Style.ink3(), Paint.Weight.LIGHT);
        p.mid(JelloText.t("atlas.timeline.lead2", "days, on this computer."), x + 20, y + 83, 13, Style.ink3(), Paint.Weight.LIGHT);

        float top = y + 101;
        float chartHeight = 101;
        float listHeight = Math.max(68, Math.min(entries.size() * 68, h - 101 - chartHeight - 72));
        float max = Math.max(0, entries.size() * 68 - listHeight);
        this.scroll = Math.max(0, Math.min(max, this.scroll));
        this.screen.hits.add("tl-list", x, top, w, listHeight)
                .scroll(amount -> this.scroll = Math.max(0, Math.min(max, this.scroll - (float) amount * 68)));
        p.push();
        p.clip(x, top, w, listHeight);
        for (int i = 0; i < entries.size(); i++) {
            float row = top + i * 68 - this.scroll;
            if (row + 68 < top || row > top + listHeight) {
                continue;
            }
            Entry entry = entries.get(i);
            String id = "tl:" + i;
            SideParts.rowBackground(this.screen, p, id, x, row, w, 68, i == current);
            float tx = x + 14;
            float ty = row + 7;
            p.round(tx, ty, 80, 54, 9, Style.voidColor());
            if (entry.snapshot() != null) {
                Ui6Texture thumb = this.thumbnail(entry.snapshot());
                if (thumb != null) {
                    p.image(thumb, tx, ty, 80, 54, 9, Ui6Canvas.Fit.COVER, 1);
                }
            } else {
                Ui6Texture last = i > 0 && entries.get(i - 1).snapshot() != null ? this.thumbnail(entries.get(i - 1).snapshot()) : null;
                if (last != null) {
                    p.image(last, tx, ty, 80, 54, 9, Ui6Canvas.Fit.COVER, 1);
                } else {
                    p.icon("clock", tx + 31, ty + 18, 18, Style.onAccent());
                }
            }
            float dw = p.mid(JelloText.t("atlas.timeline.day", "Day {0}", entry.day()), x + 106, row + 17, 15, Style.ink(), Paint.Weight.MEDIUM);
            p.mid("· " + SideParts.area(entry.km2()), x + 111 + dw, row + 17.5F, 12, Style.ink3(), Paint.Weight.LIGHT);
            p.mid(p.fit(entry.title(), 13, Paint.Weight.LIGHT, w - 116), x + 106, row + 35, 13, Style.ink(), Paint.Weight.LIGHT);
            p.mid(p.fit(entry.note(), 12, Paint.Weight.LIGHT, w - 116), x + 106, row + 51, 12, Style.ink3(), Paint.Weight.LIGHT);
            int index = i;
            float clipped = Math.max(row, top);
            this.screen.hits.add(id, x, clipped, w, Math.max(0, Math.min(row + 68, top + listHeight) - clipped))
                    .click(() -> {
                        this.playing = false;
                        this.select(index);
                    })
                    .scroll(amount -> this.scroll = Math.max(0, Math.min(max, this.scroll - (float) amount * 68)));
        }
        p.pop();
        float chartTop = top + listHeight + 8;
        if (chartTop + chartHeight <= y + h - 55) {
            this.chart(p, entries, x + 20, chartTop, w - 41, chartHeight);
        }
        SideParts.footer(this.screen, p, x, y, w, h);
    }

    /** The explored area over the snapshots. */
    private void chart(Paint p, List<Entry> entries, float x, float y, float w, float h) {
        p.round(x, y, w, h, 12, Style.wash(0.05F));
        p.mid(JelloText.t("atlas.timeline.explored", "Explored area"), x + 12, y + 17, 12, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(SideParts.area(entries.get(entries.size() - 1).km2()), x + w - 12, y + 17, 12, Style.ink3(), Paint.Weight.LIGHT,
                Ui6Canvas.Align.RIGHT);
        double top = entries.stream().mapToDouble(Entry::km2).max().orElse(1);
        int first = entries.get(0).day();
        int last = Math.max(first + 1, entries.get(entries.size() - 1).day());
        int n = entries.size();
        float[] xs = new float[n + 2];
        float[] ys = new float[n + 2];
        float left = x + 18;
        float right = x + w - 12;
        float floor = y + h - 12;
        for (int i = 0; i < n; i++) {
            xs[i + 1] = left + (right - left) * (entries.get(i).day() - first) / (last - first);
            ys[i + 1] = floor - (float) (entries.get(i).km2() / Math.max(1.0E-6, top)) * (h - 46);
        }
        if (n == 1) {
            xs[1] = right;
        }
        xs[0] = left;
        ys[0] = n == 1 ? floor : ys[1];
        xs[n + 1] = right;
        ys[n + 1] = ys[n];
        for (int i = 0; i <= n; i++) {
            p.polygon(new float[] {xs[i], xs[i + 1], xs[i + 1], xs[i]}, new float[] {ys[i], ys[i + 1], floor, floor}, 4, Style.accent(0.12F));
        }
        p.polyline(xs, ys, n + 2, 2, Style.accent(), 0, 0);
        for (int i = 1; i <= n; i++) {
            p.circle(xs[i], ys[i], 4, Style.card());
            p.ring(xs[i], ys[i], 3.5F, 1.6F, Style.accent());
        }
    }

    @Override
    void pane(Paint p, float x, float y, float w, float h) {
        List<Entry> entries = this.entries();
        long now = System.currentTimeMillis();
        if (this.playing && now - this.steppedAt > STEP_MS) {
            this.steppedAt = now;
            int next = this.index(entries) + 1;
            if (next >= entries.size()) {
                this.playing = false;
            } else {
                this.select(next);
            }
        }
        int current = this.index(entries);
        if (current != this.shown) {
            this.before = this.shown;
            this.shown = current;
            this.shownAt = now;
        }
        float fade = Math.min(1, (now - this.shownAt) / (float) FADE_MS);

        MapPane map = this.screen.map;
        MapPane.Options options = new MapPane.Options();
        options.pins = false;
        options.players = false;
        options.route = false;
        options.zoom = false;
        options.coords = false;
        options.scale = false;
        options.toggle = false;
        map.draw(p, x, y, w, h, options);
        if (this.before >= 0 && this.before < entries.size() && fade < 1) {
            this.snapshot(p, entries.get(this.before), 1);
        }
        Entry entry = entries.get(current);
        this.snapshot(p, entry, fade);
        this.features(p, entry, fade);

        float dw = p.textWidth(JelloText.t("atlas.timeline.day", "Day {0}", entry.day()), 16, Paint.Weight.MEDIUM);
        String rest = "· " + (current == 0 && entry.snapshot() != null ? JelloText.t("atlas.timeline.firstNight", "first night") : entry.title().toLowerCase(java.util.Locale.ROOT));
        float total = 36 + dw + 8 + p.textWidth(rest, 13, Paint.Weight.LIGHT) + 14;
        this.screen.widgets.pill(p, x + 16, y + 16, total, 34);
        p.icon("clock", x + 29, y + 26, 14, Style.accent(), 2);
        p.mid(JelloText.t("atlas.timeline.day", "Day {0}", entry.day()), x + 51, y + 33, 16, Style.ink(), Paint.Weight.MEDIUM);
        p.mid(rest, x + 59 + dw, y + 33.5F, 13, Style.ink2(), Paint.Weight.LIGHT);

        map.dimensionToggle(p, x + w - 16, y + 16);
        float bx = x + w - 52;
        this.screen.widgets.roundButton(p, "btn-layers", bx, y + 62, "layers", Style.ink(),
                () -> this.screen.show(AtlasScreen.Board.LAYERS));
        p.shadow(bx, y + 106, 36, 36, 18, Style.Elevation.ACCENT);
        p.circle(bx + 18, y + 124, 18, Style.accent());
        p.icon("clock", bx + 9, y + 115, 18, Style.onAccent(), 2);
        this.screen.hits.add("btn-timeline", bx, y + 106, 36, 36).click(() -> this.screen.show(AtlasScreen.Board.HOME));
        this.screen.widgets.roundButton(p, "btn-poster", bx, y + 150, "camera", Style.ink(),
                () -> this.screen.show(AtlasScreen.Board.POSTER));

        this.scrubber(p, entries, current, x + 16, y + h - 108, w - 32, 92);
    }

    /** A stored picture laid over the live map; today is the live map itself. */
    private void snapshot(Paint p, Entry entry, float opacity) {
        if (entry.snapshot() == null) {
            return;
        }
        Ui6Texture texture = this.texture(entry.snapshot());
        if (texture == null) {
            return;
        }
        MapPane map = this.screen.map;
        int x0 = entry.snapshot().homeX() - Snapshots.WIDTH / 2;
        int z0 = entry.snapshot().homeZ() - Snapshots.HEIGHT / 2;
        float left = map.sx(x0);
        float top = map.sy(z0);
        float right = map.sx(x0 + Snapshots.WIDTH);
        float bottom = map.sy(z0 + Snapshots.HEIGHT);
        // what was not explored then stays dark
        p.rect(-10, -10, p.width + 20, p.height + 20, com.mentalfrostbyte.jello.ui6.Ui6Color.withAlpha(Style.voidColor(), opacity));
        p.tile(texture, left, top, right - left, bottom - top, 0, 0, 1, 1, opacity);
    }

    private void features(Paint p, Entry entry, float fade) {
        List<Snapshots.Feature> added = entry.snapshot() != null ? entry.snapshot().added() : this.todayAdded;
        MapPane map = this.screen.map;
        p.push();
        p.alpha(fade);
        List<float[]> taken = new java.util.ArrayList<>(); // label centres and half widths
        List<Runnable> labels = new java.util.ArrayList<>(); // drawn after every leader line, so none crosses a label
        for (int i = 0; i < Math.min(8, added.size()); i++) {
            Snapshots.Feature feature = added.get(i);
            float cx = map.sx(feature.x() + 0.5);
            float cy = map.sy(feature.z() + 0.5);
            String text = "+ " + feature.label();
            float tw = p.textWidth(text, 12, Paint.Weight.MEDIUM) + 18;
            float ly = cy - 20;
            // step up past labels already placed
            for (int tries = 0; tries < 8; tries++) {
                float at = ly;
                if (taken.stream().noneMatch(t -> Math.abs(t[1] - at) < 23 && Math.abs(t[0] - cx) < t[2] + tw / 2 + 2)) {
                    break;
                }
                ly -= 24;
            }
            taken.add(new float[] {cx, ly, tw / 2});
            if (ly < cy - 20) {
                p.line(cx, cy, cx, ly + 10, 1.5F, Style.success());
            }
            float at = ly;
            labels.add(() -> {
                p.shadow(cx - tw / 2, at - 11, tw, 22, 11, Style.Elevation.CARD);
                p.round(cx - tw / 2, at - 11, tw, 22, 11, Style.success());
                p.mid(text, cx, at, 12, Style.onAccent(), Paint.Weight.MEDIUM, Ui6Canvas.Align.CENTER);
                p.circle(cx, cy, 5, Style.card());
                p.circle(cx, cy, 2.5F, Style.accent());
            });
        }
        labels.forEach(Runnable::run);
        p.pop();
    }

    private void scrubber(Paint p, List<Entry> entries, int current, float x, float y, float w, float h) {
        this.screen.hits.block("tl-card", x, y, w, h);
        p.shadow(x, y, w, h, 18, Style.Elevation.POPOVER);
        p.round(x, y, w, h, 18, Style.panel(0.92F), 1, Style.card(0.4F));
        float cx = x + 41;
        float cy = y + h / 2;
        float press = this.screen.widgets.ease("play", "press", this.screen.hits.pressed("play") ? 0.92F : 1);
        p.push();
        p.scaleAbout(press, cx, cy);
        p.shadow(cx - 22, cy - 22, 44, 44, 22, Style.Elevation.ACCENT);
        p.circle(cx, cy, 22, Style.accent());
        p.icon(this.playing ? "pause" : "play", cx - 9, cy - 9, 18, Style.onAccent());
        p.pop();
        this.screen.hits.add("play", cx - 22, cy - 22, 44, 44).click(() -> {
            this.playing = !this.playing;
            if (this.playing) {
                if (current >= entries.size() - 1) {
                    this.select(0);
                }
                this.steppedAt = System.currentTimeMillis();
            }
        });
        Entry entry = entries.get(current);
        int today = entries.get(entries.size() - 1).day();
        p.mid(JelloText.t("atlas.timeline.day", "Day {0}", entry.day()), x + 75, cy - 8, 26, Style.ink(), Paint.Weight.BOLD);
        p.mid(JelloText.t("atlas.timeline.ofDays", "of {0} days", Math.max(today, entry.day())), x + 75, cy + 15, 12, Style.ink3(), Paint.Weight.LIGHT);

        float left = x + 188;
        float right = x + w - 26;
        float trackY = y + 58;
        int span = Math.max(1, today - 1);
        p.round(left, trackY - 2, right - left, 4, 2, Style.accent(0.2F));
        float knob = left + (right - left) * (entry.day() - 1) / span;
        p.round(left, trackY - 2, knob - left, 4, 2, Style.accent());
        for (int i = 0; i < entries.size(); i++) {
            float at = left + (right - left) * (entries.get(i).day() - 1) / span;
            boolean on = i == current;
            p.mid(JelloText.t("atlas.timeline.day", "Day {0}", entries.get(i).day()), at, y + 23, 12, on ? Style.accent() : Style.ink3(),
                    on ? Paint.Weight.MEDIUM : Paint.Weight.LIGHT, Ui6Canvas.Align.CENTER);
            p.circle(at, y + 37, on ? 5 : 4, Style.accent());
            int index = i;
            this.screen.hits.add("tl-mark:" + i, at - 20, y + 14, 40, 30).click(() -> {
                this.playing = false;
                this.select(index);
            });
        }
        p.shadow(knob - 10, trackY - 10, 20, 20, 10, Style.Elevation.CARD);
        p.circle(knob, trackY, 10, Style.card());
        p.ring(knob, trackY, 10, 2.5F, Style.accent());
        this.screen.hits.add("tl-track", left - 10, trackY - 12, right - left + 20, 24).drag((mx, my) -> {
            this.playing = false;
            double day = 1 + Math.max(0, Math.min(1, (mx - left) / (right - left))) * span;
            int nearest = 0;
            for (int i = 1; i < entries.size(); i++) {
                if (Math.abs(entries.get(i).day() - day) < Math.abs(entries.get(nearest).day() - day)) {
                    nearest = i;
                }
            }
            this.select(nearest);
        });
    }
}
