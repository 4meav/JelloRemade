package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.musicplayer.buttons;

import com.mentalfrostbyte.jello.gui.base.elements.Element;
import com.mentalfrostbyte.jello.gui.combined.AnimatedIconPanel;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;

import java.util.ArrayList;
import java.util.List;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;

/**
 * The music player's vertical volume bar (drag or scroll). Ported verbatim; upstream's listener interface
 * {@code gui.unmapped.Class6649} is {@link Listener} here.
 */
public class VolumeSlider extends Element {
    private float volume = 1.0F;
    private boolean field21373 = false;
    private final List<Listener> field21374 = new ArrayList<>();

    /** Upstream {@code Class6649}. */
    public interface Listener {
        void method20301(VolumeSlider var1);
    }

    /**
     * Constructs a new VolumeSlider instance.
     *
     * @param parent   The CustomGuiScreen that this VolumeSlider belongs to.
     * @param iconName The name of the icon associated with this VolumeSlider.
     * @param xV       The x-coordinate of the VolumeSlider.
     * @param yV       The y-coordinate of the VolumeSlider.
     * @param width    The width of the VolumeSlider.
     * @param height   The height of the VolumeSlider.
     */
    public VolumeSlider(CustomGuiScreen parent, String iconName, int xV, int yV, int width, int height) {
        super(parent, iconName, xV, yV, width, height, false);
    }

    @Override
    public void draw(float partialTicks) {
        float level = this.yA + this.heightA * this.volume;
        if (GuiUx.six()) {
            float r = this.widthA / 2.0F;
            GuiUx.round(this.xA, this.yA, this.widthA, this.heightA, r,
                    RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.14F));
            GuiUx.slice(this.xA, level, this.widthA, this.yA + this.heightA - level, this.xA, this.yA, this.widthA,
                    this.heightA, r, GuiUx.accent());
        } else {
            GuiUx.rect(
                    (float) this.xA,
                    (float) this.yA,
                    (float) (this.xA + this.widthA),
                    level,
                    RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.2F)
            );
            GuiUx.rect(
                    (float) this.xA,
                    (float) (this.yA + this.heightA),
                    (float) (this.xA + this.widthA),
                    level,
                    RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), 0.2F)
            );
        }
        super.draw(partialTicks);
    }

    @Override
    public boolean onClick(int mouseX, int mouseY, int mouseButton) {
        if (!super.onClick(this.xA, this.yA, mouseButton)) {
            this.field21373 = true;
            return false;
        } else {
            return true;
        }
    }

    public float method13706(int var1) {
        return (float) (var1 - this.method13272()) / (float) this.heightA;
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        super.updatePanelDimensions(newHeight, newWidth);
        if (this.field21373) {
            this.setVolume(this.method13706(newWidth));
            this.method13710();
        }
    }

    @Override
    public void onClick2(int mouseX, int mouseY, int mouseButton) {
        super.onClick2(mouseX, mouseY, mouseButton);
        this.field21373 = false;
    }

    @Override
    public void voidEvent3(float scroll) {
        if (this.method13298()) {
            this.setVolume(this.getVolume() - scroll / 2000.0F);
            this.method13710();
        }

        super.voidEvent3(scroll);
    }

    public float getVolume() {
        return this.volume;
    }

    public void setVolume(float value) {
        this.volume = Math.min(Math.max(value, 0.0F), 1.0F);
    }

    public AnimatedIconPanel method13709(Listener var1) {
        this.field21374.add(var1);
        return this;
    }

    public void method13710() {
        for (Listener var4 : this.field21374) {
            var4.method20301(this);
        }
    }
}
