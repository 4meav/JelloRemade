package com.mentalfrostbyte.jello.ui6.gfx;

import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.Optional;
import net.minecraft.client.renderer.RenderPassLayouts;

/**
 * The blurred copies of the screen that glass draws over.
 *
 * <p>The <b>world</b> copy: glass asks for it ({@link #request}) while it is being drawn. In every world pass after that
 * (for about a tenth of a second), {@link #capture} copies the main target through a <b>dual Kawase</b> chain: blurred down
 * into half, quarter, eighth, ... resolution textures, then back up, so the result is a wide, smooth blur for a handful of
 * small passes. Capture runs at the end of the world pass, so it holds the 3D world before the hand and the HUD. Outside a
 * world nothing is captured and {@link #view()} is null; glass then draws its frosted fallback.
 *
 * <p>The <b>UI</b> copy, for glass over UI ({@code Ui6Canvas.beginGlassLayer}): {@link #captureUi} runs between the GUI
 * renderer's two draw ranges (where vanilla blurs behind its menus, {@code GuiRendererUi6Mixin}), so it holds the world and
 * everything drawn before the layer.
 */
public final class Ui6Backdrop {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long WANTED_NANOS = 120_000_000L;
    private static final int MAX_LEVELS = 5;

    /** One blur chain: level 1 is half resolution and is what the glass samples. */
    private static final class Chain {
        private final String name;
        private final GpuTexture[] textures = new GpuTexture[MAX_LEVELS + 1];
        private final GpuTextureView[] views = new GpuTextureView[MAX_LEVELS + 1];
        private int width;
        private int height;
        private int levels;
        private boolean captured;

        Chain(String name) {
            this.name = name;
        }
    }

    private static final Chain WORLD = new Chain("world");
    private static final Chain UI = new Chain("ui");

    private static long lastRequest;
    private static boolean everRequested;
    private static boolean uiLayerRequested;
    private static boolean failed;

    private Ui6Backdrop() {
    }

    /** Glass calls this while drawing: keeps the world capture running. */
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
        return WORLD.captured && !failed ? WORLD.views[1] : null;
    }

    /** The blurred UI-and-world (half resolution), or null before the first capture. */
    static @Nullable GpuTextureView uiView() {
        return UI.captured && !failed ? UI.views[1] : null;
    }

    public static GpuSampler sampler() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
    }

    /** Size of the framebuffer the world copy was captured from, in physical px (backdrop uv = position / this). */
    public static int width() {
        return WORLD.width;
    }

    public static int height() {
        return WORLD.height;
    }

    static int uiWidth() {
        return UI.width;
    }

    static int uiHeight() {
        return UI.height;
    }

    /** The canvas started a glass layer this frame: capture at the GUI renderer's blur boundary. */
    static void requestUiLayer() {
        uiLayerRequested = true;
    }

    /** True once per requested layer: the GUI renderer is at the boundary. */
    public static boolean consumeUiLayer() {
        boolean requested = uiLayerRequested;
        uiLayerRequested = false;
        return requested;
    }

    /** Captures and blurs the main target for world glass. Called inside the world pass, after the world was drawn. */
    public static void capture() {
        capture(WORLD);
    }

    /** Captures and blurs the main target for glass over UI. Called between the GUI renderer's draw ranges. */
    public static void captureUi() {
        capture(UI);
    }

    private static void capture(Chain chain) {
        if (failed || !Ui6Pipelines.ready()) {
            return;
        }

        try {
            RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
            GpuTextureView source = main.getColorTextureView();
            if (source == null) {
                return;
            }

            ensure(chain, main.width, main.height, Ui6Tokens.backdropLevels());
            GpuTextureView in = source;
            for (int i = 1; i <= chain.levels; i++) {
                pass(Ui6Pipelines.KAWASE_DOWN, in, chain.views[i]);
                in = chain.views[i];
            }

            for (int i = chain.levels - 1; i >= 1; i--) {
                pass(Ui6Pipelines.KAWASE_UP, chain.views[i + 1], chain.views[i]);
            }

            chain.captured = true;
        } catch (RuntimeException e) {
            LOGGER.error("UI 6 backdrop capture failed, glass falls back to a frosted tint", e);
            failed = true;
        }
    }

    private static void ensure(Chain chain, int width, int height, int wantedLevels) {
        if (width == chain.width && height == chain.height && wantedLevels == chain.levels && chain.views[1] != null) {
            return;
        }

        release(chain);
        chain.width = width;
        chain.height = height;
        chain.levels = wantedLevels;
        for (int i = 1; i <= chain.levels; i++) {
            int w = Math.max(1, (width + (1 << i) - 1) >> i);
            int h = Math.max(1, (height + (1 << i) - 1) >> i);
            String label = "Jello UI 6 backdrop " + chain.name + " " + i;
            chain.textures[i] = RenderSystem.getDevice().createTexture(() -> label,
                    GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                    GpuFormat.RGBA8_UNORM, w, h, 1, 1);
            chain.views[i] = RenderSystem.getDevice().createTextureView(chain.textures[i]);
        }

        chain.captured = false;
    }

    private static void release(Chain chain) {
        for (int i = 1; i <= MAX_LEVELS; i++) {
            GpuTexture tex = chain.textures[i];
            GpuTextureView view = chain.views[i];
            chain.textures[i] = null;
            chain.views[i] = null;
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
                .createRenderPass(() -> "Jello UI 6 backdrop", RenderPassLayouts.COLOR_ONLY, destination, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", source, sampler);
            pass.draw(3, 1, 0, 0);
        }
    }
}
