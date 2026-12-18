package com.mentalfrostbyte.jello.gui.base.elements.impl.image.types;

import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.combined.impl.LoadingScreen;
import com.mentalfrostbyte.jello.gui.combined.impl.SwitchScreen;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.system.math.SmoothInterpolator;
import net.minecraft.client.Minecraft;
import com.mentalfrostbyte.compat.gl.GL11;
import org.newdawn.slick.opengl.Texture;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * A mode-select card: the blurred portal under it, lifted and tinted while the pointer is on it, then its art. Lane
 * b5-splash added the keyboard focus ring and {@link #drawOver} for the labels the screen draws live.
 */
public class FadedImage extends Button {
    private final Texture texture;
    private final Animation hoverAnim = new Animation(150, 190, Animation.Direction.BACKWARDS);
    private boolean hover;
    private boolean focusRing;

    public FadedImage(CustomGuiScreen var1, String name, int x, int y, int width, int height, Texture texture) {
        super(var1, name, x, y, width, height);
        this.texture = texture;
    }

    /** The pointer is on the card. */
    public boolean isPointerOver() {
        return this.hover;
    }

    /** Shows the keyboard focus ring (the style's accent, square in Jello 5). */
    public void setFocusRing(boolean focusRing) {
        this.focusRing = focusRing;
    }

    /** Draws over the art, before the children; {@code top} is the card's top with the hover lift. */
    protected void drawOver(float left, float top, float partialTicks) {
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        this.hover = this.method13298();
        super.updatePanelDimensions(newHeight, newWidth);
    }

    @Override
    public void draw(float partialTicks) {
        this.hoverAnim.changeDirection(!this.hover ? Animation.Direction.BACKWARDS : Animation.Direction.FORWARDS);
        float var4 = SmoothInterpolator.interpolate(this.hoverAnim.calcPercent(), 0.07, 0.73, 0.63, 1.01);
        if (this.hoverAnim.getDirection() == Animation.Direction.BACKWARDS) {
            var4 = SmoothInterpolator.interpolate(this.hoverAnim.calcPercent(), 0.71, 0.18, 0.95, 0.57);
        }

        RenderUtil.startScissor((float) this.getXA(), (float) this.getYA() - var4 * 3.0F, (float) this.getWidthA(), (float) this.getHeightA());
        int var5 = 40;
        float var6 = -SwitchScreen.field21070 / (float) Minecraft.getInstance().getWindow().getScreenWidth();
        float var7 = -SwitchScreen.field21071 / (float) Minecraft.getInstance().getWindow().getScreenHeight();
        GuiUx.image(
                (float) var5 * var6,
                (float) var5 * var7,
                (float) (Minecraft.getInstance().getWindow().getScreenWidth() + var5),
                (float) (Minecraft.getInstance().getWindow().getScreenHeight() + var5),
                LoadingScreen.background
        );
        RenderUtil.restoreScissor();
        if (this.hover) {
            GuiUx.box(
                    (float) this.getXA(),
                    (float) this.getYA() - var4 * 3.0F,
                    (float) this.getWidthA(),
                    (float) this.getHeightA(),
                    RenderUtil2.applyAlpha(-12319668, 0.5F)
            );
        }

        GuiUx.image(
                (float) this.getXA(),
                (float) this.getYA() - var4 * 3.0F,
                (float) this.getWidthA(),
                (float) this.getHeightA(),
                this.texture,
                ClientColors.LIGHT_GREYISH_BLUE.getColor()
        );
        float top = (float) this.getYA() - var4 * 3.0F;
        this.drawOver((float) this.getXA(), top, partialTicks);
        if (this.focusRing) {
            float x = (float) this.getXA() - 4.0F;
            float y = top - 4.0F;
            float w = (float) this.getWidthA() + 8.0F;
            float h = (float) this.getHeightA() + 8.0F;
            float r = GuiUx.six() ? 3.0F : 0.0F;
            int accent = GuiUx.accent();
            GuiUx.draw(c -> {
                c.roundRect(x - 1.0F, y - 1.0F, w + 2.0F, h + 2.0F, r + 1.0F, 0, 1.0F, 0x40000000);
                c.roundRect(x, y, w, h, r, 0, 2.0F, accent);
            });
        }
        GL11.glPushMatrix();
        super.drawChildren(partialTicks);
        GL11.glPopMatrix();
    }
}
