package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.Estimate;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.LookTarget;
import com.mentalfrostbyte.jello.atlas.AtlasEntry;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Area (board 10): two corners, how to dig the box, and a turnable preview of the box with the layer Jello mines next
 * and the ores the world shows in it.
 */
public final class AiAreaScreen extends AiScreen {
    private static final float X = 160.0F;
    private static final float Y = 196.0F;
    private static final float W = 1600.0F;
    private static final float H = 724.0F;
    private static final int C1_COLOR = 0xFF3D99F6;
    private static final int C2_COLOR = 0xFFF5A524;
    private static final long LAYER_MS = 900L;

    private final boolean queue;
    private BlockPos corner1;
    private BlockPos corner2;
    private final Ui6TextModel[][] fields = new Ui6TextModel[2][3];
    private JobSpec.AreaOrder order = JobSpec.AreaOrder.LAYERS;
    private JobSpec.Keep keep = JobSpec.Keep.ORES;
    private boolean staircase = true;
    private boolean seal = true;
    private float yaw = (float) Math.toRadians(45.0);
    private JobSpec.@Nullable Area estimated;
    private Estimate estimate = Estimate.UNKNOWN;
    private boolean previewing;
    private final long opened = System.currentTimeMillis();
    private @Nullable List<Ore> ores;
    private @Nullable BlockPos oresFor;

    private record Ore(int x, int y, int z, int color) {
    }

    public AiAreaScreen(@Nullable Screen parent, boolean queue) {
        super("Area", parent);
        this.queue = queue;
        LookTarget look = JelloAi.get().lookTarget(256);
        BlockPos base = look != null ? look.block() : W2Services.inWorld() ? W2Services.playerPos().below() : BlockPos.ZERO;
        this.corner1 = base;
        this.corner2 = base.offset(12, -11, 12);
        for (int c = 0; c < 2; c++) {
            for (int a = 0; a < 3; a++) {
                this.fields[c][a] = new Ui6TextModel().maxLength(9).accepts(s -> s.matches("[-−]?\\d*"));
            }
        }

        this.syncFields();
    }

    /** Everything set from {@code spec} (Tell Jello's Edit): corners, order, what to keep, staircase, seal. */
    public AiAreaScreen fill(JobSpec.Area spec) {
        this.corners(spec.corner1(), spec.corner2());
        this.order = spec.order();
        this.keep = spec.keep();
        this.staircase = spec.staircase();
        this.seal = spec.seal();
        return this;
    }

    /** Sets both corners (the Atlas's area pick, commands). */
    public void corners(BlockPos a, BlockPos b) {
        this.corner1 = a;
        this.corner2 = b;
        this.syncFields();
    }

    private void syncFields() {
        BlockPos[] cs = {this.corner1, this.corner2};
        for (int c = 0; c < 2; c++) {
            this.fields[c][0].setText(Integer.toString(cs[c].getX()));
            this.fields[c][1].setText(Integer.toString(cs[c].getY()));
            this.fields[c][2].setText(Integer.toString(cs[c].getZ()));
        }
    }

    private void readFields() {
        BlockPos[] cs = {this.corner1, this.corner2};
        for (int c = 0; c < 2; c++) {
            int[] v = {cs[c].getX(), cs[c].getY(), cs[c].getZ()};
            for (int a = 0; a < 3; a++) {
                String t = this.fields[c][a].text().replace('−', '-');
                try {
                    v[a] = Integer.parseInt(t);
                } catch (NumberFormatException ignored) {
                    // keep the old value while the field is empty or "-"
                }
            }

            cs[c] = new BlockPos(v[0], Math.max(-64, Math.min(319, v[1])), v[2]);
        }

        this.corner1 = cs[0];
        this.corner2 = cs[1];
    }

    private JobSpec.Area spec() {
        JobSpec.Area draft = new JobSpec.Area(this.corner1, this.corner2, this.order, this.keep, this.staircase, this.seal,
                JelloAi.get().settings().mineRules(), "");
        // the size alone: job titles say "Clear {label}"
        String label = AiWords.t("ai.area.label", "{0} × {1} × {2}", draft.sizeX(), draft.sizeY(), draft.sizeZ());
        return new JobSpec.Area(this.corner1, this.corner2, this.order, this.keep, this.staircase, this.seal,
                JelloAi.get().settings().mineRules(), label);
    }

    private void start(boolean queueIt) {
        if (AiActions.run(this.spec(), queueIt)) {
            this.previewing = false;
            if (queueIt) {
                this.onClose();
            } else {
                this.minecraft.gui.setScreen(null);
            }
        }
    }

    @Override
    public void removed() {
        if (!this.previewing && JelloAi.get().previewSpec() instanceof JobSpec.Area) {
            JelloAi.get().cancelPreview();
        }

        super.removed();
    }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    protected void drawBoard(Ui6Context ui) {
        JelloAi ai = JelloAi.get();
        float x = this.ox + X;
        float y = this.oy + Y;
        AiKit.engineFrame(ui, AiWords.t("ai.area.title", "Area"), x, y, W, H);
        this.readFields();
        JobSpec.Area spec = this.spec();
        if (!spec.equals(this.estimated)) {
            this.estimated = spec;
            this.estimate = ai.estimate(spec);
        }

        this.box(ui, ai, spec, x, y);
        AiKit.divV(ui, x + 620.0F, y + 24.0F, H - 48.0F);
        this.preview(ui, spec, x + 650.0F, y + 26.0F, 920.0F, 560.0F);
        this.facts(ui, x + 650.0F, y + 606.0F);

        float by = y + H - 72.0F;
        float right = x + W - 30.0F;
        String main = this.queue ? AiWords.t("ai.goto.add_queue", "Add to queue") : AiWords.t("ai.area.start", "Start");
        AiIcon mainIcon = this.queue ? AiIcon.PLUS : AiIcon.PLAY;
        String second = this.queue ? AiWords.t("ai.mine.start_now", "Start now") : AiWords.t("ai.goto.add_queue", "Add to queue");
        AiIcon secondIcon = this.queue ? AiIcon.PLAY : AiIcon.PLUS;
        String look = AiWords.t("ai.goto.preview", "Preview in world");
        float mw = AiKit.buttonWidth(ui, Btn.PRI, main, mainIcon, false);
        float sw = AiKit.buttonWidth(ui, Btn.SEC, second, secondIcon, false);
        float lw = AiKit.buttonWidth(ui, Btn.SEC, look, AiIcon.EYE, false);
        if (AiKit.button(ui, "main", right - mw, by, Btn.PRI, main, mainIcon, false, true)) {
            this.start(this.queue);
        }

        if (AiKit.button(ui, "second", right - mw - 10.0F - sw, by, Btn.SEC, second, secondIcon, false, true)) {
            this.start(!this.queue);
        }

        if (AiKit.button(ui, "preview", right - mw - sw - lw - 20.0F, by, Btn.SEC, look, AiIcon.EYE, false, true)) {
            ai.preview(spec);
            this.previewing = true;
            this.minecraft.gui.setScreen(null);
        }
    }

    private void box(Ui6Context ui, JelloAi ai, JobSpec.Area spec, float x, float y) {
        AiKit.sect(ui, AiWords.t("ai.area.box", "Box"), x + 30.0F, y + 28.0F);
        Ui6Canvas c = ui.canvas();
        String[] labels = {AiWords.t("ai.area.corner1", "Corner 1"), AiWords.t("ai.area.corner2", "Corner 2")};
        for (int i = 0; i < 2; i++) {
            float ry = y + 58.0F + i * 92.0F;
            c.circle(x + 37.0F, ry + 26.0F, 7.0F, i == 0 ? C1_COLOR : C2_COLOR);
            ui.textMiddle(AiLook.ui(), labels[i], x + 54.0F, ry + 26.0F, 16.0F, AiLook.ink());
            for (int a = 0; a < 3; a++) {
                float fx = x + 144.0F + a * 88.0F;
                numberField(ui, AiKit.part("corner", i * 3 + a), this.fields[i][a], fx, ry + 8.0F);
            }

            String src = i == 0 ? AiWords.t("ai.area.from_look", "From what I look at") : AiWords.t("ai.area.from_atlas", "From the Atlas");
            if (AiKit.button(ui, AiKit.part("source", i), x + 56.0F, ry + 50.0F, Btn.GHOST, src, i == 0 ? AiIcon.EYE : AiIcon.MAP,
                    true, true, 0.0F)) {
                if (i == 0) {
                    LookTarget look = ai.lookTarget(256);
                    if (look != null) {
                        this.corner1 = look.block();
                        this.syncFields();
                    }
                } else {
                    AtlasEntry.open();
                }
            }
        }

        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.area.size", "Size"), x + 30.0F, y + 250.0F, 13.0F, AiLook.muted());
        String size = spec.sizeX() + " × " + spec.sizeY() + " × " + spec.sizeZ();
        float sw = AiKit.text(ui, AiLook.medium(), size, x + 30.0F, y + 266.0F, 24.0F, AiLook.ink());
        ui.textMiddle(AiLook.light(), " · " + AiWords.t("ai.area.blocks", "{0} blocks", AiWords.num(spec.volume())),
                x + 30.0F + sw + 4.0F, y + 266.0F + 24.0F * 0.6F + 1.0F, 16.0F, AiLook.muted());

        float ox = x + 30.0F;
        float right = x + 590.0F;
        this.option(ui, ox, y + 324.0F, AiWords.t("ai.area.order", "Order"), this.order == JobSpec.AreaOrder.LAYERS
                ? AiWords.t("ai.area.order_layers", "Top layer first, so you never stand over a hole")
                : AiWords.t("ai.area.order_columns", "One column at a time, top to bottom"));
        String[] orders = {AiWords.t("ai.area.layers", "Layers"), AiWords.t("ai.area.columns", "Columns")};
        float ow = AiKit.segWidth(ui, orders, 14.0F);
        int o = AiKit.seg(ui, "order", right - ow, y + 324.0F + 4.0F, orders, this.order.ordinal());
        this.order = JobSpec.AreaOrder.values()[o];

        this.option(ui, ox, y + 380.0F, AiWords.t("ai.area.keep", "Keep"), AiWords.t("ai.area.keep_sub", "What goes into your inventory"));
        String[] keeps = {AiWords.t("ai.area.ores", "Ores"), AiWords.t("ai.area.everything", "Everything"), AiWords.t("ai.area.nothing", "Nothing")};
        float kw = AiKit.segWidth(ui, keeps, 14.0F);
        int k = AiKit.seg(ui, "keep", right - kw, y + 380.0F + 4.0F, keeps, this.keep.ordinal());
        this.keep = JobSpec.Keep.values()[k];

        this.option(ui, ox, y + 436.0F, AiWords.t("ai.area.staircase", "Leave a staircase out"),
                AiWords.t("ai.area.staircase_sub", "Cut on the side nearest to you"));
        this.staircase = AiKit.toggle(ui, "staircase", right - 46.0F, y + 436.0F + 8.5F, this.staircase, true);
        int cobble = this.count(Items.COBBLESTONE.getDefaultInstance()) + this.count(Items.COBBLED_DEEPSLATE.getDefaultInstance());
        this.option(ui, ox, y + 492.0F, AiWords.t("ai.area.seal", "Seal lava and water"), cobble > 0
                ? AiWords.t("ai.area.seal_sub", "With cobblestone · you have {0}", cobble)
                : AiWords.t("ai.area.seal_none", "With cobblestone · you have none yet; the box gives plenty"));
        this.seal = AiKit.toggle(ui, "seal", right - 46.0F, y + 492.0F + 8.5F, this.seal, true);
        this.option(ui, ox, y + 548.0F, AiWords.t("ai.area.containers", "Never mine containers"),
                AiWords.t("ai.area.containers_sub", "Chests, barrels, shulkers, beds, spawners and signs stay"));
        boolean locked = ai.settings().neverMineContainers();
        AiIcon.LOCK.draw(c, right - 46.0F - 24.0F, y + 548.0F + 14.0F, 16.0F, AiLook.faint());
        AiKit.toggleLocked(ui, "containers", right - 46.0F, y + 548.0F + 8.5F, locked);
    }

    /** A corner's X, Y or Z, 78 by 36. */
    static void numberField(Ui6Context ui, Object id, Ui6TextModel model, float x, float y) {
        Ui6Canvas c = ui.canvas();
        boolean focused = id.equals(ui.input.focus());
        if (AiLook.six()) {
            c.roundRect(x, y, 78.0F, 36.0F, AiLook.rField(), AiLook.field());
            if (focused) {
                c.roundRect(x - 1.0F, y - 1.0F, 80.0F, 38.0F, AiLook.rField() + 1.0F, 0, 2.0F, AiLook.accent(0.6F));
            }
        } else {
            c.rect(x, y + 35.0F, 78.0F, focused ? 2.0F : 1.0F, focused ? AiLook.accent() : 0x47000000);
        }

        com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField.Bare look = new com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField.Bare(
                AiLook.ui(), 15.0F, AiLook.ink(), AiLook.faint(), AiLook.accent(), AiLook.accent(0.25F));
        com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField.bareInput(ui, id, model, x + 10.0F, y, 58.0F, 36.0F, look);
        if (focused) {
            com.mentalfrostbyte.jello.ui6.widgets.Ui6TextField.bareDraw(ui, id, model, x + 10.0F, y, 58.0F, 36.0F, "", look);
        } else {
            ui.textMiddle(AiLook.ui(), model.text().replace('-', '−'), x + 39.0F, y + 18.0F, 15.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        }
    }

    private void option(Ui6Context ui, float x, float y, String title, String sub) {
        AiKit.text(ui, AiLook.ui(), title, x, y + 3.0F, 16.0F, AiLook.ink());
        AiKit.textFit(ui, AiLook.ui(), sub, x, y + 23.0F, 12.5F, AiLook.muted(), 360.0F);
    }

    private void facts(Ui6Context ui, float x, float y) {
        Estimate e = this.estimate;
        String time = e.etaTicks() > 0 ? minutes(e.etaTicks()) : "—";
        String wear = e.toolUses() > 0 ? "≈ " + AiWords.t("ai.area.uses", "{0} uses", AiWords.num(e.toolUses())) : "—";
        String lava = e.lavaSeen() > 0 ? AiWords.t("ai.area.lava_n", "{0} blocks", e.lavaSeen()) : AiWords.t("ai.area.none", "none");
        String[][] facts = {{AiWords.t("ai.area.time", "Time"), time}, {AiWords.t("ai.area.wear", "Pickaxe wear"), wear},
                {AiWords.t("ai.area.you_have", "You have"), this.pickaxes()}, {AiWords.t("ai.area.lava", "Lava seen"), lava}};
        for (int i = 0; i < facts.length; i++) {
            AiKit.text(ui, AiLook.ui(), facts[i][0], x + i * 170.0F, y, 13.0F, AiLook.muted());
            AiKit.textFit(ui, AiLook.medium(), facts[i][1], x + i * 170.0F, y + 16.0F, 18.0F, AiLook.ink(), 162.0F);
        }
    }

    private static String minutes(double ticks) {
        long min = Math.round(ticks / 20.0 / 60.0);
        return min < 1 ? AiWords.t("ai.area.under_min", "under a minute") : min < 90
                ? AiWords.t("ai.area.min", "about {0} min", min) : AiWords.t("ai.area.hours", "about {0} h {1} min", min / 60, min % 60);
    }

    /** "1 diamond, 1 iron": the pickaxes in the inventory by material. */
    private String pickaxes() {
        if (this.minecraft.player == null) {
            return "—";
        }

        Map<String, Integer> found = new LinkedHashMap<>();
        var inv = this.minecraft.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
            if (path.endsWith("_pickaxe")) {
                String material = switch (path.replace("_pickaxe", "")) {
                    case "golden" -> "gold";
                    case "wooden" -> "wood";
                    default -> path.replace("_pickaxe", "");
                };
                found.merge(material, stack.getCount(), Integer::sum);
            }
        }

        if (found.isEmpty()) {
            return AiWords.t("ai.area.no_pickaxe", "no pickaxe");
        }

        List<String> parts = new ArrayList<>();
        found.forEach((m, n) -> parts.add(n + " " + m));
        return String.join(", ", parts);
    }

    private int count(ItemStack like) {
        if (this.minecraft.player == null) {
            return 0;
        }

        int n = 0;
        var inv = this.minecraft.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(like.getItem())) {
                n += inv.getItem(i).getCount();
            }
        }

        return n;
    }

    // ------------------------------------------------------------------------------------------------ the box

    private void preview(Ui6Context ui, JobSpec.Area spec, float x, float y, float w, float h) {
        Ui6Canvas c = ui.canvas();
        c.roundRect(x, y, w, h, AiLook.rTile(), AiLook.tile());
        Ui6Input.State drag = ui.input.widget("turn", x, y, w, h, false);
        if (drag.held()) {
            ui.input.ownDrag("turn");
            this.yaw -= ui.input.deltaX() * 0.008F;
            ui.cursor(CursorTypes.RESIZE_EW);
        } else if (drag.hovered()) {
            ui.cursor(CursorTypes.RESIZE_EW);
        }

        int sx = spec.sizeX();
        int sy = spec.sizeY();
        int sz = spec.sizeZ();
        int layers = this.order == JobSpec.AreaOrder.LAYERS ? sy : sx * sz;
        int step = (int) (((System.currentTimeMillis() - this.opened) / LAYER_MS) % Math.max(1, Math.min(layers, 64)));
        int rem = this.order == JobSpec.AreaOrder.LAYERS ? sy - step : sy;

        float cos = (float) Math.cos(this.yaw);
        float sin = (float) Math.sin(this.yaw);
        // scale: fit the box's outline in the tile with room for the labels
        float[] probe = new float[4];
        probe[0] = Float.MAX_VALUE;
        probe[1] = Float.MAX_VALUE;
        probe[2] = -Float.MAX_VALUE;
        probe[3] = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            float px = ((i & 1) == 0 ? 0 : sx) - sx * 0.5F;
            float py = ((i & 2) == 0 ? 0 : sy) - sy * 0.5F;
            float pz = ((i & 4) == 0 ? 0 : sz) - sz * 0.5F;
            float u = px * cos - pz * sin;
            float v = (px * sin + pz * cos) * 0.5F - py * 0.8F;
            probe[0] = Math.min(probe[0], u);
            probe[1] = Math.min(probe[1], v);
            probe[2] = Math.max(probe[2], u);
            probe[3] = Math.max(probe[3], v);
        }

        float k = Math.min((w - 300.0F) / Math.max(1.0F, probe[2] - probe[0]), (h - 170.0F) / Math.max(1.0F, probe[3] - probe[1]));
        k = Math.max(1.0F, Math.min(60.0F, k));
        float cx = x + w * 0.5F - (probe[0] + probe[2]) * 0.5F * k;
        float cy = y + h * 0.5F - (probe[1] + probe[3]) * 0.5F * k - 35.0F;
        Proj p = new Proj(cx, cy, k, cos, sin, sx, sy, sz);

        c.push();
        c.clip(x, y, w, h);
        // ground around the box
        float g = Math.max(2.0F, Math.max(sx, sz) * 0.46F);
        this.quad(c, p, -g, 0, -g, sx + g, 0, -g, sx + g, 0, sz + g, -g, 0, sz + g, 0x5C7DB065);

        // the solid part left: the visible sides, then the top
        boolean xPlus = sin > 0.0F;
        boolean zPlus = cos > 0.0F;
        if (rem > 0) {
            if (xPlus) {
                this.quad(c, p, sx, rem, 0, sx, rem, sz, sx, 0, sz, sx, 0, 0, 0xFF6E6E6E);
            } else {
                this.quad(c, p, 0, rem, 0, 0, rem, sz, 0, 0, sz, 0, 0, 0, 0xFF6E6E6E);
            }

            if (zPlus) {
                this.quad(c, p, 0, rem, sz, sx, rem, sz, sx, 0, sz, 0, 0, sz, 0xFF8B8B8B);
            } else {
                this.quad(c, p, 0, rem, 0, sx, rem, 0, sx, 0, 0, 0, 0, 0, 0xFF8B8B8B);
            }

            int lines = Math.min(rem, 40);
            for (int i = 1; i < lines; i++) {
                float yy = rem * i / (float) lines;
                float zx = xPlus ? sx : 0;
                float zz = zPlus ? sz : 0;
                c.polyline(new float[]{p.x(0, yy, zz), p.y(0, yy, zz), p.x(sx, yy, zz), p.y(sx, yy, zz)}, 1.0F, 0.0F, 0.0F, 0x26000000);
                c.polyline(new float[]{p.x(zx, yy, 0), p.y(zx, yy, 0), p.x(zx, yy, sz), p.y(zx, yy, sz)}, 1.0F, 0.0F, 0.0F, 0x26000000);
            }

            this.quad(c, p, 0, rem, 0, sx, rem, 0, sx, rem, sz, 0, rem, sz, 0xFFA3A3A3);
            this.ores(c, p, spec, rem);
            // the layer Jello mines next
            float[] top = {p.x(0, rem, 0), p.y(0, rem, 0), p.x(sx, rem, 0), p.y(sx, rem, 0), p.x(sx, rem, sz), p.y(sx, rem, sz),
                    p.x(0, rem, sz), p.y(0, rem, sz), p.x(0, rem, 0), p.y(0, rem, 0)};
            if (this.order == JobSpec.AreaOrder.LAYERS) {
                c.polyline(top, 2.5F, 0.0F, 0.0F, 0xFFFFFFFF);
            } else {
                int col = step;
                int ix = col % sx;
                int iz = col / sx;
                float[] cell = {p.x(ix, rem, iz), p.y(ix, rem, iz), p.x(ix + 1, rem, iz), p.y(ix + 1, rem, iz), p.x(ix + 1, rem, iz + 1),
                        p.y(ix + 1, rem, iz + 1), p.x(ix, rem, iz + 1), p.y(ix, rem, iz + 1), p.x(ix, rem, iz), p.y(ix, rem, iz)};
                c.polyline(cell, 2.5F, 0.0F, 0.0F, 0xFFFFFFFF);
            }
        }

        // the whole selection, dashed
        int accent = AiLook.accent();
        int[][] edges = {{0, 0, 0, sx, 0, 0}, {sx, 0, 0, sx, 0, sz}, {sx, 0, sz, 0, 0, sz}, {0, 0, sz, 0, 0, 0},
                {0, sy, 0, sx, sy, 0}, {sx, sy, 0, sx, sy, sz}, {sx, sy, sz, 0, sy, sz}, {0, sy, sz, 0, sy, 0},
                {0, 0, 0, 0, sy, 0}, {sx, 0, 0, sx, sy, 0}, {sx, 0, sz, sx, sy, sz}, {0, 0, sz, 0, sy, sz}};
        for (int[] e : edges) {
            c.polyline(new float[]{p.x(e[0], e[1], e[2]), p.y(e[0], e[1], e[2]), p.x(e[3], e[4], e[5]), p.y(e[3], e[4], e[5])},
                    2.5F, 7.0F, 5.0F, accent);
        }

        if (this.staircase && rem < sy) {
            for (int s = 0; s < Math.min(4, sy - rem); s++) {
                float px = p.x(0.2F, rem + s + 1, sz - 1 - s);
                float py = p.y(0.2F, rem + s + 1, sz - 1 - s);
                c.rect(px - 6.0F, py - 5.0F, 12.0F, 9.0F, 0xFF7A5A2A);
                c.rect(px - 5.0F, py - 4.0F, 10.0F, 7.0F, 0xFFC9A26A);
            }
        }

        // the corners, where the player put them: corner 1 is the box's top at its own x/z
        float[] a = this.cornerAt(p, spec, this.corner1);
        float[] b = this.cornerAt(p, spec, this.corner2);
        c.circle(a[0], a[1], 10.5F, 0xFFFFFFFF);
        c.circle(a[0], a[1], 8.0F, C1_COLOR);
        c.circle(b[0], b[1], 10.5F, 0xFFFFFFFF);
        c.circle(b[0], b[1], 8.0F, C2_COLOR);
        ui.textMiddle(AiLook.medium(), AiWords.t("ai.area.corner1", "Corner 1"), a[0], a[1] - 23.0F, 14.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        ui.textMiddle(AiLook.medium(), AiWords.t("ai.area.corner2", "Corner 2"), b[0], b[1] + 25.0F, 14.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        c.pop();

        String chip = this.order == JobSpec.AreaOrder.LAYERS
                ? AiWords.t("ai.area.layer_n", "Layer {0} of {1}", step + 1, sy)
                : AiWords.t("ai.area.column_n", "Column {0} of {1}", step + 1, sx * sz);
        float cw = AiKit.chip(ui, chip, Chip.AC, false, x + 22.0F, y + 18.0F);
        AiKit.chip(ui, AiWords.t("ai.area.preview", "Preview"), Chip.NEU, false, x + 22.0F + cw + 8.0F, y + 18.0F);
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.area.drag", "Drag to turn · the white outline is the layer Jello mines next"),
                x + 22.0F, y + h - 42.0F, 13.0F, AiLook.muted());
    }

    private float[] cornerAt(Proj p, JobSpec.Area spec, BlockPos corner) {
        BlockPos min = new BlockPos(Math.min(this.corner1.getX(), this.corner2.getX()), Math.min(this.corner1.getY(), this.corner2.getY()),
                Math.min(this.corner1.getZ(), this.corner2.getZ()));
        float cx = corner.getX() == min.getX() ? 0 : spec.sizeX();
        float cy = corner.getY() == min.getY() ? 0 : spec.sizeY();
        float cz = corner.getZ() == min.getZ() ? 0 : spec.sizeZ();
        return new float[]{p.x(cx, cy, cz), p.y(cx, cy, cz)};
    }

    /** Marks for the ores the world shows on the layer about to be dug (loaded chunks only). */
    private void ores(Ui6Canvas c, Proj p, JobSpec.Area spec, int rem) {
        if (this.minecraft.level == null || spec.volume() > 400_000L) {
            return;
        }

        BlockPos min = new BlockPos(Math.min(this.corner1.getX(), this.corner2.getX()), Math.min(this.corner1.getY(), this.corner2.getY()),
                Math.min(this.corner1.getZ(), this.corner2.getZ()));
        if (!min.equals(this.oresFor) || this.ores == null) {
            this.oresFor = min;
            this.ores = new ArrayList<>();
            for (int dy = 0; dy < spec.sizeY() && this.ores.size() < 200; dy++) {
                for (int dx = 0; dx < spec.sizeX(); dx++) {
                    for (int dz = 0; dz < spec.sizeZ(); dz++) {
                        BlockPos at = min.offset(dx, dy, dz);
                        if (!this.minecraft.level.isLoaded(at)) {
                            continue;
                        }

                        int color = oreColor(this.minecraft.level.getBlockState(at).getBlock());
                        if (color != 0) {
                            this.ores.add(new Ore(dx, dy, dz, color));
                        }
                    }
                }
            }
        }

        for (Ore o : this.ores) {
            if (o.y() == rem - 1) {
                float ox = p.x(o.x() + 0.5F, rem, o.z() + 0.5F);
                float oy = p.y(o.x() + 0.5F, rem, o.z() + 0.5F);
                c.rect(ox - 7.0F, oy - 5.0F, 14.0F, 10.0F, 0xFFFFFFFF);
                c.rect(ox - 6.0F, oy - 4.0F, 12.0F, 8.0F, o.color());
            }
        }
    }

    private static int oreColor(Block b) {
        if (b == Blocks.DIAMOND_ORE || b == Blocks.DEEPSLATE_DIAMOND_ORE) {
            return 0xFF5BE3E0;
        } else if (b == Blocks.IRON_ORE || b == Blocks.DEEPSLATE_IRON_ORE) {
            return 0xFFD8AF93;
        } else if (b == Blocks.GOLD_ORE || b == Blocks.DEEPSLATE_GOLD_ORE || b == Blocks.NETHER_GOLD_ORE) {
            return 0xFFF2CF3C;
        } else if (b == Blocks.REDSTONE_ORE || b == Blocks.DEEPSLATE_REDSTONE_ORE) {
            return 0xFFE04545;
        } else if (b == Blocks.LAPIS_ORE || b == Blocks.DEEPSLATE_LAPIS_ORE) {
            return 0xFF3A5FCD;
        } else if (b == Blocks.COPPER_ORE || b == Blocks.DEEPSLATE_COPPER_ORE) {
            return 0xFFE0875A;
        } else if (b == Blocks.EMERALD_ORE || b == Blocks.DEEPSLATE_EMERALD_ORE) {
            return 0xFF3ED07A;
        } else if (b == Blocks.ANCIENT_DEBRIS) {
            return 0xFF7A5A4A;
        } else if (b == Blocks.LAVA) {
            return 0xFFFF7A1A;
        }

        return 0;
    }

    private void quad(Ui6Canvas c, Proj p, float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
                      float x3, float y3, float z3, int color) {
        float ax = p.x(x0, y0, z0);
        float ay = p.y(x0, y0, z0);
        float bx = p.x(x1, y1, z1);
        float by = p.y(x1, y1, z1);
        float cx = p.x(x2, y2, z2);
        float cy = p.y(x2, y2, z2);
        float dx = p.x(x3, y3, z3);
        float dy = p.y(x3, y3, z3);
        c.triangle(ax, ay, bx, by, cx, cy, 0.0F, color);
        c.triangle(ax, ay, cx, cy, dx, dy, 0.0F, color);
    }

    /** Box space (0..size, y up) to the tile: a turn about the box's centre, then a tilted top-down view. */
    private record Proj(float cx, float cy, float k, float cos, float sin, int sx, int sy, int sz) {
        float x(float x, float y, float z) {
            float px = x - this.sx * 0.5F;
            float pz = z - this.sz * 0.5F;
            return this.cx + (px * this.cos - pz * this.sin) * this.k;
        }

        float y(float x, float y, float z) {
            float px = x - this.sx * 0.5F;
            float py = y - this.sy * 0.5F;
            float pz = z - this.sz * 0.5F;
            return this.cy + ((px * this.sin + pz * this.cos) * 0.5F - py * 0.8F) * this.k;
        }
    }
}
