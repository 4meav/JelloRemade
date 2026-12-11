package com.mentalfrostbyte.jello.gui.impl.jello.baritone.common;

import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Vertical tab list for a card's left column (Goto tabs, Settings groups). Rows are 44 px; the hover tint is
 * the old waypoint row's (LIGHT_GREYISH_BLUE shifted 3 % to black); the selected row gets a 3 px accent bar
 * that slides between rows with the 300 ms quadratic easing the Jello lists use.
 */
public class NavList extends Element {
    public static final int ROW = 44;
    private final int row;
    private final List<Row> rows = new ArrayList<>();
    private final IntConsumer onSelect;
    private int selected;
    private float barY = -1.0F;

    public NavList(CustomGuiScreen parent, String name, int x, int y, int width, List<String> labels, int selected, IntConsumer onSelect) {
        this(parent, name, x, y, width, ROW, labels, selected, onSelect);
    }

    /** With a row height other than {@link #ROW}, for sidebars that must fit a short card. */
    public NavList(CustomGuiScreen parent, String name, int x, int y, int width, int rowHeight, List<String> labels, int selected, IntConsumer onSelect) {
        super(parent, name, x, y, width, labels.size() * rowHeight, false);
        this.row = rowHeight;
        this.onSelect = onSelect;
        this.selected = selected;
        for (int i = 0; i < labels.size(); i++) {
            Row row = new Row(this, "tab" + i, 0, i * rowHeight, width, rowHeight, labels.get(i), i);
            this.rows.add(row);
            this.addToList(row);
        }
    }

    public int selected() {
        return this.selected;
    }

    public void select(int index) {
        if (index >= 0 && index < this.rows.size() && index != this.selected) {
            this.selected = index;
            this.onSelect.accept(index);
        }
    }

    /** Small right-aligned counter on a row ("12"), or null. */
    public void setBadge(int index, String badge) {
        if (index >= 0 && index < this.rows.size()) {
            this.rows.get(index).badge = badge;
        }
    }

    /** Greys a row out and makes it unclickable (Block tab without Baritone). */
    public void setEnabled(int index, boolean enabled) {
        if (index >= 0 && index < this.rows.size()) {
            this.rows.get(index).enabled = enabled;
        }
    }

    @Override
    public void draw(float partialTicks) {
        float target = (float) (this.yA + this.selected * this.row);
        this.barY = this.barY < 0.0F ? target : this.barY + (target - this.barY) * 0.3F;
        // drawChildren leaves the frame translated to this list, so the bar goes on after a pop.
        GL11.glPushMatrix();
        super.draw(partialTicks);
        GL11.glPopMatrix();
        float bar = Math.max(12.0F, this.row * 0.55F);
        RenderUtil.drawRoundedRect2((float) this.xA, this.barY + (this.row - bar) / 2.0F, 3.0F, bar, RenderUtil2.applyAlpha(JelloDraw.BLUE, partialTicks));
    }

    private class Row extends Element {
        private final int index;
        private final Animation hover = new Animation(114, 114);
        private String badge;
        private boolean enabled = true;

        Row(CustomGuiScreen parent, String name, int x, int y, int width, int height, String label, int index) {
            super(parent, name, x, y, width, height, ColorHelper.field27961, label, ResourceRegistry.JelloLightFont20, false);
            this.index = index;
            this.hover.changeDirection(Animation.Direction.BACKWARDS);
            this.onClick((screen, button) -> {
                if (this.enabled) {
                    NavList.this.select(this.index);
                }
            });
        }

        @Override
        public void updatePanelDimensions(int newHeight, int newWidth) {
            super.updatePanelDimensions(newHeight, newWidth);
            this.hover.changeDirection(this.method13298() && this.enabled ? Animation.Direction.FORWARDS : Animation.Direction.BACKWARDS);
        }

        @Override
        public void draw(float partialTicks) {
            boolean active = this.index == NavList.this.selected;
            float tint = Math.max(this.hover.calcPercent(), active ? 1.0F : 0.0F);
            RenderUtil.drawRoundedRect2(
                    (float) this.xA,
                    (float) this.yA,
                    (float) this.widthA,
                    (float) this.heightA,
                    RenderUtil2.applyAlpha(RenderUtil2.shiftTowardsBlack(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.03F), tint * partialTicks)
            );
            float alpha = !this.enabled ? 0.25F : (active ? 0.8F : 0.55F);
            int badgeW = this.badge != null ? ResourceRegistry.JelloLightFont14.getWidth(this.badge) + 12 : 0;
            RenderUtil.drawString(
                    this.getFont(),
                    (float) (this.xA + 30),
                    (float) (this.yA + this.heightA / 2),
                    JelloDraw.fit(this.getFont(), this.getText(), this.widthA - 30 - 16 - badgeW),
                    RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), alpha * partialTicks),
                    FontSizeAdjust.field14488,
                    FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
            );
            if (this.badge != null) {
                RenderUtil.drawString(
                        ResourceRegistry.JelloLightFont14,
                        (float) (this.xA + this.widthA - 24 - ResourceRegistry.JelloLightFont14.getWidth(this.badge)),
                        (float) (this.yA + this.heightA / 2),
                        this.badge,
                        RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.4F * partialTicks),
                        FontSizeAdjust.field14488,
                        FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2
                );
            }
        }
    }
}
