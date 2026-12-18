package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.data.AtlasSettings;
import com.mentalfrostbyte.jello.atlas.data.Snapshots;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.atlas.data.store.IoScheduler;
import com.mentalfrostbyte.jello.atlas.data.store.StoreStats;
import com.mentalfrostbyte.jello.atlas.data.store.WorldMaps;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Widgets.ButtonKind;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Storage (boards 01 and 02): what the Atlas keeps for this world, the caves it keeps, and every world's map on this
 * computer, with Remove now, Forget caves and Clear map behind a confirmation sheet. Opened from the "Saved for this
 * server" footer.
 */
final class StorageView extends View {
    private static final float ROW = 44;
    private static final float WORLD_ROW = 48;
    private static @Nullable StorageView last;

    private enum Page {
        STORAGE, WORLDS
    }

    /** A confirmation over the map. */
    private record Sheet(String title, String body, String keeps, String confirm, Runnable action) {
    }

    private Page page = Page.STORAGE;
    private @Nullable Sheet sheet;
    /** The world whose menu or sheet is open in the list. */
    private @Nullable Path chosen;
    private volatile List<WorldMaps.Entry> worlds = List.of();
    private volatile boolean listed;
    private StoreStats stats = StoreStats.EMPTY;
    private long statsAt;
    private @Nullable TerrainStore statsStore;
    private float scroll;

    private StorageView(AtlasScreen screen) {
        super(screen);
    }

    /** The screen's Storage view (one per screen). */
    static StorageView of(AtlasScreen screen) {
        StorageView view = last;
        if (view == null || view.screen != screen) {
            view = new StorageView(screen);
            last = view;
        }
        return view;
    }

    @Override
    String subtitle() {
        return JelloText.t("atlas.storage.subtitle", "Storage");
    }

    @Override
    void opened() {
        this.page = Page.STORAGE;
        this.sheet = null;
        this.chosen = null;
        this.scroll = 0;
        this.statsAt = 0;
        TerrainStore store = this.screen.store();
        if (store != null) {
            store.refreshStats();
        }
        this.listWorlds();
    }

    private void listWorlds() {
        IoScheduler.read(IoScheduler.Priority.PREFETCH, () -> {
            this.worlds = WorldMaps.list(Atlas.directory());
            this.listed = true;
        });
    }

    private StoreStats stats() {
        TerrainStore store = this.screen.store();
        long now = System.currentTimeMillis();
        if (store != this.statsStore || now - this.statsAt > 500) {
            this.stats = store == null ? StoreStats.EMPTY : store.stats();
            this.statsStore = store;
            this.statsAt = now;
        }
        return this.stats;
    }

    private static boolean server() {
        return Minecraft.getInstance().getSingleplayerServer() == null;
    }

    // ------------------------------------------------------------------------------------------------ words

    /** Megabytes, one decimal under 10 (and gigabytes past 1000 MB). */
    static String size(long bytes) {
        double mb = bytes / 1.0E6;
        if (mb >= 1000) {
            return JelloNumbers.decimal(mb / 1000, 1) + " GB";
        }
        return mb < 10 ? JelloNumbers.decimal(mb, 1) + " MB" : Math.round(mb) + " MB";
    }

    private static String dimensionName(String id) {
        String path = id.contains("_") && id.startsWith("minecraft_") ? id.substring("minecraft_".length()) : id;
        return switch (path) {
            case "overworld" -> JelloText.t("atlas.dimension.overworld", "Overworld");
            case "the_nether" -> JelloText.t("atlas.dimension.nether", "Nether");
            case "the_end" -> JelloText.t("atlas.dimension.end", "End");
            default -> {
                String name = path.replace('_', ' ');
                yield name.isEmpty() ? id : Character.toUpperCase(name.charAt(0)) + name.substring(1);
            }
        };
    }

    private static String when(long played) {
        if (played <= 0) {
            return "";
        }
        LocalDate then = Instant.ofEpochMilli(played).atZone(ZoneId.systemDefault()).toLocalDate();
        LocalDate today = LocalDate.now();
        long days = ChronoUnit.DAYS.between(then, today);
        if (days <= 0) {
            return JelloText.t("atlas.storage.today", "today");
        }
        if (days == 1) {
            return JelloText.t("atlas.storage.yesterday", "yesterday");
        }
        if (days < 14) {
            return JelloText.t("atlas.storage.daysAgo", "{0} days ago", days);
        }
        if (days < 60) {
            return JelloText.t("atlas.storage.weeksAgo", "{0} weeks ago", days / 7);
        }
        if (days < 730) {
            return JelloText.t("atlas.storage.monthsAgo", "{0} months ago", days / 30);
        }
        return JelloText.t("atlas.storage.yearsAgo", "{0} years ago", days / 365);
    }

    private static String date(long ms) {
        return JelloNumbers.dayMonth(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()));
    }

    private static List<String> wrap(Paint p, String text, float size, Paint.Weight weight, float width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(text)) {
            String next = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
            if (!line.isEmpty() && p.textWidth(next, size, weight) > width) {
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

    private static int mapColor() {
        return Style.accent();
    }

    private static int caveColor() {
        return Style.portal();
    }

    private static int timelineColor() {
        return Style.warning();
    }

    private static int oldColor() {
        return Style.wash(0.28F);
    }

    // ------------------------------------------------------------------------------------------------ side

    @Override
    void side(Paint p, float x, float y, float w, float h) {
        if (this.page == Page.WORLDS) {
            this.worldsSide(p, x, y, w, h);
        } else {
            this.storageSide(p, x, y, w, h);
        }
    }

    private void storageSide(Paint p, float x, float y, float w, float h) {
        StoreStats s = this.stats();
        TerrainStore store = this.screen.store();
        SideParts.title(p, x, y, JelloText.t("atlas.storage.title", "Storage"), store == null ? null : size(s.total()));
        p.mid(server() ? JelloText.t("atlas.storage.leadServer", "What the Atlas keeps for this server.")
                : JelloText.t("atlas.storage.leadWorld", "What the Atlas keeps for this world."), x + 20, y + 67, 13, Style.ink3(), Paint.Weight.LIGHT);

        this.bar(p, x + 20, y + 86, w - 40, 10, s);
        boolean oldGoing = s.old() > 0 && s.keepOldUntil() > 0;
        if (oldGoing) {
            // Some languages run this line long ("…, sobald die alten Dateien am 1. Jan. gelöscht werden"): it steps
            // down to fit under the bar, so the date is never cut off.
            String after = JelloText.t("atlas.storage.afterOld", "{0} once the old files go on {1}", size(s.total() - s.old()), date(s.keepOldUntil()));
            float size = 11;
            while (size > 9 && p.textWidth(after, size, Paint.Weight.LIGHT) > w - 40) {
                size -= 0.5F;
            }
            p.mid(after, x + 20, y + 108, size, Style.ink3(), Paint.Weight.LIGHT);
        }

        float row = y + 122;
        List<String> mapDims = new ArrayList<>();
        List<String> caveDims = new ArrayList<>();
        for (StoreStats.Dimension d : s.dimensions()) {
            if (d.chunks() > 0) {
                mapDims.add(dimensionName(d.id()));
            }
            if (d.caves() > 0) {
                caveDims.add(dimensionName(d.id()));
            }
        }
        String mapSub = mapDims.isEmpty() ? JelloText.t("atlas.storage.mapNone", "Ground and height · nothing explored yet")
                : JelloText.t("atlas.storage.mapSub", "Ground and height · {0}", String.join(", ", mapDims));
        String caveSub = caveDims.isEmpty() ? JelloText.t("atlas.storage.cavesNone", "Underground slices · none kept")
                : caveDims.size() == 1 ? JelloText.t("atlas.storage.cavesOne", "Underground slices, {0} only", caveDims.get(0))
                : JelloText.t("atlas.storage.cavesSub", "Underground slices · {0}", String.join(", ", caveDims));
        this.item(p, x, row, w, mapColor(), false, JelloText.t("atlas.storage.map", "Map"), mapSub, size(s.map()));
        row += ROW;
        this.item(p, x, row, w, caveColor(), false, JelloText.t("atlas.storage.caves", "Caves"), caveSub, size(s.caves()));
        row += ROW;
        this.item(p, x, row, w, timelineColor(), false, JelloText.t("atlas.storage.timeline", "Timeline"), this.timelineSub(), size(s.timeline()));
        row += ROW;
        if (s.old() > 0) {
            String sub = oldGoing ? JelloText.t("atlas.storage.oldSub", "Backup from before beta 5 · removed on {0}", date(s.keepOldUntil()))
                    : store != null && store.converting() ? JelloText.t("atlas.storage.oldMoving", "Backup from before beta 5 · moving to the new format…")
                    : JelloText.t("atlas.storage.oldKept", "Backup from before beta 5");
            this.item(p, x, row, w, oldColor(), true, JelloText.t("atlas.storage.old", "Old map files"), sub, size(s.old()));
            if (oldGoing) {
                this.screen.widgets.button(p, "st-remove-old", x + 36, row + 37, 24, null,
                        JelloText.t("atlas.storage.removeNow", "Remove now"), ButtonKind.SECONDARY, () -> this.ask(this.removeOldSheet(this.stats())));
                row += 30;
            }
            row += ROW;
        }

        p.rect(x + 20, row + 6, w - 40, 1, Style.divider());
        this.screen.widgets.section(p, JelloText.t("atlas.storage.keepCaves", "Keep caves"), x + 20, row + 22);
        AtlasSettings settings = this.screen.atlas.settings();
        String[] labels = {JelloText.t("atlas.storage.everywhere", "Everywhere"), JelloText.t("atlas.storage.near", "Near my places"),
                JelloText.t("atlas.storage.off", "Off")};
        this.choice(p, x + 20, row + 34, w - 40, 30, labels, settings.caves.ordinal(),
                index -> this.chooseCaves(AtlasSettings.Caves.values()[index], s));
        String about = switch (settings.caves) {
            case EVERYWHERE -> JelloText.t("atlas.storage.aboutEverywhere",
                    "Caves feed the slice view in Layers. Off frees {0}; the slice view then shows only the surface.", size(s.caves()));
            case NEAR -> JelloText.t("atlas.storage.aboutNear",
                    "Caves are kept within 256 blocks of your waypoints. Elsewhere the slice view shows only the surface.");
            case OFF -> JelloText.t("atlas.storage.aboutOff", "No caves are kept. The slice view shows only the surface.");
        };
        float line = row + 78;
        for (String text : wrap(p, about, 11.5F, Paint.Weight.LIGHT, w - 40)) {
            p.mid(text, x + 20, line, 11.5F, Style.ink2(), Paint.Weight.LIGHT);
            line += 15;
        }
        float buttons = line + 6;
        float forgetW = this.screen.widgets.button(p, "st-forget", x + 20, buttons, 26, null,
                JelloText.t("atlas.storage.forgetCaves", "Forget caves"), ButtonKind.SECONDARY, () -> {
                    if (s.caves() > 0 && this.sheet == null) {
                        this.ask(this.forgetSheet(s, false));
                    }
                });
        String clear = JelloText.t("atlas.storage.clearMap", "Clear this map…");
        float clearW = p.textWidth(clear, 13, Paint.Weight.MEDIUM) + 26;
        this.screen.widgets.tinted(p, "st-clear", x + 28 + forgetW, buttons, clearW, 26, null, clear, Style.danger(0.12F), Style.danger(),
                () -> {
                    if (store != null) {
                        this.ask(this.clearSheet(Atlas.worldName(), s.total(), s.km2(), this.snapshotCount(), null));
                    }
                });

        SideParts.footer(this.screen, p, x, y, w, h, true, () -> this.screen.show(AtlasScreen.Board.HOME));
    }

    /** A segmented choice whose segments are as wide as their labels. */
    private void choice(Paint p, float x, float y, float w, float h, String[] labels, int selected, java.util.function.IntConsumer pick) {
        float[] widths = new float[labels.length];
        float text = 0;
        for (int i = 0; i < labels.length; i++) {
            widths[i] = p.textWidth(labels[i], 13, Paint.Weight.LIGHT);
            text += widths[i];
        }
        if (!JelloUi.isUi6()) {
            this.choiceJello5(p, x, y, w, h, labels, widths, text, selected, pick);
            return;
        }
        float extra = (w - 6 - text) / labels.length;
        p.round(x, y, w, h, h / 2, Style.wash(0.06F));
        float at = x + 3;
        for (int i = 0; i < labels.length; i++) {
            float sw = widths[i] + extra;
            String id = "st-caves:" + i;
            boolean on = i == selected;
            if (on) {
                p.shadow(at, y + 3, sw, h - 6, (h - 6) / 2, Style.Elevation.KNOB);
                p.round(at, y + 3, sw, h - 6, (h - 6) / 2, Style.card());
            } else if (this.screen.hits.hover(id)) {
                p.round(at, y + 3, sw, h - 6, (h - 6) / 2, Style.wash(0.05F));
            }
            p.mid(labels[i], at + sw / 2, y + h / 2, 13, on ? Style.ink() : Style.ink2(), Paint.Weight.LIGHT, Ui6Canvas.Align.CENTER);
            int index = i;
            this.screen.hits.add(id, at, y, sw, h).click(() -> {
                if (index != selected) {
                    pick.accept(index);
                }
            });
            at += sw;
        }
    }

    private void choiceJello5(Paint p, float x, float y, float w, float h, String[] labels, float[] widths, float text, int selected,
                              java.util.function.IntConsumer pick) {
        float extra = (w - text) / labels.length;
        float r = 5;
        p.round(x, y, w, h, r, 0, 1, Style.divider());
        float at = x;
        for (int i = 0; i < labels.length; i++) {
            float sw = widths[i] + extra;
            String id = "st-caves:" + i;
            boolean on = i == selected;
            if (on) {
                p.push();
                p.clip(at, y, sw, h);
                p.round(x, y, w, h, r, Style.accent());
                p.pop();
            } else if (this.screen.hits.hover(id)) {
                p.rect(at, y, sw, h, Style.wash(0.04F));
            }
            if (i > 0) {
                p.rect(at, y, 1, h, Style.divider());
            }
            p.mid(labels[i], at + sw / 2, y + h / 2, 13, on ? Style.onAccent() : Style.ink2(), Paint.Weight.LIGHT, Ui6Canvas.Align.CENTER);
            int index = i;
            this.screen.hits.add(id, at, y, sw, h).click(() -> {
                if (index != selected) {
                    pick.accept(index);
                }
            });
            at += sw;
        }
    }

    /** The Jello 5 look's check circle, centred on ({@code cx}, {@code cy}). */
    private void check(Paint p, String id, float cx, float cy, boolean on, Runnable flip) {
        if (on) {
            p.circle(cx, cy, 11, Style.accent());
            p.icon("check", cx - 7, cy - 7, 14, Style.onAccent(), 2.4F);
        } else {
            p.ring(cx, cy, 10.5F, 1.5F, this.screen.hits.hover(id) ? Style.ink2() : Style.ink3());
        }
        this.screen.hits.add(id, cx - 14, cy - 14, 28, 28).click(flip);
    }

    private String timelineSub() {
        Snapshots snapshots = this.screen.atlas.snapshots();
        List<Snapshots.Snapshot> all = snapshots == null ? List.of() : snapshots.all();
        if (all.isEmpty()) {
            return JelloText.t("atlas.storage.timelineNone", "No snapshots yet");
        }
        int first = all.get(0).day();
        int lastDay = all.get(all.size() - 1).day();
        return all.size() == 1 ? JelloText.t("atlas.storage.timelineOne", "1 snapshot · Day {0}", first)
                : JelloText.t("atlas.storage.timelineSub", "{0} snapshots · Day {1} to Day {2}", all.size(), first, lastDay);
    }

    private int snapshotCount() {
        Snapshots snapshots = this.screen.atlas.snapshots();
        return snapshots == null ? 0 : snapshots.all().size();
    }

    /** One line of what is kept: a colour dot, its name and what it is, and its size. */
    private void item(Paint p, float x, float row, float w, int color, boolean hatched, String name, String sub, String size) {
        float dot = 8;
        float dx = x + 20;
        float dy = row + 22 - dot / 2;
        p.round(dx, dy, dot, dot, 3.4F, color);
        if (hatched) {
            this.hatch(p, dx, dy, dot, dot, 3);
        }
        p.mid(name, x + 38, row + 14, 13, Style.ink(), Paint.Weight.LIGHT);
        p.mid(p.fit(sub, 10.5F, Paint.Weight.LIGHT, w - 38 - (hatched ? 20 : 70)), x + 38, row + 30, 10.5F, Style.ink3(),
                Paint.Weight.LIGHT);
        p.mid(size, x + w - 20, row + (hatched ? 14 : 22), 13, Style.ink(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
    }

    /** White diagonal stripes over a box (old files). */
    private void hatch(Paint p, float x, float y, float w, float h, float step) {
        p.push();
        p.clip(x, y, w, h);
        int white = Ui6Color.argb(150, 255, 255, 255);
        for (float at = -h; at < w; at += step * 2) {
            p.line(x + at, y + h, x + at + h, y, step * 0.7F, white);
        }
        p.pop();
    }

    /** Map · Caves · Timeline · Old files, as parts of the total. */
    private void bar(Paint p, float x, float y, float w, float h, StoreStats s) {
        long[] parts = {s.map(), s.caves(), s.timeline(), s.old()};
        int[] colors = {mapColor(), caveColor(), timelineColor(), oldColor()};
        long total = Math.max(1, s.total());
        p.push();
        p.clip(x, y, w, h);
        p.round(x, y, w, h, 3, Style.wash(0.07F));
        float at = x;
        for (int i = 0; i < parts.length; i++) {
            if (parts[i] <= 0) {
                continue;
            }
            float part = w * parts[i] / total;
            float drawn = Math.max(2, part - 2);
            p.rect(at, y, drawn, h, colors[i]);
            if (i == 3) {
                this.hatch(p, at, y, drawn, h, 3.5F);
            }
            at += part;
        }
        p.pop();
    }

    private void chooseCaves(AtlasSettings.Caves caves, StoreStats s) {
        if (this.sheet != null) {
            return;
        }
        AtlasSettings settings = this.screen.atlas.settings();
        if (caves == AtlasSettings.Caves.OFF && s.caves() > 0) {
            this.ask(this.forgetSheet(s, true)); // board 03: "Off frees …" asks first
            return;
        }
        settings.caves = caves;
        this.screen.atlas.saveSettings();
    }

    // ------------------------------------------------------------------------------------------------ all worlds

    private void worldsSide(Paint p, float x, float y, float w, float h) {
        List<WorldMaps.Entry> list = this.worlds;
        long total = 0;
        for (WorldMaps.Entry e : list) {
            total += e.bytes();
        }
        boolean back = this.screen.hits.hover("st-back");
        p.icon("chevleft", x + 13, y + 30, 18, back ? Style.ink() : Style.ink3(), 2);
        this.screen.hits.add("st-back", x + 8, y + 22, 28, 34).click(() -> this.page = Page.STORAGE);
        SideParts.title(p, x + 18, y, JelloText.t("atlas.storage.allWorlds", "All worlds"), this.listed ? size(total) : null);
        p.mid(JelloText.t("atlas.storage.allLead", "Atlas maps on this computer, biggest first."), x + 20, y + 67, 13, Style.ink3(), Paint.Weight.LIGHT);

        float top = y + 88;
        float bottom = y + h - 55 - 104;
        float listH = Math.max(WORLD_ROW, bottom - top);
        float content = list.size() * WORLD_ROW;
        float max = Math.max(0, content - listH);
        this.scroll = Math.max(0, Math.min(max, this.scroll));
        this.screen.hits.add("st-list", x, top, w, listH)
                .scroll(amount -> this.scroll = Math.max(0, Math.min(max, this.scroll - (float) amount * WORLD_ROW)));
        TerrainStore store = this.screen.store();
        Path here = store == null ? null : store.dir().toAbsolutePath().normalize();
        p.push();
        p.clip(x, top, w, listH);
        for (int i = 0; i < list.size(); i++) {
            float row = top + i * WORLD_ROW - this.scroll;
            if (row + WORLD_ROW < top || row > top + listH) {
                continue;
            }
            WorldMaps.Entry entry = list.get(i);
            boolean current = entry.dir().toAbsolutePath().normalize().equals(here);
            String id = "st-world:" + entry.dir().getFileName();
            SideParts.rowBackground(this.screen, p, id, x, row, w, WORLD_ROW, entry.dir().equals(this.chosen));
            p.round(x + 20, row + 10, 28, 28, 8, Style.wash(0.06F));
            p.icon(entry.server() ? "server" : "home", x + 26.5F, row + 16.5F, 15, Style.ink3(), 2);
            p.mid(p.fit(entry.name(), 13, Paint.Weight.LIGHT, w - 58 - 100), x + 58, row + 18, 13, Style.ink(), Paint.Weight.LIGHT);
            float sx = x + 58;
            if (current) {
                sx += p.mid(JelloText.t("atlas.storage.hereNow", "Here now"), sx, row + 33, 10.5F, Style.successText(), Paint.Weight.LIGHT);
                sx += p.mid(" · ", sx, row + 33, 10.5F, Style.ink3(), Paint.Weight.LIGHT);
            }
            String played = when(entry.played());
            p.mid(SideParts.area(entry.km2()) + (played.isEmpty() ? "" : " · " + played), sx, row + 33, 10.5F, Style.ink3(), Paint.Weight.LIGHT);
            p.mid(size(entry.bytes()), x + w - 44, row + 24, 13, Style.ink(), Paint.Weight.LIGHT, Ui6Canvas.Align.RIGHT);
            String more = id + ":more";
            p.icon("more", x + w - 36, row + 17, 15, this.screen.hits.hover(more) ? Style.ink() : Style.ink3(), 2);
            float clipped = Math.max(row, top);
            float visible = Math.max(0, Math.min(row + WORLD_ROW, top + listH) - clipped);
            this.screen.hits.add(id, x, clipped, w, visible)
                    .scroll(amount -> this.scroll = Math.max(0, Math.min(max, this.scroll - (float) amount * WORLD_ROW)));
            float mx = x + w - 36;
            float my = row + WORLD_ROW / 2 + 12;
            this.screen.hits.add(more, x + w - 42, clipped, 30, visible).click(() -> this.worldMenu(entry, current, mx, my));
        }
        if (this.listed && list.isEmpty()) {
            p.mid(JelloText.t("atlas.storage.noMaps", "No Atlas maps yet."), x + 20, top + 20, 12, Style.ink3(), Paint.Weight.LIGHT);
        }
        p.pop();

        float sy = top + Math.min(listH, content) + 10;
        p.rect(x + 20, sy, w - 40, 1, Style.divider());
        AtlasSettings settings = this.screen.atlas.settings();
        p.mid(JelloText.t("atlas.storage.notice", "Tell me when maps pass 1 GB"), x + 20, sy + 22, 13, Style.ink(), Paint.Weight.LIGHT);
        p.mid(JelloText.t("atlas.storage.noticeSub", "A notice only. Jello never removes a map by itself."), x + 20, sy + 38, 10.5F,
                Style.ink3(), Paint.Weight.LIGHT);
        Runnable flip = () -> {
            settings.sizeNotice = !settings.sizeNotice;
            this.screen.atlas.saveSettings();
        };
        if (JelloUi.isUi6()) {
            this.screen.widgets.toggle(p, "st-notice", x + w - 20, sy + 29, settings.sizeNotice, flip);
        } else {
            this.check(p, "st-notice", x + w - 31, sy + 29, settings.sizeNotice, flip);
        }
        String folder = JelloText.t("atlas.storage.openFolder", "Open the Atlas folder");
        boolean hover = this.screen.hits.hover("st-folder");
        float fw = p.mid(folder, x + 20, sy + 70, 12, hover ? Style.accent() : Style.accentText(), Paint.Weight.LIGHT);
        this.screen.hits.add("st-folder", x + 16, sy + 60, fw + 8, 20).click(() -> Blaze3D.openPath(Atlas.directory()));

        SideParts.footer(this.screen, p, x, y, w, h, false, () -> this.page = Page.STORAGE);
    }

    private void worldMenu(WorldMaps.Entry entry, boolean current, float x, float y) {
        if (this.sheet != null) {
            return;
        }
        this.chosen = entry.dir();
        List<AtlasScreen.Item> items = new ArrayList<>();
        items.add(new AtlasScreen.Item("close", JelloText.t("atlas.storage.clearMenu", "Clear map…"), () -> {
            if (current) {
                StoreStats s = this.stats();
                this.ask(this.clearSheet(entry.name(), s.total(), s.km2(), this.snapshotCount(), null));
            } else {
                this.ask(this.clearSheet(entry.name(), entry.bytes(), entry.km2(), entry.snapshots(), entry.dir()));
            }
        }));
        items.add(new AtlasScreen.Item("folder", JelloText.t("atlas.storage.showFolder", "Show in folder"),
                () -> Blaze3D.openPath(entry.dir())));
        this.screen.openMenu(x - 170, y, items);
    }

    // ------------------------------------------------------------------------------------------------ sheets

    private void ask(Sheet sheet) {
        this.screen.closeMenu();
        this.sheet = sheet;
    }

    private void dismiss() {
        this.sheet = null;
        this.chosen = null;
    }

    private Sheet clearSheet(String name, long bytes, double km2, int snapshots, @Nullable Path other) {
        String body = snapshots <= 0
                ? JelloText.t("atlas.storage.clearBodyNone", "Frees {0}: the explored map ({1}) and its caves.", size(bytes), SideParts.area(km2))
                : snapshots == 1
                ? JelloText.t("atlas.storage.clearBodyOne", "Frees {0}: the explored map ({1}), its caves and 1 timeline snapshot.", size(bytes), SideParts.area(km2))
                : JelloText.t("atlas.storage.clearBody", "Frees {0}: the explored map ({1}), its caves and {2} timeline snapshots.",
                size(bytes), SideParts.area(km2), snapshots);
        return new Sheet(JelloText.t("atlas.storage.clearTitle", "Clear the map of {0}?", name), body,
                JelloText.t("atlas.storage.clearKeeps", "Waypoints, routes and deaths stay."),
                JelloText.t("atlas.storage.clearConfirm", "Clear map"), () -> {
            Runnable done = () -> {
                this.listWorlds();
                this.statsAt = 0;
                this.screen.toast(JelloText.t("atlas.storage.cleared", "Cleared the map of {0}", name));
            };
            if (other == null) {
                this.screen.atlas.clearMap(done);
            } else {
                this.screen.atlas.clearWorld(other, done);
            }
        });
    }

    /** Board 03: "Forget the caves?" ({@code turnOff} false) or "Turn caves off?" (Keep caves → Off). */
    private Sheet forgetSheet(StoreStats s, boolean turnOff) {
        String body = turnOff
                ? JelloText.t("atlas.storage.offBody",
                "Frees {0}: the caves kept so far. No new caves are kept, and the slice view shows only the surface.", size(s.caves()))
                : JelloText.t("atlas.storage.forgetBody", "Frees {0}: the caves kept so far. New caves are kept again as you explore.",
                size(s.caves()));
        return new Sheet(turnOff ? JelloText.t("atlas.storage.offTitle", "Turn caves off?")
                : JelloText.t("atlas.storage.forgetTitle", "Forget the caves?"), body,
                JelloText.t("atlas.storage.forgetKeeps", "The map, waypoints and timeline stay."),
                turnOff ? JelloText.t("atlas.storage.offConfirm", "Turn off") : JelloText.t("atlas.storage.forgetConfirm", "Forget caves"), () -> {
            if (turnOff) {
                this.screen.atlas.settings().caves = AtlasSettings.Caves.OFF;
                this.screen.atlas.saveSettings();
            }
            this.forgetCaves();
        });
    }

    /** Board 03: "Remove the old map files?" */
    private Sheet removeOldSheet(StoreStats s) {
        return new Sheet(JelloText.t("atlas.storage.oldTitle", "Remove the old map files?"),
                JelloText.t("atlas.storage.oldBody", "Frees {0}: the backup from before beta 5, due to go on {1}. An older Jello can’t open this map after that.",
                        size(s.old()), date(s.keepOldUntil())),
                JelloText.t("atlas.storage.oldKeeps", "The map, caves and timeline stay."),
                JelloText.t("atlas.storage.oldConfirm", "Remove"), this::removeOldFiles);
    }

    private void forgetCaves() {
        TerrainStore store = this.screen.store();
        if (store != null) {
            store.forgetCaves();
            store.refreshStats();
        }
        this.statsAt = 0;
    }

    private void removeOldFiles() {
        TerrainStore store = this.screen.store();
        if (store != null) {
            store.removeOldFilesNow();
            store.refreshStats();
        }
        this.statsAt = 0;
    }

    // ------------------------------------------------------------------------------------------------ dev

    /** Closes the sheet (screenshot scenarios). */
    void closeSheet() {
        this.dismiss();
    }

    /** All worlds (screenshot scenarios). */
    void showWorlds() {
        this.page = Page.WORLDS;
        this.scroll = 0;
        this.listWorlds();
    }

    /** Board 03's sheets: {@code forget}, {@code off} or {@code old} (screenshot scenarios). */
    void showSheet(String kind) {
        StoreStats s = this.stats();
        switch (kind) {
            case "forget" -> this.ask(this.forgetSheet(s, false));
            case "off" -> this.ask(this.forgetSheet(s, true));
            case "old" -> this.ask(this.removeOldSheet(s));
            default -> throw new IllegalArgumentException("atlas storage sheet " + kind);
        }
    }

    /** The Clear-map sheet for the world in {@code folder} (screenshot scenarios). False until the list is read. */
    boolean showClearSheet(String folder) {
        if (!this.listed) {
            return false;
        }
        for (WorldMaps.Entry entry : this.worlds) {
            if (entry.dir().getFileName().toString().equals(folder)) {
                this.chosen = entry.dir();
                this.ask(this.clearSheet(entry.name(), entry.bytes(), entry.km2(), entry.snapshots(), entry.dir()));
            }
        }
        return true;
    }

    // ------------------------------------------------------------------------------------------------ pane

    @Override
    void pane(Paint p, float x, float y, float w, float h) {
        MapPane.Options options = new MapPane.Options();
        options.buttons = false;
        options.coords = false;
        options.interactive = this.sheet == null;
        this.screen.map.draw(p, x, y, w, h, options);
        this.screen.home().savedPill(p, x + 16, y + 16);

        float bx = x + w - 52;
        this.screen.widgets.roundButton(p, "btn-layers", bx, y + 62, "layers", Style.ink(), () -> this.screen.show(AtlasScreen.Board.LAYERS));
        this.screen.widgets.roundButton(p, "btn-timeline", bx, y + 106, "clock", Style.ink(), () -> this.screen.show(AtlasScreen.Board.TIMELINE));
        this.screen.widgets.roundButton(p, "btn-poster", bx, y + 150, "camera", Style.ink(), () -> this.screen.show(AtlasScreen.Board.POSTER));
        p.shadow(bx, y + 194, 36, 36, 18, Style.Elevation.ACCENT);
        p.circle(bx + 18, y + 212, 18, Style.accent());
        p.icon("disk", bx + 9, y + 203, 18, Style.onAccent(), 2);
        this.screen.hits.add("btn-storage", bx, y + 194, 36, 36).click(() -> this.screen.show(AtlasScreen.Board.HOME));

        if (this.page == Page.STORAGE) {
            this.allMapsCard(p, x + 16, y + h - 79, 273, 63);
        }
        if (this.sheet != null) {
            this.sheet(p, this.sheet, x, y, w, h);
        }
    }

    /** "All Atlas maps on this computer · 6 worlds · 72 MB · See all". */
    private void allMapsCard(Paint p, float x, float y, float w, float h) {
        List<WorldMaps.Entry> list = this.worlds;
        long total = 0;
        for (WorldMaps.Entry e : list) {
            total += e.bytes();
        }
        p.shadow(x, y, w, h, 12, Style.Elevation.CARD);
        p.round(x, y, w, h, 12, Style.panel(0.92F), 1, Style.card(0.25F));
        p.mid(JelloText.t("atlas.storage.allMaps", "All Atlas maps on this computer"), x + 14, y + 20, 13, Style.ink(), Paint.Weight.MEDIUM);
        String count = !this.listed ? "…" : list.size() == 1 ? JelloText.t("atlas.storage.oneWorld", "1 world · {0}", size(total))
                : JelloText.t("atlas.storage.worlds", "{0} worlds · {1}", list.size(), size(total));
        p.mid(count, x + 14, y + 43, 11.5F, Style.ink3(), Paint.Weight.LIGHT);
        String see = JelloText.t("atlas.storage.seeAll", "See all");
        boolean hover = this.screen.hits.hover("st-see-all");
        float sw = p.textWidth(see, 12, Paint.Weight.LIGHT);
        float sx = x + w - 30 - sw;
        int color = hover ? Style.accent() : Style.accentText();
        p.mid(see, sx, y + 43, 12, color, Paint.Weight.LIGHT);
        p.icon("chev", sx + sw + 3, y + 37, 12, color, 2);
        this.screen.hits.add("st-see-all", sx - 6, y + 31, sw + 26, 24).click(() -> {
            if (this.sheet == null) {
                this.page = Page.WORLDS;
                this.scroll = 0;
                this.listWorlds();
            }
        });
    }

    private void sheet(Paint p, Sheet sheet, float x, float y, float w, float h) {
        p.rect(x, y, w, h, Ui6Color.argb(92, 0, 0, 0));
        this.screen.hits.add("st-scrim", x, y, w, h).click(() -> {
        }).scroll(amount -> {
        });
        float sw = 360;
        float pad = 24;
        List<String> body = wrap(p, sheet.body(), 13, Paint.Weight.LIGHT, sw - pad * 2);
        float sh = 23 + 26 + body.size() * 18 + 12 + 18 + 8 + 16 + 20 + 30 + 20;
        float sx = x + (w - sw) / 2;
        float sy = y + Math.max(16, (h - sh) / 2 - 12);
        p.shadow(sx, sy, sw, sh, 14, Style.Elevation.WINDOW);
        p.round(sx, sy, sw, sh, 14, Style.card());
        this.screen.hits.add("st-sheet", sx, sy, sw, sh).click(() -> {
        });
        float at = sy + 23 + 12;
        p.mid(p.fit(sheet.title(), 19, Paint.Weight.LIGHT, sw - pad * 2), sx + pad, at, 19, Style.ink(), Paint.Weight.LIGHT);
        at += 26;
        for (String line : body) {
            p.mid(line, sx + pad, at, 13, Style.ink2(), Paint.Weight.LIGHT);
            at += 18;
        }
        at += 12;
        p.icon("check", sx + pad, at - 7, 13, Style.successText(), 2);
        p.mid(sheet.keeps(), sx + pad + 20, at, 12, Style.successText(), Paint.Weight.LIGHT);
        at += 20;
        p.mid(JelloText.t("atlas.storage.undone", "This can't be undone."), sx + pad, at, 11, Style.ink3(), Paint.Weight.LIGHT);
        at += 24;
        float confirmW = p.textWidth(sheet.confirm(), 13, Paint.Weight.MEDIUM) + 30;
        float bx = sx + sw - pad - confirmW;
        this.screen.widgets.tinted(p, "st-sheet-ok", bx, at, confirmW, 30, null, sheet.confirm(), Style.danger(), Style.onAccent(), () -> {
            this.dismiss();
            sheet.action().run();
        });
        String cancel = JelloText.t("atlas.storage.cancel", "Cancel");
        float cancelW = p.textWidth(cancel, 13, Paint.Weight.MEDIUM) + 30;
        this.screen.widgets.tinted(p, "st-sheet-cancel", bx - 8 - cancelW, at, cancelW, 30, null, cancel, Style.wash(0.07F), Style.ink(),
                this::dismiss);
    }
}
