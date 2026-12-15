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
        int var3 = 0;
        int var4 = 0;
        int var5 = 170;

        if (HudState.isDebugOpen()) {
            var3 = HudState.width() / 2 - var5 / 2;
        }

        if (!Client.getInstance().clientMode.isJello()) {
            float var7 = 0.5F + TabGUI.animationProgress.calcPercent() * 0.5F;
            GL11.glAlphaFunc(516, 0.1F);
            RenderUtil.drawRoundedRect2(4.0F, 2.0F, 106.0F, 28.0F, RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.6F * var7));
            RenderUtil.drawString(Resources.bold22, 9.0F, 2.0F, "Sigma", RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F * var7));
            RenderUtil.drawString(
                    Resources.bold22, 8.0F, 1.0F, "Sigma", RenderUtil2.applyAlpha(ClientColors.LIGHT_GREYISH_BLUE.getColor(), Math.min(1.0F, var7 * 1.2F))
            );
            int var8 = Color.getHSBColor((float) (System.currentTimeMillis() % 4000L) / 4000.0F, 1.0F, 1.0F).getRGB();
            RenderUtil.drawString(Resources.bold14, 73.0F, 2.0F, "5.1.0", RenderUtil2.applyAlpha(ClientColors.DEEP_TEAL.getColor(), 0.5F));
            RenderUtil.drawString(Resources.bold14, 72.0F, 1.0F, "5.1.0", RenderUtil2.applyAlpha(var8, Math.min(1.0F, var7 * 1.4F)));
        } else if (!Ui6Hud.isEnabled()) {
            // (The UI 6 HUD draws the Jello watermark; this runs only when a dev override turns it off.)
            // 1.16: bindTexture(jello_watermark(@2x).png) + AbstractGui.blit(var3, var4, 0, 0, 170, 104, 170, 104), blend on.
            RenderUtil.drawImage((float) var3, (float) var4, 170.0F, 104.0F,
                    !(SigmaFrame.scaleFactor > 1.0F) ? Resources.jelloWatermarkPNG : Resources.jelloWatermark2xPNG);
        }
    }
}
