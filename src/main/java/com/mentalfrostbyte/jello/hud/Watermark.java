package com.mentalfrostbyte.jello.hud;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.module.impl.gui.classic.TabGUI;
import com.mentalfrostbyte.jello.ui6.hud.Ui6Hud;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.client.render.theme.ClientColors;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil2;

import java.awt.Color;

/**
 * The watermark half of 1.16 {@code GuiManager.renderWatermark()}, verbatim. Lane F4's GuiManager facade dropped
 * it; M6 draws it at the start of the HUD pass (see NEEDS.md).
 * <p>
 * Port notes: the Jello watermark was a vanilla {@code TextureManager} blit at 170x104 with NEAREST filtering; here it
 * is the same PNG as a Slick texture through {@code RenderUtil.drawImage}, whose default flag selects NEAREST mag.
 * {@code System.currentTimeMillis} goes through {@code SigmaClock} once lane C1 exposes it (capture determinism).
 */
public final class Watermark {
    private Watermark() {
    }

    public static void draw() {
        GL11.glDisable(GL11.GL_LIGHTING);
        if (!Client.getInstance().clientMode.isJello()) {
            float var7 = 0.5F + TabGUI.animationProgress.calcPercent() * 0.5F;
            GL11.glAlphaFunc(516, 0.1F);
            RenderUtil.drawRoundedRect2(4.0F, 2.0F, 106.0F, 28.0F, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.6F * var7));
            RenderUtil.drawString(Resources.bold22, 9.0F, 2.0F, "Jello", RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F * var7));
            RenderUtil.drawString(
                    Resources.bold22, 8.0F, 1.0F, "Jello", RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), Math.min(1.0F, var7 * 1.2F))
            );
            int var8 = Color.getHSBColor((float) (System.currentTimeMillis() % 4000L) / 4000.0F, 1.0F, 1.0F).getRGB();
            RenderUtil.drawString(Resources.bold14, 73.0F, 2.0F, Client.RELEASE_TARGET, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
            RenderUtil.drawString(Resources.bold14, 72.0F, 1.0F, Client.RELEASE_TARGET, RenderUtil2.applyAlpha(var8, Math.min(1.0F, var7 * 1.4F)));
        } else if (!Ui6Hud.isEnabled()) {
            // (The UI 6 HUD draws the Jello watermark; this runs only when a dev override turns it off.)
            // 1.16: bindTexture(jello_watermark(@2x).png) + AbstractGui.blit(x, y, 0, 0, 170, 104, 170, 104), blend on.
            int[] at = place(170, 104, 0, 0);
            if (at != null) {
                float scale = HudLayoutStore.scaleOf(WatermarkHudElement.ID);
                RenderUtil.drawImage((float) at[0], (float) at[1], 170.0F * scale, 104.0F * scale,
                        !(SigmaFrame.scaleFactor > 1.0F) ? Resources.jelloWatermarkPNG : Resources.jelloWatermark2xPNG);
            }
        }
    }

    /**
     * Where the Jello watermark goes, in Sigma units, for a drawing {@code width} x {@code height} at size 1: the place saved
     * in the HUD editor, else {@code defaultX}/{@code defaultY} (centred while the debug overlay is open, as in 1.16, or lines pinned on screen).
     * Null when the user hid it.
     */
    public static int[] place(int width, int height, int defaultX, int defaultY) {
        HudLayout layout = HudLayoutStore.getOverride(WatermarkHudElement.ID);
        if (layout == null) {
            boolean debugText = HudState.isDebugOpen() || DebugOverlayLines.shown();
            return new int[]{debugText ? HudState.width() / 2 - width / 2 : defaultX, defaultY};
        }

        return layout.shown() ? new int[]{layout.resolveX(HudState.width(), width), layout.resolveY(HudState.height(), height)} : null;
    }
}
