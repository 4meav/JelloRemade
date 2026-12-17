package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.panels;

import com.mentalfrostbyte.jello.module.impl.combat.crystal.LegitAllowance;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.plugin.LoadedPlugin;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import org.newdawn.slick.TrueTypeFont;

/**
 * A module's row in a ClickGUI panel. Jello 5 is the plain button: a flat blue row when the module is on. Jello 6 draws
 * an inset accent pill for a module that is on and a faint wash under the pointer. A plugin's module carries a small
 * puzzle piece after its name; hovering it names the plugin ({@link PluginBadge}).
 */
final class ModuleRow extends Button {
    private final Module module;
    private final LoadedPlugin plugin;

    ModuleRow(Module module, CustomGuiScreen screen, String name, int x, int y, int width, int height, ColorHelper colors,
              String text, TrueTypeFont font) {
        super(screen, name, x, y, width, height, colors, text, font);
        this.module = module;
        this.plugin = PluginManager.pluginOf(module);
    }

    @Override
    public void updatePanelDimensions(int mouseX, int mouseY) {
        super.updatePanelDimensions(mouseX, mouseY);
        if (this.plugin != null && this.method13298()) {
            PluginBadge.hover(this.module, this.plugin, mouseX, mouseY);
        }
    }

    @Override
    protected void drawFace(float partialTicks) {
        if (LegitAllowance.locked(this.module)) {
            this.drawLocked(partialTicks);
            return;
        }
        if (!GuiUx.six()) {
            super.drawFace(partialTicks);
            this.drawBadge(this.textColor.getTextColor(), partialTicks);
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
        int ink = on ? 0xFFFFFFFF : GuiUx.palette().ink();
        GuiUx.text(this.getFont(), this.getXA() + this.method13035(), this.getYA() + this.getHeightA() / 2, this.getText(),
                GuiUx.alpha(ink, partialTicks), FontSizeAdjust.field14488, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
        this.drawBadge(ink, partialTicks);
    }

    /** The puzzle piece after the name of a plugin's module, in the name's colour. */
    private void drawBadge(int color, float alpha) {
        if (this.plugin == null || this.getText() == null) {
            return;
        }
        float size = Math.max(12.0F, this.getHeightA() * 0.56F);
        float x = this.getXA() + this.method13035() + GuiUx.width(this.getFont(), this.getText()) + 6.0F;
        UxIcons.PUZZLE.draw(x + size / 2.0F, this.getYA() + this.getHeightA() / 2.0F, size, GuiUx.alpha(color, 0.85F * alpha));
    }

    /** A Jello-only module Jello Legit keeps off here: greyed, with a lock; a click opens it (LegitAllowance). */
    private void drawLocked(float partialTicks) {
        float hover = this.field20584;
        if (GuiUx.six() && hover > 0.0F) {
            GuiUx.round(this.getXA() + 6.0F, this.getYA() + 1.0F, this.getWidthA() - 12.0F, this.getHeightA() - 2.0F,
                    GuiUx.radius("row"), GuiUx.alpha(GuiUx.palette().ink(), 0.05F * hover * partialTicks));
        }
        GuiUx.text(this.getFont(), this.getXA() + this.method13035(), this.getYA() + this.getHeightA() / 2, this.getText(),
                GuiUx.alpha(GuiUx.palette().muted(), partialTicks),
                FontSizeAdjust.field14488, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
        LegitAllowUi.lock(this.getXA() + this.getWidthA() - 12.0F, this.getYA() + this.getHeightA() / 2.0F, partialTicks);
    }
}
