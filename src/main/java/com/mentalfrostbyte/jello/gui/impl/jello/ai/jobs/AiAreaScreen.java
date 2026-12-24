package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.jobs.AreaLook;
import com.mentalfrostbyte.jello.ai.jobs.FillLook;
import com.mentalfrostbyte.jello.ai.render.AiAreaPick;
import com.mentalfrostbyte.jello.atlas.AtlasEntry;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6WorldShot;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.mojang.renderpearl.api.textures.GpuTextureView;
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
 * Area (boards 10, P4 and Q1 to Q4): what to do with a box ({@link AiAreaMode}: clear it, or build in it), its two corners, typed, picked in the world ({@link AiAreaPick}) or on the Atlas, how to do
 * it, and a picture of it: the world from where the player stands, or a turnable drawing when the box isn't in view.
 */
public final class AiAreaScreen extends AiScreen implements AiAreaPick.Host {
    private static final float X = 160.0F;
    private static final float Y = 196.0F;
    private static final float W = 1600.0F;
    private static final float H = 724.0F;
    private static final int C1_COLOR = 0xFF3D99F6;
    private static final int C2_COLOR = 0xFFF5A524;
    private static final long LAYER_MS = 900L;

    private final boolean queue;
    private @Nullable BlockPos corner1;
    private @Nullable BlockPos corner2;
    private final Ui6TextModel[][] fields = new Ui6TextModel[2][3];
    private AiAreaMode mode = AiAreaMode.CLEAR;
    private final AiAreaBuild build = new AiAreaBuild();
    private JobSpec.AreaOrder order = JobSpec.AreaOrder.LAYERS;
    private JobSpec.Keep keep = JobSpec.Keep.ORES;
    private boolean staircase;
    private boolean seal = true;
    private float yaw = (float) Math.toRadians(45.0);
    private final long opened = System.currentTimeMillis();
    private @Nullable List<Ore> ores;
    private @Nullable BlockPos oresFor;

    private record Ore(int x, int y, int z, int color) {
    }

    public AiAreaScreen(@Nullable Screen parent, boolean queue) {
        super("Area", parent);
        this.queue = queue;
        for (int c = 0; c < 2; c++) {
            for (int a = 0; a < 3; a++) {
                this.fields[c][a] = new Ui6TextModel().maxLength(9).accepts(s -> s.matches("[-−]?\\d*"));
            }
        }

        this.syncFields();
    }

    /** Everything set from {@code spec} (Tell Jello's Edit): corners, order, what to keep, staircase, seal. */
    public AiAreaScreen fill(JobSpec.Area spec) {
        this.mode = AiAreaMode.CLEAR;
        this.corners(spec.corner1(), spec.corner2());
        this.order = spec.order();
        this.keep = spec.keep();
        this.staircase = spec.staircase();
        this.seal = spec.seal();
        return this;
    }

    /** Everything set from a box to build in. */
    public AiAreaScreen fill(JobSpec.Fill spec) {
        this.mode = AiAreaMode.of(spec.shape());
        this.corners(spec.corner1(), spec.corner2());
        this.build.fill(spec);
        return this;
    }

    /** Sets both corners (the Atlas's area pick, commands). */
    public void corners(@Nullable BlockPos a, @Nullable BlockPos b) {
        this.corner1 = a;
        this.corner2 = b;
        this.syncFields();
    }

    private void syncFields() {
        BlockPos[] cs = {this.corner1, this.corner2};
        for (int c = 0; c < 2; c++) {
            BlockPos at = cs[c];
            this.fields[c][0].setText(at == null ? "" : Integer.toString(at.getX()));
            this.fields[c][1].setText(at == null ? "" : Integer.toString(at.getY()));
            this.fields[c][2].setText(at == null ? "" : Integer.toString(at.getZ()));
        }
    }

    /** A corner counts once its three fields read as numbers. */
    private void readFields() {
        this.corner1 = this.readCorner(0);
        this.corner2 = this.readCorner(1);
    }

    private @Nullable BlockPos readCorner(int c) {
        int[] v = new int[3];
        for (int a = 0; a < 3; a++) {
            try {
                v[a] = Integer.parseInt(this.fields[c][a].text().replace('−', '-'));
            } catch (NumberFormatException e) {
                return null;
            }
        }

        return new BlockPos(v[0], Math.max(-2048, Math.min(2048, v[1])), v[2]);
    }

    /** The job as set up, or null until both corners are there. */
    private @Nullable JobSpec spec() {
        return this.corner1 == null || this.corner2 == null ? null : this.job(this.corner1, this.corner2);
    }

    private void start(boolean queueIt) {
        JobSpec spec = this.spec();
        if (spec != null && AiActions.run(spec, queueIt)) {
            if (queueIt) {
                this.onClose();
            } else {
                this.minecraft.gui.setScreen(null);
            }
        }
    }

    // ---- the corner picks in the world (boards P1 to P3)

    @Override
    public JobSpec job(BlockPos corner1, BlockPos corner2) {
        return this.mode != AiAreaMode.CLEAR ? this.build.job(this.mode, corner1, corner2)
                : new JobSpec.Area(corner1, corner2, this.order, this.keep, this.staircase, this.seal,
                JelloAi.get().settings().mineRules(), size(corner1, corner2));
    }

    /** "7 × 4 × 5": the size alone, job titles say "Clear {label}". */
    static String size(BlockPos a, BlockPos b) {
        return AiWords.t("ai.area.label", "{0} × {1} × {2}", Math.abs(a.getX() - b.getX()) + 1, Math.abs(a.getY() - b.getY()) + 1,
                Math.abs(a.getZ() - b.getZ()) + 1);
    }

    static long volume(BlockPos a, BlockPos b) {
        return (Math.abs(a.getX() - b.getX()) + 1L) * (Math.abs(a.getY() - b.getY()) + 1L) * (Math.abs(a.getZ() - b.getZ()) + 1L);
    }

    /** "140 blocks to place", "94 blocks to swap". */
    public static String count(JobSpec.Fill job) {
        return AiAreaBuild.size(job, AiAreaPick.count(job));
    }

    @Override
    public void turn(int by) {
        this.mode = this.mode.turn(by);
    }

    @Override
    public void hold(ItemStack stack) {
        String block = AiBlockPicker.block(stack.getItem());
        if (block != null) {
            this.build.hold(block);
        }
    }

    @Override
    public AiAreaMode mode() {
        return this.mode;
    }

    @Override
    public void picked(@Nullable BlockPos corner1, @Nullable BlockPos corner2) {
        this.corners(corner1, corner2);
    }

    @Override
    public Screen screen() {
        return this;
    }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    public HubPage hubPage() {
        return HubPage.JOBS;
    }

    @Override
    public String hubTitle() {
        return AiWords.t("ai.area.title", "Area");
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        JelloAi ai = JelloAi.get();
        float x = this.ox + X;
        float y = this.oy + Y;
        AiKit.engineFrame(ui, AiWords.t("ai.area.title", "Area"), x, y, W, H);
        this.readFields();
        this.mode = AiAreaBuild.tiles(ui, this.mode, x + 30.0F, y + 26.0F);
        JobSpec spec = this.spec();
        JobSpec.Fill fill = spec instanceof JobSpec.Fill f ? f : null;
        AreaLook look = spec instanceof JobSpec.Area a ? AiAreaPick.count(a) : null;
        FillLook filled = fill == null ? null : AiAreaPick.count(fill);
        String size = look != null ? AiWords.blocksToClear(look.blocks()) : filled != null ? AiAreaBuild.size(fill, filled) : null;
        this.box(ui, size, x, y);
        if (this.mode == AiAreaMode.CLEAR) {
            this.clearing(ui, ai, x, y);
        } else {
            this.build.options(ui, this.mode, fill, x + 30.0F, y + 346.0F, x + 590.0F);
        }

        AiKit.divV(ui, x + 620.0F, y + 24.0F, H - 48.0F);
        this.picture(ui, spec, x + 650.0F, y + 26.0F, 920.0F, 560.0F);
        if (this.mode == AiAreaMode.CLEAR) {
            this.facts(ui, look, x + 650.0F, y + 606.0F);
        } else {
            this.build.facts(ui, fill, filled, x + 650.0F, y + 606.0F);
        }

        float by = y + H - 72.0F;
        float right = x + W - 30.0F;
        boolean ready = look != null && look.blocks() > 0 || AiAreaBuild.ready(fill, filled);
        String main = this.queue ? AiWords.t("ai.goto.add_queue", "Add to queue") : AiWords.t("ai.area.start", "Start");
        AiIcon mainIcon = this.queue ? AiIcon.PLUS : AiIcon.PLAY;
        String second = this.queue ? AiWords.t("ai.area.start", "Start") : AiWords.t("ai.goto.add_queue", "Add to queue");
        AiIcon secondIcon = this.queue ? AiIcon.PLAY : AiIcon.PLUS;
        String show = AiWords.t("ai.area.show", "Show in the world");
        float mw = AiKit.buttonWidth(ui, Btn.PRI, main, mainIcon, false);
        float sw = AiKit.buttonWidth(ui, Btn.SEC, second, secondIcon, false);
        float lw = AiKit.buttonWidth(ui, Btn.SEC, show, AiIcon.EYE, false);
        if (AiKit.button(ui, "main", right - mw, by, Btn.PRI, main, mainIcon, false, ready)) {
            this.start(this.queue);
        }

        if (AiKit.button(ui, "second", right - mw - 10.0F - sw, by, Btn.SEC, second, secondIcon, false, ready)) {
            this.start(!this.queue);
        }

        if (AiKit.button(ui, "preview", right - mw - sw - lw - 20.0F, by, Btn.SEC, show, AiIcon.EYE, false, spec != null)
                && this.corner1 != null && this.corner2 != null) {
            AiAreaPick.show(this, this.corner1, this.corner2);
        }

        this.build.popup(ui);
    }

    /** The corners, how to pick them, and the box's size with {@code count} behind it. */
    private void box(Ui6Context ui, @Nullable String count, float x, float y) {
        Ui6Canvas c = ui.canvas();
        String[] labels = {AiWords.t("ai.area.corner1", "Corner 1"), AiWords.t("ai.area.corner2", "Corner 2")};
        String select = AiWords.t("ai.pick.select", "Select");
        for (int i = 0; i < 2; i++) {
            float ry = y + 126.0F + i * 48.0F;
            c.circle(x + 37.0F, ry + 18.0F, 7.0F, i == 0 ? C1_COLOR : C2_COLOR);
            AiKit.textFit(ui, AiLook.ui(), labels[i], x + 54.0F, ry + 8.0F, 16.0F, AiLook.ink(), 84.0F);
            for (int a = 0; a < 3; a++) {
                numberField(ui, AiKit.part("corner", i * 3 + a), this.fields[i][a], x + 144.0F + a * 88.0F, ry);
            }

            float sh = AiKit.buttonHeight(true);
            if (AiKit.button(ui, AiKit.part("select", i), x + 416.0F, ry + (36.0F - sh) / 2.0F, Btn.SEC, select, AiIcon.CROSSHAIR,
                    true, this.minecraft.player != null)) {
                AiAreaPick.select(this, i + 1, this.corner1, this.corner2);
            }
        }

        String both = AiWords.t("ai.area.pick_both", "Pick both in the world");
        if (AiKit.button(ui, "both", x + 30.0F, y + 224.0F, Btn.PRI, both, AiIcon.EYE, true, this.minecraft.player != null)) {
            AiAreaPick.both(this);
        }

        if (AiKit.button(ui, "atlas", x + 40.0F + AiKit.buttonWidth(ui, Btn.PRI, both, AiIcon.EYE, true), y + 224.0F, Btn.SEC,
                AiWords.t("ai.area.pick_atlas", "Pick on the Atlas"), AiIcon.MAP, true, true)) {
            AtlasEntry.area(this.corner1, this.corner2, (a, b) -> {
                this.corners(a, b);
                this.minecraft.gui.setScreen(this);
            });
        }

        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.area.size", "Size"), x + 30.0F, y + 272.0F, 13.0F, AiLook.muted());
        if (count != null && this.corner1 != null && this.corner2 != null) {
            float sw = AiKit.text(ui, AiLook.medium(), size(this.corner1, this.corner2), x + 30.0F, y + 289.0F, 24.0F, AiLook.ink());
            ui.textMiddle(AiLook.light(), " · " + count, x + 30.0F + sw + 4.0F, y + 289.0F + 24.0F * 0.6F + 1.0F, 16.0F, AiLook.muted());
        } else {
            AiKit.textFit(ui, AiLook.light(), AiWords.t("ai.area.no_corners", "Pick two corners first"), x + 30.0F, y + 293.0F, 18.0F,
                    AiLook.muted(), 560.0F);
        }
    }

    private void clearing(Ui6Context ui, JelloAi ai, float x, float y) {
        float ox = x + 30.0F;
        float right = x + 590.0F;
        this.option(ui, ox, y + 346.0F, AiWords.t("ai.area.order", "Order"), this.order == JobSpec.AreaOrder.LAYERS
                ? AiWords.t("ai.area.order_layers", "Top layer first, so you never stand over a hole")
                : AiWords.t("ai.area.order_columns", "One column at a time, top to bottom"));
        String[] orders = {AiWords.t("ai.area.layers", "Layers"), AiWords.t("ai.area.columns", "Columns")};
        float ow = AiKit.segWidth(ui, orders, 14.0F);
        int o = AiKit.seg(ui, "order", right - ow, y + 346.0F + 4.0F, orders, this.order.ordinal());
        this.order = JobSpec.AreaOrder.values()[o];

        this.option(ui, ox, y + 404.0F, AiWords.t("ai.area.keep", "Keep"), AiWords.t("ai.area.keep_sub", "What goes into your inventory"));
        String[] keeps = {AiWords.t("ai.area.ores", "Ores"), AiWords.t("ai.area.everything", "Everything"), AiWords.t("ai.area.nothing", "Nothing")};
        float kw = AiKit.segWidth(ui, keeps, 14.0F);
        int k = AiKit.seg(ui, "keep", right - kw, y + 404.0F + 4.0F, keeps, this.keep.ordinal());
        this.keep = JobSpec.Keep.values()[k];

        this.option(ui, ox, y + 462.0F, AiWords.t("ai.area.stairs", "Leave a staircase"),
                AiWords.t("ai.area.stairs_sub", "A way out of a deep pit · off clears every block"));
        this.staircase = AiKit.toggle(ui, "staircase", right - 46.0F, y + 462.0F + 8.5F, this.staircase, true);
        int cobble = this.count(Items.COBBLESTONE.getDefaultInstance()) + this.count(Items.COBBLED_DEEPSLATE.getDefaultInstance());
        this.option(ui, ox, y + 520.0F, AiWords.t("ai.area.seal", "Seal lava and water"), cobble > 0
                ? AiWords.t("ai.area.seal_sub", "With cobblestone · you have {0}", cobble)
                : AiWords.t("ai.area.seal_none", "With cobblestone · you have none yet; the box gives plenty"));
        this.seal = AiKit.toggle(ui, "seal", right - 46.0F, y + 520.0F + 8.5F, this.seal, true);
        this.option(ui, ox, y + 578.0F, AiWords.t("ai.area.containers", "Never mine containers"),
                AiWords.t("ai.area.containers_sub", "Chests, barrels, shulkers, beds, spawners and signs stay"));
        boolean locked = ai.settings().neverMineContainers();
        AiIcon.LOCK.draw(ui.canvas(), right - 46.0F - 24.0F, y + 578.0F + 14.0F, 16.0F, AiLook.faint());
        AiKit.toggleLocked(ui, "containers", right - 46.0F, y + 578.0F + 8.5F, locked);
    }

    /** The box in the world from where the player stands; drawn as a model when it isn't in view, a hint before there is one. */
    private void picture(Ui6Context ui, @Nullable JobSpec spec, float x, float y, float w, float h) {
        Ui6Canvas c = ui.canvas();
        if (spec == null) {
            c.roundRect(x, y, w, h, AiLook.rTile(), AiLook.tile());
            AiIcon.CROSSHAIR.drawCentered(c, x + w / 2.0F, y + h / 2.0F - 30.0F, 44.0F, AiLook.faint());
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.area.empty", "The box shows here once both corners are set"), x + w / 2.0F,
                    y + h / 2.0F + 22.0F, 16.0F, AiLook.muted(), Ui6Canvas.Align.CENTER);
            return;
        }

        float[] at = this.minecraft.level == null ? null : AiAreaPick.onScreen(spec);
        if (at == null) {
            this.preview(ui, x, y, w, h);
            return;
        }

        AiAreaPick.fromScreen(spec);
        Ui6WorldShot.request();
        GpuTextureView shot = Ui6WorldShot.view();
        if (shot == null) {
            c.roundRect(x, y, w, h, AiLook.rTile(), AiLook.tile());
            return;
        }

        // the part of the screen round the box, in the tile's shape, never more than twice its size
        float aspect = this.minecraft.getWindow().getWidth() / (float) this.minecraft.getWindow().getHeight();
        float cw = Math.max(0.24F, Math.max((at[2] - at[0]) * 1.4F, (at[3] - at[1]) * 1.4F * (w / h) / aspect));
        float ch = cw * aspect / (w / h);
        float fit = Math.min(1.0F, 1.0F / Math.max(cw, ch));
        cw *= fit;
        ch *= fit;
        float u = Math.max(0.0F, Math.min(1.0F - cw, (at[0] + at[2] - cw) / 2.0F));
        float v = Math.max(0.0F, Math.min(1.0F - ch, (at[1] + at[3] - ch) / 2.0F));
        c.texture(shot, Ui6Texture.sampler(), u, v, u + cw, v + ch, x, y, w, h, AiLook.rTile(), 0xFFFFFFFF);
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

    static void option(Ui6Context ui, float x, float y, String title, String sub) {
        AiKit.text(ui, AiLook.ui(), title, x, y + 3.0F, 16.0F, AiLook.ink());
        AiKit.textFit(ui, AiLook.ui(), sub, x, y + 23.0F, 12.5F, AiLook.muted(), 360.0F);
    }

    private void facts(Ui6Context ui, @Nullable AreaLook look, float x, float y) {
        boolean some = look != null && look.blocks() > 0;
        String time = some ? AiWords.roughly(look.etaTicks()) : "—";
        String wear = some ? AiWords.t("ai.area.uses", "{0} uses", AiWords.num(look.blocks())) : "—";
        String lava = look == null ? "—" : look.lava() > 0 ? AiWords.t("ai.area.lava_n", "{0} blocks", look.lava()) : AiWords.t("ai.area.none", "none");
        String[][] facts = {{AiWords.t("ai.area.time", "Time"), time}, {AiWords.t("ai.area.wear", "Pickaxe wear"), wear},
                {AiWords.t("ai.area.you_have", "You have"), this.pickaxes()}, {AiWords.t("ai.area.lava", "Lava seen"), lava}};
        for (int i = 0; i < facts.length; i++) {
            AiKit.text(ui, AiLook.ui(), facts[i][0], x + i * 190.0F, y, 13.0F, AiLook.muted());
            AiKit.textFit(ui, AiLook.medium(), facts[i][1], x + i * 190.0F, y + 16.0F, 18.0F, AiLook.ink(), 180.0F);
        }
    }

    /** "1 diamond pickaxe", or "1 diamond, 1 iron": the pickaxes in the inventory by material. */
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

        if (found.size() == 1) {
            Map.Entry<String, Integer> only = found.entrySet().iterator().next();
            return only.getValue() == 1 ? AiWords.t("ai.area.one_pickaxe", "1 {0} pickaxe", only.getKey())
                    : AiWords.t("ai.area.n_pickaxes", "{0} {1} pickaxes", only.getValue(), only.getKey());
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

    private void preview(Ui6Context ui, float x, float y, float w, float h) {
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

        int sx = Math.abs(this.corner1.getX() - this.corner2.getX()) + 1;
        int sy = Math.abs(this.corner1.getY() - this.corner2.getY()) + 1;
        int sz = Math.abs(this.corner1.getZ() - this.corner2.getZ()) + 1;
        boolean builds = this.mode != AiAreaMode.CLEAR;
        boolean byLayer = builds || this.order == JobSpec.AreaOrder.LAYERS;
        int layers = byLayer ? sy : sx * sz;
        int step = (int) (((System.currentTimeMillis() - this.opened) / LAYER_MS) % Math.max(1, Math.min(layers, 64)));
        int rem = this.mode == AiAreaMode.REPLACE ? sy : builds ? step + 1 : byLayer ? sy - step : sy;
        // stone to dig, or the block it builds with
        int stone = builds ? 0xFF000000 | net.minecraft.world.level.block.Block.byItem(AiKit.stack(this.build.block()).getItem())
                .defaultMapColor().col : 0xFFA3A3A3;
        int dark = builds ? Ui6Color.darken(stone, 0.32F) : 0xFF6E6E6E;
        int mid = builds ? Ui6Color.darken(stone, 0.15F) : 0xFF8B8B8B;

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
                this.quad(c, p, sx, rem, 0, sx, rem, sz, sx, 0, sz, sx, 0, 0, dark);
            } else {
                this.quad(c, p, 0, rem, 0, 0, rem, sz, 0, 0, sz, 0, 0, 0, dark);
            }

            if (zPlus) {
                this.quad(c, p, 0, rem, sz, sx, rem, sz, sx, 0, sz, 0, 0, sz, mid);
            } else {
                this.quad(c, p, 0, rem, 0, sx, rem, 0, sx, 0, 0, 0, 0, 0, mid);
            }

            int lines = Math.min(rem, 40);
            for (int i = 1; i < lines; i++) {
                float yy = rem * i / (float) lines;
                float zx = xPlus ? sx : 0;
                float zz = zPlus ? sz : 0;
                c.polyline(new float[]{p.x(0, yy, zz), p.y(0, yy, zz), p.x(sx, yy, zz), p.y(sx, yy, zz)}, 1.0F, 0.0F, 0.0F, 0x26000000);
                c.polyline(new float[]{p.x(zx, yy, 0), p.y(zx, yy, 0), p.x(zx, yy, sz), p.y(zx, yy, sz)}, 1.0F, 0.0F, 0.0F, 0x26000000);
            }

            this.quad(c, p, 0, rem, 0, sx, rem, 0, sx, rem, sz, 0, rem, sz, stone);
            if (this.mode.hollow() && sx > 2 && sz > 2 && (this.mode == AiAreaMode.WALLS || rem > 1 && rem < sy)) {
                this.quad(c, p, 1, rem, 1, sx - 1, rem, 1, sx - 1, rem, sz - 1, 1, rem, sz - 1, Ui6Color.darken(stone, 0.55F)); // open inside
            }

            if (!builds) {
                this.ores(c, p, sx, sy, sz, rem);
            }

            // the layer Jello mines next
            float[] top = {p.x(0, rem, 0), p.y(0, rem, 0), p.x(sx, rem, 0), p.y(sx, rem, 0), p.x(sx, rem, sz), p.y(sx, rem, sz),
                    p.x(0, rem, sz), p.y(0, rem, sz), p.x(0, rem, 0), p.y(0, rem, 0)};
            if (byLayer) {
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

        if (!builds && this.staircase && rem < sy) {
            for (int s = 0; s < Math.min(4, sy - rem); s++) {
                float px = p.x(0.2F, rem + s + 1, sz - 1 - s);
                float py = p.y(0.2F, rem + s + 1, sz - 1 - s);
                c.rect(px - 6.0F, py - 5.0F, 12.0F, 9.0F, 0xFF7A5A2A);
                c.rect(px - 5.0F, py - 4.0F, 10.0F, 7.0F, 0xFFC9A26A);
            }
        }

        // the corners, where the player put them: corner 1 is the box's top at its own x/z
        float[] a = this.cornerAt(p, this.corner1);
        float[] b = this.cornerAt(p, this.corner2);
        c.circle(a[0], a[1], 10.5F, 0xFFFFFFFF);
        c.circle(a[0], a[1], 8.0F, C1_COLOR);
        c.circle(b[0], b[1], 10.5F, 0xFFFFFFFF);
        c.circle(b[0], b[1], 8.0F, C2_COLOR);
        ui.textMiddle(AiLook.medium(), AiWords.t("ai.area.corner1", "Corner 1"), a[0], a[1] - 23.0F, 14.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        ui.textMiddle(AiLook.medium(), AiWords.t("ai.area.corner2", "Corner 2"), b[0], b[1] + 25.0F, 14.0F, AiLook.ink(), Ui6Canvas.Align.CENTER);
        c.pop();

        String chip = this.mode == AiAreaMode.REPLACE ? this.mode.title() : byLayer
                ? AiWords.t("ai.area.layer_n", "Layer {0} of {1}", step + 1, sy)
                : AiWords.t("ai.area.column_n", "Column {0} of {1}", step + 1, sx * sz);
        float cw = AiKit.chip(ui, chip, Chip.AC, false, x + 22.0F, y + 18.0F);
        AiKit.chip(ui, AiWords.t("ai.area.preview", "Preview"), Chip.NEU, false, x + 22.0F + cw + 8.0F, y + 18.0F);
        AiKit.text(ui, AiLook.ui(), this.mode == AiAreaMode.REPLACE ? AiWords.t("ai.area.drag_only", "Drag to turn") : builds
                        ? AiWords.t("ai.area.drag_build", "Drag to turn · the white outline is the layer Jello builds next")
                        : AiWords.t("ai.area.drag", "Drag to turn · the white outline is the layer Jello mines next"),
                x + 22.0F, y + h - 42.0F, 13.0F, AiLook.muted());
    }

    private float[] cornerAt(Proj p, BlockPos corner) {
        BlockPos min = new BlockPos(Math.min(this.corner1.getX(), this.corner2.getX()), Math.min(this.corner1.getY(), this.corner2.getY()),
                Math.min(this.corner1.getZ(), this.corner2.getZ()));
        float cx = corner.getX() == min.getX() ? 0 : p.sx();
        float cy = corner.getY() == min.getY() ? 0 : p.sy();
        float cz = corner.getZ() == min.getZ() ? 0 : p.sz();
        return new float[]{p.x(cx, cy, cz), p.y(cx, cy, cz)};
    }

    /** Marks for the ores the world shows on the layer about to be dug (loaded chunks only). */
    private void ores(Ui6Canvas c, Proj p, int sx, int sy, int sz, int rem) {
        if (this.minecraft.level == null || (long) sx * sy * sz > 400_000L) {
            return;
        }

        BlockPos min = new BlockPos(Math.min(this.corner1.getX(), this.corner2.getX()), Math.min(this.corner1.getY(), this.corner2.getY()),
                Math.min(this.corner1.getZ(), this.corner2.getZ()));
        if (!min.equals(this.oresFor) || this.ores == null) {
            this.oresFor = min;
            this.ores = new ArrayList<>();
            for (int dy = 0; dy < sy && this.ores.size() < 200; dy++) {
                for (int dx = 0; dx < sx; dx++) {
                    for (int dz = 0; dz < sz; dz++) {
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
        float over = color >>> 24 == 255 ? 0.6F : 0.0F; // a little over, or the seam between the halves shows
        c.triangle(ax, ay, bx, by, cx, cy, over, color);
        c.triangle(ax, ay, cx, cy, dx, dy, over, color);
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
