package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.ai.api.Estimate;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.BiConsumer;

import static com.mentalfrostbyte.jello.atlas.ui.AiAtlas.t;

/**
 * Jello AI's Area panel on the Atlas (board 17): a drag on the map picks the box's corners (Shift-drag adds to it), the
 * side sets how deep it goes and what to keep, and the job goes into the queue or starts. Esc goes back to the Atlas.
 */
final class AiAreaView extends View {
    /** A job this big gets the warning: blocks, or an hour of work. */
    private static final int BIG_BLOCKS = 50_000;
    private static final double BIG_TICKS = 20 * 60 * 60;
    /** Uses of a diamond pickaxe. */
    private static final int PICKAXE = 1561;

    private int x1;
    private int z1;
    private int x2;
    private int z2;
    private final TextInput top = new TextInput("ai-area-top", "", 4, null);
    private final TextInput bottom = new TextInput("ai-area-bottom", "", 4, null);
    private int topY;
    private int bottomY;
    private JobSpec.Keep keep = JobSpec.Keep.ORES;
    private boolean seal = true;
    /** Opened from the Area screen: it hears the corners, and starts the job itself. */
    private @Nullable BiConsumer<@Nullable BlockPos, @Nullable BlockPos> back;
    private @Nullable BlockPos before1;
    private @Nullable BlockPos before2;
    private JobSpec.@Nullable Area estimated;
    private Estimate estimate = Estimate.UNKNOWN;

    AiAreaView(AtlasScreen screen, BlockPos at) {
        super(screen);
        this.x1 = at.getX() - 8;
        this.z1 = at.getZ() - 8;
        this.x2 = at.getX() + 7;
        this.z2 = at.getZ() + 7;
        int min = Minecraft.getInstance().level == null ? -64 : Minecraft.getInstance().level.getMinY();
        this.topY = at.getY();
        this.bottomY = Math.max(min, at.getY() - 32);
        this.top.set(String.valueOf(this.topY));
        this.bottom.set(String.valueOf(this.bottomY));
    }

    AiAreaView(AtlasScreen screen, BlockPos at, @Nullable BlockPos corner1, @Nullable BlockPos corner2,
               BiConsumer<@Nullable BlockPos, @Nullable BlockPos> back) {
        this(screen, at);
        this.back = back;
        this.before1 = corner1;
        this.before2 = corner2;
        if (corner1 != null && corner2 != null) {
            this.box(corner1.getX(), corner1.getZ(), corner2.getX(), corner2.getZ());
            this.topY = Math.max(corner1.getY(), corner2.getY());
            this.bottomY = Math.min(corner1.getY(), corner2.getY());
            this.top.set(String.valueOf(this.topY));
            this.bottom.set(String.valueOf(this.bottomY));
        }
    }

    void box(int x1, int z1, int x2, int z2) {
        this.x1 = Math.min(x1, x2);
        this.z1 = Math.min(z1, z2);
        this.x2 = Math.max(x1, x2);
        this.z2 = Math.max(z1, z2);
    }

    @Override
    String subtitle() {
        return t("ai.atlas.area_sub", "Area");
    }

    private JobSpec.Area spec() {
        this.readDepth();
        BlockPos c1 = new BlockPos(this.x1, Math.max(this.topY, this.bottomY), this.z1);
        BlockPos c2 = new BlockPos(this.x2, Math.min(this.topY, this.bottomY), this.z2);
        MineRules rules = JelloAi.get().settings().mineRules();
        JobSpec.Area draft = new JobSpec.Area(c1, c2, JobSpec.AreaOrder.LAYERS, this.keep, false, this.seal, rules, "");
        // the size alone: job titles say "Clear {label}"
        String label = t("ai.area.label", "{0} × {1} × {2}", draft.sizeX(), draft.sizeY(), draft.sizeZ());
        return new JobSpec.Area(c1, c2, JobSpec.AreaOrder.LAYERS, this.keep, false, this.seal, rules, label);
    }

    /** The depth fields as numbers; a field that does not read as one keeps the last good value. */
    private void readDepth() {
        this.topY = number(this.top.text(), this.topY);
        this.bottomY = number(this.bottom.text(), this.bottomY);
    }

    private static int number(String text, int fallback) {
        try {
            int value = Integer.parseInt(text.trim().replace('−', '-'));
            return Math.max(-2048, Math.min(2048, value));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** The engine's estimate, asked again only when the box or its settings change. */
    private Estimate estimate(JobSpec.Area spec) {
        if (!spec.equals(this.estimated)) {
            this.estimated = spec;
            this.estimate = JelloAi.get().estimate(spec);
        }

        return this.estimate;
    }

    private void send(boolean queue) {
        JobSpec.Area spec = this.spec();
        if (AiActions.run(spec, queue)) {
            if (!queue) {
                this.screen.toast(AiWords.jobTitle(spec));
            }

            AiAtlas.leave(this.screen);
        }
    }

    // ------------------------------------------------------------------------------------------------ side

    @Override
    void side(Paint p, float x, float y, float w, float h) {
        JobSpec.Area spec = this.spec();
        p.mid(t("ai.atlas.area", "Area"), x + 19, y + 26, 17, Style.ink(), Paint.Weight.LIGHT);
        p.mid(t("ai.atlas.area_help", "Drag on the map for the corners. Set the depth here."), x + 19, y + 47, 11, Style.ink2(),
                Paint.Weight.LIGHT);

        String[] corners = {t("ai.atlas.corner1", "Corner 1"), t("ai.atlas.corner2", "Corner 2")};
        int[][] at = {{this.x1, this.z1}, {this.x2, this.z2}};
        for (int i = 0; i < 2; i++) {
            float cy = y + 73 + i * 22.5F;
            p.circle(x + 23, cy, 4, i == 0 ? Style.accent() : Style.warning());
            p.mid(corners[i], x + 34, cy, 13, Style.ink(), Paint.Weight.LIGHT);
            p.mid(t("ai.atlas.xz", "X {0} · Z {1}", AiWords.coord(at[i][0]), AiWords.coord(at[i][1])), x + 96, cy, 13, Style.ink2(),
                    Paint.Weight.LIGHT);
        }

        this.depth(p, x, y + 127, w, t("ai.atlas.from_y", "From Y"), t("ai.atlas.from_y_sub", "Top of the box"), this.top);
        this.depth(p, x, y + 161, w, t("ai.atlas.down_to", "Down to Y"), t("ai.atlas.down_to_sub", "Bottom of the box"), this.bottom);

        Estimate e = this.back != null ? Estimate.UNKNOWN : this.estimate(spec);
        p.mid(t("ai.atlas.size", "Size"), x + 19, y + 198, 10.5F, Style.ink3(), Paint.Weight.LIGHT);
        String size = spec.sizeX() + " × " + spec.sizeY() + " × " + spec.sizeZ();
        float sw = p.textWidth(size, 17, Paint.Weight.LIGHT);
        long blocks = e.blocks() > 0 ? e.blocks() : (long) spec.sizeX() * spec.sizeY() * spec.sizeZ();
        p.mid(size, x + 19, y + 212, 17, Style.ink(), Paint.Weight.LIGHT);
        p.mid("· " + t("ai.atlas.block_count", "{0} blocks", AiWords.num(blocks)), x + 19 + sw + 5, y + 213, 11, Style.ink3(),
                Paint.Weight.LIGHT);

        float next = y + 237;
        if (this.back != null) {
            this.screen.widgets.tinted(p, "ai-area-use", x + 19, next + 8, w - 38, 28, "cube", t("ai.atlas.use_box", "Use this box"), Style.accent(),
                    Style.onAccent(), () -> this.back.accept(spec.corner1(), spec.corner2()));
            return;
        }

        if (blocks >= BIG_BLOCKS || e.etaTicks() >= BIG_TICKS) {
            next += this.warning(p, x + 19, next, w - 38, e) + 18;
        }

        p.mid(t("ai.atlas.keep", "Keep"), x + 19, next + 16, 13, Style.ink(), Paint.Weight.LIGHT);
        String[] keeps = {t("ai.atlas.keep_ores", "Ores"), t("ai.atlas.keep_all", "All"), t("ai.atlas.keep_none", "None")};
        float kw = AiAtlas.segmentedWidth(keeps, 26, 115);
        this.screen.widgets.segmented(p, "ai-area-keep", x + w - 19 - kw, next + 3, kw, 26, keeps, this.keep.ordinal(),
                i -> this.keep = JobSpec.Keep.values()[i]);
        p.mid(t("ai.atlas.seal", "Seal lava and water"), x + 19, next + 50, 13, Style.ink(), Paint.Weight.LIGHT);
        this.screen.widgets.toggle(p, "ai-area-seal", x + w - 19, next + 50, this.seal, () -> this.seal = !this.seal);

        Widgets kit = this.screen.widgets;
        kit.tinted(p, "ai-area-queue", x + 19, next + 86, 113, 28, "plus", t("ai.atlas.add_queue", "Add to queue"), Style.card(0.98F),
                Style.ink(), () -> this.send(true));
        kit.tinted(p, "ai-area-start", x + 139, next + 86, 94, 28, "play", t("ai.atlas.start", "Start now"), Style.accent(),
                Style.onAccent(), () -> this.send(false));
    }

    private void depth(Paint p, float x, float y, float w, String label, String sub, TextInput input) {
        p.mid(label, x + 19, y, 13, Style.ink(), Paint.Weight.LIGHT);
        p.mid(sub, x + 19, y + 12, 10, Style.ink3(), Paint.Weight.LIGHT);
        input.draw(p, this.screen.kit, x + w - 19 - 53, y - 5, 53, 22);
    }

    /** "Big job: about 6 hours and 40 pickaxes." and where it stashes; returns the box's height. */
    private float warning(Paint p, float x, float y, float w, Estimate e) {
        String text = e.toolUses() > 0
                ? t("ai.atlas.big_job", "Big job: about {0} and {1} pickaxes.", AiWords.about(e.etaTicks()),
                AiWords.num((e.toolUses() + PICKAXE - 1) / PICKAXE))
                : t("ai.atlas.big_job_time", "Big job: about {0}.", AiWords.about(e.etaTicks()));
        MineRules rules = JelloAi.get().settings().mineRules();
        if (rules.whenFull() == MineRules.FullRule.STASH && rules.stash() != null) {
            text += " " + t("ai.atlas.big_job_stash", "Jello AI stashes at {0} when full.", rules.stash().name());
        }

        List<String> lines = AiAtlas.wrap(p, text, 11, Paint.Weight.LIGHT, w - 38);
        float h = 15 + lines.size() * 13;
        p.round(x, y, w, h, 8, Ui6Color.withAlpha(Style.warning(), 0.16F));
        // a warning triangle (the Atlas icon set has none)
        float tx = x + 16;
        float ty = y + 8.5F;
        p.polyline(new float[]{tx, tx + 6.2F, tx - 6.2F, tx}, new float[]{ty, ty + 11, ty + 11, ty}, 4, 1.5F, Style.warning(), 0, 0);
        p.line(tx, ty + 4, tx, ty + 7.2F, 1.5F, Style.warning());
        p.circle(tx, ty + 9.1F, 0.85F, Style.warning());
        for (int i = 0; i < lines.size(); i++) {
            p.mid(lines.get(i), x + 29, y + 14 + i * 13, 11, Style.ink(), Paint.Weight.LIGHT);
        }

        return h;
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
                AiAreaView view = AiAreaView.this;
                if (!this.started) {
                    this.started = true;
                    this.add = Minecraft.getInstance().hasShiftDown();
                    this.ax = at.getX();
                    this.az = at.getZ();
                    this.before = new int[]{view.x1, view.z1, view.x2, view.z2};
                    return;
                }

                int minX = Math.min(this.ax, at.getX());
                int maxX = Math.max(this.ax, at.getX());
                int minZ = Math.min(this.az, at.getZ());
                int maxZ = Math.max(this.az, at.getZ());
                if (this.add) {
                    minX = Math.min(minX, Math.min(this.before[0], this.before[2]));
                    maxX = Math.max(maxX, Math.max(this.before[0], this.before[2]));
                    minZ = Math.min(minZ, Math.min(this.before[1], this.before[3]));
                    maxZ = Math.max(maxZ, Math.max(this.before[1], this.before[3]));
                }

                view.x1 = minX;
                view.z1 = minZ;
                view.x2 = maxX;
                view.z2 = maxZ;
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
        AiAtlas.hint(this.screen, p, x + 15, y + 15, "cube", t("ai.atlas.pick_area", "Pick an area"),
                "· " + t("ai.atlas.pick_area_rest", "drag on the map · Esc to cancel"));
    }

    /** The box on the map (MapPane's route layer calls this, under the pins): a grid, its size, its corners, the way in. */
    void drawBox(Paint p, MapPane map, float x, float y, float w, float h) {
        float left = map.sx(Math.min(this.x1, this.x2));
        float right = map.sx(Math.max(this.x1, this.x2) + 1);
        float top = map.sy(Math.min(this.z1, this.z2));
        float bottom = map.sy(Math.max(this.z1, this.z2) + 1);
        float bw = Math.max(2, right - left);
        float bh = Math.max(2, bottom - top);

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && this.screen.dim.equals(this.screen.playerDim())) {
            // the dotted way in: from the player to the box's nearest corner
            float px = map.sx(mc.player.getX());
            float py = map.sy(mc.player.getZ());
            float cx = Math.max(left, Math.min(right, px));
            float cy = Math.max(top, Math.min(bottom, py));
            if (Math.hypot(px - cx, py - cy) > 40) {
                AiAtlasMap.dots(p, new float[]{cx, px}, new float[]{cy, py}, 2, x, y, w, h);
                AiAtlas.tag(p, t("ai.atlas.walk_then_dig", "Next: walk here, then dig"), (cx + px) / 2, (cy + py) / 2);
            }
        }

        p.round(left, top, bw, bh, 1, Ui6Color.withAlpha(0xFFFFFFFF, 0.16F));
        int cells = Math.max(Math.abs(this.x2 - this.x1), Math.abs(this.z2 - this.z1)) + 1;
        float cell = Math.max(bw, bh) / cells;
        int step = 1;
        while (cell * step < 14) {
            step *= 2;
        }

        int grid = Ui6Color.withAlpha(0xFFFFFFFF, 0.35F);
        p.push();
        p.clip(left, top, bw, bh);
        for (float gx = left + cell * step; gx < right - 1; gx += cell * step) {
            p.rect(gx, top, 1, bh, grid);
        }

        for (float gy = top + cell * step; gy < bottom - 1; gy += cell * step) {
            p.rect(left, gy, bw, 1, grid);
        }

        p.pop();
        float[] xs = {left, right, right, left, left};
        float[] ys = {top, top, bottom, bottom, top};
        p.polyline(xs, ys, 5, 3, Style.card(0.95F), 0, 0);
        p.polyline(xs, ys, 5, 2, Style.accent(), 5, 4);

        String size = (Math.abs(this.x2 - this.x1) + 1) + " × " + (Math.abs(this.z2 - this.z1) + 1);
        AiAtlas.chip(p, size, (left + right) / 2, top - 18, Style.accent(), Style.onAccent());
        corner(p, left, top, Style.accent());
        corner(p, right, bottom, Style.warning());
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
            if (this.back != null) {
                this.back.accept(this.before1, this.before2);
                return true;
            }

            AiAtlas.leave(this.screen);
            return true;
        }

        if (key == InputConstants.KEY_SLASH) {
            AiAtlas.leave(this.screen);
        }

        return false;
    }

    @Override
    void opened() {
        this.screen.focus(null);
    }
}
