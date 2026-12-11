package com.mentalfrostbyte.compat.gl;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import org.jetbrains.annotations.Nullable;

/**
 * An item drawn into the GUI at its exact on-screen size, like 1.16's {@code renderItemIntoGUI} under Sigma's scaled
 * matrix (vanilla's GUI items are drawn at 16 units and would be magnified). Every item has its own texture (Fabric
 * pools picture-in-picture renderers per element) and is redrawn only when its model or placement changes.
 */
public final class GuiItemPip extends PictureInPictureRenderer<GuiItemPip.State> {
    private static boolean registered;
    private @Nullable Object drawnIdentity;
    private float drawnX = Float.NaN;
    private float drawnY = Float.NaN;
    private float drawnWidth = Float.NaN;
    private float drawnHeight = Float.NaN;

    /** Registers the renderer with Fabric; called once, before the first GUI frame. */
    public static void register() {
        if (!registered) {
            registered = true;
            PictureInPictureRendererRegistry.register(context -> new GuiItemPip());
        }
    }

    @Override
    public Class<State> getRenderStateClass() {
        return State.class;
    }

    @Override
    protected void renderToTexture(State state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector) {
        // The texture origin is its centre, in GUI units, y down. The model (y up, unit size, centred) is scaled to the
        // item's size and flipped upright, as 1.16's translate(8, 8) scale(1, -1, 1) scale(16) under Sigma's scale.
        poseStack.translate(state.offsetX(), state.offsetY(), 0.0F);
        poseStack.scale(state.width(), state.height(), (state.width() + state.height()) / 2.0F);
        poseStack.scale(1.0F, -1.0F, -1.0F);
        // Sigma set up flat GUI lighting before renderItemIntoGUI, which keeps it for block models too.
        Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_FLAT);
        state.item().submit(poseStack, submitNodeCollector, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
        this.drawnIdentity = state.item().getModelIdentity();
        this.drawnX = state.offsetX();
        this.drawnY = state.offsetY();
        this.drawnWidth = state.width();
        this.drawnHeight = state.height();
    }

    @Override
    protected boolean textureIsReadyToBlit(State state) {
        return !state.item().isAnimated()
                && state.item().getModelIdentity().equals(this.drawnIdentity)
                && state.offsetX() == this.drawnX
                && state.offsetY() == this.drawnY
                && state.width() == this.drawnWidth
                && state.height() == this.drawnHeight;
    }

    @Override
    protected float getTranslateY(int height, int guiScale) {
        return height / 2.0F;
    }

    @Override
    protected String getTextureLabel() {
        return "sigma_item";
    }

    /**
     * One item: its texture covers {@code x0..x1, y0..y1} (whole GUI units, so texture and framebuffer pixels line up);
     * the item is {@code width x height} GUI units, centred {@code offsetX, offsetY} from the texture centre.
     */
    public record State(TrackingItemStackRenderState item, int x0, int y0, int x1, int y1,
                        float offsetX, float offsetY, float width, float height,
                        @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds)
            implements PictureInPictureRenderState {
        @Override
        public float scale() {
            return 1.0F;
        }
    }
}
