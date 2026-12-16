package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.panels;

import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import org.newdawn.slick.TrueTypeFont;

/**
 * A module's row in a ClickGUI panel. Jello 5 is the plain button: a flat blue row when the module is on. Jello 6 draws
 * an inset accent pill for a module that is on and a faint wash under the pointer.
 */
final class ModuleRow extends Button {
    private final Module module;

    ModuleRow(Module module, CustomGuiScreen screen, String name, int x, int y, int width, int height, ColorHelper colors,
              String text, TrueTypeFont font) {
        super(screen, name, x, y, width, height, colors, text, font);
        this.module = module;
    }

    @Override
    protected void drawFace(float partialTicks) {
        if (!GuiUx.six()) {
            super.drawFace(partialTicks);
            return;
        }

        boolean on = this.module.isEnabled();
        float hover = this.field20584;
        float x = this.getXA() + 6.0F;
        float y = this.getYA() + 1.0F;
        float width = this.getWidthA() - 12.0F;
        float height = this.getHeightA() - 2.0F;
        float radius = GuiUx.radius("row");
        if (on) {
            GuiUx.round(x, y, width, height, radius, GuiUx.alpha(GuiUx.accent(), partialTicks * (1.0F - 0.12F * hover)));
        } else if (hover > 0.0F) {
            GuiUx.round(x, y, width, height, radius, GuiUx.alpha(GuiUx.palette().ink(), 0.07F * hover * partialTicks));
        }
        GuiUx.text(this.getFont(), this.getXA() + this.method13035(), this.getYA() + this.getHeightA() / 2, this.getText(),
                GuiUx.alpha(on ? 0xFFFFFFFF : GuiUx.palette().ink(), partialTicks),
                FontSizeAdjust.field14488, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
    }
}
