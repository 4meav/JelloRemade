package com.mentalfrostbyte.jello.module.impl.render.tweaks;

import com.mentalfrostbyte.jello.hud.HudState;
import com.mentalfrostbyte.jello.hud.ModuleHudElement;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Moves and scales a vanilla HUD part through its {@link ModuleHudElement}. The element's size and default place are
 * in Sigma units (window pixels) and come from the previous frame's draw; the drawing is in GUI pixels, so
 * {@link #ratio} converts between them.
 */
final class HudBox {
    private HudBox() {
    }

    /** Window pixels per GUI pixel. */
    static float ratio(GuiGraphicsExtractor graphics) {
        return Math.max(0.01F, HudState.width() / (float) Math.max(1, graphics.guiWidth()));
    }

    /**
     * Pushes the user's placement and the scale about (pivotX, pivotY). Pair with {@code graphics.pose().popMatrix()}.
     */
    static void push(GuiGraphicsExtractor graphics, ModuleHudElement element, float scale, float pivotX, float pivotY) {
        float ratio = ratio(graphics);
        graphics.pose().pushMatrix();
        graphics.pose().translate(element.shiftX() / ratio, element.shiftY() / ratio);
        graphics.pose().translate(pivotX, pivotY);
        graphics.pose().scale(scale, scale);
        graphics.pose().translate(-pivotX, -pivotY);
    }

    /**
     * Reports where the part is drawn without the user's placement (its rectangle in GUI pixels before scaling), so the
     * editor shows and moves it from there.
     */
    static void track(GuiGraphicsExtractor graphics, ModuleHudElement element, float scale, float pivotX, float pivotY,
                      float left, float top, float right, float bottom) {
        float ratio = ratio(graphics);
        float l = pivotX + (left - pivotX) * scale;
        float t = pivotY + (top - pivotY) * scale;
        float r = pivotX + (right - pivotX) * scale;
        float b = pivotY + (bottom - pivotY) * scale;
        element.track(Math.round(l * ratio), Math.round(t * ratio), Math.max(1, Math.round((r - l) * ratio)), Math.max(1, Math.round((b - t) * ratio)));
    }
}
