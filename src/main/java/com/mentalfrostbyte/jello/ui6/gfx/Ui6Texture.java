package com.mentalfrostbyte.jello.ui6.gfx;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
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
import org.slf4j.Logger;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * An image on the GPU for {@link Ui6Canvas#image}: RGBA8 with a full mip chain, so it stays smooth when drawn smaller
 * than it is (a 1024 px cover drawn at 96 logical units, for instance).
 *
 * <p>Load one by classpath path ({@link #resource}) or from an image you have decoded ({@link #of}). The GPU texture is
 * made on first use on the render thread; until then (or when the upload is refused inside a render pass)
 * {@link #view()} is null and the canvas skips the draw for that frame.
 */
public final class Ui6Texture {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<String, Ui6Texture> RESOURCES = new HashMap<>();

    private final String label;
    private final int width;
    private final int height;
    private @Nullable BufferedImage pending;
    private @Nullable GpuTexture texture;
    private @Nullable GpuTextureView view;

    private Ui6Texture(String label, BufferedImage image) {
        this.label = label;
        this.width = image.getWidth();
        this.height = image.getHeight();
        this.pending = image;
    }

    /** The PNG at a classpath path such as {@code assets/sigma/gui/sigma/jello_watermark_2x.png}; null when it cannot be read. */
    public static @Nullable Ui6Texture resource(String path) {
        synchronized (RESOURCES) {
            if (RESOURCES.containsKey(path)) {
                return RESOURCES.get(path);
            }

            Ui6Texture texture = null;
            try (InputStream in = Ui6Texture.class.getClassLoader().getResourceAsStream(path)) {
                BufferedImage image = in == null ? null : ImageIO.read(in);
                if (image != null) {
                    texture = new Ui6Texture(path, image);
                } else {
                    LOGGER.warn("UI 6 image not found: {}", path);
                }
            } catch (IOException e) {
                LOGGER.warn("UI 6 image unreadable: {}", path, e);
            }

            RESOURCES.put(path, texture);
            return texture;
        }
    }

    /** A texture for an image you decoded yourself (artwork); close it with {@link #release()} when done. */
    public static Ui6Texture of(String label, BufferedImage image) {
        return new Ui6Texture(label, image);
    }

    public int width() {
        return this.width;
    }

    public int height() {
        return this.height;
    }

    /** The sampled view, created on first call; null if it cannot be created right now. */
    public @Nullable GpuTextureView view() {
        if (this.view != null) {
            return this.view;
        }

        if (this.pending == null || !RenderSystem.isOnRenderThread() || inRenderPass()) {
            return null;
        }

        try {
            this.upload(this.pending);
            this.pending = null;
        } catch (RuntimeException e) {
            LOGGER.error("UI 6 texture upload failed: {}", this.label, e);
            this.pending = null;
        }

        return this.view;
    }

    /** The sampler to use with {@link #view()}: bilinear with mip levels, clamped. */
    public static GpuSampler sampler() {
        return RenderSystem.getSamplerCache().getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
                FilterMode.LINEAR, FilterMode.LINEAR, true);
    }

    /** Frees the GPU texture about a second from now (queued elements may still be about to sample it). */
    public void release() {
        GpuTexture tex = this.texture;
        GpuTextureView v = this.view;
        this.texture = null;
        this.view = null;
        this.pending = null;
        if (tex != null) {
            Ui6Gc.retire(() -> {
                if (v != null) {
                    v.close();
                }

                tex.close();
            });
        }
    }

    private static boolean inRenderPass() {
        return RenderSystem.getDevice().createCommandEncoder() instanceof FrontendCommandEncoder encoder && encoder.isInRenderPass();
    }

    private void upload(BufferedImage image) {
        // Levels down to 1 px on the SHORTER side: a level with a zero dimension (1 x 0 for a wide picture) is refused.
        int levels = 32 - Integer.numberOfLeadingZeros(Math.min(this.width, this.height));
        GpuTexture tex = RenderSystem.getDevice().createTexture(() -> "Jello UI 6 " + this.label,
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_SRC,
                GpuFormat.RGBA8_UNORM, this.width, this.height, 1, levels);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();

        int w = this.width;
        int h = this.height;
        ByteBuffer level = MemoryUtil.memAlloc(w * h * 4);
        int[] argb = image.getRGB(0, 0, w, h, null, 0, w);
        for (int i = 0; i < argb.length; i++) {
            int p = argb[i];
            level.put(i * 4, (byte) (p >> 16)).put(i * 4 + 1, (byte) (p >> 8)).put(i * 4 + 2, (byte) p).put(i * 4 + 3, (byte) (p >>> 24));
        }

        encoder.writeToTexture(tex, level, 0, 0, 0, 0, w, h);
        for (int mip = 1; mip < levels; mip++) {
            int nw = Math.max(1, w >> 1);
            int nh = Math.max(1, h >> 1);
            ByteBuffer next = MemoryUtil.memAlloc(nw * nh * 4);
            for (int y = 0; y < nh; y++) {
                int r0 = Math.min(2 * y, h - 1) * w;
                int r1 = Math.min(2 * y + 1, h - 1) * w;
                for (int x = 0; x < nw; x++) {
                    int c0 = Math.min(2 * x, w - 1);
                    int c1 = Math.min(2 * x + 1, w - 1);
                    for (int c = 0; c < 4; c++) {
                        int sum = (level.get((r0 + c0) * 4 + c) & 255) + (level.get((r0 + c1) * 4 + c) & 255)
                                + (level.get((r1 + c0) * 4 + c) & 255) + (level.get((r1 + c1) * 4 + c) & 255);
                        next.put((y * nw + x) * 4 + c, (byte) ((sum + 2) >> 2));
                    }
                }
            }

            encoder.writeToTexture(tex, next, mip, 0, 0, 0, nw, nh);
            MemoryUtil.memFree(level);
            level = next;
            w = nw;
            h = nh;
        }

        MemoryUtil.memFree(level);
        this.texture = tex;
        this.view = RenderSystem.getDevice().createTextureView(tex);
    }
}
