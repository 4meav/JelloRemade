package com.mentalfrostbyte.jello.debug.capture;

import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.gui.combined.impl.LoadingScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Overlay;

/**
 * Scenario {@code loading <0..1>}: Sigma's loading overlay at a fixed progress, the same draw call as
 * {@link LoadingScreen} (full opacity, its smoothed progress replaced by a constant). The old capture fork's
 * {@code CaptureLoadingOverlay} does the same over 1.16's {@code LoadingScreen}.
 */
final class CaptureLoadingOverlay extends Overlay {
    private final float progress;

    CaptureLoadingOverlay(float progress) {
        this.progress = progress;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float delta = graphics.partialTicks();
        SigmaFrame.begin(graphics, false);
        try {
            GL11.glPushMatrix();
            LoadingScreen.xd(1.0F, this.progress);
            GL11.glPopMatrix();
        } finally {
            SigmaFrame.end();
        }
    }
}
