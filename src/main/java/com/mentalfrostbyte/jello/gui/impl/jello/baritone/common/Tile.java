package com.mentalfrostbyte.jello.gui.impl.jello.baritone.common;

import com.mentalfrostbyte.jello.gui.base.animations.Animation;
import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import com.mentalfrostbyte.jello.util.system.math.smoothing.QuadraticEasing;
import net.minecraft.world.item.ItemStack;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * A launcher tile (Hub actions): rounded 8 px panel (the card radius in Jello 6) tinted 3 % toward black, deepening on hover like the
 * NavList rows; 32 px item icon, Light 20 label, Light 14 note. Disabled tiles draw at 40 % and say why in the note.
 */
public class Tile extends Element {
    private final Animation hover = new Animation(114, 114);
    private final ItemStack icon;
    private final Runnable action;
    public String note;
    private boolean enabled = true;

    public Tile(CustomGuiScreen parent, String name, int x, int y, int width, int height, ItemStack icon, String label, String note, Runnable action) {
        super(parent, name, x, y, width, height, ColorHelper.field27961, label, ResourceRegistry.JelloLightFont20, false);
        this.icon = icon;
        this.note = note;
        this.action = action;
        this.hover.changeDirection(Animation.Direction.BACKWARDS);
        this.onClick((screen, button) -> {
            if (this.enabled) {
                this.action.run();
            }
        });
    }

    public Tile setEnabled(boolean enabled, String note) {
        this.enabled = enabled;
        this.note = note;
        return this;
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        this.hover.changeDirection(this.method13298() && this.enabled ? Animation.Direction.FORWARDS : Animation.Direction.BACKWARDS);
    }

    @Override
    public void draw(float partialTicks) {
        float hover = QuadraticEasing.easeOutQuad(this.hover.calcPercent(), 0.0F, 1.0F, 1.0F);
        float alpha = (this.enabled ? 1.0F : 0.4F) * partialTicks;
        int base = ClientColors.LIGHT_GREYISH_BLUE.getColor();
        float radius = GuiUx.six() ? GuiUx.radius("card") : 8.0F;
        GuiUx.round(
                (float) this.xA,
                (float) this.yA,
                (float) this.widthA,
                (float) this.heightA,
                radius,
                RenderUtil2.applyAlpha(RenderUtil2.shiftTowardsBlack(base, 0.03F + hover * 0.03F), partialTicks)
        );
        if (this.enabled && this.method13212()) {
            GuiUx.round(
                    (float) this.xA, (float) this.yA, (float) this.widthA, (float) this.heightA, radius,
                    RenderUtil2.applyAlpha(JelloDraw.BLUE, 0.08F * partialTicks)
            );
        }

        JelloDraw.item(this.icon, this.xA + 16, this.yA + 16 - Math.round(hover * 2.0F), 32);
        GuiUx.text(
                ResourceRegistry.JelloLightFont20,
                (float) (this.xA + 16),
                (float) (this.yA + this.heightA - 46),
                this.getText(),
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.8F * alpha)
        );
        GuiUx.text(
                ResourceRegistry.JelloLightFont14,
                (float) (this.xA + 16),
                (float) (this.yA + this.heightA - 24),
                JelloDraw.fit(ResourceRegistry.JelloLightFont14, this.note, this.widthA - 32),
                RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F * alpha)
        );
    }
}
