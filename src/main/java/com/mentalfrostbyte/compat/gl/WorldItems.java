package com.mentalfrostbyte.compat.gl;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.renderer.RenderPassLayouts;

/**
 * Items drawn in world mode (R5, 1.16 {@code drawItem} on a billboard): 1.16 flattened the item into the billboard
 * plane (z scale 0, depth func ALWAYS), so it is the item's GUI image on a quad. Each item of a world frame is drawn
 * into its own square texture, kept between frames and redrawn only when its model or size changes.
 */
final class WorldItems {
    private static final List<Slot> SLOTS = new ArrayList<>();
    private static long frame = -1;
    private static int used;

    private WorldItems() {
    }

    /** The item drawn into a {@code size} px square texture (v = 1 at the top of the image). */
    static GpuTextureView draw(TrackingItemStackRenderState item, int size, long worldFrame) {
        if (frame != worldFrame) {
            frame = worldFrame;
            used = 0;
        }

        if (used == SLOTS.size()) {
            SLOTS.add(new Slot(SLOTS.size()));
        }

        return SLOTS.get(used++).draw(item, size);
    }

    private static final class Slot {
        private final int index;
        private final Projection projection = new Projection();
        private final SubmitNodeStorage submitNodeStorage = new SubmitNodeStorage();
        private @Nullable ProjectionMatrixBuffer projectionBuffer;
        private @Nullable GpuTexture color;
        private @Nullable GpuTextureView colorView;
        private @Nullable GpuTexture depth;
        private @Nullable GpuTextureView depthView;
        private @Nullable Object drawnIdentity;

        Slot(int index) {
            this.index = index;
        }

        GpuTextureView draw(TrackingItemStackRenderState item, int size) {
            boolean resize = this.color == null || this.color.getWidth(0) != size;
            if (!resize && !item.isAnimated() && item.getModelIdentity().equals(this.drawnIdentity)) {
                return this.colorView;
            }

            GpuDevice device = RenderSystem.getDevice();
            if (resize) {
                this.close();
                this.color = device.createTexture(() -> "Sigma world item " + this.index,
                        GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                        GpuFormat.RGBA8_UNORM, size, size, 1, 1);
                this.colorView = device.createTextureView(this.color);
                this.depth = device.createTexture(() -> "Sigma world item depth " + this.index,
                        GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_RENDER_ATTACHMENT, GpuFormat.D32_FLOAT, size, size, 1, 1);
                this.depthView = device.createTextureView(this.depth);
            }

            if (this.projectionBuffer == null) {
                this.projectionBuffer = new ProjectionMatrixBuffer("Sigma world item " + this.index);
            }

            device.createCommandEncoder().clearColorAndDepthTextures(this.color, GuiRenderer.CLEAR_COLOR, this.depth, 0.0);
            this.projection.setupOrtho(-1000.0F, 1000.0F, size, size, true);
            Minecraft mc = Minecraft.getInstance();
            GpuBufferSlice levelProjection = RenderSystem.getProjectionMatrixBuffer();
            ProjectionType levelProjectionType = RenderSystem.getProjectionType();
            Matrix4fStack modelView = RenderSystem.getModelViewStack();
            modelView.pushMatrix();
            modelView.identity();
            RenderSystem.setProjectionMatrix(this.projectionBuffer.getBuffer(this.projection), ProjectionType.ORTHOGRAPHIC);
            try {
                // As the GUI item picture-in-picture: the model (y up, unit size, centred) fills the texture.
                PoseStack poseStack = new PoseStack();
                poseStack.translate(size / 2.0F, size / 2.0F, 0.0F);
                poseStack.scale(size, size, -size);
                poseStack.scale(1.0F, -1.0F, -1.0F);
                mc.gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_FLAT);
                item.submit(poseStack, this.submitNodeStorage, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
                try (FeatureRenderDispatcher.PreparedFrame prepared = mc.gameRenderer.featureRenderDispatcher().prepareFrame(this.submitNodeStorage);
                     RenderPass renderPass = device.createCommandEncoder()
                             .createRenderPass(() -> "Sigma world item", RenderPassLayouts.COLOR_DEPTH, this.colorView, Optional.empty(), this.depthView, OptionalDouble.empty())) {
                    RenderSystem.bindDefaultUniforms(renderPass);
                    FeatureRenderDispatcher.renderAllFeatures(renderPass, prepared);
                }
            } finally {
                modelView.popMatrix();
                if (levelProjection != null) {
                    RenderSystem.setProjectionMatrix(levelProjection, levelProjectionType);
                }

                mc.gameRenderer.lighting().setupFor(Lighting.Entry.LEVEL);
            }

            this.drawnIdentity = item.getModelIdentity();
            return this.colorView;
        }

        private void close() {
            if (this.colorView != null) {
                this.colorView.close();
                this.color.close();
                this.depthView.close();
                this.depth.close();
            }

            this.color = null;
            this.colorView = null;
            this.depth = null;
            this.depthView = null;
            this.drawnIdentity = null;
        }
    }
}
