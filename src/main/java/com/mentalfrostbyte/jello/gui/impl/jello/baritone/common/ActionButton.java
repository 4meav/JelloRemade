package com.mentalfrostbyte.jello.gui.impl.jello.baritone.common;

import com.mentalfrostbyte.jello.gui.base.elements.impl.button.Button;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.util.client.render.ResourceRegistry;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.client.render.theme.ColorHelper;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;
import org.newdawn.slick.TrueTypeFont;

/**
 * The Jello Alert button (Button with a 4 px radius, Light 25 white text), with a disabled state.
 * BLUE is the Alert/TextButton accent; RED reuses the trashcan highlight colour; GREY is for secondary actions.
 */
public class ActionButton extends Button {
    public static final ColorHelper BLUE = ColorHelper.field27961;
    public static final ColorHelper RED = new ColorHelper(ClientColors.PALE_YELLOW.getColor());
    public static final ColorHelper ORANGE = new ColorHelper(ClientColors.PALE_ORANGE.getColor());
    public static final ColorHelper GREY = new ColorHelper(ClientColors.MID_GREY.getColor());

    private boolean enabled = true;

    public ActionButton(CustomGuiScreen parent, String name, int x, int y, int width, int height, ColorHelper color, String text) {
        this(parent, name, x, y, width, height, color, text, ResourceRegistry.JelloLightFont25);
    }

    public ActionButton(CustomGuiScreen parent, String name, int x, int y, int width, int height, ColorHelper color, String text, TrueTypeFont font) {
        super(parent, name, x, y, width, height, color, text, font);
        this.field20586 = 4;
    }

    public boolean isEnabled() {
        return this.enabled;
    }

    public ActionButton setEnabled(boolean enabled) {
        this.enabled = enabled;
        return this;
    }

    /** Swaps label and colour in place (Goto ⇄ Stop, Pause ⇄ Resume) without rebuilding the tree. */
    public void restyle(String text, ColorHelper color) {
        this.setText(text);
        this.setTextColor(color);
    }

    @Override
    public void onClick3(int mouseX, int mouseY, int mouseButton) {
        if (this.enabled) {
            super.onClick3(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void draw(float partialTicks) {
        if (this.enabled) {
            super.draw(partialTicks);
            return;
        }
        // Disabled: an opaque colour washed toward the card, not alpha (translucent rounded pieces overlap into dots).
        ColorHelper normal = this.textColor;
        int card = ClientColors.LIGHT_GREYISH_BLUE.getColor();
        int washed = RenderUtil2.shiftTowardsOther(normal.getPrimaryColor(), card, 0.45F) | 0xFF000000;
        this.textColor = new ColorHelper(washed, washed, normal.getTertiary(), RenderUtil2.applyAlpha(normal.getTextColor(), 0.8F));
        try {
            super.draw(partialTicks);
        } finally {
            this.textColor = normal;
        }
    }
}
