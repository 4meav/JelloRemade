package com.mentalfrostbyte.jello.gui.ui6.vanilla;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/**
 * A button Jello adds to a vanilla screen. Behaviour, focus and narration are vanilla's; Jello 6 draws it on UI 6,
 * Jello 5 keeps vanilla's sprite and label.
 */
public final class JelloButton extends Button {
    public JelloButton(int x, int y, int width, int height, Component message, OnPress onPress) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
        if (VanillaUi.six()) {
            VanillaUi.draw(graphics, c -> VanillaUi.button(c, this));
        } else {
            this.extractDefaultSprite(graphics);
            this.extractDefaultLabel(graphics.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE));
        }
    }
}
