package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiActions;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiIcon;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiKit.Btn;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiWords;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.SchematicHelper;
import com.mentalfrostbyte.jello.schematic.SwapFinder;
import com.mentalfrostbyte.jello.ui6.Ui6Color;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.input.Ui6Input;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Scroll;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/** The Swap blocks tab (board R4): the whole build in another wood, or one of its blocks for another. */
final class AiSchematicSwap {
    /** The woods with a place of their own; the others are behind the "…". */
    private static final List<String> FIRST = List.of("oak", "spruce", "birch", "dark_oak");
    private static final float ROW = 64.0F;
    private static final float TOP = 134.0F;
    /** Rows that fit above the note and the buttons. */
    private static final int FIT = 7;

    private final AiBlockPicker picker = new AiBlockPicker();
    private @Nullable PlacementView of;
    private List<SchematicHelper.Part> parts = List.of();
    private @Nullable String wood;
    private boolean wooden;
    /** The row the open picker is for. */
    private @Nullable Block picking;
    private float pickerX;
    private float pickerY;
    private boolean woods;
    private float woodsX;
    private float woodsY;

    void draw(Ui6Context ui, PlacementView view, float x, float y) {
        if (this.of != view) {
            this.of = view;
            this.parts = SchematicHelper.get().parts();
            this.wood = SchematicHelper.wood(view);
            this.wooden = SchematicHelper.wooden(view);
        }

        float left = x + AiSchematicsScreen.LEFT;
        this.whole(ui, left, y + 82.0F);

        float top = y + TOP;
        float h = Math.min(FIT, this.parts.size()) * ROW;
        Ui6Scroll scroll = Ui6Scroll.of(ui, "schem-swaps");
        float at = top - scroll.begin(ui, "schem-swaps", x + 296.0F, top, 604.0F, h, this.parts.size() * ROW);
        for (SchematicHelper.Part part : this.parts) {
            if (at + 58.0F > top && at < top + h) {
                this.row(ui, part, x + 300.0F, at);
            }

            at += ROW;
        }

        scroll.end(ui);
        AiKit.text(ui, AiLook.ui(), AiWords.t("ai.schem.swap_note", "Swaps only change this build. The file stays as it is."), left, top + h + 16.0F,
                13.5F, AiLook.muted());
        if (AiKit.button(ui, "schem-clear", left, y + AiSchematicsScreen.H - 72.0F, Btn.SEC, AiWords.t("ai.schem.swap_clear", "Clear swaps"), null, false,
                !view.placement().swaps().isEmpty())) {
            SchematicHelper.get().clearSwaps();
        }
    }

    private void whole(Ui6Context ui, float x, float y) {
        float cy = y + 18.0F;
        if (!this.wooden) {
            ui.textMiddle(AiLook.ui(), AiWords.t("ai.schem.swap_no_wood", "No wood in this one: swap its blocks one by one"), x, cy, 15.0F, AiLook.muted());
            return;
        }

        float at = x + ui.textMiddle(AiLook.ui(), AiWords.t("ai.schem.whole_wood", "Whole wood:"), x, cy, 15.0F, AiLook.muted()) + 10.0F;
        String[] names = new String[FIRST.size() + 1];
        for (int i = 0; i < FIRST.size(); i++) {
            names[i] = wood(FIRST.get(i));
        }

        boolean other = this.wood != null && !FIRST.contains(this.wood);
        names[FIRST.size()] = other ? wood(this.wood) + " …" : "…";
        int on = other ? FIRST.size() : this.wood == null ? -1 : FIRST.indexOf(this.wood);
        int picked = AiKit.seg(ui, "schem-wood", at, y, names, on);
        float w = AiKit.segWidth(ui, names, 14.0F);
        // Its own click, because a segment that is on doesn't answer one.
        Ui6Input.State more = ui.input.widget("schem-wood-more", at + w - 31.0F - ui.textWidth(AiLook.ui(), names[FIRST.size()], 14.0F), y + 3.0F,
                28.0F + ui.textWidth(AiLook.ui(), names[FIRST.size()], 14.0F), 30.0F, false);
        this.woodsX = at + w - 200.0F;
        this.woodsY = y + 44.0F;
        if (more.clicked()) {
            this.woods = true;
        } else if (picked != on && picked < FIRST.size()) {
            this.make(FIRST.get(picked));
        } else if (picked != on) {
            this.woods = true;
        }

        ui.textMiddle(AiLook.ui(), AiWords.t("ai.schem.one_by_one", "or one by one"), at + w + 10.0F, cy, 15.0F, AiLook.muted());
    }

    private void make(String wood) {
        SchematicHelper.Result result = SchematicHelper.get().wholeWood(wood);
        if (!result.text().isEmpty()) {
            AiActions.toast(result.ok() ? wood(wood) : AiWords.t("ai.schem.cant_swap", "Can't swap that"), result.text());
        }
    }

    private void row(Ui6Context ui, SchematicHelper.Part part, float x, float y) {
        String own = id(part.own());
        boolean swapped = part.swapped();
        Ui6Canvas c = ui.canvas();
        if (swapped) {
            c.roundRect(x, y, 590.0F, 58.0F, AiLook.rRow(), AiLook.selected());
        }

        AiKit.item(ui, own, x + 12.0F, y + 16.0F, 26.0F);
        AiKit.textFit(ui, AiLook.ui(), AiKit.itemName(own), x + 48.0F, y + 19.0F, 16.0F, AiLook.ink(), 170.0F);
        AiIcon.CHEVRON.draw(c, x + 232.0F, y + 20.0F, 18.0F, AiLook.faint());

        float bx = x + 260.0F;
        float by = y + 8.0F;
        Ui6Input.State st = ui.input.widget(AiKit.part("schem-swap", own), bx, by, 206.0F, 42.0F, true);
        if (st.hovered()) {
            ui.cursor(CursorTypes.POINTING_HAND);
        }

        c.roundRect(bx, by, 206.0F, 42.0F, 10.0F, st.hovered() ? Ui6Color.darken(AiLook.field(), 0.04F) : AiLook.field());
        if (st.focusVisible() || this.picker.isOpen() && this.picking == part.own()) {
            c.roundRect(bx - 1.0F, by - 1.0F, 208.0F, 44.0F, 11.0F, 0, 2.0F, AiLook.accent(0.6F));
        }

        String now = id(part.now());
        if (swapped) {
            AiKit.item(ui, now, bx + 10.0F, by + 9.0F, 24.0F);
        } else {
            c.push();
            c.opacity(0.5F);
            AiKit.item(ui, now, bx + 10.0F, by + 9.0F, 24.0F);
            c.pop();
        }

        AiKit.textFit(ui, AiLook.ui(), swapped ? AiKit.itemName(now) : AiWords.t("ai.schem.keep", "Keep it"), bx + 43.0F, by + 12.0F, 15.0F,
                swapped ? AiLook.ink() : AiLook.muted(), 130.0F);
        float cx = bx + 206.0F - 17.0F;
        c.polyline(new float[]{cx - 4.5F, by + 19.0F, cx, by + 23.5F, cx + 4.5F, by + 19.0F}, 1.6F, 0.0F, 0.0F, AiLook.faint());
        if (st.clicked()) {
            this.picking = part.own();
            this.picker.openFor(part.own());
            this.pickerX = bx;
            this.pickerY = by + 50.0F + AiBlockPicker.H <= ui.height() - 16.0F ? by + 50.0F : by - 8.0F - AiBlockPicker.H;
        }

        float right = x + 578.0F;
        ui.textMiddle(AiLook.ui(), AiWords.num(part.count()), right, y + 21.0F, 13.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
        ui.textMiddle(AiLook.ui(), part.turns() ? AiWords.t("ai.schem.keeps_way", "keeps direction") : part.count() == 1 ? AiWords.t("ai.schem.unit_one", "block")
                : AiWords.t("ai.schem.unit", "blocks"), right, y + 38.0F, 13.0F, AiLook.muted(), Ui6Canvas.Align.RIGHT);
    }

    /** The open list or picker, over everything else on the screen: call last. */
    void popup(Ui6Context ui, PlacementView view) {
        if (this.woods) {
            List<String> all = SwapFinder.woods().stream().filter(w -> !FIRST.contains(w)).toList();
            int picked = AiKit.menu(ui, "schem-woods", this.woodsX, this.woodsY, 200.0F, all.stream().map(AiSchematicSwap::wood).toArray(String[]::new), null,
                    this.wood == null ? -1 : all.indexOf(this.wood));
            if (picked != AiKit.MENU_OPEN) {
                this.woods = false;
                if (picked >= 0) {
                    this.make(all.get(picked));
                }
            }
        }

        Block own = this.picking;
        if (own == null) {
            return;
        }

        String picked = this.picker.draw(ui, this.pickerX, Math.max(8.0F, this.pickerY), id(view.placement().swaps().blocks().getOrDefault(own, own)));
        if (picked != null) {
            Identifier id = Identifier.tryParse(picked);
            Block to = picked.equals(id(own)) || id == null ? own : BuiltInRegistries.BLOCK.getValue(id);
            SchematicHelper.Result result = SchematicHelper.get().swapOwn(own, to);
            if (!result.ok()) {
                AiActions.toast(AiWords.t("ai.schem.cant_swap", "Can't swap that"), result.text());
            }
        }

        if (!this.picker.isOpen()) {
            this.picking = null;
        }
    }

    private static String id(Block block) {
        return BuiltInRegistries.ITEM.getKey(block.asItem()).toString();
    }

    /** "Dark oak". */
    static String wood(String wood) {
        return switch (wood) {
            case "oak" -> AiWords.t("ai.schem.wood.oak", "Oak");
            case "spruce" -> AiWords.t("ai.schem.wood.spruce", "Spruce");
            case "birch" -> AiWords.t("ai.schem.wood.birch", "Birch");
            case "jungle" -> AiWords.t("ai.schem.wood.jungle", "Jungle");
            case "acacia" -> AiWords.t("ai.schem.wood.acacia", "Acacia");
            case "cherry" -> AiWords.t("ai.schem.wood.cherry", "Cherry");
            case "dark_oak" -> AiWords.t("ai.schem.wood.dark_oak", "Dark oak");
            case "pale_oak" -> AiWords.t("ai.schem.wood.pale_oak", "Pale oak");
            case "mangrove" -> AiWords.t("ai.schem.wood.mangrove", "Mangrove");
            case "poplar" -> AiWords.t("ai.schem.wood.poplar", "Poplar");
            case "bamboo" -> AiWords.t("ai.schem.wood.bamboo", "Bamboo");
            case "crimson" -> AiWords.t("ai.schem.wood.crimson", "Crimson");
            case "warped" -> AiWords.t("ai.schem.wood.warped", "Warped");
            default -> wood.substring(0, 1).toUpperCase(Locale.ROOT) + wood.substring(1).replace('_', ' ');
        };
    }
}
