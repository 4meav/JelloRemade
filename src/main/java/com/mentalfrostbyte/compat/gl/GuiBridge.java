package com.mentalfrostbyte.compat.gl;

import com.mentalfrostbyte.compat.pipeline.SigmaPipelines;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.gui.pip.GuiEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Vanilla GUI content drawn from inside a Sigma 2D frame, placed with the current Sigma matrices and scissor.
 * Submitted after the Sigma geometry drawn so far, so Sigma drawing before it stays below and drawing after it on top.
 */
public final class GuiBridge {
    /** Full-bright, as 1.16's {@code renderEntityStatic(..., 15728880)}. */
    private static final int FULL_BRIGHT = 15728880;

    private GuiBridge() {
    }

    /**
     * The 1.16 GUI entity draw ({@code InfoHUD.drawEntityOnScreen}): feet at ({@code x}, {@code y}), {@code scale}
     * units per block, the entity as it is in the world (its own body and head rotation), seen with no camera rotation.
     *
     * @param x     feet x in the current modelview (Sigma units)
     * @param y     feet y in the current modelview
     * @param scale units per block in the current modelview
     */
    public static void drawEntity(float x, float y, float scale, LivingEntity entity) {
        if (GlState.target == null) {
            GlState.warnOnce("entity-outside-frame", "drawEntityOnScreen outside a Sigma 2D frame dropped");
            return;
        }

        GlState.flushBatch();
        Vector3f feet = GlState.modelview.transformPosition(x, y, 0.0F, new Vector3f());
        Vector3f unit = GlState.modelview.transformDirection(1.0F, 0.0F, 0.0F, new Vector3f());
        float size = scale * unit.length();
        if (!(size > 0.0F)) {
            return;
        }

        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        EntityRenderState state = dispatcher.getRenderer(entity).createRenderState(entity, 1.0F);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        state.lightCoords = FULL_BRIGHT;

        // A box around the model with room for held items and poses; the model is placed inside it by translation.
        float height = Math.max(entity.getBbHeight(), 1.0F) * size;
        int x0 = (int) Math.floor(feet.x - height);
        int x1 = (int) Math.ceil(feet.x + height);
        int y0 = (int) Math.floor(feet.y - height * 1.5F);
        int y1 = (int) Math.ceil(feet.y + height * 0.5F);
        float centerX = (x0 + x1) / 2.0F;
        float centerY = (y0 + y1) / 2.0F;
        // The picture-in-picture renderer scales by size and puts the origin at the box centre (y down), then rotates
        // the model upright, as 1.16's scale(1, 1, -1) + ZP 180.
        Vector3f translation = new Vector3f((feet.x - centerX) / size, (feet.y - centerY) / size, 0.0F);
        Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI);
        GlState.target.addPicturesInPictureState(
                new GuiEntityRenderState(state, translation, rotation, null, x0, y0, x1, y1, size, scissor()));
    }

    /**
     * 1.16 {@code Framebuffer.framebufferRender(width, height)}: the render target drawn over the whole window, opaque,
     * clipped by the current scissor, with the GL state changes it made (blend, alpha test, lighting and depth test
     * off, texture on, color white, nothing bound, framebuffer-sized ortho projection and a fresh modelview).
     */
    public static void drawRenderTarget(GpuTextureView view) {
        if (GlState.target == null) {
            GlState.warnOnce("render-target-outside-frame", "framebufferRender outside a Sigma 2D frame dropped");
            return;
        }

        GlState.flushBatch();
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        float w = (float) GlState.framebufferWidth / GlState.guiScale;
        float h = (float) GlState.framebufferHeight / GlState.guiScale;
        // Render target rows start at the bottom: v = 1 at the top of the window.
        GlState.emitExternalQuad(SigmaPipelines.gui(true, false), view, sampler, 0.0F, 0.0F, w, h, 0.0F, 1.0F, 1.0F, 0.0F,
                GlState.ALPHA_TEST_OFF);
        GlState.flushBatch();

        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        GL11.glOrtho(0.0, GlState.framebufferWidth, GlState.framebufferHeight, 0.0, 1000.0, 3000.0);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        GL11.glTranslatef(0.0F, 0.0F, -2000.0F);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_COLOR_MATERIAL);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        GL11.glDepthMask(true);
        GL11.glColorMask(true, true, true, true);
        RenderSystem116.syncCacheWithState();
    }

    /** The GL scissor in GUI units, or null when the scissor test is off. */
    private static @Nullable ScreenRectangle scissor() {
        if (!GlState.scissorTest) {
            return null;
        }

        int[] r = GlState.scissorRect();
        float gs = GlState.guiScale;
        int x0 = (int) Math.floor(r[0] / gs);
        int y0 = (int) Math.floor(r[1] / gs);
        int x1 = (int) Math.ceil(r[2] / gs);
        int y1 = (int) Math.ceil(r[3] / gs);
        return new ScreenRectangle(x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0));
    }
}
