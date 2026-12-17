package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.panels;

import com.mentalfrostbyte.jello.module.impl.combat.crystal.LegitAllowance;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.network.ServerLocks;
import com.mentalfrostbyte.jello.network.ServerRules;
import com.mentalfrostbyte.jello.plugin.LoadedPlugin;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import org.newdawn.slick.TrueTypeFont;

/**
 * A module's row in a ClickGUI panel. Jello 5 is the plain button: a flat blue row when the module is on. Jello 6 draws
 * an inset accent pill for a module that is on and a faint wash under the pointer. A plugin's module carries a small
 * puzzle piece after its name; hovering it names the plugin ({@link PluginBadge}). In Jello Legit on a server with rules on
 * file, a module its rules ban is faded with a lock, and one they don't mention carries an amber dot ({@link ServerRuleNote}).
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
        ServerRules.Verdict verdict = this.marked();
        if (verdict != null && this.method13298()) {
            ServerRuleNote.hover(this.module, verdict, mouseX, mouseY);
        }
    }

    /** Jello Legit on a server with rules on file: a verdict to mark this row with, or null. */
    private ServerRules.Verdict marked() {
        ServerRules.Verdict verdict = ServerLocks.verdict(this.module);
        return verdict != null && (verdict.locks() || verdict.warns() && ServerLocks.marks()) ? verdict : null;
    }

    @Override
    protected void drawFace(float partialTicks) {
        ServerRules.Verdict verdict = this.marked();
        // A server-rules lock (with its reason) wins; otherwise a Jello-only module stays locked until allowed here.
        if ((verdict == null || !verdict.locks()) && LegitAllowance.locked(this.module)) {
            this.drawLocked(partialTicks);
            return;
        }
        if (!GuiUx.six()) {
            super.drawFace(partialTicks);
            this.drawBadge(this.textColor.getTextColor(), partialTicks);
            this.drawRuleMark(verdict, this.textColor.getTextColor(), partialTicks);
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
        float fade = verdict != null && verdict.locks() ? 0.4F : 1.0F;
        GuiUx.text(this.getFont(), this.getXA() + this.method13035(), this.getYA() + this.getHeightA() / 2, this.getText(),
                GuiUx.alpha(ink, fade * partialTicks), FontSizeAdjust.field14488, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
        this.drawBadge(ink, fade * partialTicks);
        this.drawRuleMark(verdict, ink, partialTicks);
    }

    /** At the row's right end: a lock where the server's rules ban the module, an amber dot where they don't say. */
    private void drawRuleMark(ServerRules.Verdict verdict, int ink, float alpha) {
        if (verdict == null) {
            return;
        }
        float cy = this.getYA() + this.getHeightA() / 2.0F;
        float right = this.getXA() + this.getWidthA() - 16.0F;
        float nameEnd = this.getXA() + this.method13035() + (this.getText() == null ? 0 : GuiUx.width(this.getFont(), this.getText()));
        if (verdict.locks()) {
            float size = Math.max(12.0F, this.getHeightA() * 0.5F);
            // A name that runs into the lock keeps only its fade; the note on hover still says why.
            if (nameEnd + 4.0F <= right - size) {
                UxIcons.LOCK.draw(right - size / 2.0F, cy, size, GuiUx.alpha(ink, 0.55F * alpha));
            }
        } else {
            float r = Math.max(3.0F, this.getHeightA() * 0.12F);
            // Beside the name; in the row's left margin when the name is too long for the right end.
            float x = nameEnd + 4.0F <= right - 2 * r ? right - 2 * r : this.getXA() + this.method13035() / 2.0F - r;
            GuiUx.round(x, cy - r, 2 * r, 2 * r, r, GuiUx.alpha(ServerRuleNote.AMBER, alpha));
        }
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
                LegitAllowUi.ink(partialTicks * 0.45F),
                FontSizeAdjust.field14488, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
        LegitAllowUi.lock(this.getXA() + this.getWidthA() - 12.0F, this.getYA() + this.getHeightA() / 2.0F, partialTicks);
    }
}
