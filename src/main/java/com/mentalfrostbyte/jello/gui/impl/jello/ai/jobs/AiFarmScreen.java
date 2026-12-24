package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.LookTarget;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.farm.FarmCrops;
import com.mentalfrostbyte.jello.ai.farm.FarmScan;
import com.mentalfrostbyte.jello.ai.jobs.AiGrammar;
import com.mentalfrostbyte.jello.atlas.AtlasEntry;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiFarmWords;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Chip;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiTerrainMap;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6TextModel;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Farm setup (board f02): where (around the player, or a box of two corners) with a map of it, which crops, and the
 * options: the chest for the harvest, bone meal, once or keep farming, eating.
 */
public final class AiFarmScreen extends AiScreen {
    private static final float X = 110.0F;
    private static final float Y = 196.0F;
    private static final float W = 1700.0F;
    private static final float H = 760.0F;
    private static final float C1 = 560.0F;
    private static final float C2 = 1150.0F;
    private static final int CORNER_1 = 0xFF3D99F6;
    private static final int CORNER_2 = 0xFFF5A524;
    /** The widest "around me": 129 blocks across, the most a farm job takes. */
    private static final int MAX_RADIUS = 64;

    private final boolean queue;
    private boolean around = true;
    private int radius = AiGrammar.FARM_RADIUS;
    private BlockPos corner1;
    private BlockPos corner2;
    private final Ui6TextModel[][] fields = new Ui6TextModel[2][3];
    private final Set<JobSpec.Crop> crops = EnumSet.allOf(JobSpec.Crop.class);
    private boolean store = true;
    private @Nullable BlockPos chest;
    private boolean boneMeal;
    private boolean keep;
    private boolean menu;
    private boolean previewing;
    private final AiFarmField field = new AiFarmField();
    private final AiTerrainMap map = new AiTerrainMap();

    public AiFarmScreen(@Nullable Screen parent, boolean queue) {
        super("Farm", parent);
        this.queue = queue;
        BlockPos feet = W2Services.inWorld() ? W2Services.playerPos() : BlockPos.ZERO;
        this.corner1 = feet.offset(-8, -2, -8);
        this.corner2 = feet.offset(8, 2, 8);
        for (Ui6TextModel[] corner : this.fields) {
            for (int a = 0; a < 3; a++) {
                corner[a] = new Ui6TextModel().maxLength(9).accepts(s -> s.matches("[-−]?\\d*"));
            }
        }

        this.syncFields();
    }

    /** Everything set from {@code spec} (Tell Jello's Edit, the Spotlight's Tab, the Atlas). */
    public AiFarmScreen fill(JobSpec.Farm spec) {
        int r = AiFarmWords.radius(spec);
        this.around = r > 0;
        if (this.around) {
            this.radius = Math.min(MAX_RADIUS, r);
        }

        this.corner1 = spec.corner1();
        this.corner2 = spec.corner2();
        this.syncFields();
        this.crops.clear();
        for (JobSpec.Crop crop : JobSpec.Crop.values()) {
            if (spec.farms(crop)) {
                this.crops.add(crop);
            }
        }

        this.store = spec.store();
        this.chest = spec.chest();
        this.boneMeal = spec.boneMeal();
        this.keep = spec.keep();
        return this;
    }

    // ------------------------------------------------------------------------------------------------ the job

    private JobSpec.Farm spec() {
        List<JobSpec.Crop> picked = this.crops.size() == JobSpec.Crop.values().length ? List.of() : List.copyOf(this.crops);
        String label = AiFarmWords.crops(picked);
        BlockPos to = this.store ? this.chest : null;
        return this.around ? JobSpec.Farm.around(W2Services.inWorld() ? W2Services.playerPos() : BlockPos.ZERO, this.radius, picked,
                this.store, to, this.boneMeal, this.keep, label)
                : new JobSpec.Farm(this.corner1, this.corner2, picked, this.store, to, this.boneMeal, this.keep, label);
    }

    private void start(boolean queueIt) {
        if (AiActions.run(this.spec(), queueIt)) {
            if (queueIt) {
                this.onClose();
            } else {
                this.minecraft.gui.setScreen(null);
            }
        }
    }

    @Override
    public void removed() {
        this.map.close();
        if (!this.previewing && JelloAi.get().previewSpec() instanceof JobSpec.Farm) {
            JelloAi.get().cancelPreview();
        }

        super.removed();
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
                try {
                    v[a] = Integer.parseInt(this.fields[c][a].text().replace('−', '-'));
                } catch (NumberFormatException ignored) {
                    // keep the old value while the field is empty or "-"
                }
            }

            cs[c] = new BlockPos(v[0], v[1], v[2]);
        }

        this.corner1 = cs[0];
        this.corner2 = cs[1];
    }

    // ------------------------------------------------------------------------------------------------ drawing

    @Override
    public HubPage hubPage() {
        return HubPage.JOBS;
    }

    @Override
    public String hubTitle() {
        return AiWords.t("ai.farming.title", "Farm");
    }

    @Override
    protected Board board() {
        return new Board(X, Y, W, H);
    }

    @Override
    protected void drawBoard(Ui6Context ui) {
        JelloAi ai = JelloAi.get();
        boolean legit = ai.legit();
        float x = this.ox + X;
        float y = this.oy + Y;
        AiKit.engineFrame(ui, AiWords.t("ai.farming.title", "Farm"), legit ? "Jello Legit" : "Jello", x, y, W, H);
        float top = y;
        if (legit) {
            this.legitBanner(ui, ai, x + 20.0F, y + 18.0F);
            top += 64.0F;
        }

        this.readFields();
        JobSpec.Farm spec = this.spec();
        AiFarmField.Look look = this.field.look(spec.corner1(), spec.corner2());
        this.where(ui, ai, spec, look, x + 30.0F, top);
        AiKit.divV(ui, x + C1, y + 24.0F, H - 140.0F);
        this.crops(ui, look, x + C1, top);
        AiKit.divV(ui, x + C2, y + 24.0F, H - 140.0F);
        this.options(ui, ai, look.scan(), x + C2 + 26.0F, top, W - C2 - 52.0F);
        this.footer(ui, ai, spec, x, y);
        if (this.menu) {
            this.chestMenu(ui, look.scan(), x + C2 + 26.0F, top + 196.0F, W - C2 - 52.0F);
        }
    }

    private void legitBanner(Ui6Context ui, JelloAi ai, float x, float y) {
        Ui6Canvas c = ui.canvas();
        float w = W - 40.0F;
        c.roundRect(x, y, w, 52.0F, AiLook.rTile(), AiLook.accentSoft());
        AiIcon.EYE.draw(c, x + 16.0F, y + 15.0F, 22.0F, AiLook.accent());
        Permission p = ai.permission(Permission.Activity.FARM);
        String where = p.server() == null || p.server().isEmpty() ? AiWords.t("ai.mine.singleplayer", "Singleplayer") : p.server();
        boolean allowed = p.value() == Permission.Value.ALLOWED;
        boolean guide = p.value() == Permission.Value.GUIDE_ONLY;
        String chip = where + " · " + (allowed ? AiWords.t("ai.mine.allowed", "allowed") : guide ? AiWords.t("ai.guide.only", "guide only")
                : AiWords.t("ai.mine.ask", "check the rules"));
        float cw = AiKit.chipWidth(ui, chip, true, 13.0F);
        AiKit.chip(ui, chip, allowed ? Chip.OK : Chip.WA, true, x + w - 16.0F - cw, y + 13.0F);
        String text = guide ? AiWords.t("ai.farming.guide_banner", "**Jello Legit only guides here.** It marks the ripe crops and the row to take, and you harvest.")
                : AiWords.t("ai.farming.legit_banner", "**Jello Legit farms like you would.** It harvests only crops in reach and in view, with smooth turns and a human pace.");
        float tw = w - 50.0F - cw - 32.0F;
        float th = AiKit.paraHeight(ui, text, tw, 15.0F, 18.0F, 2, AiLook.ui());
        AiKit.para(ui, text, x + 50.0F, y + (52.0F - th) * 0.5F, tw, 15.0F, 18.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
    }

    // ------------------------------------------------------------------------------------------------ where

    private void where(Ui6Context ui, JelloAi ai, JobSpec.Farm spec, AiFarmField.Look look, float x, float y) {
        AiKit.sect(ui, AiWords.t("ai.farming.where", "Where"), x, y + 26.0F);
        String[] ways = {AiWords.t("ai.farming.around_me", "Around me"), AiWords.t("ai.farming.box", "Box")};
        this.around = AiKit.seg(ui, "where", x, y + 50.0F, ways, this.around ? 0 : 1) == 0;
        String atlas = AiWords.t("ai.farming.atlas_link", "Drag on the Atlas");
        float aw = AiKit.buttonWidth(ui, Btn.GHOST, atlas, AiIcon.MAP, true);
        if (AiKit.button(ui, "atlas", x + 500.0F - aw, y + 52.0F, Btn.GHOST, atlas, AiIcon.MAP, true, W2Services.inWorld(), 0.0F)) {
            Screen parent = this.parent;
            boolean queueing = this.queue;
            AtlasEntry.farm(spec, back -> AiScreens.edit(parent, back, queueing));
        }

        float mapTop;
        if (this.around) {
            this.option(ui, x, y + 100.0F, 500.0F, AiWords.t("ai.farming.how_far", "How far"),
                    AiWords.t("ai.farming.how_far_sub", "Blocks each way from where you stand now"), AiKit.STEPPER_W + 12.0F);
            this.radius = AiKit.stepper(ui, "radius", x + 500.0F - AiKit.STEPPER_W, y + 106.0F, this.radius, 1, MAX_RADIUS,
                    AiWords.num(this.radius));
            mapTop = 158.0F;
        } else {
            this.corner(ui, ai, 0, x, y + 98.0F);
            this.corner(ui, ai, 1, x, y + 140.0F);
            mapTop = 190.0F;
        }

        this.preview(ui, spec, look, x, y + mapTop, 500.0F, 518.0F - mapTop);
        String text;
        if (spec.sizeX() > AiFarmField.MAX_ACROSS || spec.sizeZ() > AiFarmField.MAX_ACROSS || spec.sizeY() > AiFarmField.MAX_HEIGHT) {
            text = AiWords.t("ai.farming.too_big", "Too big: a farm is at most {0} × {1} blocks and {2} high.", AiFarmField.MAX_ACROSS,
                    AiFarmField.MAX_ACROSS, AiFarmField.MAX_HEIGHT);
        } else {
            String[] found = AiFarmWords.found(look.scan());
            int n = look.fields().size();
            String fields = n == 0 ? AiWords.t("ai.farming.field_none", "no field")
                    : n == 1 ? AiWords.t("ai.farming.field_one", "1 field") : AiWords.t("ai.farming.field_n", "{0} fields", n);
            text = AiWords.t("ai.farming.finds", "Jello finds the farmland and crops within the square: {0}, {1}, {2} and {3}.",
                    fields, found[0], found[1], found[2]) + " "
                    + AiWords.t("ai.farming.box_ways", "**Box** takes two corners: typed, looked at, or dragged on the Atlas.");
        }

        AiKit.para(ui, text, x, y + 532.0F, 500.0F, 13.5F, 20.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 4, AiLook.ui());
    }

    /** One corner's row: its dot, X Y Z, and a button that takes the block the player looks at. */
    private void corner(Ui6Context ui, JelloAi ai, int i, float x, float y) {
        ui.canvas().circle(x + 7.0F, y + 18.0F, 7.0F, i == 0 ? CORNER_1 : CORNER_2);
        ui.textMiddle(AiLook.ui(), i == 0 ? AiWords.t("ai.area.corner1", "Corner 1") : AiWords.t("ai.area.corner2", "Corner 2"),
                x + 22.0F, y + 18.0F, 15.0F, AiLook.ink());
        for (int a = 0; a < 3; a++) {
            AiAreaScreen.numberField(ui, AiKit.part("corner", i * 3 + a), this.fields[i][a], x + 108.0F + a * 86.0F, y);
        }

        LookTarget look = ai.lookTarget(256);
        String label = AiWords.t("ai.farming.from_look", "Where I look");
        if (AiKit.button(ui, AiKit.part("look", i), x + 374.0F, y + 2.0F, Btn.GHOST, label, AiIcon.EYE, true, look != null, 0.0F)
                && look != null) {
            if (i == 0) {
                this.corner1 = look.block();
            } else {
                this.corner2 = look.block();
            }

            this.syncFields();
        }
    }

    /** The map of the box: its outline, the fields in it, the chests, and the player. */
    private void preview(Ui6Context ui, JobSpec.Farm spec, AiFarmField.Look look, float x, float y, float w, float h) {
        Ui6Canvas c = ui.canvas();
        if (!W2Services.inWorld()) {
            c.roundRect(x, y, w, h, AiLook.rTile(), AiLook.tile());
            return;
        }

        double minX = Math.min(spec.corner1().getX(), spec.corner2().getX());
        double minZ = Math.min(spec.corner1().getZ(), spec.corner2().getZ());
        double maxX = minX + spec.sizeX();
        double maxZ = minZ + spec.sizeZ();
        this.map.fit(minX, minZ, maxX, maxZ, w, h);
        this.map.draw(ui, "farm-map", x, y, w, h, AiLook.rTile(), W2Services.playerDimension(), List.of(), false);
        c.push();
        c.clip(x, y, w, h);
        float left = this.map.sx(minX);
        float top = this.map.sy(minZ);
        float bw = this.map.sx(maxX) - left;
        float bh = this.map.sy(maxZ) - top;
        c.rect(left, top, bw, bh, 0x1AFFFFFF);
        AiKit.dashedBox(ui, left, top, bw, bh, 1.0F, 2.0F, 0xFFFFFFFF);

        boolean first = true;
        for (AiFarmField.Field f : look.fields()) {
            float fx = this.map.sx(f.minX());
            float fy = this.map.sy(f.minZ());
            float fw = this.map.sx(f.maxX() + 1.0) - fx;
            float fh = this.map.sy(f.maxZ() + 1.0) - fy;
            c.rect(fx, fy, fw, fh, Ui6Color.withAlpha(AiLook.accent(), 0.20F));
            c.roundRect(fx - 2.5F, fy - 2.5F, fw + 5.0F, fh + 5.0F, 3.0F, 0, 5.0F, 0xFFFFFFFF);
            c.roundRect(fx - 1.25F, fy - 1.25F, fw + 2.5F, fh + 2.5F, 2.0F, 0, 2.5F, AiLook.accent());
            if (first) {
                first = false;
                String chip = AiWords.t("ai.farming.field_chip", "Field · {0} × {1}", f.sizeX(), f.sizeZ())
                        + (look.fields().size() == 1 ? " · " + AiWords.t("ai.farming.ripe", "{0} ripe", AiWords.num(look.scan().ripe())) : "");
                float cw = AiKit.chipWidth(ui, chip, false, 13.0F);
                boolean inside = fw >= cw + 16.0F && fh >= 60.0F; // board f02: in the field's corner, clear of the player's dot
                float cx = Math.max(x + 8.0F, Math.min(x + w - cw - 8.0F, inside ? fx + 8.0F : fx + (fw - cw) * 0.5F));
                float cy = inside ? fy + fh - 34.0F : fy + fh + 10.0F;
                AiKit.chip(ui, chip, Chip.SOLID, false, cx, cy + 26.0F > y + h - 8.0F ? Math.max(y + 8.0F, fy - 36.0F) : cy);
            }
        }

        BlockPos uses = this.store ? this.chest != null ? this.chest : look.scan().nearestChest() : null;
        for (BlockPos at : look.scan().chests()) {
            this.chestDot(c, at);
        }

        if (uses != null) {
            this.chestDot(c, uses);
            AiTerrainMap.tag(ui, AiFarmWords.chestTitle(uses), null, this.map.sx(uses.getX() + 0.5), this.map.sy(uses.getZ()) - 8.0F);
        }

        if (this.minecraft.player != null) {
            this.map.me(c, this.map.sx(this.minecraft.player.getX()), this.map.sy(this.minecraft.player.getZ()));
        }

        c.pop();
        String size = this.around ? AiWords.t("ai.farming.each_way", "{0} blocks each way", this.radius)
                : spec.sizeX() + " × " + spec.sizeZ();
        AiTerrainMap.tag(ui, size, null, x + w * 0.5F, y + 40.0F);
    }

    private void chestDot(Ui6Canvas c, BlockPos at) {
        float cx = this.map.sx(at.getX() + 0.5);
        float cy = this.map.sy(at.getZ() + 0.5);
        c.roundRect(cx - 6.5F, cy - 6.5F, 13.0F, 13.0F, 3.0F, 0xFFFFFFFF);
        c.roundRect(cx - 4.5F, cy - 4.5F, 9.0F, 9.0F, 2.0F, 0xFFA0692F);
    }

    // ------------------------------------------------------------------------------------------------ crops

    private void crops(Ui6Context ui, AiFarmField.Look look, float c1, float y) {
        AiKit.sect(ui, AiWords.t("ai.farming.crops", "Crops"), c1 + 26.0F, y + 26.0F);
        JobSpec.Crop[] all = JobSpec.Crop.values();
        boolean any = !this.crops.isEmpty();
        String clear = any ? AiWords.t("ai.farming.clear_all", "Clear all") : AiWords.t("ai.farming.pick_all", "Pick all");
        float cw = AiKit.buttonWidth(ui, Btn.GHOST, clear, null, true, 0.0F);
        if (AiKit.button(ui, "clear", c1 + C2 - C1 - 32.0F - cw, y + 18.0F, Btn.GHOST, clear, null, true, true, 0.0F)) {
            if (any) {
                this.crops.clear();
            } else {
                this.crops.addAll(List.of(all));
            }
        }

        for (int i = 0; i < all.length; i++) {
            this.cropTile(ui, all[i], look.scan().counts().get(all[i]), c1 + 18.0F + (i % 5) * 110.0F, y + 52.0F + (i / 5) * 128.0F);
        }

        Ui6Canvas c = ui.canvas();
        String text = AiWords.t("ai.farming.replants", "**Replants** wheat, carrots, potatoes, beetroot, nether wart and cocoa from what it picks. Melons, pumpkins, sugar cane and berries grow back: Jello leaves the stem, the bottom cane and the bush.");
        float tx = c1 + 18.0F;
        c.roundRect(tx, y + 318.0F, 540.0F, 85.0F, AiLook.rTile(), AiLook.tile());
        AiKit.item(ui, "minecraft:wheat_seeds", tx + 16.0F, y + 346.0F, 28.0F);
        float th = AiKit.paraHeight(ui, text, 466.0F, 13.0F, 19.0F, 4, AiLook.ui());
        AiKit.para(ui, text, tx + 58.0F, y + 318.0F + (85.0F - th) * 0.5F, 466.0F, 13.0F, 19.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 4,
                AiLook.ui());

        float ox = c1 + 26.0F;
        this.option(ui, ox, y + 432.0F, 524.0F, AiWords.t("ai.farming.keep_seeds", "Keep seeds to replant"),
                AiWords.t("ai.farming.keep_seeds_sub", "Never stores the last stack of each seed"), 80.0F);
        AiIcon.LOCK.draw(c, ox + 524.0F - 46.0F - 24.0F, y + 446.0F, 16.0F, AiLook.faint());
        AiKit.toggleLocked(ui, "keep_seeds", ox + 524.0F - 46.0F, y + 440.5F, true);
        this.now(ui, look, ox, y + 500.0F, 524.0F);
    }

    private void cropTile(Ui6Context ui, JobSpec.Crop crop, FarmScan.@Nullable Counts counts, float x, float y) {
        Ui6Canvas c = ui.canvas();
        boolean on = this.crops.contains(crop);
        Ui6Input.State st = AiKit.tileButton(ui, AiKit.part("crop", crop), x, y, 100.0F, 118.0F, true);
        if (on) {
            c.roundRect(x, y, 100.0F, 118.0F, AiLook.rTile(), AiLook.accentSoft());
            c.roundRect(x + 1.0F, y + 1.0F, 98.0F, 116.0F, Math.max(0.0F, AiLook.rTile() - 1.0F), 0, 2.0F, AiLook.accent());
        }

        AiKit.item(ui, AiFarmWords.item(crop), x + 29.0F, y + 14.0F, 42.0F);
        if (on) {
            c.circle(x + 84.0F, y + 16.0F, 10.0F, AiLook.accent());
            AiIcon.CHECK.drawCentered(c, x + 84.0F, y + 16.0F, 13.0F, 0xFFFFFFFF);
        }

        boolean ripe = counts != null && counts.ripe() > 0;
        String sub = ripe ? AiFarmWords.ripe(crop, counts.ripe())
                : counts != null && counts.growing() > 0 ? AiWords.t("ai.farming.n_growing", "{0} growing", AiWords.num(counts.growing()))
                : AiWords.t("ai.farming.none_here", "none here");
        this.centred(ui, AiFarmWords.name(crop), x + 50.0F, y + 72.0F, 14.0F, AiLook.ink());
        this.centred(ui, sub, x + 50.0F, y + 92.0F, 12.0F, ripe ? AiLook.accent() : counts != null ? AiLook.muted() : AiLook.faint());
        if (st.clicked() && !this.crops.remove(crop)) {
            this.crops.add(crop);
        }
    }

    /** A crop tile's line, a little smaller when a long word needs it. */
    private void centred(Ui6Context ui, String text, float cx, float top, float size, int color) {
        float w = ui.textWidth(AiLook.ui(), text, size);
        float s = w > 94.0F ? Math.max(size - 3.0F, size * 94.0F / w) : size;
        AiKit.text(ui, AiLook.ui(), ui.canvas().fit(AiLook.ui(), text, s, 96.0F), cx, top + (size - s) * 0.6F, s, color, Ui6Canvas.Align.CENTER);
    }

    /** "In this field now": ripe, growing and just planted in one bar, and when the next crop is ripe. */
    private void now(Ui6Context ui, AiFarmField.Look look, float x, float y, float w) {
        AiKit.sect(ui, AiWords.t("ai.farming.now", "In this field now"), x, y);
        FarmScan scan = look.scan();
        int ripe = scan.ripe();
        int planted = Math.min(look.justPlanted(), scan.growing());
        int growing = scan.growing() - planted;
        int total = ripe + growing + planted;
        Ui6Canvas c = ui.canvas();
        float r = AiLook.rBar(10.0F);
        c.roundRect(x, y + 26.0F, w, 10.0F, r, AiLook.track());
        if (total == 0) {
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.farming.now_none", "No crops here yet"), x, y + 46.0F, 13.0F, AiLook.muted());
            return;
        }

        int ripeInk = AiLook.accent();
        int growingInk = AiLook.accent(0.38F);
        float ripeW = w * ripe / total;
        float growingW = w * growing / total;
        c.push();
        c.clip(x + ripeW, y + 26.0F, growingW, 10.0F);
        c.roundRect(x, y + 26.0F, w, 10.0F, r, growingInk);
        c.pop();
        c.push();
        c.clip(x, y + 26.0F, ripeW, 10.0F);
        c.roundRect(x, y + 26.0F, w, 10.0F, r, ripeInk);
        c.pop();
        String[] names = {AiWords.t("ai.farming.ripe", "{0} ripe", AiWords.num(ripe)),
                AiWords.t("ai.farming.n_growing", "{0} growing", AiWords.num(growing)),
                AiWords.t("ai.farming.n_planted", "{0} just planted", AiWords.num(planted))};
        int[] inks = {ripeInk, growingInk, AiLook.faint()};
        float lx = x;
        for (int i = 0; i < 3; i++) {
            c.circle(lx + 4.5F, y + 54.0F, 4.5F, inks[i]);
            lx += 15.0F + ui.textMiddle(AiLook.ui(), names[i], lx + 15.0F, y + 54.0F, 13.0F, AiLook.muted()) + 18.0F;
        }

        if (scan.waitCrop() != null && scan.waitTicks() >= 0) {
            AiKit.text(ui, AiLook.ui(), AiWords.t("ai.farming.next_ripe", "Next ripe: {0}, in about {1}", AiGrammar.cropWord(scan.waitCrop()),
                    AiWords.about(scan.waitTicks())), x, y + 74.0F, 13.0F, AiLook.muted());
        }
    }

    // ------------------------------------------------------------------------------------------------ options

    private void options(Ui6Context ui, JelloAi ai, FarmScan scan, float x, float y, float w) {
        AiKit.sect(ui, AiWords.t("ai.farming.options", "Options"), x, y + 26.0F);
        boolean rounds = this.keep && this.chest != null;
        this.option(ui, x, y + 50.0F, w, AiWords.t("ai.farming.store", "Store in a chest when full"), !this.store
                ? AiWords.t("ai.farming.store_off", "Off: the harvest stays with you")
                : rounds ? AiWords.t("ai.farming.store_rounds", "And after every round · keeps seeds to replant and tools")
                : AiWords.t("ai.farming.store_sub", "With 1 slot left · keeps seeds to replant and tools"), 58.0F);
        this.store = AiKit.toggle(ui, "store", x + w - 46.0F, y + 58.5F, this.store, true);

        Ui6Canvas c = ui.canvas();
        c.push();
        if (!this.store) {
            c.opacity(0.45F);
        }

        String[] which = {AiWords.t("ai.farming.nearest", "Nearest chest"), AiWords.t("ai.farming.picked", "A chest I pick")};
        int on = this.chest == null ? 0 : 1;
        int picked = AiKit.seg(ui, "which", x, y + 104.0F, which, on, 14.0F, true);
        if (picked != on && this.store) {
            if (picked == 0) {
                this.chest = null;
            } else {
                this.menu = true;
            }
        }

        this.chestRow(ui, scan, x, y + 148.0F, w);
        c.pop();

        this.option(ui, x, y + 214.0F, w, AiWords.t("ai.farming.bone_meal", "Bone meal"),
                AiWords.t("ai.farming.bone_meal_sub", "On young crops so they ripen now · you have {0}", AiWords.num(AiFarmWords.boneMeal())), 58.0F);
        this.boneMeal = AiKit.toggle(ui, "bone_meal", x + w - 46.0F, y + 222.5F, this.boneMeal, true);

        this.option(ui, x, y + 276.0F, w, AiWords.t("ai.farming.how_long", "How long"),
                AiWords.t("ai.farming.how_long_sub", "Keep farming waits for crops to grow, then goes round again"), 0.0F);
        String[] ways = {AiWords.t("ai.farming.once_cap", "Once"), AiWords.t("ai.farming.keep", "Keep farming")};
        this.keep = AiKit.seg(ui, "keep", x, y + 328.0F, ways, this.keep ? 1 : 0) == 1;

        AiSettings set = ai.settings();
        this.option(ui, x, y + 384.0F, w, AiWords.t("ai.mine.eat", "Eat"), this.foodWords(set.eatBelow()), 58.0F);
        boolean eat = AiKit.toggle(ui, "eat", x + w - 46.0F, y + 392.5F, set.eat(), true);
        if (eat != set.eat()) {
            set.setEat(eat);
        }
    }

    private void chestRow(Ui6Context ui, FarmScan scan, float x, float y, float w) {
        Ui6Canvas c = ui.canvas();
        Ui6Input.State st = ui.input.widget("chest_row", x, y, w, 44.0F, this.store);
        boolean hovered = this.store && st.hovered();
        if (hovered) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        c.roundRect(x, y, w, 44.0F, AiLook.rRow(), hovered ? Ui6Color.darken(AiLook.panel(), 0.03F) : AiLook.panel());
        BlockPos at = this.chest != null ? this.chest : scan.nearestChest();
        if (at != null) {
            AiKit.item(ui, "minecraft:chest", x + 10.0F, y + 11.0F, 22.0F);
            String facts = AiFarmWords.chestFacts(at);
            float fw = ui.textWidth(AiLook.ui(), facts, 13.0F);
            String name = c.fit(AiLook.ui(), AiFarmWords.chestTitle(at), 15.0F, w - 88.0F - fw);
            float nw = ui.textMiddle(AiLook.ui(), name, x + 42.0F, y + 22.0F, 15.0F, AiLook.ink());
            ui.textMiddle(AiLook.ui(), facts, x + 52.0F + nw, y + 22.0F, 13.0F, AiLook.muted());
        } else {
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.farming.no_chest", "No chest in the farm: pick one"), x + 14.0F, y + 22.0F, 15.0F,
                    AiLook.muted());
        }

        AiIcon.CHEVRON.draw(c, x + w - 28.0F, y + 14.0F, 16.0F, AiLook.faint());
        if (this.store && st.clicked()) {
            this.menu = true;
        }
    }

    /** Chests to pick from: the one looked at, the ones in the farm (nearest first), then saved places that are storage. */
    private void chestMenu(Ui6Context ui, FarmScan scan, float x, float y, float w) {
        LookTarget look = JelloAi.get().lookTarget(256);
        BlockPos looked = look != null && this.minecraft.level != null
                && FarmCrops.chest(this.minecraft.level.getBlockState(look.block())) ? look.block() : null;
        List<BlockPos> at = new ArrayList<>();
        if (looked != null) {
            at.add(looked);
        }

        if (this.chest != null && !at.contains(this.chest)) {
            at.add(this.chest);
        }

        for (BlockPos p : scan.chests()) {
            if (at.size() < 5 && !at.contains(p)) {
                at.add(p);
            }
        }

        for (AiPlaces.Place p : AiPlaces.stashes()) {
            if (at.size() < 7 && p.kind() == AiPlaces.STASH && p.yKnown() && at.stream().noneMatch(q -> q.distSqr(p.pos()) <= 9.0)) {
                at.add(p.pos());
            }
        }

        // nothing to pick: one line that says what to do
        boolean none = at.isEmpty();
        String[] items = new String[Math.max(1, at.size())];
        String[] subs = new String[items.length];
        for (int i = 0; i < at.size(); i++) {
            BlockPos p = at.get(i);
            items[i] = AiFarmWords.chestTitle(p) + (p.equals(looked) ? " · " + AiWords.t("ai.farming.looking_at", "you look at it") : "");
            subs[i] = AiWords.coords(p) + " · " + AiFarmWords.chestFacts(p);
        }

        if (none) {
            items[0] = AiWords.t("ai.farming.no_chest_found", "No chest found");
            subs[0] = AiWords.t("ai.farming.no_chest_do", "Look at one, or save a stash place");
        }

        int picked = AiKit.menu(ui, "chest_menu", x, y, w, items, subs, this.chest == null ? -1 : at.indexOf(this.chest));
        if (picked >= 0 && !none) {
            this.chest = at.get(picked);
        }

        if (picked != AiKit.MENU_OPEN) {
            this.menu = false;
        }
    }

    private String foodWords(int below) {
        if (this.minecraft.player != null) {
            var inventory = this.minecraft.player.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                ItemStack stack = inventory.getItem(i);
                if (stack.has(DataComponents.FOOD)) {
                    String name = AiWords.lowerName(AiKit.itemName(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()));
                    return AiWords.t("ai.farming.eat_sub", "Below {0} hunger · {1} {2} · in every job", below,
                            AiWords.num(AiFarmWords.carried(stack.getItem())), name);
                }
            }
        }

        return AiWords.t("ai.farming.eat_none", "Below {0} hunger · no food with you · in every job", below);
    }

    /** A row's title and its line under it, which takes a second line before it is cut; {@code taken}: width its control uses. */
    private void option(Ui6Context ui, float x, float y, float w, String title, String sub, float taken) {
        AiKit.textFit(ui, AiLook.ui(), title, x, y + 3.0F, 16.0F, AiLook.ink(), w - taken);
        AiKit.para(ui, sub, x, y + 22.0F, w - taken, 12.5F, 15.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
    }

    // ------------------------------------------------------------------------------------------------ footer

    private void footer(Ui6Context ui, JelloAi ai, JobSpec.Farm spec, float x, float y) {
        AiKit.divH(ui, x + 24.0F, y + H - 92.0F, W - 48.0F);
        boolean ready = !this.crops.isEmpty() && W2Services.inWorld();
        String main = this.queue ? AiWords.t("ai.goto.add_queue", "Add to queue") : AiWords.t("ai.farming.start", "Start farming");
        AiIcon mainIcon = this.queue ? AiIcon.PLUS : AiIcon.PLAY;
        String second = this.queue ? AiWords.t("ai.mine.start_now", "Start now") : AiWords.t("ai.goto.add_queue", "Add to queue");
        AiIcon secondIcon = this.queue ? AiIcon.PLAY : AiIcon.PLUS;
        String look = AiWords.t("ai.goto.preview", "Preview in world");
        float by = y + H - 72.0F;
        float bx = x + W - 30.0F - AiKit.buttonWidth(ui, Btn.PRI, main, mainIcon, false);
        if (AiKit.button(ui, "main", bx, by, Btn.PRI, main, mainIcon, false, ready)) {
            this.start(this.queue);
        }

        bx -= 10.0F + AiKit.buttonWidth(ui, Btn.SEC, second, secondIcon, false);
        if (AiKit.button(ui, "second", bx, by, Btn.SEC, second, secondIcon, false, ready)) {
            this.start(!this.queue);
        }

        bx -= 10.0F + AiKit.buttonWidth(ui, Btn.SEC, look, AiIcon.EYE, false);
        if (AiKit.button(ui, "preview", bx, by, Btn.SEC, look, AiIcon.EYE, false, ready)) {
            ai.preview(spec);
            this.previewing = true;
            this.minecraft.gui.setScreen(null);
        }

        AiIcon.SHIELD.draw(ui.canvas(), x + 30.0F, y + H - 60.0F, 20.0F, AiLook.muted());
        String note = this.crops.isEmpty() ? AiWords.t("ai.farming.note_none", "Pick at least one crop to start.")
                : ai.permission(Permission.Activity.FARM).value() == Permission.Value.GUIDE_ONLY
                ? AiWords.t("ai.farming.note_guide", "You walk the rows: jumping on farmland tramples it.")
                : AiWords.t("ai.farming.note", "Jello AI walks the rows and never jumps on farmland, so nothing gets trampled.");
        float nw = bx - 24.0F - (x + 60.0F);
        float th = AiKit.paraHeight(ui, note, nw, 14.0F, 18.0F, 2, AiLook.ui());
        AiKit.para(ui, note, x + 60.0F, y + H - 50.0F - th * 0.5F, nw, 14.0F, 18.0F, AiLook.muted(), Ui6Canvas.Align.LEFT, 2, AiLook.ui());
    }
}
