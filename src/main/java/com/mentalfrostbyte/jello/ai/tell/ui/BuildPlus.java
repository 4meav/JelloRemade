package com.mentalfrostbyte.jello.ai.tell.ui;

import com.mentalfrostbyte.jello.ai.tell.build.ModulePlan;
import com.mentalfrostbyte.jello.gui.base.elements.impl.button.types.TextButton;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.PanelGroup;
import com.mentalfrostbyte.jello.gui.ui6.GuiUx;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.client.render.FontSizeAdjust;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;

/**
 * The "+" at the right end of a Click GUI category's title bar: Build a module, for that category (board mb03). It is
 * the Profiles "+" ({@link TextButton}: Jello blue, a line growing from its middle), but the title's grey until hovered.
 */
final class BuildPlus extends TextButton {
    /** The "+"'s middle from the panel's right edge: its right arm ends 22 in, where the title starts 22 in on the left. */
    private static final int INSET = 29;
    /** Half of what can be clicked across; the whole title bar's height counts. */
    private static final int REACH = 22;
    private static final int BAR = 60;
    /** The glyph sits this much low in its line: raised, its middle is the title bar's. */
    private static final int RAISE = 3;
    /** Half the "+" itself, and the least room between it and the title. */
    private static final int HALF = 7;
    private static final int GAP = 6;

    private BuildPlus(PanelGroup panel, String category) {
        super(panel, "buildPlus" + category, panel.getWidthA() - INSET - REACH, 0, REACH * 2, BAR, ColorHelper.field27961, "+",
                ResourceRegistry.JelloLightFont25);
        this.setListening(false); // its place follows the panel; never saved with the layout
        this.onClick((self, button) -> {
            if (button == 0) {
                BuildScreen.openIn(category);
            }
        });
    }

    /** Puts a "+" in {@code panel}'s title bar, unless Build a module can't make modules of its category (Gui). */
    static void addTo(PanelGroup panel) {
        if (offered(panel.getCategory())) {
            panel.titleReserve = INSET + HALF + GAP;
            panel.addToList(new BuildPlus(panel, panel.getCategory().name()));
        }
    }

    static boolean offered(ModuleCategory category) {
        return ModulePlan.CATEGORIES.contains(category.name());
    }

    @Override
    public void updatePanelDimensions(int newHeight, int newWidth) {
        this.setXA(this.parent.getWidthA() - INSET - REACH);
        super.updatePanelDimensions(newHeight, newWidth);
    }

    @Override
    public void draw(float partialTicks) {
        float on = (float) Math.pow(this.lineAnim.calcPercent(), 3.0);
        float cx = this.getXA() + REACH;
        float cy = this.getYA() + BAR / 2.0F;
        float open = partialTicks * ((PanelGroup) this.parent).field21195;
        int blue = this.textColor.getPrimaryColor();
        if (on < 1.0F) {
            this.plus(cx, cy, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), open * 0.5F * (1.0F - on)));
        }
        if (on > 0.0F) {
            this.plus(cx, cy, RenderUtil2.applyAlpha(blue, open * on));
            GuiUx.rect(cx - HALF * on, cy + 18.0F, cx + HALF * on, cy + 20.0F, RenderUtil2.applyAlpha(blue, open));
        }
    }

    private void plus(float cx, float cy, int color) {
        GuiUx.text(this.getFont(), cx, cy - RAISE, this.getText(), color, FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2,
                FontSizeAdjust.NEGATE_AND_DIVIDE_BY_2);
    }
}
