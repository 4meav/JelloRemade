package com.mentalfrostbyte.jello.gui.impl.jello.baritone.common;

import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;

/** A pill of choices with the picked one raised, the Jello 6 look (board P6); a choice that isn't there is grey. */
public class Segments extends Element {
    private static final int PAD = 14;
    private static final float SIZE = 14.0F;
    private final IntConsumer onSelect;
    private final IntPredicate enabled;
    private int selected;

    public Segments(CustomGuiScreen parent, String name, int x, int y, int height, List<String> labels, int selected,
                    IntPredicate enabled, IntConsumer onSelect) {
        super(parent, name, x, y, 10, height, false);
        this.selected = selected;
        this.enabled = enabled;
        this.onSelect = onSelect;
        int at = 3;
        for (int i = 0; i < labels.size(); i++) {
            int index = i;
            int width = Math.round(GuiUx.width(ResourceRegistry.JelloMediumFont20, labels.get(i)) * SIZE / 20.0F) + PAD * 2;
            Segment segment = new Segment(this, "segment" + i, at, width, height, labels.get(i), i);
            segment.onClick((screen, button) -> this.select(index));
            this.addToList(segment);
            at += width;
        }

        this.setWidthA(at + 3);
    }

    private void select(int index) {
        if (index != this.selected && this.enabled.test(index)) {
            this.selected = index;
            this.onSelect.accept(index);
        }
    }

    @Override
    public void draw(float partialTicks) {
        GuiUx.round(this.xA, this.yA, this.widthA, this.heightA, this.heightA / 2.0F,
                GuiUx.alpha(GuiUx.palette().field(), partialTicks));
        super.draw(partialTicks);
    }

    private class Segment extends Element {
        private final int index;

        Segment(CustomGuiScreen parent, String name, int x, int width, int height, String label, int index) {
            super(parent, name, x, 0, width, height, false);
            this.setText(label);
            this.index = index;
        }

        @Override
        public void draw(float partialTicks) {
            Ui6Palette p = GuiUx.palette();
            boolean on = this.index == Segments.this.selected;
            boolean there = Segments.this.enabled.test(this.index);
            if (on) {
                float r = this.heightA / 2.0F - 3.0F;
                GuiUx.shadow(this.xA, this.yA + 3.0F, this.widthA, this.heightA - 6.0F, r, "card", partialTicks);
                GuiUx.round(this.xA, this.yA + 3.0F, this.widthA, this.heightA - 6.0F, r, GuiUx.alpha(p.raised(), partialTicks));
            }

            int ink = on || there && this.method13298() ? p.ink() : p.muted();
            float alpha = (there ? 1.0F : 0.45F) * partialTicks;
            GuiUx.draw(c -> {
                float w = c.textWidth(Ui6Context.medium(), this.getText(), SIZE);
                c.text(Ui6Context.medium(), this.getText(), this.xA + (this.widthA - w) / 2.0F,
                        this.yA + (this.heightA - c.lineHeight(Ui6Context.medium(), SIZE)) / 2.0F, SIZE, GuiUx.alpha(ink, alpha));
            });
        }
    }
}
