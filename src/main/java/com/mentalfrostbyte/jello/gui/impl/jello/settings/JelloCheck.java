package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.elements.impl.Checkbox;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * The Jello check as Jello Settings draws it: the ClickGUI's {@link Checkbox} (same animation, click and handlers), but
 * off is an empty grey ring rather than a grey disc. On is the blue disc with the white check growing in.
 */
final class JelloCheck extends Checkbox {
    private static final int RING = 0xFFC9CCD1;
    private static final int RING_HOVER = 0xFFA9AEB5;

    private float clipTop;
    private float clipBottom = -1.0F;

    /** Wider than high, it is a switch (the Jello Hub's settings). */
    JelloCheck(CustomGuiScreen parent, String name, int x, int y, int width, int size) {
        super(parent, name, x, y, width, size);
    }

    /** Draws only between {@code top} and {@code bottom} (window pixels), as the scrolled rows; a negative bottom clips nothing. */
    void clipTo(float top, float bottom) {
        this.clipTop = top;
        this.clipBottom = bottom;
    }

    @Override
    public void draw(float alpha) {
        if (this.clipBottom < 0.0F) {
            this.drawCheck(alpha);
        } else if (this.clipBottom > this.clipTop) {
            UxRender.clip(this.xA - 2.0F, this.clipTop, this.widthA + 4.0F, this.clipBottom - this.clipTop);
            this.drawCheck(alpha);
            UxRender.unclip();
        }
    }

    private void drawCheck(float alpha) {
        float on = 1.0F - this.field21370.calcPercent();
        boolean hover = this.method13212();
        if (this.widthA > this.heightA) {
            float h = this.heightA;
            int off = hover ? 0xFFB9BFCB : 0xFFC7CCD6;
            UxRender.round(this.xA, this.yA, this.widthA, h, h / 2.0F, RenderUtil2.applyAlpha(UxRender.mix(off, UxRender.ACCENT, on), alpha));
            float knob = h / 2.0F - 2.5F;
            float kx = this.xA + h / 2.0F + (this.widthA - h) * on;
            UxRender.circle(kx, this.yA + h / 2.0F + 1.0F, knob, RenderUtil2.applyAlpha(0xFF1B2430, 0.14F * alpha));
            UxRender.circle(kx, this.yA + h / 2.0F, knob, RenderUtil2.applyAlpha(UxRender.WHITE, alpha));
            return;
        }
        float size = this.widthA;
        float cx = this.xA + size / 2.0F;
        float cy = this.yA + size / 2.0F;
        if (on < 1.0F) {
            UxRender.roundStroke(this.xA + 1.0F, this.yA + 1.0F, size - 2.0F, size - 2.0F, size / 2.0F - 1.0F, 1.6F,
                    RenderUtil2.applyAlpha(hover ? RING_HOVER : RING, (1.0F - on) * alpha));
        }
        if (on > 0.0F) {
            int blue = hover ? UxRender.mix(UxRender.ACCENT, 0xFF000000, 0.08F) : UxRender.ACCENT;
            UxRender.circle(cx, cy, size / 2.0F * (0.7F + 0.3F * on), RenderUtil2.applyAlpha(blue, on * alpha));
            float scale = 1.5F - 0.5F * on;
            GL11.glPushMatrix();
            GL11.glTranslatef(cx, cy, 0.0F);
            GL11.glScalef(scale, scale, 0.0F);
            GL11.glTranslatef(-cx, -cy, 0.0F);
            GuiUx.image(this.xA, this.yA, size, size, Resources.checkPNG, RenderUtil2.applyAlpha(UxRender.WHITE, on * alpha));
            GL11.glPopMatrix();
        }
    }
}
