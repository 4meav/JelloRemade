package com.mentalfrostbyte.jello.gui.base.elements.impl;

import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;

public class Checkbox extends Element {
    public boolean field21369;
    public Animation field21370 = new Animation(70, 90);

    public Checkbox(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6) {
        super(var1, var2, var3, var4, var5, var6, false);
    }

    public boolean method13703() {
        return this.field21369;
    }

    public void method13704(boolean var1) {
        this.method13705(var1, true);
    }

    public void method13705(boolean var1, boolean var2) {
        if (var1 != this.method13703()) {
            this.field21369 = var1;
            this.field21370.changeDirection(!this.field21369 ? Animation.Direction.FORWARDS : Animation.Direction.BACKWARDS);
            if (var2) {
                this.callUIHandlers();
            }
        }
    }

    @Override
    public void draw(float partialTicks) {
        float var4 = !this.method13212() ? 0.43F : 0.6F;
        float off = this.field21370.calcPercent();
        float var5 = (1.0F - off) * partialTicks;
        boolean six = GuiUx.six();
        if (six) {
            this.drawEmptyRing((this.method13212() ? 1.0F : 0.9F) * off * partialTicks);
        } else {
            GuiUx.round(
                    (float) this.xA,
                    (float) this.yA,
                    (float) this.widthA,
                    (float) this.heightA,
                    10.0F,
                    RenderUtil2.applyAlpha(-4144960, var4 * off * partialTicks)
            );
        }
        GuiUx.round(
                (float) this.xA,
                (float) this.yA,
                (float) this.widthA,
                (float) this.heightA,
                six ? this.widthA / 2.0F : 10.0F,
                RenderUtil2.applyAlpha(RenderUtil2.shiftTowardsOther(six ? GuiUx.accent() : -14047489,
                        ClientColors.DEEP_TEAL.getColor(), !this.method13212() ? 1.0F : 0.9F), var5)
        );
        GL11.glPushMatrix();
        GL11.glTranslatef((float) (this.getXA() + this.getWidthA() / 2), (float) (this.getYA() + this.getHeightA() / 2), 0.0F);
        GL11.glScalef(1.5F - 0.5F * var5, 1.5F - 0.5F * var5, 0.0F);
        GL11.glTranslatef((float) (-this.getXA() - this.getWidthA() / 2), (float) (-this.getYA() - this.getHeightA() / 2), 0.0F);
        GuiUx.image(
                (float) this.xA,
                (float) this.yA,
                (float) this.widthA,
                (float) this.heightA,
                Resources.checkPNG,
                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), var5)
        );
        GL11.glPopMatrix();
        super.draw(partialTicks);
    }

    /**
     * Jello 6's unchecked box: the engine checkbox's border, in the palette's faint grey and in proportion to the box.
     * A pale filled track was all but invisible on the white cards.
     */
    private void drawEmptyRing(float alpha) {
        if (alpha <= 0.0F) {
            return;
        }
        float border = Ui6Tokens.size("fieldBorder") * this.heightA / Ui6Tokens.size("check");
        int color = GuiUx.alpha(GuiUx.palette().faint(), alpha);
        GuiUx.draw(c -> c.roundRect(this.xA, this.yA, this.widthA, this.heightA, this.heightA / 2.0F, 0, border, color));
    }

    @Override
    public void onClick3(int mouseX, int mouseY, int mouseButton) {
        this.method13705(!this.field21369, true);
    }
}
