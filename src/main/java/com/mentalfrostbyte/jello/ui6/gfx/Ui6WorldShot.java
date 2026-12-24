package com.mentalfrostbyte.jello.ui6.gfx;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/**
 * A sharp copy of the 3D world, for a screen that shows part of it in a picture. Taken after the world pass while a screen
 * asks for it ({@link #request}), like {@link Ui6Backdrop}'s blurred one; row 0 is the top.
 */
public final class Ui6WorldShot {
    private static final long WANTED_NANOS = 120_000_000L;

    private static @Nullable GpuTexture texture;
    private static @Nullable GpuTextureView view;
    private static int width;
    private static int height;
    private static long lastRequest;
    private static boolean everRequested;
    private static boolean captured;
    private static boolean failed;

    private Ui6WorldShot() {
    }

    /** The picture is being drawn: keeps the copies coming. */
    public static void request() {
        long now = System.nanoTime();
        if (!everRequested || now - lastRequest > WANTED_NANOS) {
            captured = false; // the last copy is from another time
        }

        lastRequest = now;
        everRequested = true;
    }

    public static boolean wanted() {
        return everRequested && !failed && System.nanoTime() - lastRequest < WANTED_NANOS;
    }

    /** The world as it was drawn last frame, or null before the first copy. */
    public static @Nullable GpuTextureView view() {
        return captured && !failed ? view : null;
    }

    /** Copies the main target. Called after the world pass. */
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

            if (view == null || width != main.width || height != main.height) {
                release();
                width = main.width;
                height = main.height;
                texture = RenderSystem.getDevice().createTexture(() -> "Jello UI 6 world shot",
                        GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
                view = RenderSystem.getDevice().createTextureView(texture);
            }

            Ui6Backdrop.pass(Ui6Pipelines.KAWASE_FLIP, source, view);
            captured = true;
        } catch (RuntimeException e) {
            com.mojang.logging.LogUtils.getLogger().error("The copy of the world failed", e);
            failed = true;
        }
    }

    /** Copies {@code source}, a picture drawn like the world (row 0 at the bottom), the right way up for the UI canvas. */
    public static void flip(GpuTextureView source, GpuTextureView destination) {
        Ui6Backdrop.pass(Ui6Pipelines.KAWASE_FLIP, source, destination);
    }

    private static void release() {
        GpuTexture oldTexture = texture;
        GpuTextureView oldView = view;
        texture = null;
        view = null;
        if (oldTexture != null) {
            Ui6Gc.retire(() -> {
                if (oldView != null) {
                    oldView.close();
                }

                oldTexture.close();
            });
        }
    }
}
