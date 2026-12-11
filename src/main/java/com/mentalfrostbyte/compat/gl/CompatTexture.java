package com.mentalfrostbyte.compat.gl;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/**
 * A GL 1.x texture object emulated on a {@link GpuTexture}. Internal to the compat layer.
 * <p>
 * Holds the GL sampler state (MIN/MAG filter, wrap) that {@code glTexParameteri} mutates and that persists on the
 * texture like a real GL texture object (doc 04 section 3 #4). Pixel data is always stored as RGBA8. GPU objects are
 * created lazily on the render thread, so textures may be "uploaded" from any thread (Slick loads on class init).
 */
public final class CompatTexture {
    public final int id;
    int width;
    int height;
    int minFilter = GL11.GL_NEAREST_MIPMAP_LINEAR;
    int magFilter = GL11.GL_LINEAR;
    int wrapS = GL11.GL_REPEAT;
    int wrapT = GL11.GL_REPEAT;
    /** The alpha channel is a distance field ({@link DistanceFieldFont}): the shaders turn it into coverage. */
    boolean distanceField;

    /** RGBA8 pixels waiting for upload (null once uploaded). Owned by this object, freed with MemoryUtil. */
    private @Nullable ByteBuffer pending;
    private boolean dirty;
    private @Nullable GpuTexture gpuTexture;
    private @Nullable GpuTextureView gpuView;
    boolean deleted;

    CompatTexture(int id) {
        this.id = id;
    }

    public int getWidth() {
        return this.width;
    }

    public int getHeight() {
        return this.height;
    }

    /** Replaces the whole image (glTexImage2D). {@code rgba} is copied; null means zero-filled. */
    synchronized void define(int width, int height, @Nullable ByteBuffer rgba) {
        this.width = width;
        this.height = height;
        if (this.pending != null) {
            MemoryUtil.memFree(this.pending);
        }

        int size = Math.max(1, width) * Math.max(1, height) * 4;
        ByteBuffer copy = MemoryUtil.memCalloc(size);
        if (rgba != null) {
            ByteBuffer src = rgba.duplicate();
            src.limit(Math.min(src.limit(), src.position() + size));
            copy.put(src);
            copy.flip();
            copy.limit(size);
        }

        this.pending = copy;
        this.dirty = true;
    }

    /** Writes a sub-rectangle (glTexSubImage2D) of RGBA8 pixels, tightly packed. */
    synchronized void defineSub(int x, int y, int w, int h, ByteBuffer rgba) {
        if (this.pending == null) {
            // Already uploaded: write the region to the GPU texture, at once on the render thread outside a render
            // pass (draws recorded later this frame see it), otherwise at the next Sigma frame.
            ByteBuffer region = MemoryUtil.memAlloc(w * h * 4);
            ByteBuffer src = rgba.duplicate();
            src.limit(Math.min(src.limit(), src.position() + w * h * 4));
            region.put(src).flip();
            Runnable write = () -> {
                try {
                    if (this.gpuTexture != null && !this.gpuTexture.isClosed()) {
                        RenderSystem.getDevice().createCommandEncoder().writeToTexture(this.gpuTexture, region, 0, 0, x, y, w, h);
                    }
                } finally {
                    MemoryUtil.memFree(region);
                }
            };
            if (RenderSystem.isOnRenderThread() && !inRenderPass()) {
                write.run();
            } else {
                GlState.runOnRenderThread(write);
            }

            return;
        }

        for (int row = 0; row < h; row++) {
            for (int col = 0; col < w * 4; col++) {
                int dst = ((y + row) * this.width + x) * 4 + col;
                int srcIndex = rgba.position() + row * w * 4 + col;
                if (dst >= 0 && dst < this.pending.capacity() && srcIndex < rgba.limit()) {
                    this.pending.put(dst, rgba.get(srcIndex));
                }
            }
        }

        this.dirty = true;
    }

    /** A texture write is refused while a render pass is open; then the write waits for the next Sigma frame. */
    private static boolean inRenderPass() {
        return RenderSystem.getDevice().createCommandEncoder() instanceof FrontendCommandEncoder encoder && encoder.isInRenderPass();
    }

    /** Creates or refreshes the GPU texture. Render thread only. Returns null if the texture is unusable. */
    synchronized @Nullable GpuTextureView ensureUploaded() {
        if (this.deleted || this.width <= 0 || this.height <= 0) {
            return null;
        }

        if (this.gpuTexture == null || this.gpuTexture.isClosed()
                || this.gpuTexture.getWidth(0) != this.width || this.gpuTexture.getHeight(0) != this.height) {
            this.closeGpu();
            this.gpuTexture = RenderSystem.getDevice().createTexture(
                    () -> "Sigma compat texture #" + this.id,
                    GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_SRC,
                    GpuFormat.RGBA8_UNORM, this.width, this.height, 1, 1);
            this.gpuView = RenderSystem.getDevice().createTextureView(this.gpuTexture);
            this.dirty = true;
        }

        if (this.dirty && this.pending != null) {
            this.pending.clear();
            RenderSystem.getDevice().createCommandEncoder()
                    .writeToTexture(this.gpuTexture, this.pending, 0, 0, 0, 0, this.width, this.height);
            MemoryUtil.memFree(this.pending);
            this.pending = null;
            this.dirty = false;
        }

        return this.gpuView;
    }

    /** The sampler matching the current GL sampler state (no mipmaps: mipmap MIN filters degrade to their base). */
    GpuSampler sampler() {
        return RenderSystem.getSamplerCache().getSampler(
                toAddressMode(this.wrapS), toAddressMode(this.wrapT), toFilter(this.minFilter), toFilter(this.magFilter), false);
    }

    private static AddressMode toAddressMode(int glWrap) {
        return glWrap == GL11.GL_REPEAT ? AddressMode.REPEAT : AddressMode.CLAMP_TO_EDGE;
    }

    private static FilterMode toFilter(int glFilter) {
        return switch (glFilter) {
            case GL11.GL_NEAREST, GL11.GL_NEAREST_MIPMAP_NEAREST, GL11.GL_NEAREST_MIPMAP_LINEAR -> FilterMode.NEAREST;
            default -> FilterMode.LINEAR;
        };
    }

    /** Releases the CPU and GPU storage. Called on the render thread, after the frames that used it are drawn. */
    synchronized void destroy() {
        this.deleted = true;
        this.closeGpu();
        if (this.pending != null) {
            MemoryUtil.memFree(this.pending);
            this.pending = null;
        }
    }

    private void closeGpu() {
        if (this.gpuView != null) {
            this.gpuView.close();
            this.gpuView = null;
        }

        if (this.gpuTexture != null) {
            this.gpuTexture.close();
            this.gpuTexture = null;
        }
    }
}
