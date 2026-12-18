package com.mentalfrostbyte.compat.gl;

import com.mentalfrostbyte.compat.pipeline.SigmaPipelines;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.renderer.RenderPassLayouts;

/**
 * 1.16's two-pass {@code blur} post chain on the render API ({@link SigmaPipelines#BLUR116}): a horizontal box pass into
 * a swap texture, then a vertical one. Used for the GUI screen blur ({@code RenderUtil2.blur}, applied to the level
 * before the GUI as 1.16's game-renderer post shader) and the HQ in-game blur ({@code BlurEngine}, the level at the
 * end of the world pass, drawn under HUD panels).
 */
public final class Blur116 {
    private static final Target SCREEN_SWAP = new Target("Sigma blur116 swap");
    private static final Target HQ_SWAP = new Target("Sigma HQ blur swap");
    private static final Target HQ = new Target("Sigma HQ blur");
    private static final Map<Integer, GpuBuffer> PARAMS = new HashMap<>();
    private static final int PARAMS_SIZE = new Std140SizeCalculator().putVec2().putFloat().get();
    private static boolean hqReady;

    private Blur116() {
    }

    /** The screen blur: blurs the color of {@code main} in place (1.16 {@code shaders/post/blur.json}). */
    public static void applyScreenBlur(RenderTarget main, int radius) {
        GpuTextureView color = main.getColorTextureView();
        if (color == null || radius < 0) {
            return;
        }

        GpuTextureView swap = SCREEN_SWAP.ensure(main.width, main.height);
        pass(color, swap, radius, false);
        pass(swap, color, radius, true);
    }

    /** The HQ in-game blur: blurs the color of {@code main} into the HQ texture, for {@link #hqView()}. */
    public static void captureHq(RenderTarget main, int radius) {
        GpuTextureView color = main.getColorTextureView();
        if (color == null) {
            return;
        }

        GpuTextureView swap = HQ_SWAP.ensure(main.width, main.height);
        GpuTextureView out = HQ.ensure(main.width, main.height);
        pass(color, swap, radius, false);
        pass(swap, out, radius, true);
        hqReady = true;
    }

    /** The last HQ blur (1.16 {@code BlurEngine.frameBuff}), or null before the first one. */
    public static @Nullable GpuTextureView hqView() {
        return hqReady ? HQ.view : null;
    }

    private static void pass(GpuTextureView source, GpuTextureView destination, int radius, boolean vertical) {
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "Sigma blur116", RenderPassLayouts.COLOR_ONLY, destination, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(SigmaPipelines.BLUR116, pass.activeSubpass()));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", source, sampler);
            pass.setUniform("SigmaBlur", params(radius, vertical));
            pass.draw(3, 1, 0, 0);
        }
    }

    /** One immutable uniform buffer per radius and direction (Sigma uses a handful of integer radii). */
    private static GpuBuffer params(int radius, boolean vertical) {
        return PARAMS.computeIfAbsent(radius * 2 + (vertical ? 1 : 0), key -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                Std140Builder builder = Std140Builder.onStack(stack, PARAMS_SIZE);
                builder.putVec2(vertical ? 0.0F : 1.0F, vertical ? 1.0F : 0.0F);
                builder.putFloat((float) radius);
                return RenderSystem.getDevice().createBuffer(() -> "Sigma blur116 radius " + radius, GpuBuffer.USAGE_UNIFORM, builder.get());
            }
        });
    }

    /** A color texture the size of the main target, recreated on resize. */
    private static final class Target {
        private final String label;
        private @Nullable GpuTexture texture;
        private @Nullable GpuTextureView view;

        Target(String label) {
            this.label = label;
        }

        GpuTextureView ensure(int width, int height) {
            if (this.texture == null || this.texture.getWidth(0) != width || this.texture.getHeight(0) != height) {
                if (this.view != null) {
                    this.view.close();
                }

                if (this.texture != null) {
                    this.texture.close();
                }

                // 1.16 post targets start cleared to transparent black.
                this.texture = RenderSystem.getDevice().createTexture(this.label,
                        GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                        GpuFormat.RGBA8_UNORM, width, height, 1, 1);
                this.view = RenderSystem.getDevice().createTextureView(this.texture);
                RenderSystem.getDevice().createCommandEncoder().clearColorTexture(this.texture, new Vector4f(0.0F));
            }

            return this.view;
        }
    }
}
