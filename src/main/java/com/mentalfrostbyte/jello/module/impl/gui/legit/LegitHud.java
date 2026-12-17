package com.mentalfrostbyte.jello.module.impl.gui.legit;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen;
import com.mentalfrostbyte.jello.hud.ui6.HudLook;
import com.mentalfrostbyte.jello.hud.ui6.HudUx;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;

/**
 * What the Legit HUD items share: the PvP box surface (the same as {@code PvpHudElement}), its text colours and bar,
 * and the "is this module the live one" check. Nothing here touches fonts or GL in a static initializer, so the modules
 * can be built without a window (unit tests build them all).
 */
public final class LegitHud {
    public static final int PAD = 6;
    public static final int TEXT = 0xF2FFFFFF;
    /** Labels ("Speed", "CPU") in front of a value. */
    public static final int LABEL = 0x99FFFFFF;
    /** Second lines and counts. */
    public static final int DETAIL = 0xB8FFFFFF;

    private LegitHud() {
    }

    /** True while {@code module} is on and is the instance the current client mode uses (not a stale one). */
    public static boolean live(Module module) {
        Client client = Client.getInstance();
        return module.isEnabled() && client != null && client.getModule(module.getClass()) == module;
    }

    /** True while the HUD editor is open: elements with nothing to show draw a sample so they can be placed. */
    public static boolean editing() {
        return Ui6HudEditorScreen.isOpen();
    }

    /** The translucent box: a glass card in Jello 6, a flat dim rectangle in Jello 5. Call inside a UI 6 frame. */
    public static void box(float x, float y, float width, float height, float alpha) {
        if (alpha <= 0.0F) {
            return;
        }
        if (HudLook.six()) {
            HudUx.canvas().push();
            HudUx.canvas().opacity(alpha);
            HudLook.card(HudUx.canvas(), x, y, width, height);
            HudUx.canvas().pop();
        } else {
            HudUx.rect(x, y, width, height, HudLook.alpha(ClientColors.DEEP_TEAL.getColor(), 0.5F * alpha));
        }
    }

    /** The thin bar of the PvP boxes: green, yellow when {@code fraction} is below {@code low}. */
    public static void bar(float x, float y, float width, float fraction, float low, float alpha) {
        float height = 3.0F;
        float radius = HudLook.six() ? height / 2.0F : 0.0F;
        float fill = Math.max(0.0F, Math.min(1.0F, fraction));
        HudUx.round(x, y, width, height, radius, HudLook.alpha(ClientColors.DEEP_TEAL.getColor(), 0.5F * alpha));
        if (fill > 0.0F) {
            int color = fill > low ? ClientColors.DARK_SLATE_GREY.getColor() : ClientColors.PALE_YELLOW.getColor();
            HudUx.round(x, y, Math.max(height, width * fill), height, radius, HudLook.alpha(color, 0.9F * alpha));
        }
    }

    public static int fade(int argb, float alpha) {
        return HudUx.alpha(argb, alpha);
    }
}
