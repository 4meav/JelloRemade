package com.mentalfrostbyte.compat.gl;

import com.mentalfrostbyte.Client;
import com.mojang.blaze3d.platform.Window;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix4f;
import org.slf4j.Logger;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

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
 * <p>
 * World mode ({@link #beginWorld}/{@link #endWorld}, run by {@link #runWorldPass}) is the 1.16 {@code EventRender3D}
 * pass: GL calls draw camera-relative world geometry into the level instead.
 */
public final class SigmaFrame {
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * Framebuffer-to-window pixel ratio (1.16 {@code GuiManager.scaleFactor}): 1 on Windows, 2 on Retina/HiDPI.
     * Recomputed from the window at every {@link #begin} unless {@link #scaleFactorOverride} is positive.
     */
    public static float scaleFactor = 1.0F;

    /** When positive, used instead of the window ratio (the old {@code hidpicocoa} option). */
    public static float scaleFactorOverride = -1.0F;

    private static int depth;
    /** The running pass's extractor, for UI 6 drawing inside it. */
    private static GuiGraphicsExtractor extractor;

    private SigmaFrame() {
    }

    /**
     * Starts a Sigma pass that submits into the graphics' {@code GuiRenderState}.
     *
     * @param hudContext true for the in-game HUD pass, which starts with the alpha test the vanilla 1.16 HUD left
     *                   behind (enabled, GREATER 0.1); false for screens
     */
    public static void begin(GuiGraphicsExtractor graphics, boolean hudContext) {
        extractor = graphics;
        begin(graphics.guiRenderState, hudContext);
    }

    /** The extractor of the running pass, or null outside one. UI 6 draws into it, after {@link #flush()}. */
    public static GuiGraphicsExtractor graphics() {
        return depth > 0 ? extractor : null;
    }

    /** Submits what the pass has drawn so far, so later submissions through {@link #graphics()} land on top. */
    public static void flush() {
        if (depth > 0) {
            GlState.flushBatch();
        }
    }

    /** The pass's scissor as {@code {x0, y0, x1, y1}} in framebuffer px from the top left, or null when nothing is clipped. */
    public static int[] clip() {
        return depth > 0 && GlState.scissorTest ? GlState.scissorRect().clone() : null;
    }

    /**
     * The pass's current transform for 2D, {@code {scaleX, scaleY, shiftX, shiftY}} in window pixels: over the frame's own,
     * except that a {@link #scaleFactorOverride} (a page of the Jello Hub on a big screen) counts as part of it.
     */
    public static float[] transform() {
        float[] m = new float[16];
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, m);
        float base = windowRatio() / Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
        return new float[]{m[0] / base, m[5] / base, m[12] / base, m[13] / base};
    }

    public static void begin(GuiRenderState renderState, boolean hudContext) {
        if (depth++ > 0) {
            GlState.flushBatch();
            return;
        }

        updateScaleFactor();
        GlState.beginFrame(renderState, scaleFactor, hudContext);
        if (!hudContext) {
            FramebufferReadback.onScreenFrame();
        }
    }

    /** Called once per frame after vanilla drew the GUI (frame readback for {@code glReadPixels}). */
    public static void afterGuiRendered() {
        GuiMasks.endOfFrame();
        GlState.recycleBatchStorage();
        FramebufferReadback.afterGui();
    }

    public static void end() {
        if (depth <= 0) {
            return;
        }

        if (--depth == 0) {
            GlState.endFrame();
            extractor = null;
        } else {
            GlState.flushBatch();
        }
    }

    public static boolean isActive() {
        return depth > 0;
    }

    // ---------------------------------------------------------------- world mode

    private static final List<Runnable> worldPassListeners = new CopyOnWriteArrayList<>();
    private static final List<Runnable> afterWorldPass = new java.util.ArrayList<>();
    private static boolean worldActive;
    private static final Matrix4f worldMatrix = new Matrix4f();
    private static final Matrix4f worldViewRotation = new Matrix4f();

    /**
     * Registers code to run in every world pass (the 1.16 {@code EventRender3D} point: end of the main level pass,
     * before the hand), inside a world frame. The event bridge registers {@code EventRender3D} dispatch here.
     */
    public static void addWorldPassListener(Runnable listener) {
        worldPassListeners.add(listener);
    }

    /**
     * Runs the world pass. Called by {@code mixin.render.GameRendererMixin} with the level's projection and camera rotation.
     * Skipped without a level or player, or when {@code Client.dontRenderHand} is set, as in 1.16.
     */
    public static void runWorldPass(Matrix4f levelProjection, Matrix4f viewRotation, float depthFar) {
        Minecraft mc = Minecraft.getInstance();
        if (worldPassListeners.isEmpty() || worldActive || depth > 0 || mc.level == null || mc.player == null || Client.dontRenderHand) {
            return;
        }

        beginWorld(levelProjection, viewRotation, depthFar);
        try {
            for (Runnable listener : worldPassListeners) {
                try {
                    listener.run();
                } catch (RuntimeException e) {
                    LOGGER.error("Sigma world pass listener failed", e);
                }
            }
        } finally {
            endWorld();
        }
    }

    /**
     * Starts a world frame: GL calls draw into the level (camera-relative world space) until {@link #endWorld}. The
     * initial state is 1.16's around {@code EventRender3D}: modelview = camera rotation only, projection = the level
     * projection, depth test off, no depth write. {@code glGetFloatv}/{@code glGetIntegerv} return the world matrices
     * and viewport, so {@code RenderUtil.worldToScreen} works inside it.
     *
     * @param levelProjection the projection the level was drawn with (26.x conventions, view bobbing included)
     * @param viewRotation    the camera rotation (26.x {@code CameraRenderState.viewRotationMatrix})
     * @param depthFar        the camera's far plane ({@code CameraRenderState.depthFar})
     */
    public static void beginWorld(Matrix4f levelProjection, Matrix4f viewRotation, float depthFar) {
        if (worldActive || depth > 0) {
            throw new IllegalStateException("Sigma world frame started inside another Sigma frame");
        }

        worldActive = true;
        worldViewRotation.set(viewRotation);
        levelProjection.mul(viewRotation, worldMatrix);
        GlState.beginWorldFrame(levelProjection, viewRotation, depthFar);
    }

    /** Camera-relative world position to 26.x clip space, for this world frame. */
    public static Matrix4f worldMatrix(Matrix4f dest) {
        return dest.set(worldMatrix);
    }

    /** The camera rotation of this world frame (world to view). */
    public static Matrix4f worldViewRotation(Matrix4f dest) {
        return dest.set(worldViewRotation);
    }

    /**
     * Runs {@code passes}, another renderer's render passes, when this world frame is drawn: after the GL draws made so
     * far and before those made later. Only inside a world frame.
     */
    public static void drawInWorldPass(Runnable passes) {
        if (worldActive) {
            GlWorld.external(passes);
        }
    }

    /**
     * The silhouettes vanilla drew into its entity outline target this frame (alpha set where a glowing entity is);
     * clear when it drew none. Only while the world frame is drawn.
     */
    public static GpuTextureView entitySilhouettes() {
        return GlWorld.currentSilhouettes();
    }

    public static void endWorld() {
        if (!worldActive) {
            return;
        }

        worldActive = false;
        try {
            GlState.endWorldFrame();
        } finally {
            for (Runnable task : afterWorldPass) {
                try {
                    task.run();
                } catch (RuntimeException e) {
                    LOGGER.error("Sigma after-world-pass task failed", e);
                }
            }

            afterWorldPass.clear();
        }
    }

    /**
     * Runs {@code task} once, after this world frame's drawing has been submitted (1.16 {@code @LowestPriority}
     * {@code EventRender3D} listeners saw the other listeners' drawing in the framebuffer). Only inside a world frame.
     */
    public static void afterWorldPass(Runnable task) {
        if (worldActive) {
            afterWorldPass.add(task);
        }
    }

    public static boolean isWorldActive() {
        return worldActive;
    }

    /**
     * R4: while the GL stencil test is enabled in this world frame, stencil tests read the silhouettes vanilla drew
     * into its entity outline target this frame (entities that glow) instead of the stencil mask. Reset when
     * {@code GL_STENCIL_TEST} is disabled and at the end of the world frame. Without glowing entities in view the
     * silhouette mask is empty.
     */
    public static void useEntityOutlineMask() {
        if (worldActive) {
            GlWorld.entityMaskSource = true;
        }
    }

    /** Called by {@code mixin.render.LevelRendererMixin} once vanilla drew the entity silhouettes for this frame. */
    public static void onEntityOutlineDrawn(GpuTexture outlineColor) {
        GlWorld.captureEntityOutline(outlineColor);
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

        scaleFactor = windowRatio();
    }

    private static float windowRatio() {
        Window window = Minecraft.getInstance().getWindow();
        int winW = Math.max(1, window.getScreenWidth());
        int winH = Math.max(1, window.getScreenHeight());
        float ratio = Math.max((float) window.getWidth() / winW, (float) window.getHeight() / winH);
        return ratio > 0.0F ? ratio : 1.0F;
    }
}
