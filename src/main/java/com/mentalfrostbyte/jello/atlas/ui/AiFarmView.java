package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.farm.FarmScan;
import com.mentalfrostbyte.jello.ai.jobs.AiGrammar;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiFarmWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiFarmField;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static com.mentalfrostbyte.jello.atlas.ui.AiAtlas.t;

/**
 * Jello AI's Farm panel on the Atlas (board f06), opened from Farm setup: a drag on the map picks the farm's corners
 * (Shift-drag adds to it), the side counts what is in the box and has the options that matter there, and the job goes
 * into the queue or starts. Esc goes back to Farm setup with "Around me". The map's right-click menu opens it too
 * ("Farm an area here…", {@link #at}), with every crop; Esc then goes back to the map, as in the Area panel.
 */
final class AiFarmView extends View {
    /** How much of a farm's height is above and below the ground the map shows. */
    private static final int MARGIN = 2;
    /** A player standing in the box farms their own floor too: a greenhouse, where the map shows the roof. */
    private static final int FLOOR = 4;
    private static final long HEIGHTS_MS = 1_000L;
    private static final int CHEST = 0xFFA0692F;

    private int x1;
    private int z1;
    private int x2;
    private int z2;
    private final JobSpec.Farm from;
    private final @Nullable Consumer<JobSpec.Farm> back;
    private boolean store;
    private boolean boneMeal;
    private boolean keep;
    private final AiFarmField field = new AiFarmField();
    private int low;
    private int high;
    private int[] heightsOf = {};
    private long heightsAt;
    /** What is wanted of the last look: ripe crops, and kinds with a ripe one. */
    private int ripe;
    private int kinds;

    /** The panel for the map's right-click menu: the Area panel's 16 blocks around the spot, and Farm setup's own defaults. */
    static AiFarmView at(AtlasScreen screen, BlockPos spot) {
        return new AiFarmView(screen, new JobSpec.Farm(spot.offset(-8, 0, -8), spot.offset(7, 0, 7), List.of(), true, null, false, false, ""),
                null);
    }

    /** {@code back} hears the job as it is when Esc leaves, and opens Farm setup on it; null when it wasn't opened there. */
    AiFarmView(AtlasScreen screen, JobSpec.Farm from, @Nullable Consumer<JobSpec.Farm> back) {
        super(screen);
        this.from = from;
        this.back = back;
        this.box(from.corner1().getX(), from.corner1().getZ(), from.corner2().getX(), from.corner2().getZ());
        this.store = from.store();
        this.boneMeal = from.boneMeal();
        this.keep = from.keep();
    }

    void box(int x1, int z1, int x2, int z2) {
        this.x1 = Math.min(x1, x2);
        this.z1 = Math.min(z1, z2);
        this.x2 = Math.max(x1, x2);
        this.z2 = Math.max(z1, z2);
    }

    @Override
    String subtitle() {
        return t("ai.farming.title", "Farm");
    }

    /** The map moves to the farm, close enough to see its rows. */
    @Override
    void opened() {
        this.screen.focus(null);
        this.screen.camera.jump((this.x1 + this.x2 + 1) / 2.0, (this.z1 + this.z2 + 1) / 2.0);
        int across = Math.max(this.x2 - this.x1, this.z2 - this.z1) + 1;
        this.screen.camera.jumpZoom(Math.max(MapCamera.MIN_ZOOM, Math.min(MapCamera.MAX_ZOOM, 320.0 / across)));
    }

    // ------------------------------------------------------------------------------------------------ the job

    private JobSpec.Farm spec() {
        this.heights();
        JobSpec.Farm farm = this.farm(this.high);
        // a square box as high as "around me" would read as one
        return AiFarmWords.radius(farm) > 0 ? this.farm(this.high + 1) : farm;
    }

    private JobSpec.Farm farm(int top) {
        return new JobSpec.Farm(new BlockPos(this.x1, top, this.z1), new BlockPos(this.x2, this.low, this.z2), this.from.crops(), this.store,
                this.store ? this.from.chest() : null, this.boneMeal, this.keep, AiFarmWords.crops(this.from.crops()));
    }

    /** The box's height: the ground the map shows there, a little over and under it. */
    private void heights() {
        int[] box = {this.x1, this.z1, this.x2, this.z2};
        long now = System.currentTimeMillis();
        if (Arrays.equals(box, this.heightsOf) && now - this.heightsAt < HEIGHTS_MS) {
            return;
        }

        this.heightsOf = box;
        this.heightsAt = now;
        int step = 1 + Math.max(this.x2 - this.x1, this.z2 - this.z1) / 64;
        int nx = (this.x2 - this.x1) / step + 1;
        int nz = (this.z2 - this.z1) / step + 1;
        int[] ground = new int[nx * nz];
        for (int i = 0; i < ground.length; i++) {
            int x = this.x1 + i % nx * step;
            int z = this.z1 + i / nx * step;
            ground[i] = this.screen.surfaceY(x, z, this.screen.dim);
        }

        Minecraft mc = Minecraft.getInstance();
        BlockPos me = mc.player == null ? null : mc.player.blockPosition();
        boolean inside = me != null && me.getX() >= this.x1 - 2 && me.getX() <= this.x2 + 2 && me.getZ() >= this.z1 - 2 && me.getZ() <= this.z2 + 2;
        int[] range = heights(ground, inside ? me.getY() : null);
        this.low = range[0];
        this.high = range[1];
    }

    /**
     * The lowest and highest block to farm over {@code ground} (the first free block of each column), at most
     * {@link AiFarmField#MAX_HEIGHT} high: around the player's {@code feet} when they stand in the box, else around the
     * middle of the ground.
     */
    static int[] heights(int[] ground, @Nullable Integer feet) {
        int[] sorted = ground.clone();
        Arrays.sort(sorted);
        int low = sorted[0] - MARGIN;
        int high = sorted[sorted.length - 1] + MARGIN;
        if (feet != null) {
            low = Math.min(low, feet - FLOOR);
            high = Math.max(high, feet + FLOOR);
        }

        // one less than the most, so a box can still be told from "around me"
        int most = AiFarmField.MAX_HEIGHT - 1;
        if (high - low + 1 > most) {
            int middle = feet != null ? feet : sorted[sorted.length / 2];
            low = Math.min(Math.max(low, middle - most / 2), high - most + 1);
            high = low + most - 1;
        }

        return new int[]{low, high};
    }

    private boolean tooBig() {
        return this.x2 - this.x1 + 1 > AiFarmField.MAX_ACROSS || this.z2 - this.z1 + 1 > AiFarmField.MAX_ACROSS;
    }

    private void send(boolean queue) {
        JobSpec.Farm spec = this.spec();
        if (AiActions.run(spec, queue)) {
            if (!queue) {
                this.screen.toast(AiWords.jobTitle(spec));
            }

            AiAtlas.leave(this.screen);
        }
    }

    /** Back in Farm setup: the crops and options as they are now, around the player. */
    private void back() {
        if (this.back == null) {
            AiAtlas.leave(this.screen);
            return;
        }

        BlockPos me = Minecraft.getInstance().player == null ? this.from.corner1() : Minecraft.getInstance().player.blockPosition();
        int r = AiFarmWords.radius(this.from);
        this.back.accept(JobSpec.Farm.around(me, r > 0 ? r : AiGrammar.FARM_RADIUS, this.from.crops(), this.store, this.from.chest(),
                this.boneMeal, this.keep, this.from.label()));
    }

    // ------------------------------------------------------------------------------------------------ side

    @Override
    void side(Paint p, float x, float y, float w, float h) {
        JobSpec.Farm spec = this.spec();
        FarmScan scan = this.field.look(spec.corner1(), spec.corner2()).scan();
        this.ripe = 0;
        this.kinds = 0;
        for (Map.Entry<JobSpec.Crop, FarmScan.Counts> e : scan.counts().entrySet()) {
            if (spec.farms(e.getKey()) && e.getValue().ripe() > 0) {
                this.ripe += e.getValue().ripe();
                this.kinds++;
            }
        }

        float room = w - 38;
        p.mid(t("ai.farming.title", "Farm"), x + 19, y + 26, 17, Style.ink(), Paint.Weight.LIGHT);
        float at = y + 47;
        String help = this.back == null ? t("ai.farming.atlas_help_here", "Drag on the map for the corners. Jello farms every crop in the box.")
                : t("ai.farming.atlas_help", "Drag on the map for the corners. Crops and options are as in Farm setup.");
        for (String line : AiAtlas.wrap(p, help, 11, Paint.Weight.LIGHT, room)) {
            p.mid(line, x + 19, at, 11, Style.ink2(), Paint.Weight.LIGHT);
            at += 13;
        }

        at += 10;
        String[] corners = {t("ai.atlas.corner1", "Corner 1"), t("ai.atlas.corner2", "Corner 2")};
        int[][] xz = {{this.x1, this.z1}, {this.x2, this.z2}};
        float cw = Math.max(p.textWidth(corners[0], 13, Paint.Weight.LIGHT), p.textWidth(corners[1], 13, Paint.Weight.LIGHT));
        for (int i = 0; i < 2; i++) {
            p.circle(x + 23, at, 4, i == 0 ? Style.accent() : Style.warning());
            p.mid(corners[i], x + 34, at, 13, Style.ink(), Paint.Weight.LIGHT);
            p.mid(t("ai.atlas.xz", "X {0} · Z {1}", AiWords.coord(xz[i][0]), AiWords.coord(xz[i][1])), x + 34 + cw + 14, at, 13, Style.ink2(),
                    Paint.Weight.LIGHT);
            at += 21.5F;
        }

        at += 5;
        p.mid(t("ai.atlas.size", "Size"), x + 19, at, 10.5F, Style.ink3(), Paint.Weight.LIGHT);
        String size = spec.sizeX() + " × " + spec.sizeZ();
        float sw = p.mid(size, x + 19, at + 14, 17, Style.ink(), Paint.Weight.LIGHT);
        boolean big = this.tooBig();
        String[] found = AiFarmWords.found(scan);
        if (big) {
            at += 31;
            for (String line : AiAtlas.wrap(p, t("ai.farming.too_big", "Too big: a farm is at most {0} × {1} blocks and {2} high.",
                    AiFarmField.MAX_ACROSS, AiFarmField.MAX_ACROSS, AiFarmField.MAX_HEIGHT), 11, Paint.Weight.LIGHT, room)) {
                p.mid(line, x + 19, at, 11, Style.warning(), Paint.Weight.LIGHT);
                at += 13;
            }

            at += 9;
        } else {
            p.mid(p.fit("· " + found[0] + " · " + found[2], 11, Paint.Weight.LIGHT, room - sw - 5), x + 19 + sw + 5, at + 15, 11, Style.ink3(),
                    Paint.Weight.LIGHT);
            at += 47;
        }

        this.screen.widgets.section(p, t("ai.farming.in_box", "In the box · {0} ripe", AiWords.num(this.ripe)), x + 19, at);
        at += 12;
        this.crops(p, spec, scan, x + 19, at);
        at += 110;

        BlockPos chest = this.from.chest() != null ? this.from.chest() : scan.nearestChest();
        String stores = !this.store ? t("ai.farming.store_off", "Off: the harvest stays with you")
                : chest == null ? t("ai.farming.no_chest_box", "No chest in the box")
                : AiFarmWords.chestTitle(chest) + " · " + (inside(chest) ? t("ai.farming.in_the_box", "in the box") : AiFarmWords.chestFacts(chest));
        boolean rounds = this.keep && this.from.chest() != null; // a picked chest takes the harvest after each round too
        this.option(p, x, at, w, rounds ? t("ai.farming.store_each", "Store in a chest every round")
                : t("ai.farming.store", "Store in a chest when full"), stores);
        this.screen.widgets.toggle(p, "ai-farm-store", x + w - 19, at + 5, this.store, () -> this.store = !this.store);
        at += 36;
        this.option(p, x, at, w, t("ai.farming.bone_meal", "Bone meal"), t("ai.farming.you_have", "You have {0}", AiWords.num(AiFarmWords.boneMeal())));
        this.screen.widgets.toggle(p, "ai-farm-bone-meal", x + w - 19, at + 5, this.boneMeal, () -> this.boneMeal = !this.boneMeal);
        at += 40;
        String[] ways = {t("ai.farming.once_cap", "Once"), t("ai.farming.keep", "Keep farming")};
        float kw = AiAtlas.segmentedWidth(ways, 26, 121);
        p.mid(p.fit(t("ai.farming.how_long", "How long"), 13, Paint.Weight.LIGHT, room - kw - 8), x + 19, at, 13, Style.ink(), Paint.Weight.LIGHT);
        this.screen.widgets.segmented(p, "ai-farm-keep", x + w - 19 - kw, at - 13, kw, 26, ways, this.keep ? 1 : 0, i -> this.keep = i == 1);
        at += 31;

        String queue = t("ai.atlas.add_queue", "Add to queue");
        String start = t("ai.farming.start", "Start farming");
        float qw = Math.max(113, p.textWidth(queue, 13, Paint.Weight.MEDIUM) + 37);
        float bw = Math.max(111, p.textWidth(start, 13, Paint.Weight.MEDIUM) + 37);
        boolean below = qw + 7 + bw > room; // long words: one under the other
        Widgets kit = this.screen.widgets;
        kit.tinted(p, "ai-farm-queue", x + 19, at, qw, 28, "plus", queue, Style.card(0.98F), big ? Style.ink3() : Style.ink(),
                big ? () -> { } : () -> this.send(true));
        if (below) {
            at += 35;
        }

        kit.tinted(p, "ai-farm-start", below ? x + 19 : x + 26 + qw, at, bw, 28, "play", start, big ? Style.wash(0.07F) : Style.accent(),
                big ? Style.ink3() : Style.onAccent(), big ? () -> { } : () -> this.send(false));
        if (this.back == null) {
            return; // Esc goes back to the map, as the hint over it says
        }

        at += 59;
        float nx = x + 25;
        p.ring(nx, at, 4.2F, 1.2F, Style.ink3());
        for (int i = 0; i < 4; i++) {
            float dx = i == 0 ? -1 : i == 1 ? 1 : 0;
            float dy = i == 2 ? -1 : i == 3 ? 1 : 0;
            p.line(nx + dx * 3, at + dy * 3, nx + dx * 6.2F, at + dy * 6.2F, 1.2F, Style.ink3());
        }

        int r = AiFarmWords.radius(this.from);
        for (String line : AiAtlas.wrap(p, t("ai.farming.or_around", "Or press Esc for Around me: Jello takes the fields within {0} blocks of where you stand.",
                r > 0 ? r : AiGrammar.FARM_RADIUS), 10.5F, Paint.Weight.LIGHT, room - 19)) {
            p.mid(line, x + 38, at, 10.5F, Style.ink3(), Paint.Weight.LIGHT);
            at += 12.5F;
        }
    }

    /** Ripe crops by kind, two rows of five; a kind that Farm setup left out, or with none here, is faint. */
    private void crops(Paint p, JobSpec.Farm spec, FarmScan scan, float x, float y) {
        JobSpec.Crop[] all = JobSpec.Crop.values();
        for (int i = 0; i < all.length; i++) {
            FarmScan.Counts counts = scan.counts().get(all[i]);
            int n = counts == null ? 0 : counts.ripe();
            float cx = x + 25.5F + i % 5 * 56;
            float top = y + i / 5 * 47;
            boolean on = spec.farms(all[i]);
            String item = AiFarmWords.item(all[i]);
            p.push();
            p.alpha(!on ? 0.3F : n == 0 ? 0.5F : 1);
            p.kit(this.screen.kit, () -> {
                AiKit.item(this.screen.kit, item, cx - 10, top, 20);
                return null;
            });
            p.mid(AiWords.num(n), cx, top + 27, 11, n > 0 ? Style.ink() : Style.ink3(), Paint.Weight.LIGHT, Ui6Canvas.Align.CENTER);
            p.pop();
        }
    }

    /** A title and the line under it, left of a switch. */
    private void option(Paint p, float x, float y, float w, String title, String sub) {
        float room = w - 38 - 40;
        float size = p.textWidth(title, 13, Paint.Weight.LIGHT) > room ? 11.5F : 13;
        p.mid(p.fit(title, size, Paint.Weight.LIGHT, room), x + 19, y, size, Style.ink(), Paint.Weight.LIGHT);
        p.mid(p.fit(sub, 10, Paint.Weight.LIGHT, room), x + 19, y + 12.5F, 10, Style.ink3(), Paint.Weight.LIGHT);
    }

    private boolean inside(BlockPos at) {
        return at.getX() >= this.x1 && at.getX() <= this.x2 && at.getZ() >= this.z1 && at.getZ() <= this.z2;
    }

    // ------------------------------------------------------------------------------------------------ map

    @Override
    void pane(Paint p, float x, float y, float w, float h) {
        MapPane map = this.screen.map;
        // the drag picks the box instead of moving the map; the map's buttons come after and stay on top
        this.screen.hits.add("map", x, y, w, h).drag(new Hits.Drag() {
            private boolean started;
            private boolean add;
            private int ax;
            private int az;
            private int[] before = new int[4];

            @Override
            public void move(float mx, float my) {
                BlockPos at = map.blockAt(mx, my);
                AiFarmView view = AiFarmView.this;
                if (!this.started) {
                    this.started = true;
                    this.add = Minecraft.getInstance().hasShiftDown();
                    this.ax = at.getX();
                    this.az = at.getZ();
                    this.before = new int[]{view.x1, view.z1, view.x2, view.z2};
                    return;
                }

                if (this.add) {
                    view.box(Math.min(this.before[0], Math.min(this.ax, at.getX())), Math.min(this.before[1], Math.min(this.az, at.getZ())),
                            Math.max(this.before[2], Math.max(this.ax, at.getX())), Math.max(this.before[3], Math.max(this.az, at.getZ())));
                } else {
                    view.box(this.ax, this.az, at.getX(), at.getZ());
                }
            }
        }).rightClick(map::contextMenu).scroll(amount -> this.screen.camera.zoomAt(Math.pow(1.2, amount),
                this.screen.hits.mouseX() - x - w / 2, this.screen.hits.mouseY() - y - h / 2));

        MapPane.Options options = new MapPane.Options();
        options.buttons = true;
        options.interactive = false;
        options.menu = MapPane.SpotMenu.KEEP;
        options.callout = false;
        options.coordsTail = t("ai.atlas.shift_drag", "Shift-drag to add to the box");
        map.draw(p, x, y, w, h, options);
        AiAtlas.hint(this.screen, p, x + 15, y + 15, "minecraft:wheat", t("ai.farming.pick_farm", "Pick the farm"),
                "· " + t("ai.atlas.pick_area_rest", "drag on the map · Esc to cancel"));
    }

    /** The box on the map (the route layer calls this, under the pins): its size, its corners, what is ripe, its chest. */
    void drawBox(Paint p, MapPane map) {
        JobSpec.Farm spec = this.spec();
        outline(p, map, spec);
        float left = map.sx(this.x1);
        float right = map.sx(this.x2 + 1);
        float top = map.sy(this.z1);
        float bottom = map.sy(this.z2 + 1);
        FarmScan scan = this.field.look(spec.corner1(), spec.corner2()).scan();
        BlockPos chest = this.store ? this.from.chest() != null ? this.from.chest() : scan.nearestChest() : null;
        boolean pinned = chest != null && this.pinned(chest);
        if (chest != null) {
            chest(p, map, chest, !pinned);
        }

        String size = spec.sizeX() + " × " + spec.sizeZ();
        float sw = p.textWidth(size, 11, Paint.Weight.MEDIUM) + 16;
        float at = left + 9 + sw / 2;
        if (pinned && Math.abs(map.sy(chest.getZ() + 0.5) - 26 - (top - 18)) < 24
                && Math.abs(map.sx(chest.getX() + 0.5) - at) < 24 + sw / 2 + p.textWidth(AiFarmWords.chestTitle(chest), 12, Paint.Weight.MEDIUM)) {
            at = right - 9 - sw / 2; // the chest's pin and its name are drawn over the left end
        }

        AiAtlas.chip(p, size, at, top - 18, Style.accent(), Style.onAccent());
        if (!this.tooBig()) {
            String what = t("ai.farming.ripe", "{0} ripe", AiWords.num(this.ripe)) + " · " + (this.kinds == 1
                    ? t("ai.farming.kinds_1", "1 crop") : t("ai.farming.kinds_n", "{0} crops", AiWords.num(this.kinds)));
            AiAtlas.tag(p, what, left + AiAtlas.tagWidth(p, what) / 2, bottom + 20);
        }

        corner(p, left, top, Style.accent());
        corner(p, right, bottom, Style.warning());
    }

    /** A farm's area on the map, as it is drawn while its job runs: filled, in a white and accent edge. */
    static void outline(Paint p, MapPane map, JobSpec.Farm farm) {
        float left = map.sx(Math.min(farm.corner1().getX(), farm.corner2().getX()));
        float right = map.sx(Math.max(farm.corner1().getX(), farm.corner2().getX()) + 1);
        float top = map.sy(Math.min(farm.corner1().getZ(), farm.corner2().getZ()));
        float bottom = map.sy(Math.max(farm.corner1().getZ(), farm.corner2().getZ()) + 1);
        p.round(left, top, Math.max(2, right - left), Math.max(2, bottom - top), 1, Ui6Color.withAlpha(Style.accent(), 0.16F));
        float[] xs = {left, right, right, left, left};
        float[] ys = {top, top, bottom, bottom, top};
        p.polyline(xs, ys, 5, 3.4F, Style.card(0.95F), 0, 0);
        p.polyline(xs, ys, 5, 2, Style.accent(), 6.5F, 4);
    }

    /** A waypoint pin sits on the chest, with its name. */
    private boolean pinned(BlockPos chest) {
        return this.screen.atlas.settings().waypoints && this.screen.waypoints(this.screen.dim).stream()
                .anyMatch(w -> w.yKnown() && w.pos().distSqr(chest) <= 9.0);
    }

    /** The chest a farm stores in, with its name under it unless its pin has it. */
    private static void chest(Paint p, MapPane map, BlockPos at, boolean named) {
        float cx = map.sx(at.getX() + 0.5);
        float cy = map.sy(at.getZ() + 0.5);
        p.round(cx - 6, cy - 6, 12, 12, 3, Style.card());
        p.round(cx - 4.3F, cy - 4.3F, 8.6F, 8.6F, 2, CHEST);
        if (named) {
            AiAtlas.tag(p, AiFarmWords.chestTitle(at), cx, cy + 20);
        }
    }

    private static void corner(Paint p, float cx, float cy, int color) {
        p.shadow(cx - 6, cy - 6, 12, 12, 6, Style.Elevation.KNOB);
        p.circle(cx, cy, 6.5F, Style.card());
        p.circle(cx, cy, 4.5F, color);
    }

    // ------------------------------------------------------------------------------------------------ keys

    @Override
    boolean key(int key) {
        if (key == InputConstants.KEY_ESCAPE) {
            this.back();
            return true;
        }

        if (key == InputConstants.KEY_SLASH) {
            AiAtlas.leave(this.screen);
        }

        return false;
    }

    /** The job's crops in line on the map, the one it cuts now bigger. */
    static void crops(Paint p, MapPane map, List<BlockPos> next, int color) {
        for (int i = next.size() - 1; i >= 0; i--) {
            float x = map.sx(next.get(i).getX() + 0.5);
            float y = map.sy(next.get(i).getZ() + 0.5);
            if (i == 0) {
                p.circle(x, y, 5, Style.card());
            }

            p.circle(x, y, i == 0 ? 3.6F : 2.2F, color);
        }
    }
}
