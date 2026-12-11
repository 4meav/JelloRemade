package com.mentalfrostbyte.compat.gl;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;

/**
 * A Sigma drawing pass, replacing the 1.16 frame hook ({@code GameRenderer} lines 630-655) and the start of
 * {@code GuiManager.renderWatermark}.
 * <p>
 * Usage, from a {@code Screen#extractRenderState} (screen host) or a HUD element:
 * <pre>{@code
 * SigmaFrame.begin(graphics, false);   // true for the HUD pass
 * try {
 *     root.draw(1.0F);                 // any RenderUtil / GL11 / Slick code
 * } finally {
 *     SigmaFrame.end();
 * }
 * }</pre>
 * {@code begin} sets up the 1.16 Sigma matrices (one Sigma unit = {@link #scaleFactor} framebuffer px, independent of
 * the 26.x GUI scale), an empty scissor stack and the alpha-test state of the context. Draw calls made outside a frame
 * are dropped with a one-time warning.
 */
public final class SigmaFrame {
    /**
     * Framebuffer-to-window pixel ratio (1.16 {@code GuiManager.scaleFactor}): 1 on Windows, 2 on Retina/HiDPI.
     * Recomputed from the window at every {@link #begin} unless {@link #scaleFactorOverride} is positive.
     */
    public static float scaleFactor = 1.0F;

    /** When positive, used instead of the window ratio (the old {@code hidpicocoa} option). */
    public static float scaleFactorOverride = -1.0F;

    private static int depth;

    private SigmaFrame() {
    }

    /**
     * Starts a Sigma pass that submits into the graphics' {@code GuiRenderState}.
     *
     * @param hudContext true for the in-game HUD pass, which starts with the alpha test the vanilla 1.16 HUD left
     *                   behind (enabled, GREATER 0.1); false for screens
     */
    public static void begin(GuiGraphicsExtractor graphics, boolean hudContext) {
        begin(graphics.guiRenderState, hudContext);
    }

    public static void begin(GuiRenderState renderState, boolean hudContext) {
        if (depth++ > 0) {
            GlState.flushBatch();
            return;
        }

        updateScaleFactor();
        GlState.beginFrame(renderState, scaleFactor, hudContext);
    }

    public static void end() {
        if (depth <= 0) {
            return;
        }

        if (--depth == 0) {
            GlState.endFrame();
        } else {
            GlState.flushBatch();
        }
    }

    public static boolean isActive() {
        return depth > 0;
    }

    /** GUI-scaled units of 26.x per Sigma pixel unit: {@code scaleFactor / guiScale}. */
    public static float guiUnitsPerSigmaUnit() {
        return scaleFactor / Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
    }

    /** Window width in Sigma units (1.16 screens got the window size in window pixels). */
    public static int getWindowWidth() {
        return Minecraft.getInstance().getWindow().getScreenWidth();
    }

    public static int getWindowHeight() {
        return Minecraft.getInstance().getWindow().getScreenHeight();
    }

    public static void updateScaleFactor() {
        if (scaleFactorOverride > 0.0F) {
            scaleFactor = scaleFactorOverride;
            return;
        }

        Window window = Minecraft.getInstance().getWindow();
        int winW = Math.max(1, window.getScreenWidth());
        int winH = Math.max(1, window.getScreenHeight());
        scaleFactor = Math.max((float) window.getWidth() / winW, (float) window.getHeight() / winH);
        if (!(scaleFactor > 0.0F)) {
            scaleFactor = 1.0F;
        }
    }
}
