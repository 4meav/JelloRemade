package com.mentalfrostbyte.jello.ui6.gfx;

import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.Optional;

/**
 * The blurred copy of the world that glass cards draw over.
 *
 * <p>Glass asks for it ({@link #request}) while it is being drawn. In every world pass after that (for about
 * a tenth of a second), {@link #capture} copies the main target through a <b>dual Kawase</b> chain: the main target is
 * blurred down into half, quarter, eighth, ... resolution textures, then back up, so the result is a wide, smooth blur for
 * a handful of small passes. The glass samples the half-resolution result with bilinear filtering.
 *
 * <p>Capture runs at the end of the world pass, so the backdrop is the 3D world before the hand and the HUD. Outside a world
 * (the title screen) nothing is captured and {@link #view()} is null; glass then draws its frosted fallback.
 */
public final class Ui6Backdrop {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long WANTED_NANOS = 120_000_000L;
    private static final int MAX_LEVELS = 5;

    private static long lastRequest;
    private static boolean everRequested;
    private static boolean captured;
    private static boolean failed;
    private static int baseWidth;
    private static int baseHeight;
    private static int levels;
    private static final GpuTexture[] TEXTURES = new GpuTexture[MAX_LEVELS + 1];
    private static final GpuTextureView[] VIEWS = new GpuTextureView[MAX_LEVELS + 1];

    private Ui6Backdrop() {
    }

    /** Glass calls this while drawing: keeps the capture running. */
    public static void request() {
        lastRequest = System.nanoTime();
        everRequested = true;
    }

    /** True while glass has asked for the backdrop recently. */
    public static boolean wanted() {
        return everRequested && !failed && System.nanoTime() - lastRequest < WANTED_NANOS;
    }

    /** The blurred world (half resolution), or null before the first capture. */
    public static @Nullable GpuTextureView view() {
        return captured && !failed ? VIEWS[1] : null;
    }

    public static GpuSampler sampler() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
    }

    /** Size of the framebuffer the backdrop was captured from, in physical px (backdrop uv = position / this). */
    public static int width() {
        return baseWidth;
    }

    public static int height() {
        return baseHeight;
    }

    /** Captures and blurs the main target. Called inside the world pass, after the world was drawn. */
    public static void capture() {
        if (failed || !Ui6Pipelines.ready()) {
            return;
        }

        try {
            RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
            GpuTextureView source = main.getColorTextureView();
            if (source == null) {
                return;
            }

            int wanted = Ui6Tokens.backdropLevels();
            ensure(main.width, main.height, wanted);
            GpuTextureView in = source;
            for (int i = 1; i <= levels; i++) {
                pass(Ui6Pipelines.KAWASE_DOWN, in, VIEWS[i]);
                in = VIEWS[i];
            }

            for (int i = levels - 1; i >= 1; i--) {
                pass(Ui6Pipelines.KAWASE_UP, VIEWS[i + 1], VIEWS[i]);
            }

            captured = true;
        } catch (RuntimeException e) {
            LOGGER.error("UI 6 backdrop capture failed, glass falls back to a frosted tint", e);
            failed = true;
        }
    }

    private static void ensure(int width, int height, int wantedLevels) {
        if (width == baseWidth && height == baseHeight && wantedLevels == levels && VIEWS[1] != null) {
            return;
        }

        release();
        baseWidth = width;
        baseHeight = height;
        levels = wantedLevels;
        for (int i = 1; i <= levels; i++) {
            int w = Math.max(1, (width + (1 << i) - 1) >> i);
            int h = Math.max(1, (height + (1 << i) - 1) >> i);
            int level = i;
            TEXTURES[i] = RenderSystem.getDevice().createTexture(() -> "Jello UI 6 backdrop " + level,
                    GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                    GpuFormat.RGBA8_UNORM, w, h, 1, 1);
            VIEWS[i] = RenderSystem.getDevice().createTextureView(TEXTURES[i]);
        }

        captured = false;
    }

    private static void release() {
        for (int i = 1; i <= MAX_LEVELS; i++) {
            GpuTexture tex = TEXTURES[i];
            GpuTextureView view = VIEWS[i];
            TEXTURES[i] = null;
            VIEWS[i] = null;
            if (tex != null) {
                // Glass elements queued this frame may still point at the view.
                Ui6Gc.retire(() -> {
                    if (view != null) {
                        view.close();
                    }

                    tex.close();
                });
            }
        }
    }

    private static void pass(RenderPipeline pipeline, GpuTextureView source, GpuTextureView destination) {
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "Jello UI 6 backdrop", destination, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", source, sampler);
            pass.draw(3, 1, 0, 0);
        }
    }
}
