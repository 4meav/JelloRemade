package com.mentalfrostbyte.jello.gui.impl.jello.baritone.common;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * MapPanel's card, generalised: drop shadow (r 20, inset 7), LIGHT_GREYISH_BLUE panel at 88 % (95 % without
 * GUI blur), radius 14 (Jello 6: the glass radius over the popover shadow), children clipped to the card,
 * optional left column with the 1 px DEEP_TEAL
 * 14 % divider, title in Medium 40 70 px above the card, subtitle in Light 24 at 50 % right-aligned.
 * Children are positioned relative to the card.
 */
public class JelloCard extends Element {
    public String title;
    /** Right-hand line above the card ("server - play.example.net", "Baritone 1.20.0"); null for none. */
    public String subtitle;
    public int sidebar;
    /** Section label at (30, 25) in the left column, like MapPanel's "Waypoints"; null for none. */
    public String sidebarLabel;
    /** A page of the Jello Hub: the hub draws the glass and the title, the card only its children. */
    public boolean bare;

    public JelloCard(CustomGuiScreen parent, String name, int x, int y, int width, int height, String title, int sidebar) {
        super(parent, name, x, y, width, height, false);
        this.title = title;
        this.sidebar = sidebar;
        this.setListening(false);
    }

    /** Height of the gap between the card's top and the title baseline area, for screens that put buttons up there. */
    public int titleY() {
        return (this.parent.getHeightA() - this.heightA) / 2 - 70;
    }

    @Override
    public void draw(float partialTicks) {
        if (this.bare) {
            GL11.glPushMatrix();
            super.draw(partialTicks);
            GL11.glPopMatrix();
            return;
        }

        float alpha = Client.getInstance().guiManager.getGuiBlur() ? 0.88F : 0.95F;
        float radius = GuiUx.six() ? GuiUx.radius("glass") : 14.0F;
        if (GuiUx.six()) {
            GuiUx.shadow(this.xA, this.yA, this.widthA, this.heightA, radius, "popover", partialTicks);
        } else {
            GuiUx.shadow(this.xA + 7, this.yA + 7, this.widthA - 14, this.heightA - 14, 20.0F, partialTicks * 0.9F);
        }

        GuiUx.round(
                (float) this.xA,
                (float) this.yA,
                (float) this.widthA,
                (float) this.heightA,
                radius,
                RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), alpha)
        );
        this.drawBackground(partialTicks);
        RenderUtil.method11415(this);
        // drawChildren translates by (xA, yA) without a push; keep that off the divider and labels below.
        GL11.glPushMatrix();
        super.draw(partialTicks);
        GL11.glPopMatrix();
        RenderUtil.restoreScissor();
        if (this.sidebar > 0) {
            GuiUx.box(
                    (float) (this.xA + this.sidebar),
                    (float) this.yA,
                    1.0F,
                    (float) this.heightA,
                    RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.14F)
            );
        }

        if (this.sidebarLabel != null) {
            GuiUx.text(
                    ResourceRegistry.JelloLightFont25,
                    (float) (this.xA + 30),
                    (float) (this.yA + 25),
                    this.sidebarLabel,
                    RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.6F)
            );
        }

        GuiUx.text(ResourceRegistry.JelloMediumFont40, (float) this.xA, (float) this.titleY(), this.title, ClientColors.LIGHT_GREYISH_BLUE.getColor());
        if (this.subtitle != null && !this.subtitle.isEmpty()) {
            GuiUx.text(
                    ResourceRegistry.JelloLightFont24,
                    (float) (this.xA + this.widthA - GuiUx.width(ResourceRegistry.JelloLightFont24, this.subtitle) - 10),
                    (float) (this.titleY() + 8),
                    this.subtitle,
                    RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.5F)
            );
        }
    }

    /** Hook for screens that paint under their children (MapPanel's map background, section bands). Card coordinates are absolute here. */
    protected void drawBackground(float partialTicks) {
    }
}
