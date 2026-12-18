package com.mentalfrostbyte.compat.gl;

import com.mentalfrostbyte.compat.pipeline.SigmaPipelines;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.renderer.RenderPassLayouts;

/**
 * World mode of the GL 1.x state machine: draws made inside {@code EventRender3D} go to the main render target, in
 * the level's projection, instead of the GUI.
 * <p>
 * <b>Internal to the compat layer.</b> Vertices are transformed on the CPU to clip space; wide lines and points are
 * expanded there in framebuffer pixels (as GL did), after clipping against the camera plane. Draws keep their order
 * and run in one render pass at the end of the world frame.
 * <p>
 * Code sees GL conventions: {@code glGetFloatv(GL_PROJECTION_MATRIX)} returns the level projection with 1.16's depth
 * range (-1..1, near 0.05), so {@code worldToScreen} gives 1.16 window depths. The draw path maps it back to the 26.x
 * projection (reverse Z) with {@link #toRenderClip}, and maps depth functions the same way.
 */
final class GlWorld {
    /** Floats per vertex: clip x, y, z, w, u, v, packed alpha test. */
    private static final int STRIDE = 7;

    /** Lines and points are clipped to this clip-space w (the camera plane) before their screen-space expansion. */
    private static final float MIN_W = 1.0E-3F;

    static boolean active;

    /** Maps clip coordinates of the GL-convention projection to the 26.x projection. */
    private static final Matrix4f toRenderClip = new Matrix4f();
    private static final Matrix4f clipMatrix = new Matrix4f();
    private static final Vector4f scratch = new Vector4f();
    private static int framebufferWidth = 1;
    private static int framebufferHeight = 1;

    private static final List<Draw> draws = new ArrayList<>();
    private static @Nullable Draw current;
    private static @Nullable StagedVertexBuffer vertexBuffer;

    private GlWorld() {
    }

    /** Draws of earlier frames, reused with their arrays' capacity; the first {@link #drawsUsed} are this frame's. */
    private static final List<Draw> drawPool = new ArrayList<>();
    private static int drawsUsed;
    /** Clip coordinates of one submit, 4 floats per vertex. */
    private static float[] clipScratch = new float[4 * 64];
    private static final float[] lineP = new float[4], lineQ = new float[4];

    private static final class Draw {
        @Nullable RenderPipeline pipeline;
        @Nullable GpuTextureView view;
        @Nullable GpuSampler sampler;
        int maskKind;
        /** For mask tests: test against the entity silhouettes instead of the stencil mask. */
        boolean entityMask;
        /** A mask clear instead of geometry: the value to clear to, or -1. */
        int clearValue;
        /** Another renderer's passes instead of geometry ({@link #external}). */
        @Nullable Runnable external;
        float[] data = new float[STRIDE * 96];
        int[] colors = new int[96];
        int count;
    }

    /** A draw from the pool, appended to this frame's. */
    private static Draw newDraw(@Nullable RenderPipeline pipeline, @Nullable GpuTextureView view, @Nullable GpuSampler sampler,
                                int maskKind, boolean entityMask, int clearValue) {
        if (drawsUsed == drawPool.size()) {
            drawPool.add(new Draw());
        }

        Draw draw = drawPool.get(drawsUsed++);
        draw.pipeline = pipeline;
        draw.view = view;
        draw.sampler = sampler;
        draw.maskKind = maskKind;
        draw.entityMask = entityMask;
        draw.clearValue = clearValue;
        draw.external = null;
        draw.count = 0;
        draws.add(draw);
        return draw;
    }

    /** Forgets this frame's draws; their pool entries are reused. */
    private static void clearDraws() {
        for (Draw draw : draws) {
            draw.pipeline = null;
            draw.view = null;
            draw.sampler = null;
            draw.external = null;
        }

        draws.clear();
        drawsUsed = 0;
    }

    /** Runs {@code passes} (another renderer's render passes) between this frame's draws, in call order. */
    static void external(Runnable passes) {
        newDraw(null, null, null, SigmaPipelines.MASK_NONE, false, -1).external = passes;
        current = null;
    }

    // ---------------------------------------------------------------- stencil emulation
    //
    // GL stencil (1 bit, as Sigma uses it) becomes a mask texture the size of the framebuffer. With color writes off
    // and a REPLACE-with-1 stencil op, draws go into the mask; with color writes on and an EQUAL/NOTEQUAL stencil func,
    // draws test their fragment against it. glClear(GL_STENCIL_BUFFER_BIT) clears it.

    /** Draw nothing: color writes off and no mask write. */
    static final int SKIP = -1;
    /** Packed into the alpha-test float, times 32: pass where the mask is set / clear. */
    static final int TEST_SET = 1, TEST_CLEAR = 2;
    /** A draw into the mask. */
    static final int WRITE = 3;

    private static @Nullable GpuTexture maskTexture;
    private static @Nullable GpuTextureView maskView;
    private static int clearStencil;

    /**
     * Entity silhouette mask (R4): while set, stencil tests read the silhouettes vanilla drew into its entity outline
     * target this frame (glowing entities), copied before the outline post effect turns them into edges.
     */
    static boolean entityMaskSource;
    private static @Nullable GpuTexture silhouetteTexture;
    private static @Nullable GpuTextureView silhouetteView;
    private static long silhouetteFrame = -1;
    private static long worldFrame;

    // ================================================================ frame

    /**
     * Starts a world frame.
     *
     * @param levelProjection the projection the level was drawn with (26.x conventions, view bobbing included)
     * @param depthFar        the camera's far plane (the level projection is built with near 0.05 and this far)
     * @return the GL-convention projection code should see
     */
    static Matrix4f begin(Matrix4f levelProjection, float depthFar, int fbWidth, int fbHeight) {
        boolean zZeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
        float fov = (float) Math.toRadians(70.0);
        // The level projection is setPerspective(fov, aspect, depthFar, 0.05, zZeroToOne) (reverse Z), times the view
        // bobbing. Only the depth row differs from GL's, so this conversion does not depend on fov or aspect.
        Matrix4f renderPerspective = new Matrix4f().setPerspective(fov, 1.0F, depthFar, 0.05F, zZeroToOne);
        Matrix4f glPerspective = new Matrix4f().setPerspective(fov, 1.0F, 0.05F, depthFar, false);
        Matrix4f toGlClip = glPerspective.mul(renderPerspective.invert(new Matrix4f()), new Matrix4f());
        toRenderClip.set(toGlClip).invert();
        framebufferWidth = Math.max(1, fbWidth);
        framebufferHeight = Math.max(1, fbHeight);
        clearDraws();
        current = null;
        entityMaskSource = false;
        active = true;
        return toGlClip.mul(levelProjection, new Matrix4f());
    }

    static void end() {
        active = false;
        current = null;
        entityMaskSource = false;
        try {
            if (!draws.isEmpty()) {
                execute();
            }
        } finally {
            clearDraws();
            worldFrame++;
        }
    }

    private static void execute() {
        StagedVertexBuffer buffer = vertexBuffer;
        if (buffer == null) {
            buffer = vertexBuffer = new StagedVertexBuffer(() -> "Sigma world", 65536);
        }

        List<StagedVertexBuffer.@Nullable Draw> handles = new ArrayList<>(draws.size());
        for (Draw draw : draws) {
            if (draw.clearValue >= 0 || draw.count == 0) {
                handles.add(null);
                continue;
            }

            StagedVertexBuffer.Draw handle = buffer.appendDraw(SigmaPipelines.SIGMA_WORLD_FORMAT, PrimitiveTopology.TRIANGLES);
            VertexConsumer consumer = buffer.getVertexBuilder(handle);
            float[] d = draw.data;
            for (int i = 0, o = 0; i < draw.count; i++, o += STRIDE) {
                consumer.addVertex(d[o], d[o + 1], d[o + 2])
                        .setColor(draw.colors[i])
                        .setUv(d[o + 4], d[o + 5])
                        .setUv3(d[o + 3], d[o + 6]);
            }

            handles.add(handle);
        }

        buffer.upload();
        boolean usesMask = false, usesSilhouettes = false;
        for (Draw draw : draws) {
            usesMask |= draw.maskKind != SigmaPipelines.MASK_NONE && !draw.entityMask;
            usesSilhouettes |= draw.entityMask;
        }

        GpuTextureView mask = usesMask ? ensureMask() : null;
        GpuTextureView silhouettes = usesSilhouettes ? currentSilhouettes() : null;
        GpuSampler maskSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f());
        RenderPass pass = null;
        boolean passOnMask = false;
        try {
            for (int i = 0; i < draws.size(); i++) {
                Draw draw = draws.get(i);
                if (draw.clearValue >= 0) {
                    if (pass != null) {
                        pass.close();
                        pass = null;
                    }

                    RenderSystem.getDevice().createCommandEncoder().clearColorTexture(maskTexture, new Vector4f(draw.clearValue));
                    continue;
                }

                if (draw.external != null) {
                    if (pass != null) {
                        pass.close();
                        pass = null;
                    }

                    draw.external.run();
                    continue;
                }

                StagedVertexBuffer.Draw handle = handles.get(i);
                StagedVertexBuffer.ExecuteInfo info = handle == null ? null : buffer.getExecuteInfo(handle);
                if (info == null || draw.pipeline == null) {
                    continue;
                }

                boolean onMask = draw.maskKind == SigmaPipelines.MASK_WRITE;
                if (pass == null || onMask != passOnMask) {
                    if (pass != null) {
                        pass.close();
                    }

                    pass = onMask
                            ? RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Sigma world mask", RenderPassLayouts.COLOR_ONLY, mask, Optional.empty())
                            : RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Sigma world (EventRender3D)",
                                    main.hasDepth() ? RenderPassLayouts.COLOR_DEPTH : RenderPassLayouts.COLOR_ONLY,
                                    main.getColorTextureView(), Optional.empty(), main.hasDepth() ? main.getDepthTextureView() : null, OptionalDouble.empty());
                    passOnMask = onMask;
                    RenderSystem.bindDefaultUniforms(pass);
                    pass.setUniform("DynamicTransforms", transforms);
                }

                pass.setPipeline(RenderSystem.getCompiledPipeline(draw.pipeline, pass.activeSubpass()));
                pass.setVertexBuffer(0, info.vertexBuffer().slice());
                if (draw.view != null && draw.sampler != null) {
                    pass.setUniform("Sampler0", draw.view, draw.sampler);
                }

                if (draw.maskKind == SigmaPipelines.MASK_TEST) {
                    pass.setUniform("SigmaMask", draw.entityMask ? silhouettes : mask, maskSampler);
                }

                pass.setIndexBuffer(info.indexBuffer(), info.indexType());
                pass.drawIndexed(info.indexCount(), 1, info.firstIndex(), info.baseVertex(), 0);
            }
        } finally {
            if (pass != null) {
                pass.close();
            }

            buffer.endFrame();
        }
    }

    // ================================================================ primitives

    static void submit(int mode, float[] pos, float[] uv, int[] colors, int count) {
        clipMatrix.set(toRenderClip).mul(GlState.projection).mul(GlState.modelview);
        if (clipScratch.length < count * 4) {
            clipScratch = new float[Math.max(count * 4, clipScratch.length * 2)];
        }

        float[] clip = clipScratch;
        for (int i = 0; i < count; i++) {
            scratch.set(pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2], 1.0F);
            clipMatrix.transform(scratch);
            clip[i * 4] = scratch.x;
            clip[i * 4 + 1] = scratch.y;
            clip[i * 4 + 2] = scratch.z;
            clip[i * 4 + 3] = scratch.w;
        }

        boolean flat = GlState.shadeModel == GL11.GL_FLAT;
        switch (mode) {
            case GL11.GL_POINTS -> {
                for (int i = 0; i < count; i++) {
                    point(clip, colors[i], i);
                }
            }
            case GL11.GL_LINES -> {
                for (int i = 0; i + 1 < count; i += 2) {
                    line(clip, colors, i, i + 1, flat);
                }
            }
            case GL11.GL_LINE_STRIP -> {
                for (int i = 0; i + 1 < count; i++) {
                    line(clip, colors, i, i + 1, flat);
                }
            }
            case GL11.GL_LINE_LOOP -> {
                for (int i = 0; i + 1 < count; i++) {
                    line(clip, colors, i, i + 1, flat);
                }

                if (count > 2) {
                    line(clip, colors, count - 1, 0, flat);
                }
            }
            case GL11.GL_TRIANGLES -> {
                for (int i = 0; i + 2 < count; i += 3) {
                    triangle(clip, uv, colors, i, i + 1, i + 2, flat ? i + 2 : -1);
                }
            }
            case GL11.GL_TRIANGLE_STRIP -> {
                for (int i = 0; i + 2 < count; i++) {
                    if ((i & 1) == 0) {
                        triangle(clip, uv, colors, i, i + 1, i + 2, flat ? i + 2 : -1);
                    } else {
                        triangle(clip, uv, colors, i + 1, i, i + 2, flat ? i + 2 : -1);
                    }
                }
            }
            case GL11.GL_TRIANGLE_FAN -> {
                for (int i = 1; i + 1 < count; i++) {
                    triangle(clip, uv, colors, 0, i, i + 1, flat ? i + 1 : -1);
                }
            }
            case GL11.GL_QUADS -> {
                for (int i = 0; i + 3 < count; i += 4) {
                    triangle(clip, uv, colors, i, i + 1, i + 2, flat ? i + 3 : -1);
                    triangle(clip, uv, colors, i, i + 2, i + 3, flat ? i + 3 : -1);
                }
            }
            case GL11.GL_QUAD_STRIP -> {
                for (int i = 0; i + 3 < count; i += 2) {
                    triangle(clip, uv, colors, i, i + 1, i + 3, flat ? i + 3 : -1);
                    triangle(clip, uv, colors, i, i + 3, i + 2, flat ? i + 3 : -1);
                }
            }
            case GL11.GL_POLYGON -> {
                for (int i = 1; i + 1 < count; i++) {
                    triangle(clip, uv, colors, 0, i, i + 1, flat ? 0 : -1);
                }
            }
            default -> GlState.warnOnce("mode-" + mode, "unknown primitive mode " + mode);
        }
    }

    /**
     * The stencil emulation for the current GL state: {@link #WRITE}, {@link #TEST_SET},
     * {@link #TEST_CLEAR}, 0 for a plain draw, or {@link #SKIP}.
     */
    static int maskState() {
        boolean colorOff = !(GlState.colorMaskR || GlState.colorMaskG || GlState.colorMaskB || GlState.colorMaskA);
        if (!GlState.stencilTest) {
            return colorOff ? SKIP : 0;
        }

        if (colorOff) {
            if ((GlState.stencilWriteMask & 1) == 0 || entityMaskSource) {
                return SKIP;
            }

            // Mask write: the op that applies must write 1 (Sigma: func NEVER, sfail REPLACE, ref 1).
            int op = switch (GlState.stencilFunc) {
                case GL11.GL_NEVER -> GlState.stencilFail;
                case GL11.GL_ALWAYS -> GlState.stencilZPass;
                default -> -2;
            };
            if ((op == GL11.GL_REPLACE && (GlState.stencilRef & 1) == 1) || op == GL11.GL_INCR || op == GL11.GL_INVERT) {
                return WRITE;
            }

            if (op != GL11.GL_KEEP) {
                GlState.unsupported("stencil write (func " + GlState.stencilFunc + ", op " + op + ", ref " + GlState.stencilRef + ")");
            }

            return SKIP;
        }

        // Color draw tested against the mask (stencil writes during color draws are not emulated).
        if ((GlState.stencilValueMask & 1) == 0) {
            return switch (GlState.stencilFunc) {
                case GL11.GL_NEVER, GL11.GL_NOTEQUAL, GL11.GL_LESS, GL11.GL_GREATER -> SKIP;
                default -> 0;
            };
        }

        boolean refSet = (GlState.stencilRef & 1) == 1;
        return switch (GlState.stencilFunc) {
            case GL11.GL_ALWAYS -> 0;
            case GL11.GL_NEVER -> SKIP;
            case GL11.GL_EQUAL -> refSet ? TEST_SET : TEST_CLEAR;
            case GL11.GL_NOTEQUAL -> refSet ? TEST_CLEAR : TEST_SET;
            default -> {
                GlState.unsupported("glStencilFunc(" + GlState.stencilFunc + ") in world mode");
                yield 0;
            }
        };
    }

    private static int maskKind(int maskState) {
        return maskState == WRITE ? SigmaPipelines.MASK_WRITE : maskState == TEST_SET || maskState == TEST_CLEAR ? SigmaPipelines.MASK_TEST : SigmaPipelines.MASK_NONE;
    }

    private static float packedState(int maskState) {
        float alpha = GlState.packedAlphaTest();
        return maskState == TEST_SET || maskState == TEST_CLEAR ? alpha + 32.0F * maskState : alpha;
    }

    /** glClear(GL_STENCIL_BUFFER_BIT) in world mode: clears the mask in draw order. */
    static void clearStencil() {
        if ((GlState.stencilWriteMask & 1) == 0) {
            return;
        }

        newDraw(null, null, null, SigmaPipelines.MASK_WRITE, false, clearStencil & 1);
        current = null;
    }

    static void setClearStencil(int value) {
        clearStencil = value;
    }

    static int clearStencilValue() {
        return clearStencil;
    }

    private static GpuTextureView ensureMask() {
        if (maskTexture == null || maskTexture.getWidth(0) != framebufferWidth || maskTexture.getHeight(0) != framebufferHeight) {
            if (maskView != null) {
                maskView.close();
            }

            if (maskTexture != null) {
                maskTexture.close();
            }

            maskTexture = RenderSystem.getDevice().createTexture("Sigma stencil mask",
                    GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                    GpuFormat.RGBA8_UNORM, framebufferWidth, framebufferHeight, 1, 1);
            maskView = RenderSystem.getDevice().createTextureView(maskTexture);
            RenderSystem.getDevice().createCommandEncoder().clearColorTexture(maskTexture, new Vector4f(0.0F));
        }

        return maskView;
    }

    /**
     * Copies the entity outline target right after vanilla drew the silhouettes into it (end of
     * {@code LevelRenderer.executeOutline}), before the outline post effect.
     */
    static void captureEntityOutline(GpuTexture outline) {
        int w = outline.getWidth(0), h = outline.getHeight(0);
        if (silhouetteTexture == null || silhouetteTexture.getWidth(0) != w || silhouetteTexture.getHeight(0) != h) {
            closeSilhouettes();
            silhouetteTexture = RenderSystem.getDevice().createTexture("Sigma entity silhouettes",
                    GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, outline.getFormat(), w, h, 1, 1);
            silhouetteView = RenderSystem.getDevice().createTextureView(silhouetteTexture);
        }

        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(outline, silhouetteTexture, 0, 0, 0, 0, 0, w, h);
        silhouetteFrame = worldFrame;
    }

    /** This frame's silhouettes, or the cleared stencil mask when vanilla drew none (no glowing entity in view). */
    static GpuTextureView currentSilhouettes() {
        if (silhouetteView != null && silhouetteFrame == worldFrame
                && silhouetteTexture.getWidth(0) == framebufferWidth && silhouetteTexture.getHeight(0) == framebufferHeight) {
            return silhouetteView;
        }

        return emptyMask();
    }

    private static @Nullable GpuTexture emptyTexture;
    private static @Nullable GpuTextureView emptyView;

    private static GpuTextureView emptyMask() {
        if (emptyTexture == null || emptyTexture.getWidth(0) != framebufferWidth || emptyTexture.getHeight(0) != framebufferHeight) {
            if (emptyView != null) {
                emptyView.close();
            }

            if (emptyTexture != null) {
                emptyTexture.close();
            }

            emptyTexture = RenderSystem.getDevice().createTexture("Sigma empty mask",
                    GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST, GpuFormat.RGBA8_UNORM, framebufferWidth, framebufferHeight, 1, 1);
            emptyView = RenderSystem.getDevice().createTextureView(emptyTexture);
            RenderSystem.getDevice().createCommandEncoder().clearColorTexture(emptyTexture, new Vector4f(0.0F));
        }

        return emptyView;
    }

    private static void closeSilhouettes() {
        if (silhouetteView != null) {
            silhouetteView.close();
            silhouetteView = null;
        }

        if (silhouetteTexture != null) {
            silhouetteTexture.close();
            silhouetteTexture = null;
        }
    }

    /** The 26.x (reverse Z) compare op for the GL depth state, or null for no depth test. Depth is never written. */
    private static @Nullable CompareOp depthCompare() {
        if (!GlState.depthTest) {
            return null;
        }

        return switch (GlState.depthFunc) {
            case GL11.GL_NEVER -> CompareOp.NEVER_PASS;
            case GL11.GL_LESS -> CompareOp.GREATER_THAN;
            case GL11.GL_EQUAL -> CompareOp.EQUAL;
            case GL11.GL_LEQUAL -> CompareOp.GREATER_THAN_OR_EQUAL;
            case GL11.GL_GREATER -> CompareOp.LESS_THAN;
            case GL11.GL_NOTEQUAL -> CompareOp.NOT_EQUAL;
            case GL11.GL_GEQUAL -> CompareOp.LESS_THAN_OR_EQUAL;
            default -> null;
        };
    }

    /** Texture for the next {@link #submit} instead of the bound GL texture (world-mode items). */
    private static @Nullable GpuTextureView externalView;
    private static @Nullable GpuSampler externalSampler;

    /**
     * R5: the item's GUI image on the quad {@code (x, y)..(x + w, y + h)} of the current modelview (z = 0), white, with the
     * current blend, depth and mask state. The image resolution follows the quad's size on screen.
     */
    static void item(TrackingItemStackRenderState item, float x, float y, float w, float h) {
        float[] pos = {x, y, 0.0F, x + w, y, 0.0F, x + w, y + h, 0.0F, x, y + h, 0.0F};
        clipMatrix.set(toRenderClip).mul(GlState.projection).mul(GlState.modelview);
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            scratch.set(pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2], 1.0F);
            clipMatrix.transform(scratch);
            if (scratch.w < MIN_W) {
                return;
            }

            float px = scratch.x / scratch.w * framebufferWidth / 2.0F;
            float py = scratch.y / scratch.w * framebufferHeight / 2.0F;
            minX = Math.min(minX, px);
            maxX = Math.max(maxX, px);
            minY = Math.min(minY, py);
            maxY = Math.max(maxY, py);
        }

        float extent = Math.max(maxX - minX, maxY - minY);
        if (!(extent >= 1.0F)) {
            return;
        }

        int size = Math.min(512, Math.max(16, (int) Math.ceil(extent)));
        externalView = WorldItems.draw(item, size, worldFrame);
        externalSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try {
            // The item image is stored bottom row first: v = 1 at the top (y) edge.
            float[] uv = {0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F};
            int[] colors = {-1, -1, -1, -1};
            submit(GL11.GL_QUADS, pos, uv, colors, 4);
        } finally {
            externalView = null;
            externalSampler = null;
        }
    }

    private static void triangle(float[] clip, float[] uv, int[] colors, int a, int b, int c, int provoking) {
        if (GlState.cullFace && externalView == null && backFacing(clip, a, b, c)) {
            return;
        }

        boolean textured = externalView != null || GlState.texture2D && GlState.boundTexture != 0;
        float textureFlags = 0.0F;
        GpuTextureView view = externalView;
        GpuSampler sampler = externalSampler;
        if (textured && view == null) {
            CompatTexture tex = GlState.bound();
            view = tex == null ? null : tex.ensureUploaded();
            if (view == null) {
                textured = false;
            } else {
                sampler = tex.sampler();
                textureFlags = tex.stateFlags();
            }
        }

        int mask = maskState();
        if (mask == SKIP) {
            return;
        }

        Draw draw = prepare(SigmaPipelines.world(textured, GlState.blend, depthCompare(), maskKind(mask)), view, sampler, maskKind(mask));
        float alpha = packedState(mask) + textureFlags;
        vertex(draw, clip, uv, colors, a, provoking, textured, alpha);
        vertex(draw, clip, uv, colors, b, provoking, textured, alpha);
        vertex(draw, clip, uv, colors, c, provoking, textured, alpha);
    }

    private static void vertex(Draw draw, float[] clip, float[] uv, int[] colors, int i, int provoking, boolean textured, float alpha) {
        int color = provoking >= 0 ? colors[provoking] : colors[i];
        push(draw, clip[i * 4], clip[i * 4 + 1], clip[i * 4 + 2], clip[i * 4 + 3],
                textured ? uv[i * 2] : 0.0F, textured ? uv[i * 2 + 1] : 0.0F, color, alpha);
    }

    /**
     * GL back-face test with the 1.16 defaults (cull BACK, front CCW in window space, y up) on clip-space vertices: the
     * sign of the homogeneous (x, y, w) determinant is the facing of the triangle's visible part, also when the triangle
     * crosses the camera plane. {@link #toRenderClip} leaves x, y and w as GL's. Lines, points and items are never culled.
     */
    private static boolean backFacing(float[] clip, int a, int b, int c) {
        double x0 = clip[a * 4], y0 = clip[a * 4 + 1], w0 = clip[a * 4 + 3];
        double x1 = clip[b * 4], y1 = clip[b * 4 + 1], w1 = clip[b * 4 + 3];
        double x2 = clip[c * 4], y2 = clip[c * 4 + 1], w2 = clip[c * 4 + 3];
        return x0 * (y1 * w2 - w1 * y2) - y0 * (x1 * w2 - w1 * x2) + w0 * (x1 * y2 - y1 * x2) < 0.0;
    }

    /**
     * A wide line: a quad {@code lineWidth} framebuffer px wide around the projected segment (GL wide lines ignore the
     * matrices), clipped to the camera plane first. Smooth shading interpolates the colors along the line.
     * GL_LINE_SMOOTH as in the GUI ({@code GlState.emitLine}): a 1 px coverage ramp on each side with blending, a solid
     * line 1 px wider without.
     */
    private static void line(float[] clip, int[] colors, int a, int b, boolean flat) {
        float[] p = lineP, q = lineQ;
        System.arraycopy(clip, a * 4, p, 0, 4);
        System.arraycopy(clip, b * 4, q, 0, 4);
        int colorP = flat ? colors[b] : colors[a];
        int colorQ = colors[b];
        if (p[3] < MIN_W && q[3] < MIN_W) {
            return;
        }

        if (p[3] < MIN_W) {
            float t = (MIN_W - p[3]) / (q[3] - p[3]);
            lerp(p, q, t, p);
            colorP = flat ? colorP : lerpColor(colorP, colorQ, t);
        } else if (q[3] < MIN_W) {
            float t = (MIN_W - q[3]) / (p[3] - q[3]);
            lerp(q, p, t, q);
            colorQ = flat ? colorQ : lerpColor(colorQ, colorP, t);
        }

        float halfW = framebufferWidth / 2.0F, halfH = framebufferHeight / 2.0F;
        float dx = (q[0] / q[3] - p[0] / p[3]) * halfW;
        float dy = (q[1] / q[3] - p[1] / p[3]) * halfH;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (!(len > 1.0E-6F)) {
            return;
        }

        float width = Math.max(1.0F, GlState.lineWidth);
        // Unit perpendicular in framebuffer px, as NDC per unit of w.
        float ux = -dy / len / halfW;
        float uy = dx / len / halfH;
        int mask = maskState();
        if (mask == SKIP) {
            return;
        }

        Draw draw = prepare(SigmaPipelines.world(false, GlState.blend, depthCompare(), maskKind(mask)), null, null, maskKind(mask));
        float alpha = packedState(mask);
        if (!GlState.lineSmooth) {
            band(draw, p, q, ux, uy, width / 2.0F, -width / 2.0F, colorP, colorQ, colorP, colorQ, alpha);
        } else if (!GlState.blend) {
            band(draw, p, q, ux, uy, width / 2.0F + 0.5F, -width / 2.0F - 0.5F, colorP, colorQ, colorP, colorQ, alpha);
        } else {
            float inner = width / 2.0F - 0.5F;
            float outer = width / 2.0F + 0.5F;
            int clearP = colorP & 0x00FFFFFF, clearQ = colorQ & 0x00FFFFFF;
            if (inner > 0.0F) {
                band(draw, p, q, ux, uy, inner, -inner, colorP, colorQ, colorP, colorQ, alpha);
            }

            band(draw, p, q, ux, uy, outer, inner, clearP, clearQ, colorP, colorQ, alpha);
            band(draw, p, q, ux, uy, -inner, -outer, colorP, colorQ, clearP, clearQ, alpha);
        }
    }

    /** The part of a line between {@code d0} and {@code d1} px along the perpendicular, colors at (p, d0), (q, d0), (p, d1), (q, d1). */
    private static void band(Draw draw, float[] p, float[] q, float ux, float uy, float d0, float d1,
                             int p0, int q0, int p1, int q1, float alpha) {
        float p0x = p[0] + ux * d0 * p[3], p0y = p[1] + uy * d0 * p[3];
        float p1x = p[0] + ux * d1 * p[3], p1y = p[1] + uy * d1 * p[3];
        float q0x = q[0] + ux * d0 * q[3], q0y = q[1] + uy * d0 * q[3];
        float q1x = q[0] + ux * d1 * q[3], q1y = q[1] + uy * d1 * q[3];
        push(draw, p0x, p0y, p[2], p[3], 0.0F, 0.0F, p0, alpha);
        push(draw, p1x, p1y, p[2], p[3], 0.0F, 0.0F, p1, alpha);
        push(draw, q1x, q1y, q[2], q[3], 0.0F, 0.0F, q1, alpha);
        push(draw, p0x, p0y, p[2], p[3], 0.0F, 0.0F, p0, alpha);
        push(draw, q1x, q1y, q[2], q[3], 0.0F, 0.0F, q1, alpha);
        push(draw, q0x, q0y, q[2], q[3], 0.0F, 0.0F, q0, alpha);
    }

    /** A point of {@code pointSize} framebuffer px: square, or a disc with POINT_SMOOTH. */
    private static void point(float[] clip, int color, int i) {
        float x = clip[i * 4], y = clip[i * 4 + 1], z = clip[i * 4 + 2], w = clip[i * 4 + 3];
        if (w < MIN_W) {
            return;
        }

        float radius = Math.max(1.0F, GlState.pointSize) / 2.0F;
        float sx = radius / (framebufferWidth / 2.0F) * w, sy = radius / (framebufferHeight / 2.0F) * w;
        int mask = maskState();
        if (mask == SKIP) {
            return;
        }

        Draw draw = prepare(SigmaPipelines.world(false, GlState.blend, depthCompare(), maskKind(mask)), null, null, maskKind(mask));
        float alpha = packedState(mask);
        if (!GlState.pointSmooth) {
            push(draw, x - sx, y - sy, z, w, 0.0F, 0.0F, color, alpha);
            push(draw, x - sx, y + sy, z, w, 0.0F, 0.0F, color, alpha);
            push(draw, x + sx, y + sy, z, w, 0.0F, 0.0F, color, alpha);
            push(draw, x - sx, y - sy, z, w, 0.0F, 0.0F, color, alpha);
            push(draw, x + sx, y + sy, z, w, 0.0F, 0.0F, color, alpha);
            push(draw, x + sx, y - sy, z, w, 0.0F, 0.0F, color, alpha);
            return;
        }

        // As the GUI points: full alpha to radius - 0.5 px, falling to 0 at radius + 0.5 px (solid to + 0.5 without blending).
        float outer = radius + 0.5F;
        float inner = GlState.blend ? radius - 0.5F : outer;
        float ox = sx / radius * outer, oy = sy / radius * outer;
        float ix = sx / radius * inner, iy = sy / radius * inner;
        int clear = color & 0x00FFFFFF;
        int segments = Math.max(12, Math.min(256, (int) Math.ceil(Math.PI * Math.sqrt(outer * 128.0F))));
        float[] cos = GlState.pointCos(segments), sin = GlState.pointSin(segments);
        float pcos = 1.0F, psin = 0.0F;
        for (int s = 1; s <= segments; s++) {
            float qcos = cos[s], qsin = sin[s];
            if (inner > 0.0F) {
                push(draw, x, y, z, w, 0.0F, 0.0F, color, alpha);
                push(draw, x + pcos * ix, y + psin * iy, z, w, 0.0F, 0.0F, color, alpha);
                push(draw, x + qcos * ix, y + qsin * iy, z, w, 0.0F, 0.0F, color, alpha);
            }

            if (outer > inner) {
                push(draw, x + pcos * ix, y + psin * iy, z, w, 0.0F, 0.0F, color, alpha);
                push(draw, x + pcos * ox, y + psin * oy, z, w, 0.0F, 0.0F, clear, alpha);
                push(draw, x + qcos * ox, y + qsin * oy, z, w, 0.0F, 0.0F, clear, alpha);
                push(draw, x + pcos * ix, y + psin * iy, z, w, 0.0F, 0.0F, color, alpha);
                push(draw, x + qcos * ox, y + qsin * oy, z, w, 0.0F, 0.0F, clear, alpha);
                push(draw, x + qcos * ix, y + qsin * iy, z, w, 0.0F, 0.0F, color, alpha);
            }

            pcos = qcos;
            psin = qsin;
        }
    }

    private static void lerp(float[] from, float[] to, float t, float[] out) {
        for (int k = 0; k < 4; k++) {
            out[k] = from[k] + (to[k] - from[k]) * t;
        }
    }

    private static int lerpColor(int from, int to, float t) {
        int result = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int f = from >>> shift & 0xFF, g = to >>> shift & 0xFF;
            result |= Math.round(f + (g - f) * t) << shift;
        }

        return result;
    }

    // ================================================================ batching

    private static Draw prepare(RenderPipeline pipeline, @Nullable GpuTextureView view, @Nullable GpuSampler sampler, int maskKind) {
        Draw draw = current;
        boolean entityMask = maskKind == SigmaPipelines.MASK_TEST && entityMaskSource;
        if (draw == null || draw.pipeline != pipeline || draw.view != view || draw.sampler != sampler || draw.entityMask != entityMask) {
            draw = newDraw(pipeline, view, sampler, maskKind, entityMask, -1);
            current = draw;
        }

        return draw;
    }

    private static void push(Draw draw, float x, float y, float z, float w, float u, float v, int color, float alpha) {
        if (draw.count == draw.colors.length) {
            draw.colors = Arrays.copyOf(draw.colors, draw.count * 2);
            draw.data = Arrays.copyOf(draw.data, draw.count * 2 * STRIDE);
        }

        int o = draw.count * STRIDE;
        draw.data[o] = x;
        draw.data[o + 1] = y;
        draw.data[o + 2] = z;
        draw.data[o + 3] = w;
        draw.data[o + 4] = u;
        draw.data[o + 5] = v;
        draw.data[o + 6] = alpha;
        draw.colors[draw.count] = color;
        draw.count++;
    }
}
