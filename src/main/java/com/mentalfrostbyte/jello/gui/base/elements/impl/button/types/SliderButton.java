package com.mentalfrostbyte.jello.gui.base.elements.impl.button.types;

import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Slider;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

public class SliderButton extends Button {
    private final Slider field20600;
    private final Animation field20601 = new Animation(125, 125);

    public SliderButton(Slider var1, int var2) {
        super(var1, "sliderButton", 0, 0, var2, var2, new ColorHelper(ClientColors.LIGHT_GREYISH_BLUE.getColor()));
        this.field20601.changeDirection(Animation.Direction.BACKWARDS);
        this.method13215(true);
        this.field20886 = true;
        this.field20600 = var1;
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        if (!this.method13212() && !this.method13298() && !this.method13216()) {
            this.field20601.changeDirection(Animation.Direction.BACKWARDS);
        } else {
            this.field20601.changeDirection(Animation.Direction.FORWARDS);
        }

        this.field20600.method13139(valueAfterFrame(this.field20600.method13138(), this.getXA(), this.parent.getWidthA(), this.getWidthA(), this.method13216()));
    }

    /**
     * The slider's value after a frame: where the knob is while the user drags it (pressing the knob or the track starts
     * a drag; releasing ends it), otherwise unchanged. Layout and resizing never write: reading the whole-pixel knob back
     * every frame rounded the value and fired the slider's handler, so just opening a module's settings changed them
     * (KillAura Range 4.0 became 4.02).
     */
    public static float valueAfterFrame(float value, int knobX, int width, int knobWidth, boolean dragging) {
        return dragging ? Slider.knobPercent(knobX, width, knobWidth) : value;
    }

    @Override
    public void draw(float partialTicks) {
        int var5 = 5;
        float var6 = (float) this.getWidthA();
        float cx = (float) (this.getXA() + this.getWidthA() / 2);
        float cy = (float) (this.getYA() + this.getWidthA() / 2);
        if (GuiUx.six()) {
            GuiUx.shadow(cx - var6 / 2.0F, cy - var6 / 2.0F, var6, var6, var6 / 2.0F, "knob", partialTicks);
        } else {
            GuiUx.shadow(
                    (float) (this.getXA() + var5),
                    (float) (this.getYA() + var5),
                    (float) (this.getWidthA() - var5 * 2),
                    (float) (this.getHeightA() - var5 * 2),
                    10.0F,
                    partialTicks * 0.8F
            );
        }
        GuiUx.circle(cx, cy, var6, RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), partialTicks));

        super.drawChildren(partialTicks);
    }
}
