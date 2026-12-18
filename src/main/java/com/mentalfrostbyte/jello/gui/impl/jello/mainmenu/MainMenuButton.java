package com.mentalfrostbyte.jello.gui.impl.jello.mainmenu;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.impl.image.types.SmallImage;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.system.math.SmoothInterpolator;
import com.mentalfrostbyte.compat.gl.GL11;
import org.newdawn.slick.TrueTypeFont;
import org.newdawn.slick.opengl.Texture;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

public class MainMenuButton extends SmallImage {
    public boolean field20577 = false;
    public Animation field20578 = new Animation(160, 140, Animation.Direction.BACKWARDS);

    public MainMenuButton(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6, Texture var7, ColorHelper var8, String var9, TrueTypeFont var10) {
        super(var1, var2, var3, var4, var5, var6, var7, var8, var9, var10);
    }

    public MainMenuButton(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6, Texture var7, ColorHelper var8, String var9) {
        super(var1, var2, var3, var4, var5, var6, var7, var8, var9);
    }

    public MainMenuButton(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6, Texture var7, ColorHelper var8) {
        super(var1, var2, var3, var4, var5, var6, var7, var8);
    }

    public MainMenuButton(CustomGuiScreen var1, String var2, int var3, int var4, int var5, int var6, Texture var7) {
        super(var1, var2, var3, var4, var5, var6, var7, new ColorHelper(ClientColors.LIGHT_GREYISH_BLUE.getColor(), ClientColors.LIGHT_GREYISH_BLUE.getColor()));
    }

    /** The words under the button while it is hovered. */
    protected String label() {
        if (this.getText() != null) {
            return this.getText();
        }

        return switch (this.name) {
            case "Singleplayer" -> JelloText.t("screens.common.singleplayer", "Singleplayer");
            case "Multiplayer" -> JelloText.t("screens.common.multiplayer", "Multiplayer");
            case "Realms" -> JelloText.t("screens.mainmenu.realms", "Realms");
            case "Options" -> JelloText.t("screens.common.options", "Options");
            case "Alt Manager" -> JelloText.t("screens.altmanager.title", "Alt Manager");
            case "Jello Settings" -> JelloText.t("screens.mainmenu.settings", "Jello Settings");
            default -> this.name;
        };
    }

    /** How opaque the round icon is: below 1 for a button that is there but cannot do its job yet (Orbit). */
    protected float iconAlpha() {
        return 1.0F;
    }

    /** Drawn over the round icon (Orbit's badge and dots), in the icon's box as it is drawn this frame. */
    protected void drawOver(float x, float y, float w, float h, float alpha) {
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        this.field20577 = this.method13298();
        if (!this.field20577) {
            if (this.method13029()) {
                this.field20578.changeDirection(Animation.Direction.BACKWARDS);
                this.setReAddChildren(false);
            }
        } else {
            this.field20578.changeDirection(Animation.Direction.FORWARDS);
            this.setReAddChildren(true);
        }
    }

    public boolean method13029() {
        return Math.abs(this.method13030() - this.method13031()) < 0.6F;
    }

    public float method13030() {
        return SmoothInterpolator.interpolate(this.field20578.calcPercent(), 0.24, 0.88, 0.3, 1.0);
    }

    public float method13031() {
        return SmoothInterpolator.interpolate(this.field20578.calcPercent(), 0.45, 0.02, 0.59, 0.28);
    }

    @Override
    public void draw(float partialTicks) {
        float var4 = !this.method13212() ? 0.0F : 0.1F;
        float var5 = this.method13030();
        if (this.field20578.getDirection() == Animation.Direction.BACKWARDS) {
            var5 = this.method13031();
        }

        int var6 = (int) ((double) this.getWidthA() * (1.0 + (double) var5 * 0.2));
        int var7 = (int) ((double) this.getHeightA() * (1.0 + (double) var5 * 0.2));
        int var8 = this.getXA() - (var6 - this.getWidthA()) / 2;
        int var9 = (int) ((double) (this.getYA() - (var7 - this.getHeightA()) / 2) - (double) ((float) (this.getHeightA() / 2) * var5) * 0.2);
        float[] var10 = RenderUtil2.calculateAspectRatioFit(this.getTexture().getWidth(), this.getTexture().getHeight(), (float) var6, (float) var7);
        float var11 = 85;
        GuiUx.image(
                (float) var8 + var10[0] - var11,
                (float) var9 + var10[1] - var11,
                var10[2] + (var11 * 2),
                var10[3] + (var11 * 2),
                Resources.shadowPNG,
                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), this.field20578.calcPercent() * 0.7F * partialTicks)
        );
        if (GuiUx.six() && this.field20578.calcPercent() > 0.0F) {
            // Jello 6: the accent glows behind the button under the pointer
            float side = Math.min(var10[2], var10[3]);
            float left = var8 + var10[0] + (var10[2] - side) / 2.0F;
            float top = var9 + var10[1] + (var10[3] - side) / 2.0F;
            int glow = GuiUx.alpha(GuiUx.accent(), this.field20578.calcPercent() * 0.55F * partialTicks);
            GuiUx.draw(c -> c.glow(left, top, side, side, side / 2.0F, side * 0.16F, glow));
        }

        GuiUx.image(
                (float) var8 + var10[0],
                (float) var9 + var10[1],
                var10[2],
                var10[3],
                this.getTexture(),
                RenderUtil2.applyAlpha(RenderUtil2.shiftTowardsOther(this.textColor.getPrimaryColor(), this.textColor.getSecondaryColor(), 1.0F - var4), partialTicks * this.iconAlpha())
        );
        this.drawOver((float) var8 + var10[0], (float) var9 + var10[1], var10[2], var10[3], partialTicks);
        if (this.getText() != null) {
            GuiUx.text(
                    this.getFont(),
                    (float) (var8 + var6 / 2),
                    (float) (var9 + var7 / 2),
                    this.getText(),
                    RenderUtil2.applyAlpha(this.textColor.getTextColor(), partialTicks),
                    this.textColor.method19411(),
                    this.textColor.method19413()
            );
        }

        TrueTypeFont font = this.getFont();
        float var13 = 0.8F + var5 * 0.2F;
        if (var5 > 0.0F) {
            GL11.glPushMatrix();
            String var14 = this.label();
            int labelWidth = GuiUx.width(font, var14);
            GL11.glTranslatef(
                    (float) (this.getXA() + this.getWidthA() / 2 - labelWidth / 2), (float) (this.getYA() + this.getHeightA() - 40), 0.0F
            );
            GL11.glScalef(var13, var13, var13);
            GuiUx.image(
                    (1.0F - var13) * (float) labelWidth / 2.0F + 1.0F - (float) labelWidth / 2.0F,
                    (float) font.getHeight(var14) / 3.0F,
                    (float) (labelWidth * 2),
                    (float) font.getHeight(var14) * 3.0F,
                    Resources.shadowPNG,
                    var5 * 0.6F * partialTicks
            );
            GuiUx.text(
                    font,
                    (1.0F - var13) * (float) labelWidth / 2.0F + 1.0F,
                    40.0F,
                    var14,
                    RenderUtil2.applyAlpha(this.getTextColor().getPrimaryColor(), var5 * 0.6F * partialTicks)
            );
            GL11.glPopMatrix();
        }

        super.drawChildren(partialTicks);
    }
}
