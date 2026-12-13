package com.mentalfrostbyte.compat.gl;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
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
    /**
     * Minified through mipmaps ({@link org.newdawn.slick.opengl.TextureImpl#mipmapped()}): the levels are box-filtered
     * from the image when it is uploaded. Sub-image writes after the upload change level 0 only.
     */
    private boolean mipmapped;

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
        ByteBuffer copy;
        if (rgba != null) {
            copy = MemoryUtil.memAlloc(size);
            ByteBuffer src = rgba.duplicate();
            src.limit(Math.min(src.limit(), src.position() + size));
            copy.put(src);
            // Zero what the source did not cover.
            MemoryUtil.memSet(MemoryUtil.memAddress(copy), 0, copy.remaining());
            copy.clear();
        } else {
            copy = MemoryUtil.memCalloc(size);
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

        // Row by row, the bytes that land inside the image and come from inside the source (a row past the image's
        // right edge runs on into the next row, as before).
        int capacity = this.pending.capacity();
        for (int row = 0; row < h; row++) {
            int dst = ((y + row) * this.width + x) * 4;
            int src = rgba.position() + row * w * 4;
            int from = Math.max(0, -dst);
            int to = Math.min(w * 4, Math.min(capacity - dst, rgba.limit() - src));
            if (to > from) {
                this.pending.put(dst + from, rgba, src + from, to - from);
            }
        }

        this.dirty = true;
    }

    synchronized void setMipmapped() {
        this.mipmapped = true;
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

        int levels = this.mipmapped ? 32 - Integer.numberOfLeadingZeros(Math.max(this.width, this.height)) : 1;
        if (this.gpuTexture == null || this.gpuTexture.isClosed()
                || this.gpuTexture.getWidth(0) != this.width || this.gpuTexture.getHeight(0) != this.height
                || this.pending != null && this.gpuTexture.getMipLevels() != levels) {
            this.closeGpu();
            this.gpuTexture = RenderSystem.getDevice().createTexture(
                    () -> "Sigma compat texture #" + this.id,
                    GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_SRC,
                    GpuFormat.RGBA8_UNORM, this.width, this.height, 1, levels);
            this.gpuView = RenderSystem.getDevice().createTextureView(this.gpuTexture);
            this.dirty = true;
        }

        if (this.dirty && this.pending != null) {
            this.pending.clear();
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            encoder.writeToTexture(this.gpuTexture, this.pending, 0, 0, 0, 0, this.width, this.height);
            this.writeMipmaps(encoder, this.gpuTexture.getMipLevels());
            MemoryUtil.memFree(this.pending);
            this.pending = null;
            this.dirty = false;
        }

        return this.gpuView;
    }

    /** Levels 1.. of the uploaded image, each the 2 x 2 box average of the level above, as glGenerateMipmap. */
    private void writeMipmaps(CommandEncoder encoder, int levels) {
        ByteBuffer src = this.pending;
        int sw = this.width, sh = this.height;
        for (int level = 1; level < levels; level++) {
            int w = Math.max(1, sw >> 1), h = Math.max(1, sh >> 1);
            ByteBuffer dst = MemoryUtil.memAlloc(w * h * 4);
            for (int y = 0; y < h; y++) {
                int r0 = Math.min(2 * y, sh - 1) * sw, r1 = Math.min(2 * y + 1, sh - 1) * sw;
                for (int x = 0; x < w; x++) {
                    int c0 = Math.min(2 * x, sw - 1), c1 = Math.min(2 * x + 1, sw - 1);
                    for (int c = 0; c < 4; c++) {
                        int sum = (src.get((r0 + c0) * 4 + c) & 255) + (src.get((r0 + c1) * 4 + c) & 255)
                                + (src.get((r1 + c0) * 4 + c) & 255) + (src.get((r1 + c1) * 4 + c) & 255);
                        dst.put((y * w + x) * 4 + c, (byte) ((sum + 2) >> 2));
                    }
                }
            }

            encoder.writeToTexture(this.gpuTexture, dst, level, 0, 0, 0, w, h);
            if (src != this.pending) {
                MemoryUtil.memFree(src);
            }

            src = dst;
            sw = w;
            sh = h;
        }

        if (src != this.pending) {
            MemoryUtil.memFree(src);
        }
    }

    /**
     * The sampler matching the current GL sampler state, without an LOD clamp: the GL backend's no-mipmap sampler sets
     * max LOD 0, and GL then counts every sample as magnified, so 1.16's {@code drawImage} (MIN LINEAR, MAG NEAREST)
     * would minify NEAREST. A texture without mip levels samples level 0 (the view's max level); mipmap MIN filters
     * degrade to their base unless the texture was uploaded with mipmaps ({@link #mipmapped}), which minify trilinearly.
     */
    GpuSampler sampler() {
        return RenderSystem.getSamplerCache().getSampler(
                toAddressMode(this.wrapS), toAddressMode(this.wrapT), toFilter(this.minFilter), toFilter(this.magFilter), true);
    }

    /**
     * Added to the packed alpha-test value of this texture's vertices (gui_common.glsl's {@code sigma_texel}): 128 for
     * a distance field. Legacy GL_CLAMP (Slick's {@code BufferedImageUtil} textures) blends LINEAR samples at the edges
     * with the transparent border color, which {@link AddressMode} cannot express, so the shader weights them: 256 for
     * S, 512 for T, plus 1024 when only minified samples filter LINEAR, 2048 when only magnified ones do.
     */
    float stateFlags() {
        float flags = this.distanceField ? GlState.DISTANCE_FIELD_FLAG : 0.0F;
        boolean s = isBorderClamp(this.wrapS), t = isBorderClamp(this.wrapT);
        boolean minLinear = toFilter(this.minFilter) == FilterMode.LINEAR, magLinear = toFilter(this.magFilter) == FilterMode.LINEAR;
        if ((s || t) && (minLinear || magLinear)) {
            flags += (s ? 256 : 0) + (t ? 512 : 0) + (magLinear ? 0 : 1024) + (minLinear ? 0 : 2048);
        }

        return flags;
    }

    private static boolean isBorderClamp(int glWrap) {
        return glWrap == GL11.GL_CLAMP || glWrap == GL_CLAMP_TO_BORDER;
    }

    private static final int GL_CLAMP_TO_BORDER = 0x812D;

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
