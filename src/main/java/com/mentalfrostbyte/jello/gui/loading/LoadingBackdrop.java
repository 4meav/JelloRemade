package com.mentalfrostbyte.jello.gui.loading;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Gc;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Pipelines;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.Optional;

/**
 * The blurred last world frame behind the portal and leaving screens (boards L4 and L5): taken at the end of the world
 * pass, before the hand and the HUD, only while a loading screen may come next (the pause menu is open, or the player
 * stands in a portal), and kept as it is once the loading screen is up. Nothing is drawn or blurred during the load.
 * Same dual Kawase chain as UI 6 glass, a little wider.
 */
final class LoadingBackdrop {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int LEVELS = 5;
    /** A snapshot older than this when the screen opens is not the frame just left. */
    private static final long FRESH_MS = 3000L;

    private static final GpuTexture[] TEXTURES = new GpuTexture[LEVELS + 1];
    private static final GpuTextureView[] VIEWS = new GpuTextureView[LEVELS + 1];
    private static int width;
    private static int height;
    private static long capturedAt;
    private static boolean installed;
    private static boolean failed;

    private LoadingBackdrop() {
    }

    /** Registers the capture with the world pass. Idempotent; called when a session starts. */
    static void install() {
        if (installed) {
            return;
        }
        installed = true;
        SigmaFrame.addWorldPassListener(() -> {
            if (wanted()) {
                SigmaFrame.afterWorldPass(LoadingBackdrop::capture);
            }
        });
    }

    private static boolean wanted() {
        if (failed) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() instanceof PauseScreen) {
            return true;
        }
        LocalPlayer player = mc.player;
        return mc.gui.screen() == null && player != null && player.portalProcess != null;
    }

    /** The snapshot, when it was taken within a few seconds of {@code since} (the moment the screen's trip began). */
    static @Nullable GpuTextureView view(long since) {
        return !failed && VIEWS[1] != null && capturedAt != 0L && since - capturedAt < FRESH_MS ? VIEWS[1] : null;
    }

    static GpuSampler sampler() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
    }

    private static void capture() {
        if (failed || !Ui6Pipelines.ready()) {
            return;
        }
        try {
            RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
            GpuTextureView source = main.getColorTextureView();
            if (source == null) {
                return;
            }
            ensure(main.width, main.height);
            GpuTextureView in = source;
            for (int i = 1; i <= LEVELS; i++) {
                pass(Ui6Pipelines.KAWASE_DOWN, in, VIEWS[i]);
                in = VIEWS[i];
            }
            for (int i = LEVELS - 1; i >= 1; i--) {
                pass(Ui6Pipelines.KAWASE_UP, VIEWS[i + 1], VIEWS[i]);
            }
            capturedAt = Util.getMillis();
        } catch (RuntimeException e) {
            LOGGER.error("Loading screen backdrop capture failed; the loading screens use their plain backdrop", e);
            failed = true;
        }
    }

    private static void ensure(int w, int h) {
        if (w == width && h == height && VIEWS[1] != null) {
            return;
        }
        release();
        width = w;
        height = h;
        for (int i = 1; i <= LEVELS; i++) {
            int lw = Math.max(1, (w + (1 << i) - 1) >> i);
            int lh = Math.max(1, (h + (1 << i) - 1) >> i);
            String label = "Jello loading backdrop " + i;
            TEXTURES[i] = RenderSystem.getDevice().createTexture(() -> label,
                    GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                    GpuFormat.RGBA8_UNORM, lw, lh, 1, 1);
            VIEWS[i] = RenderSystem.getDevice().createTextureView(TEXTURES[i]);
        }
        capturedAt = 0L;
    }

    private static void release() {
        for (int i = 1; i <= LEVELS; i++) {
            GpuTexture texture = TEXTURES[i];
            GpuTextureView view = VIEWS[i];
            TEXTURES[i] = null;
            VIEWS[i] = null;
            if (texture != null) {
                Ui6Gc.retire(() -> {
                    if (view != null) {
                        view.close();
                    }
                    texture.close();
                });
            }
        }
    }

    private static void pass(RenderPipeline pipeline, GpuTextureView source, GpuTextureView destination) {
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "Jello loading backdrop", RenderPassLayouts.COLOR_ONLY, destination, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", source, sampler());
            pass.draw(3, 1, 0, 0);
        }
    }
}
