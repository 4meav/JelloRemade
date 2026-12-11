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
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * GL stencil in Sigma 2D frames, 1 bit as Sigma uses it ({@code RenderUtil.initStencilBuffer} writes shapes with color
 * writes off, {@code configureStencilTest} draws where the stencil is 1).
 * <p>
 * GUI draws are rendered later by vanilla's {@code GuiRenderer}, so every stencil state that draws test against becomes
 * its own framebuffer-sized mask texture (an epoch), drawn when the Sigma frame ends; tested draws sample theirs as
 * {@code Sampler1} at {@code gl_FragCoord}. {@code glClear(GL_STENCIL_BUFFER_BIT)} starts an epoch; a write after the
 * current epoch was tested starts a new one that keeps the earlier writes. Mask writes honour the scissor and the alpha
 * test, not textures.
 */
final class GuiMasks {
    private static final class Epoch {
        final int clearValue;
        final FloatArrayList data = new FloatArrayList();
        final IntArrayList colors = new IntArrayList();
        @Nullable GpuTexture texture;
        @Nullable GpuTextureView view;
        boolean tested;

        Epoch(int clearValue) {
            this.clearValue = clearValue;
        }
    }

    private static final List<Epoch> frame = new ArrayList<>();
    private static @Nullable Epoch current;
    private static final List<GpuTexture> poolTextures = new ArrayList<>();
    private static final List<GpuTextureView> poolViews = new ArrayList<>();
    private static int poolUsed;
    private static @Nullable StagedVertexBuffer vertexBuffer;
    private static final Projection projection = new Projection();
    private static @Nullable ProjectionMatrixBuffer projectionBuffer;

    private GuiMasks() {
    }

    /** glClear(GL_STENCIL_BUFFER_BIT): a new epoch, every pixel {@code value & 1}. */
    static void clear(int value) {
        current = new Epoch(value & 1);
        frame.add(current);
    }

    /** One triangle written into the mask (GUI units, {@link SigmaGuiElement} layout per vertex). */
    static void write(float[] gx, float[] gy, int[] colors, int[] scissor, float alphaTest) {
        Epoch epoch = current;
        if (epoch == null) {
            epoch = current = new Epoch(0);
            frame.add(epoch);
        } else if (epoch.tested) {
            Epoch next = new Epoch(epoch.clearValue);
            next.data.addAll(epoch.data);
            next.colors.addAll(epoch.colors);
            frame.add(next);
            epoch = current = next;
        }

        float gs = GlState.guiScale;
        for (int k = 0; k < 3; k++) {
            epoch.data.add(gx[k]);
            epoch.data.add(gy[k]);
            epoch.data.add(0.0F);
            epoch.data.add(0.0F);
            epoch.data.add(scissor[0]);
            epoch.data.add(scissor[1]);
            epoch.data.add(scissor[2]);
            epoch.data.add(scissor[3]);
            epoch.data.add(gx[k] * gs);
            epoch.data.add(gy[k] * gs);
            epoch.data.add(alphaTest);
            epoch.colors.add(colors[k]);
        }
    }

    /** The mask that draws made now test against (drawn when the Sigma frame ends). */
    static GpuTextureView testView() {
        Epoch epoch = current;
        if (epoch == null) {
            epoch = current = new Epoch(0);
            frame.add(epoch);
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
                        GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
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
            if (frame.stream().anyMatch(e -> e.texture != null)) {
                draw();
            }
        } finally {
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
            if (epoch.texture == null || epoch.colors.isEmpty()) {
                handles.add(null);
                continue;
            }

            StagedVertexBuffer.Draw handle = buffer.appendDraw(SigmaPipelines.SIGMA_GUI_FORMAT, PrimitiveTopology.TRIANGLES);
            VertexConsumer consumer = buffer.getVertexBuilder(handle);
            float[] d = epoch.data.elements();
            for (int i = 0, o = 0; i < epoch.colors.size(); i++, o += SigmaGuiElement.STRIDE) {
                consumer.addVertex(d[o], d[o + 1], 0.0F)
                        .setColor(epoch.colors.getInt(i))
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

                RenderSystem.getDevice().createCommandEncoder().clearColorTexture(epoch.texture, new Vector4f(epoch.clearValue));
                StagedVertexBuffer.Draw handle = handles.get(i);
                StagedVertexBuffer.ExecuteInfo info = handle == null ? null : buffer.getExecuteInfo(handle);
                if (info == null) {
                    continue;
                }

                try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                        .createRenderPass(() -> "Sigma GUI stencil mask", epoch.view, Optional.empty())) {
                    RenderSystem.bindDefaultUniforms(pass);
                    pass.setUniform("DynamicTransforms", transforms);
                    pass.setPipeline(RenderSystem.getCompiledPipeline(SigmaPipelines.GUI_MASK_WRITE));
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
