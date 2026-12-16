package com.mentalfrostbyte.jello.gui.impl.jello.baritone.common;

import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import org.newdawn.slick.TrueTypeFont;

import java.util.List;
import java.util.function.IntConsumer;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * A row of text toggles (dimension filter, Goto precision, Mine tags). Each chip is TextButton's look:
 * Light text, and a 2 px underline that grows from the centre with the cubic TextButton easing; the selected
 * chip keeps its underline and 80 % text, the others sit at 40 %.
 */
public class FilterChips extends Element {
    private static final int GAP = 14;
    private final TrueTypeFont chipFont;
    private final IntConsumer onSelect;
    private int selected;

    public FilterChips(CustomGuiScreen parent, String name, int x, int y, List<String> labels, int selected, TrueTypeFont font, IntConsumer onSelect) {
        super(parent, name, x, y, 10, font.getHeight("Ag") + 8, false);
        this.chipFont = font;
        this.onSelect = onSelect;
        this.selected = selected;
        int offset = 0;
        for (int i = 0; i < labels.size(); i++) {
            String label = labels.get(i);
            int width = GuiUx.width(font, label);
            int index = i;
            Chip chip = new Chip(this, "chip" + i, offset, 0, width, this.heightA, label, index);
            chip.onClick((screen, button) -> this.select(index));
            this.addToList(chip);
            offset += width + GAP;
        }

        this.setWidthA(Math.max(10, offset - GAP));
    }

    public int selected() {
        return this.selected;
    }

    public void select(int index) {
        if (index != this.selected) {
            this.selected = index;
            this.onSelect.accept(index);
        }
    }

    private class Chip extends Element {
        private final int index;
        private final Animation line;

        Chip(CustomGuiScreen parent, String name, int x, int y, int width, int height, String label, int index) {
            super(parent, name, x, y, width, height, false);
            this.setText(label);
            this.index = index;
            int duration = (int) (210.0 * Math.sqrt((float) width / 242.0F));
            this.line = new Animation(duration, duration);
            this.line.changeDirection(Animation.Direction.BACKWARDS);
        }

        @Override
        public void updatePanelDimensions(int newHeight, int newWidth) {
            super.updatePanelDimensions(newHeight, newWidth);
            boolean on = this.method13298() || this.index == FilterChips.this.selected;
            this.line.changeDirection(on ? Animation.Direction.FORWARDS : Animation.Direction.BACKWARDS);
        }

        @Override
        public void draw(float partialTicks) {
            boolean active = this.index == FilterChips.this.selected;
            int color = RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), (active ? 0.8F : 0.4F) * partialTicks);
            GuiUx.text(FilterChips.this.chipFont, (float) this.xA, (float) this.yA, this.getText(), color);
            float grow = (float) Math.pow(this.line.calcPercent(), 3.0);
            float mid = (float) this.xA + (float) this.widthA / 2.0F;
            float half = (float) this.widthA / 2.0F * grow;
            float lineY = (float) (this.yA + this.heightA - 3);
            if (half >= 0.5F) { // a thinner line never reached a pixel centre; UI 6 would still tint it
                GuiUx.rect(mid - half, lineY, mid + half, lineY + 2.0F,
                        RenderUtil2.applyAlpha(active ? JelloDraw.BLUE : ClientColors.DEEP_TEAL.getColor(), (active ? 1.0F : 0.4F) * partialTicks));
            }
        }
    }

    /** Convenience for the common font. */
    public static FilterChips small(CustomGuiScreen parent, String name, int x, int y, List<String> labels, int selected, IntConsumer onSelect) {
        return new FilterChips(parent, name, x, y, labels, selected, ResourceRegistry.JelloLightFont14, onSelect);
    }
}
