package com.mentalfrostbyte.compat.gl;

import com.mentalfrostbyte.compat.pipeline.SigmaPipelines;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.renderer.RenderPassLayouts;

/**
 * GL stencil in Sigma 2D frames, 1 bit as Sigma uses it ({@code RenderUtil.initStencilBuffer} writes shapes with color
 * writes off, {@code configureStencilTest} draws where the stencil is 1).
 * <p>
 * GUI draws are rendered later by vanilla's {@code GuiRenderer}, so every stencil state that draws test against becomes
 * its own framebuffer-sized mask texture (an epoch), drawn when the Sigma frame ends; tested draws sample theirs as
 * {@code Sampler1} at {@code gl_FragCoord}. {@code glClear(GL_STENCIL_BUFFER_BIT)} starts an epoch; a write after the
 * current epoch was tested starts a new one that keeps the earlier writes: its mask starts as a copy of the tested one
 * (writes only ever set the mask, so that equals drawing them again). Mask writes honour the scissor and the alpha test,
 * not textures.
 */
final class GuiMasks {
    private static final class Epoch {
        int clearValue;
        /** The tested epoch whose mask this one starts from, or null to start from {@link #clearValue}. */
        @Nullable Epoch parent;
        /** This epoch's own writes, {@link SigmaGuiElement#STRIDE} floats and one color per vertex. */
        float[] data = new float[SigmaGuiElement.STRIDE * 96];
        int[] colors = new int[96];
        int count;
        @Nullable GpuTexture texture;
        @Nullable GpuTextureView view;
        boolean tested;
    }

    private static final List<Epoch> frame = new ArrayList<>();
    /** Epochs of earlier frames, reused with their lists' capacity. */
    private static final List<Epoch> spare = new ArrayList<>();
    private static @Nullable Epoch current;
    private static final List<GpuTexture> poolTextures = new ArrayList<>();
    private static final List<GpuTextureView> poolViews = new ArrayList<>();
    private static int poolUsed;
    private static @Nullable StagedVertexBuffer vertexBuffer;
    private static final Projection projection = new Projection();
    private static @Nullable ProjectionMatrixBuffer projectionBuffer;

    private GuiMasks() {
    }

    private static Epoch newEpoch(int clearValue) {
        Epoch epoch = spare.isEmpty() ? new Epoch() : spare.removeLast();
        epoch.clearValue = clearValue;
        epoch.parent = null;
        epoch.count = 0;
        epoch.texture = null;
        epoch.view = null;
        epoch.tested = false;
        frame.add(epoch);
        return epoch;
    }

    /** glClear(GL_STENCIL_BUFFER_BIT): a new epoch, every pixel {@code value & 1}. */
    static void clear(int value) {
        current = newEpoch(value & 1);
    }

    /** One triangle written into the mask (GUI units, {@link SigmaGuiElement} layout per vertex). */
    static void write(float[] gx, float[] gy, int[] colors, int[] scissor, float alphaTest) {
        Epoch epoch = current;
        if (epoch == null) {
            epoch = current = newEpoch(0);
        } else if (epoch.tested) {
            Epoch next = newEpoch(epoch.clearValue);
            next.parent = epoch;
            epoch = current = next;
        }

        if (epoch.count + 3 > epoch.colors.length) {
            int capacity = Math.max(epoch.count + 3, epoch.colors.length * 2);
            epoch.colors = Arrays.copyOf(epoch.colors, capacity);
            epoch.data = Arrays.copyOf(epoch.data, capacity * SigmaGuiElement.STRIDE);
        }

        float gs = GlState.guiScale;
        float[] d = epoch.data;
        for (int k = 0, o = epoch.count * SigmaGuiElement.STRIDE; k < 3; k++, o += SigmaGuiElement.STRIDE) {
            d[o] = gx[k];
            d[o + 1] = gy[k];
            d[o + 2] = 0.0F;
            d[o + 3] = 0.0F;
            d[o + 4] = scissor[0];
            d[o + 5] = scissor[1];
            d[o + 6] = scissor[2];
            d[o + 7] = scissor[3];
            d[o + 8] = gx[k] * gs;
            d[o + 9] = gy[k] * gs;
            d[o + 10] = alphaTest;
            epoch.colors[epoch.count + k] = colors[k];
        }

        epoch.count += 3;
    }

    /** The mask that draws made now test against (drawn when the Sigma frame ends). */
    static GpuTextureView testView() {
        Epoch epoch = current;
        if (epoch == null) {
            epoch = current = newEpoch(0);
        }

        epoch.tested = true;
        if (epoch.view == null) {
            int index = poolUsed++;
            int w = GlState.framebufferWidth, h = GlState.framebufferHeight;
            if (index < poolTextures.size() && (poolTextures.get(index).getWidth(0) != w || poolTextures.get(index).getHeight(0) != h)) {
                poolViews.get(index).close();
                poolTextures.get(index).close();
                poolTextures.remove(index);
                poolViews.remove(index);
            }

            if (index >= poolTextures.size()) {
                GpuTexture texture = RenderSystem.getDevice().createTexture("Sigma GUI stencil mask " + index,
                        GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST
                                | GpuTexture.USAGE_COPY_SRC,
                        GpuFormat.RGBA8_UNORM, w, h, 1, 1);
                poolTextures.add(index, texture);
                poolViews.add(index, RenderSystem.getDevice().createTextureView(texture));
            }

            epoch.texture = poolTextures.get(index);
            epoch.view = poolViews.get(index);
        }

        return epoch.view;
    }

    /** End of a Sigma 2D frame: draws every tested epoch into its mask texture. */
    static void render() {
        try {
            for (Epoch epoch : frame) {
                if (epoch.texture != null) {
                    draw();
                    break;
                }
            }
        } finally {
            for (Epoch epoch : frame) {
                epoch.parent = null;
            }

            spare.addAll(frame);
            frame.clear();
            current = null;
        }
    }

    /** After vanilla drew the GUI: the mask textures can be reused. */
    static void endOfFrame() {
        poolUsed = 0;
    }

    private static void draw() {
        StagedVertexBuffer buffer = vertexBuffer;
        if (buffer == null) {
            buffer = vertexBuffer = new StagedVertexBuffer(() -> "Sigma GUI stencil masks", 16384);
        }

        List<StagedVertexBuffer.@Nullable Draw> handles = new ArrayList<>(frame.size());
        for (Epoch epoch : frame) {
            if (epoch.texture == null || epoch.count == 0) {
                handles.add(null);
                continue;
            }

            StagedVertexBuffer.Draw handle = buffer.appendDraw(SigmaPipelines.SIGMA_GUI_FORMAT, PrimitiveTopology.TRIANGLES);
            VertexConsumer consumer = buffer.getVertexBuilder(handle);
            float[] d = epoch.data;
            for (int i = 0, o = 0; i < epoch.count; i++, o += SigmaGuiElement.STRIDE) {
                consumer.addVertex(d[o], d[o + 1], 0.0F)
                        .setColor(epoch.colors[i])
                        .setUv(d[o + 2], d[o + 3])
                        .setUv1((int) d[o + 4], (int) d[o + 5])
                        .setUv2((int) d[o + 6], (int) d[o + 7])
                        .setUv3(d[o + 8], d[o + 9])
                        .setLineWidth(d[o + 10]);
            }

            handles.add(handle);
        }

        buffer.upload();
        if (projectionBuffer == null) {
            projectionBuffer = new ProjectionMatrixBuffer("Sigma GUI stencil mask");
        }

        // The GuiRenderer's own projection and transform, so mask texels line up with the GUI pass's fragments.
        projection.setupOrtho(1000.0F, 11000.0F, (float) GlState.framebufferWidth / GlState.guiScale,
                (float) GlState.framebufferHeight / GlState.guiScale, true);
        GpuBufferSlice savedProjection = RenderSystem.getProjectionMatrixBuffer();
        ProjectionType savedType = RenderSystem.getProjectionType();
        RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(projection), ProjectionType.ORTHOGRAPHIC);
        try {
            GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f().setTranslation(0.0F, 0.0F, -11000.0F));
            for (int i = 0; i < frame.size(); i++) {
                Epoch epoch = frame.get(i);
                if (epoch.texture == null || epoch.view == null) {
                    continue;
                }

                // The parent was tested, so it has a mask, drawn earlier in this loop.
                Epoch parent = epoch.parent;
                if (parent != null && parent.texture != null) {
                    RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(parent.texture, epoch.texture, 0, 0, 0, 0, 0,
                            epoch.texture.getWidth(0), epoch.texture.getHeight(0));
                } else {
                    RenderSystem.getDevice().createCommandEncoder().clearColorTexture(epoch.texture, new Vector4f(epoch.clearValue));
                }

                StagedVertexBuffer.Draw handle = handles.get(i);
                StagedVertexBuffer.ExecuteInfo info = handle == null ? null : buffer.getExecuteInfo(handle);
                if (info == null) {
                    continue;
                }

                try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                        .createRenderPass(() -> "Sigma GUI stencil mask", RenderPassLayouts.COLOR_ONLY, epoch.view, Optional.empty())) {
                    RenderSystem.bindDefaultUniforms(pass);
                    pass.setUniform("DynamicTransforms", transforms);
                    pass.setPipeline(RenderSystem.getCompiledPipeline(SigmaPipelines.GUI_MASK_WRITE, pass.activeSubpass()));
                    pass.setVertexBuffer(0, info.vertexBuffer().slice());
                    pass.setIndexBuffer(info.indexBuffer(), info.indexType());
                    pass.drawIndexed(info.indexCount(), 1, info.firstIndex(), info.baseVertex(), 0);
                }
            }
        } finally {
            if (savedProjection != null) {
                RenderSystem.setProjectionMatrix(savedProjection, savedType);
            }

            buffer.endFrame();
        }
    }
}
