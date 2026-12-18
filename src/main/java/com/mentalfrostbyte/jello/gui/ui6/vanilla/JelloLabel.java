package com.mentalfrostbyte.jello.gui.ui6.vanilla;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Palette;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.network.chat.Component;

/** A line of text Jello adds to a vanilla screen: vanilla's font in Jello 5, the UI face in Jello 6. */
public final class JelloLabel extends StringWidget {
    public JelloLabel(Component message, Font font) {
        super(message, font);
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float partialTick = graphics.partialTicks();
        if (VanillaUi.six()) {
            VanillaUi.draw(graphics, c -> VanillaUi.text(c, this.getMessage().getString(), this.getX(), this.getY(),
                    this.getHeight(), Ui6Palette.glass().ink(), Ui6Canvas.Align.LEFT));
        } else {
            super.extractWidgetRenderState(graphics);
        }
    }
}
