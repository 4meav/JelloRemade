package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.jobs.FillLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.schematic.Materials;
import com.mentalfrostbyte.jello.schematic.build.KnownStock;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The Area screen's four building choices (boards Q1 to Q4): their options, their job, and what it needs. */
final class AiAreaBuild {
    private static final float ROW = 58.0F;
    private static final long FRESH_MS = 1000L;

    final AiBlockPicker picker = new AiBlockPicker();
    /** The block the player chose, or null: the one in hand, else the one they carry most of. */
    private @Nullable String chosen;
    private boolean swap;
    private boolean clearInside;
    private boolean chests = true;
    /** Blocks to take out, once the player picked some; before that it is the one there is most of. */
    private final Set<String> taken = new LinkedHashSet<>();
    private boolean pickedTaken;
    private int page;

    private List<FillLook.Found> found = List.of();
    private @Nullable BlockPos found1;
    private @Nullable BlockPos found2;
    private long foundAt;
    private Map<Item, KnownStock.Held> stock = Map.of();
    private long stockAt;
    /** Where the open picker hangs: under the block button, or over it where there is no room. */
    private float pickerX;
    private float pickerY;

    void fill(JobSpec.Fill spec) {
        this.chosen = spec.block();
        this.swap = spec.swap();
        this.clearInside = spec.clearInside();
        this.chests = spec.chests();
        this.taken.clear();
        this.taken.addAll(spec.replace());
        this.pickedTaken = !this.taken.isEmpty();
    }

    void hold(String block) {
        this.chosen = block;
    }

    JobSpec.Fill job(AiAreaMode mode, BlockPos c1, BlockPos c2) {
        JobSpec.Fill.Shape shape = mode.shape == null ? JobSpec.Fill.Shape.FILL : mode.shape;
        String block = this.block();
        return new JobSpec.Fill(c1, c2, shape, block, mode == AiAreaMode.REPLACE ? this.out(c1, c2, block) : List.of(),
                mode != AiAreaMode.REPLACE && this.swap, mode.hollow() && this.clearInside, this.chests, AiAreaScreen.size(c1, c2));
    }

    // ---- the block

    String block() {
        if (this.chosen != null) {
            return this.chosen;
        }

        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return "minecraft:cobblestone";
        }

        String held = AiBlockPicker.block(player.getMainHandItem().getItem());
        if (held != null) {
            return held;
        }

        String most = null;
        int count = 0;
        for (ItemStack stack : player.getInventory()) {
            String id = plain(stack.getItem());
            int n = id == null ? 0 : Materials.countInInventory(player, stack.getItem());
            if (n > count) {
                most = id;
                count = n;
            }
        }

        return most == null ? "minecraft:cobblestone" : most;
    }

    /** A whole block that holds nothing: what the player most likely builds with. */
    private static @Nullable String plain(Item item) {
        String id = AiBlockPicker.block(item);
        BlockState state = id == null ? null : Block.byItem(item).defaultBlockState();
        return state != null && !state.hasBlockEntity() && state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) ? id : null;
    }

    private static int inBag(String block) {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? 0 : Materials.countInInventory(player, AiKit.stack(block).getItem());
    }

    private KnownStock.@Nullable Held inChests(String block) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && System.currentTimeMillis() - this.stockAt > FRESH_MS) {
            this.stockAt = System.currentTimeMillis();
            this.stock = KnownStock.near(player);
        }

        return this.stock.get(AiKit.stack(block).getItem());
    }

    // ---- what to take out

    private List<FillLook.Found> found(BlockPos c1, BlockPos c2) {
        long now = System.currentTimeMillis();
        boolean moved = !c1.equals(this.found1) || !c2.equals(this.found2);
        if (moved || now - this.foundAt > (AiAreaScreen.volume(c1, c2) > 20_000L ? 5L * FRESH_MS : FRESH_MS)) {
            this.found = FillLook.found(c1, c2);
            this.found1 = c1;
            this.found2 = c2;
            this.foundAt = now;
            if (moved) {
                this.page = 0;
            }
        }

        return this.found;
    }

    private List<String> out(BlockPos c1, BlockPos c2, String with) {
        if (this.pickedTaken) {
            return List.copyOf(this.taken);
        }

        for (FillLook.Found f : this.found(c1, c2)) {
            if (!f.id().equals(with)) {
                return List.of(f.id());
            }
        }

        return List.of();
    }

    // ------------------------------------------------------------------------------------------------ drawing

    /** The options under the box's size, from {@code y} down; {@code job} is null until both corners are there. */
    void options(Ui6Context ui, AiAreaMode mode, JobSpec.@Nullable Fill job, float x, float y, float right) {
        float ry = y;
        if (mode == AiAreaMode.REPLACE) {
            this.takeOut(ui, job, x, y + 3.0F, right);
            ry += 116.0F;
            this.blockRow(ui, x, ry, right, AiWords.t("ai.area.with", "With"), AiWords.t("ai.area.with_sub", "What goes in their place"));
        } else {
            this.blockRow(ui, x, ry, right, AiWords.t("ai.area.block", "Block"), AiWords.t("ai.area.block_sub", "What it builds with"));
            ry += ROW;
            AiAreaScreen.option(ui, x, ry, AiWords.t("ai.area.there", "Blocks already there"),
                    AiWords.t("ai.area.there_sub", "Keep fills only the gaps · Swap takes them out first"));
            String[] what = {AiWords.t("ai.area.there_keep", "Keep"), AiWords.t("ai.area.there_swap", "Swap")};
            this.swap = AiKit.seg(ui, "there", right - AiKit.segWidth(ui, what, 14.0F), ry + 4.0F, what, this.swap ? 1 : 0) == 1;
            if (mode.hollow()) {
                ry += ROW;
                AiAreaScreen.option(ui, x, ry, AiWords.t("ai.area.inside", "Clear the inside"),
                        AiWords.t("ai.area.inside_sub", "Takes out what stands between the walls"));
                this.clearInside = AiKit.toggle(ui, "inside", right - 46.0F, ry + 8.5F, this.clearInside, true);
            }
        }

        ry += ROW;
        AiAreaScreen.option(ui, x, ry, AiWords.t("ai.area.fetch", "Fetch from chests"),
                AiWords.t("ai.area.fetch_sub", "Looks in the chests Jello AI knows when your bag runs out"));
        this.chests = AiKit.toggle(ui, "fetch", right - 46.0F, ry + 8.5F, this.chests, true);
        ry += ROW;
        AiAreaScreen.option(ui, x, ry, AiWords.t("ai.area.never_break", "Never break containers"),
                AiWords.t("ai.area.containers_sub", "Chests, barrels, shulkers, beds, spawners and signs stay"));
        AiIcon.LOCK.draw(ui.canvas(), right - 46.0F - 24.0F, ry + 14.0F, 16.0F, AiLook.faint());
        AiKit.toggleLocked(ui, "containers", right - 46.0F, ry + 8.5F, true);
    }

    private void blockRow(Ui6Context ui, float x, float y, float right, String title, String sub) {
        AiAreaScreen.option(ui, x, y, title, sub);
        String block = this.block();
        String bag = AiWords.t("ai.area.in_bag_n", "{0} in your bag", AiWords.num(inBag(block)));
        String name = AiKit.itemName(block);
        float bw = ui.textWidth(AiLook.ui(), bag, 13.0F);
        float nw = Math.min(210.0F, ui.textWidth(AiLook.ui(), name, 15.0F));
        float w = 8.0F + 24.0F + 9.0F + nw + 9.0F + bw + 9.0F + 15.0F + 12.0F;
        float bx = right - w;
        float by = y + 2.0F;
        Ui6Input.State st = ui.input.widget("block", bx, by, w, 40.0F, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        Ui6Canvas c = ui.canvas();
        c.roundRect(bx, by, w, 40.0F, AiLook.rField(), st.hovered() ? Ui6Color.darken(AiLook.field(), 0.04F) : AiLook.field());
        if (st.focusVisible() || this.picker.isOpen()) {
            c.roundRect(bx - 1.0F, by - 1.0F, w + 2.0F, 42.0F, AiLook.rField() + 1.0F, 0, 2.0F, AiLook.accent(0.6F));
        }

        AiKit.item(ui, block, bx + 8.0F, by + 8.0F, 24.0F);
        AiKit.textFit(ui, AiLook.ui(), name, bx + 41.0F, by + 11.0F, 15.0F, AiLook.ink(), nw + 1.0F);
        ui.textMiddle(AiLook.ui(), bag, bx + 41.0F + nw + 9.0F, by + 20.0F, 13.0F, AiLook.muted());
        float cx = right - 12.0F - 7.5F;
        c.polyline(new float[]{cx - 4.5F, by + 18.0F, cx, by + 22.5F, cx + 4.5F, by + 18.0F}, 1.6F, 0.0F, 0.0F, AiLook.faint());
        this.pickerX = right - AiBlockPicker.W + 44.0F;
        this.pickerY = by + 48.0F + AiBlockPicker.H <= ui.height() - 16.0F ? by + 48.0F : by - 8.0F - AiBlockPicker.H;
        if (st.clicked()) {
            this.picker.open();
        }
    }

    /** Over everything else on the screen: call last. */
    void popup(Ui6Context ui) {
        String picked = this.picker.draw(ui, this.pickerX, Math.max(8.0F, this.pickerY), this.block());
        if (picked != null) {
            this.chosen = picked;
        }
    }

    /** The kinds of block in the box as chips, most first; those that don't fit come round with the last chip. */
    private void takeOut(Ui6Context ui, JobSpec.@Nullable Fill job, float x, float y, float right) {
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.area.out", "Take out"), x, y, 16.0F, AiLook.ink());
        AiKit.textFit(ui, AiLook.ui(), AiWords.t("ai.area.out_sub", "The blocks found in the box, most first. Pick one or more"), x, y + 20.0F,
                12.5F, AiLook.muted(), right - x);
        float cy = y + 46.0F;
        List<FillLook.Found> all = new ArrayList<>(job == null ? List.of() : this.found(job.corner1(), job.corner2()));
        List<String> on = job == null ? List.of() : job.replace();
        for (String id : on) { // asked for by name (Tell Jello), but not there
            if (all.stream().noneMatch(f -> f.id().equals(id))) {
                all.add(new FillLook.Found(id, 0));
            }
        }

        if (all.isEmpty()) {
            AiKit.text(ui, AiLook.light(), job == null ? AiWords.t("ai.area.no_corners", "Pick two corners first")
                    : AiWords.t("ai.area.out_none", "Nothing in the box to take out"), x, cy + 8.0F, 16.0F, AiLook.muted());
            return;
        }

        int start = this.page < all.size() ? this.page : 0;
        float cx = x;
        int i = start;
        for (; i < all.size(); i++) {
            FillLook.Found f = all.get(i);
            String name = AiKit.itemName(f.id());
            String n = AiWords.num(f.count());
            float w = 7.0F + 21.0F + 8.0F + ui.textWidth(AiLook.ui(), name, 14.0F) + 8.0F + ui.textWidth(AiLook.ui(), n, 14.0F) + 12.0F;
            boolean more = start > 0 || i < all.size() - 1;
            if (i > start && cx + w > right - (more ? 96.0F : 0.0F)) {
                break;
            }

            if (this.chip(ui, AiKit.part("out", f.id()), cx, cy, w, f.id(), name, n, on.contains(f.id()))) {
                this.taken.clear();
                this.taken.addAll(on);
                if (!this.taken.remove(f.id())) {
                    this.taken.add(f.id());
                }

                this.pickedTaken = true;
            }

            cx += w + 8.0F;
        }

        int hidden = all.size() - (i - start);
        if (hidden > 0) {
            String text = AiWords.t("ai.area.out_more", "{0} more", hidden);
            if (AiKit.button(ui, "out_more", cx, cy + (36.0F - AiKit.buttonHeight(true)) / 2.0F, AiKit.Btn.GHOST, text, null, true, true)) {
                this.page = i < all.size() ? i : 0;
            }
        }
    }

    private boolean chip(Ui6Context ui, Object id, float x, float y, float w, String block, String name, String n, boolean on) {
        Ui6Input.State st = ui.input.widget(id, x, y, w, 36.0F, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        Ui6Canvas c = ui.canvas();
        float r = AiLook.rSeg(36.0F);
        int ink = on ? AiLook.accent() : AiLook.ink();
        c.roundRect(x, y, w, 36.0F, r, on ? AiLook.accentSoft() : st.hovered() ? Ui6Color.darken(AiLook.field(), 0.04F) : AiLook.field());
        if (on || st.focusVisible()) {
            c.roundRect(x, y, w, 36.0F, r, 0, 1.5F, AiLook.accent());
        }

        AiKit.item(ui, block, x + 7.0F, y + 7.5F, 21.0F);
        float nw = ui.textWidth(AiLook.ui(), n, 14.0F);
        ui.textMiddle(AiLook.ui(), name, x + 36.0F, y + 18.0F, 14.0F, ink);
        ui.textMiddle(AiLook.ui(), n, x + w - 12.0F - nw, y + 18.0F, 14.0F, Ui6Color.withAlpha(ink, 0.6F));
        return st.clicked();
    }

    /** "140 blocks to place", "94 blocks to swap", "80 blocks to place · 12 to take out". */
    static String size(JobSpec.Fill job, FillLook look) {
        if (look.tooBig()) {
            return AiWords.t("ai.area.too_big", "too big · {0} blocks at most", AiWords.num(FillLook.MOST));
        }

        if (job.shape() == JobSpec.Fill.Shape.REPLACE) {
            return look.toPlace() == 0 ? AiWords.t("ai.area.nothing_swap", "nothing to swap") : look.toPlace() == 1
                    ? AiWords.t("ai.area.to_swap_one", "1 block to swap") : AiWords.t("ai.area.to_swap", "{0} blocks to swap", AiWords.num(look.toPlace()));
        }

        String place = !look.work() ? AiWords.t("ai.area.nothing_place", "nothing to place") : look.toPlace() == 1
                ? AiWords.t("ai.area.to_place_one", "1 block to place") : AiWords.t("ai.area.to_place", "{0} blocks to place", AiWords.num(look.toPlace()));
        return look.toBreak() == 0 ? place : place + " · " + AiWords.t("ai.area.to_take", "{0} to take out", AiWords.num(look.toBreak()));
    }

    /** Time, Needs, In your bag, In chests; being short is said in amber and stops nothing. */
    void facts(Ui6Context ui, JobSpec.@Nullable Fill job, @Nullable FillLook look, float x, float y) {
        boolean some = job != null && look != null && look.work();
        String block = this.block();
        long need = some ? look.toPlace() : 0;
        int bag = inBag(block);
        KnownStock.Held held = this.inChests(block);
        long rest = this.chests && held != null ? held.count() : 0;
        long lacks = Math.max(0, need - bag - rest);
        String stored = !this.chests ? AiWords.t("ai.area.chests_off", "Off") : held == null ? AiWords.t("ai.area.none", "none")
                : lacks > 0 ? AiWords.num(held.count()) : held.chests() == 1 ? AiWords.t("ai.area.in_chest", "{0} in {1}", AiWords.num(held.count()), held.name())
                : AiWords.t("ai.area.in_chests", "{0} in {1} chests", AiWords.num(held.count()), held.chests());
        if (lacks > 0) {
            stored += " · " + AiWords.t("ai.area.short", "{0} short", AiWords.num(lacks));
        }

        String[][] facts = {{AiWords.t("ai.area.time", "Time"), some ? AiWords.roughly(look.etaTicks()) : "—"},
                {AiWords.t("ai.area.needs", "Needs"), some ? AiWords.num(need) + " " + AiWords.lowerName(AiKit.itemName(block)) : "—"},
                {AiWords.t("ai.blocks.bag", "In your bag"), AiWords.num(bag)}, {AiWords.t("ai.area.in_chests_title", "In chests"), stored}};
        for (int i = 0; i < facts.length; i++) {
            AiKit.text(ui, AiLook.ui(), facts[i][0], x + i * 210.0F, y, 13.0F, AiLook.muted());
            AiKit.textFit(ui, AiLook.medium(), facts[i][1], x + i * 210.0F, y + 16.0F, 18.0F, i == 3 && lacks > 0 ? AiLook.warnInk() : AiLook.ink(),
                    i == 3 ? 290.0F : 200.0F);
        }
    }

    // ------------------------------------------------------------------------------------------------ the tiles

    /** The five choices; returns the one that is on after this frame. */
    static AiAreaMode tiles(Ui6Context ui, AiAreaMode on, float x, float y) {
        AiAreaMode out = on;
        Ui6Canvas c = ui.canvas();
        for (AiAreaMode mode : AiAreaMode.values()) {
            float tx = x + mode.ordinal() * 113.5F;
            boolean sel = mode == on;
            Ui6Input.State st = ui.input.widget(AiKit.part("mode", mode), tx, y, 106.0F, 82.0F, true);
            if (st.hovered() && !sel) {
                ui.cursor(CursorTypes.POINTING_HAND);
            }

            float r = AiLook.six() ? 14.0F : AiLook.rTile();
            if (sel && AiLook.six()) {
                c.shadow(tx, y, 106.0F, 82.0F, r, AiLook.accentGlow());
            }

            c.roundRect(tx, y, 106.0F, 82.0F, r, sel ? AiLook.accent() : st.hovered() ? Ui6Color.darken(AiLook.field(), 0.04F) : AiLook.field());
            if (st.focusVisible()) {
                c.roundRect(tx - 3.0F, y - 3.0F, 112.0F, 88.0F, r + 3.0F, 0, 2.0F, AiLook.accent(0.5F));
            }

            icon(c, mode, tx + 31.0F, y + 9.0F, sel ? 0xFFFFFFFF : AiLook.muted());
            ui.textMiddle(AiLook.ui(), mode.title(), tx + 53.0F, y + 65.0F, 14.0F, sel ? 0xFFFFFFFF : AiLook.ink(), Ui6Canvas.Align.CENTER);
            if (st.clicked()) {
                out = mode;
            }
        }

        return out;
    }

    /** The box from above at an angle: which of its blocks the choice touches. */
    private static void icon(Ui6Canvas c, AiAreaMode mode, float x, float y, int ink) {
        float[] fills = switch (mode) {
            case CLEAR -> new float[]{0.0F, 0.0F, 0.0F};
            case FILL -> new float[]{0.75F, 0.5F, 0.3F};
            case WALLS -> new float[]{0.0F, 0.5F, 0.3F};
            case SHELL -> new float[]{0.3F, 0.5F, 0.3F};
            case REPLACE -> new float[]{0.0F, 0.5F, 0.0F};
        };
        float s = 2.4F;
        face(c, x, y, new float[]{0, 2, 0, s, 2, 0, s, 2, s, 0, 2, s}, ink, fills[0], mode);
        face(c, x, y, new float[]{0, 2, s, s, 2, s, s, 0, s, 0, 0, s}, ink, fills[1], mode);
        face(c, x, y, new float[]{s, 2, 0, s, 2, s, s, 0, s, s, 0, 0}, ink, fills[2], mode);
        if (mode == AiAreaMode.WALLS) {
            face(c, x, y, new float[]{0.5F, 2, 0.5F, 1.9F, 2, 0.5F, 1.9F, 2, 1.9F, 0.5F, 2, 1.9F}, ink, 0.0F, mode);
        }
    }

    private static void face(Ui6Canvas c, float x, float y, float[] v, int ink, float fill, AiAreaMode mode) {
        float[] p = new float[10];
        for (int i = 0; i < 5; i++) {
            int k = i % 4 * 3;
            p[i * 2] = x + 22.0F + (v[k] - v[k + 2]) * 6.2F;
            p[i * 2 + 1] = y + 25.0F + (v[k] + v[k + 2]) * 3.3F - v[k + 1] * 6.6F;
        }

        if (fill > 0.0F) {
            int color = Ui6Color.withAlpha(ink, fill);
            c.triangle(p[0], p[1], p[2], p[3], p[4], p[5], 0.0F, color);
            c.triangle(p[0], p[1], p[4], p[5], p[6], p[7], 0.0F, color);
        }

        c.polyline(p, 1.5F, mode == AiAreaMode.CLEAR ? 3.0F : 0.0F, mode == AiAreaMode.CLEAR ? 2.4F : 0.0F, ink);
    }

    static boolean ready(JobSpec.@Nullable Fill job, @Nullable FillLook look) {
        return job != null && look != null && look.work()
                && (job.shape() != JobSpec.Fill.Shape.REPLACE || !job.replace().isEmpty());
    }
}
