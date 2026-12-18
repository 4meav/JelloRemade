package com.mentalfrostbyte.compat.gl;

import com.mentalfrostbyte.mixin.misc.PictureInPictureRendererAccessor;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionfc;
import org.joml.Vector3fc;
import net.minecraft.client.gui.GuiPipeline;

/**
 * Vanilla's GUI entity draw ({@code GuiEntityRenderer}) with an opacity: the model is drawn into its texture as vanilla
 * does, then blitted with a premultiplied colour of that alpha instead of opaque white. Used by
 * {@link GuiBridge#drawEntityState(float, float, float, EntityRenderState, float, Quaternionfc, float)} when the alpha is
 * below 1 (the Info HUD player model fading under a screen). Added by lane M7, without changes to the rest of the
 * package.
 */
public final class GuiEntityAlphaPip extends PictureInPictureRenderer<GuiEntityAlphaPip.State> {
    private static boolean registered;

    /** Registers the renderer with Fabric; called once, before the GuiRenderer exists. */
    public static void register() {
        if (!registered) {
            registered = true;
            PictureInPictureRendererRegistry.register(context -> new GuiEntityAlphaPip());
        }
    }

    @Override
    public Class<State> getRenderStateClass() {
        return State.class;
    }

    @Override
    protected void renderToTexture(State state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector) {
        Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
        Vector3fc translation = state.translation();
        poseStack.translate(translation.x(), translation.y(), translation.z());
        poseStack.rotate(state.rotation());
        Minecraft.getInstance().getEntityRenderDispatcher()
                .submit(state.renderState(), new CameraRenderState(), 0.0, 0.0, 0.0, poseStack, submitNodeCollector);
    }

    @Override
    protected void blitTexture(State state, GuiRenderState guiRenderState) {
        GpuTextureView view = ((PictureInPictureRendererAccessor) (Object) this).sigma$getTextureView();
        if (view == null) {
            return;
        }

        // The texture is premultiplied, so every channel scales by the alpha.
        int a = Math.round(Math.max(0.0F, Math.min(1.0F, state.alpha())) * 255.0F);
        int color = a << 24 | a << 16 | a << 8 | a;
        guiRenderState.addBlitToCurrentLayer(new BlitRenderState(
                GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA,
                TextureSetup.singleTexture(view, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST)),
                state.pose(), state.x0(), state.y0(), state.x1(), state.y1(), 0.0F, 1.0F, 1.0F, 0.0F, color,
                state.scissorArea(), null));
    }

    @Override
    protected float getTranslateY(int height, int guiScale) {
        return height / 2.0F;
    }

    @Override
    protected String getTextureLabel() {
        return "sigma_entity";
    }

    /** As vanilla's {@code GuiEntityRenderState} (no camera override), plus the alpha. */
    public record State(EntityRenderState renderState, Vector3fc translation, Quaternionfc rotation, int x0, int y0,
                        int x1, int y1, float scale, float alpha, @Nullable ScreenRectangle scissorArea,
                        @Nullable ScreenRectangle bounds) implements PictureInPictureRenderState {
    }
}
