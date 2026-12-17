package com.mentalfrostbyte.jello.gui.base.elements.impl;

import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;

/** The pill button of a {@code ButtonSetting}: click it to run its action. */
public class ButtonField extends Element {
    private final String label;

    public ButtonField(CustomGuiScreen parent, String name, int x, int y, int width, int height, String label) {
        super(parent, name, x, y, width, height, false);
        this.label = label;
    }

    @Override
    public void onClick3(int mouseX, int mouseY, int mouseButton) {
        this.callUIHandlers();
    }

    @Override
    public void draw(float partialTicks) {
        boolean hovered = this.method13212();
        boolean six = GuiUx.six();
        int fill = six
                ? GuiUx.alpha(GuiUx.accent(), (hovered ? 0.22F : 0.12F) * partialTicks)
                : RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), (hovered ? 0.14F : 0.08F) * partialTicks);
        GuiUx.round((float) this.xA, (float) this.yA, (float) this.widthA, (float) this.heightA,
                six ? this.heightA / 2.0F : 6.0F, fill);
        int color = six
                ? GuiUx.alpha(GuiUx.accent(), partialTicks)
                : RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.75F * partialTicks);
        GuiUx.text(ResourceRegistry.JelloLightFont14, (float) (this.xA + this.widthA / 2), (float) (this.yA + this.heightA / 2),
                this.label, color, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
        super.draw(partialTicks);
    }
}
