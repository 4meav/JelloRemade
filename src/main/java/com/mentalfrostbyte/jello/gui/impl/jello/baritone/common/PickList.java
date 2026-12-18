package com.mentalfrostbyte.jello.gui.impl.jello.baritone.common;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.buttons.ScrollableContentPanel;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * Single-choice scrolling list (Goto's Waypoint and Player tabs). Rows are 46 px: 24 px item icon, Light 18
 * title, Light 14 detail; selection is the WaypointList look (blue 3 px bar, 3 % tint). Like F4's Picker it
 * rebuilds its ScrollableContentPanel when the entries change, and only then.
 */
public class PickList extends Element {
    public static final int ROW = 46;

    public record Entry(String key, ItemStack icon, String title, String detail, boolean enabled) {
    }

    private ScrollableContentPanel scroll;
    private List<Entry> entries = List.of();
    private @Nullable String selected;
    public Consumer<Entry> onPick = entry -> {
    };
    public String emptyText = JelloText.t("pathing.screen.common.nothingHere", "Nothing here");

    public PickList(CustomGuiScreen parent, String name, int x, int y, int width, int height) {
        super(parent, name, x, y, width, height, false);
        this.rebuild();
    }

    /**
     * Cheap to call every frame: same keys in the same order only refreshes the rows' text (distances change as
     * the player moves); anything else rebuilds. ItemStack has no value equality, so keys decide.
     */
    public void setEntries(List<Entry> entries) {
        boolean sameKeys = entries.size() == this.entries.size();
        for (int i = 0; sameKeys && i < entries.size(); i++) {
            sameKeys = entries.get(i).key().equals(this.entries.get(i).key());
        }
        this.entries = List.copyOf(entries);
        if (!sameKeys) {
            this.runThisOnDimensionUpdate(this::rebuild);
        } else if (this.scroll != null) {
            for (CustomGuiScreen child : this.scroll.getButton().getChildren()) {
                if (child instanceof Row row && row.index < this.entries.size()) {
                    row.entry = this.entries.get(row.index);
                }
            }
        }
    }

    public @Nullable Entry selected() {
        for (Entry entry : this.entries) {
            if (entry.key().equals(this.selected)) {
                return entry;
            }
        }
        return null;
    }

    public void select(@Nullable String key) {
        this.selected = key;
    }

    private void rebuild() {
        int offset = this.scroll != null ? this.scroll.method13513() : 0;
        if (this.scroll != null) {
            this.removeChildren(this.scroll);
        }

        this.addToList(this.scroll = new ScrollableContentPanel(this, "scroll", 0, 0, this.widthA, this.heightA));
        this.scroll.method13515(true);
        for (int i = 0; i < this.entries.size(); i++) {
            this.scroll.addToList(new Row(this.scroll.getButton(), "row" + i, 0, i * ROW, this.widthA - 12, ROW, i));
        }
        this.scroll.method13512(offset);
    }

    @Override
    public void draw(float partialTicks) {
        GL11.glPushMatrix();
        super.draw(partialTicks);
        GL11.glPopMatrix();
        if (this.entries.isEmpty()) {
            GuiUx.text(
                    ResourceRegistry.JelloLightFont14,
                    (float) (this.xA + this.widthA / 2),
                    (float) (this.yA + 40),
                    this.emptyText,
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.4F * partialTicks),
                    FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2,
                    FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
            );
        }
    }

    private class Row extends Element {
        private final int index;
        private Entry entry;
        private final Animation hover = new Animation(114, 114);

        Row(CustomGuiScreen parent, String name, int x, int y, int width, int height, int index) {
            super(parent, name, x, y, width, height, ColorHelper.field27961, "", ResourceRegistry.JelloLightFont18, false);
            this.index = index;
            this.entry = PickList.this.entries.get(index);
            this.hover.changeDirection(Animation.Direction.BACKWARDS);
            this.onClick((screen, button) -> {
                if (this.entry.enabled()) {
                    PickList.this.selected = this.entry.key();
                    PickList.this.onPick.accept(this.entry);
                }
            });
        }

        @Override
        public void updatePanelDimensions(int newHeight, int newWidth) {
            super.updatePanelDimensions(newHeight, newWidth);
            this.hover.changeDirection(this.method13298() && this.entry.enabled() ? Animation.Direction.FORWARDS : Animation.Direction.BACKWARDS);
        }

        @Override
        public void draw(float partialTicks) {
            boolean active = this.entry.key().equals(PickList.this.selected);
            float tint = Math.max(this.hover.calcPercent(), active ? 1.0F : 0.0F);
            GuiUx.box(
                    (float) this.xA, (float) this.yA, (float) this.widthA, (float) this.heightA,
                    RenderUtil2.applyAlpha(RenderUtil2.shiftTowardsBlack(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.03F), tint * partialTicks)
            );
            if (active) {
                GuiUx.box((float) this.xA, (float) this.yA, 3.0F, (float) this.heightA, RenderUtil2.applyAlpha(JelloDraw.BLUE, partialTicks));
            }

            float alpha = (this.entry.enabled() ? 1.0F : 0.4F) * partialTicks;
            JelloDraw.item(this.entry.icon(), this.xA + 16, this.yA + (this.heightA - 24) / 2, 24);
            GuiUx.text(
                    ResourceRegistry.JelloLightFont18,
                    (float) (this.xA + 54),
                    (float) (this.yA + this.heightA / 2 - 9),
                    JelloDraw.fit(ResourceRegistry.JelloLightFont18, this.entry.title(), this.widthA - 70),
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.8F * alpha),
                    FontSizeAdjust.field14488,
                    FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
            );
            GuiUx.text(
                    ResourceRegistry.JelloLightFont14,
                    (float) (this.xA + 54),
                    (float) (this.yA + this.heightA / 2 + 10),
                    JelloDraw.fit(ResourceRegistry.JelloLightFont14, this.entry.detail(), this.widthA - 70),
                    RenderUtil2.applyAlpha(JelloDraw.TEXT, 0.5F * alpha),
                    FontSizeAdjust.field14488,
                    FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
            );
        }
    }
}
