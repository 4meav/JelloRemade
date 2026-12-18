package com.mentalfrostbyte.jello.module.impl.render.pvp;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;
import org.joml.Vector4f;
import org.slf4j.Logger;

import java.util.Optional;
import com.mentalfrostbyte.compat.MthCompat;
import net.minecraft.client.renderer.RenderPassLayouts;

/**
 * Full-screen post effects of the PvP visuals: Motion Blur and Color Saturation. Both run on the finished world
 * frame (hand included) before the HUD, from {@code mixin.pvpvisuals.PvpGameRendererMixin}, as plain render passes
 * over the main target's color texture and a swap texture, the way {@code compat.gl.Blur116} does.
 * <p>
 * The pipelines are built on first use and are not registered with the resource reload, so a bad shader can only
 * fail when an effect is switched on; the first failure is logged and turns the effects off.
 */
public final class PvpPostProcess {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NAMESPACE = "sigma";
    private static final int GRADE_SIZE = new Std140SizeCalculator().putFloat().putFloat().get();
    private static final int BLUR_SIZE = new Std140SizeCalculator().putFloat().get();

    private static final BindGroupLayout GRADE_PARAMS = BindGroupLayout.builder().withUniform("SigmaPvpGrade", UniformType.UNIFORM_BUFFER).build();
    private static final BindGroupLayout BLUR_PARAMS = BindGroupLayout.builder().withUniform("SigmaPvpBlur", UniformType.UNIFORM_BUFFER).build();
    private static final BindGroupLayout PREV_SAMPLER = BindGroupLayout.builder().withUniform("PrevSampler", UniformType.COMBINED_IMAGE_SAMPLER).build();

    private static @Nullable RenderPipeline gradePipeline;
    private static @Nullable RenderPipeline blurPipeline;
    private static @Nullable MappableRingBuffer gradeUbo;
    private static @Nullable MappableRingBuffer blurUbo;

    private static final Target SWAP = new Target("Sigma PvP swap");
    private static final Target PREVIOUS = new Target("Sigma PvP previous frame");
    private static boolean previousValid;
    private static boolean failed;

    private static float lastYaw;
    private static float lastPitch;
    private static double lastX;
    private static double lastY;
    private static double lastZ;
    private static long lastNanos;
    private static boolean haveLast;

    private PvpPostProcess() {
    }

    /** One frame: Motion Blur, then Color Saturation, in place on {@code main}'s color texture. */
    public static void apply(RenderTarget main) {
        MotionBlur blur = MotionBlur.active;
        ColorSaturation grade = ColorSaturation.active;
        boolean doBlur = blur != null && blur.isEnabled();
        boolean doGrade = grade != null && grade.isEnabled();
        if (!doBlur) {
            previousValid = false;
            haveLast = false;
        }

        if (failed || (!doBlur && !doGrade)) {
            return;
        }

        GpuTextureView color = main.getColorTextureView();
        if (color == null) {
            return;
        }

        try {
            GpuTextureView swap = SWAP.ensure(main.width, main.height);
            GpuTextureView source = color;
            if (doBlur) {
                GpuTextureView previous = PREVIOUS.ensure(main.width, main.height);
                if (PREVIOUS.justCreated) {
                    previousValid = false;
                }

                float weight = motionWeight(blur.strength());
                if (previousValid && weight > 0.001F) {
                    blurPass(color, previous, swap, weight);
                    gradePass(swap, previous, 1.0F, 1.0F);
                    source = swap;
                } else {
                    gradePass(color, previous, 1.0F, 1.0F);
                }

                previousValid = true;
            }

            if (doGrade) {
                float saturation = grade.saturation();
                float contrast = grade.contrast();
                if (source == color) {
                    gradePass(color, swap, saturation, contrast);
                    gradePass(swap, color, 1.0F, 1.0F);
                } else {
                    gradePass(source, color, saturation, contrast);
                }
            } else if (source != color) {
                gradePass(source, color, 1.0F, 1.0F);
            }
        } catch (RuntimeException | LinkageError e) {
            failed = true;
            LOGGER.error("PvP post effects failed, turning them off", e);
        }
    }

    /**
     * The previous frame's weight: the strength scaled by how fast the camera turned and moved this frame (so a still
     * view stays sharp), corrected for the frame time so the trail length does not depend on the frame rate.
     */
    private static float motionWeight(float strength) {
        Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
        long now = System.nanoTime();
        float yaw = camera.yRot();
        float pitch = camera.xRot();
        double x = camera.position().x;
        double y = camera.position().y;
        double z = camera.position().z;
        float weight = 0.0F;
        if (haveLast) {
            double dt = Math.max(1.0E-4, (now - lastNanos) / 1.0E9);
            double turn = Math.hypot(Mth.wrapDegrees(yaw - lastYaw), pitch - lastPitch);
            double move = Math.sqrt((x - lastX) * (x - lastX) + (y - lastY) * (y - lastY) + (z - lastZ) * (z - lastZ));
            // Degrees per second, plus 60 degrees per block moved per frame-second.
            double speed = (turn + move * 60.0) / dt;
            float motion = (float) Math.min(1.0, Math.sqrt(speed / 360.0));
            float at60 = Math.min(0.92F, strength * 0.92F) * motion;
            weight = (float) Math.pow(at60, MthCompat.clamp(dt * 60.0, 0.25, 4.0));
        }

        haveLast = true;
        lastYaw = yaw;
        lastPitch = pitch;
        lastX = x;
        lastY = y;
        lastZ = z;
        lastNanos = now;
        return weight;
    }

    private static void gradePass(GpuTextureView source, GpuTextureView destination, float saturation, float contrast) {
        MappableRingBuffer ubo = gradeUbo;
        if (ubo == null) {
            ubo = gradeUbo = new MappableRingBuffer(() -> "Sigma PvP grade", 130, GRADE_SIZE);
        }

        try (GpuBufferSlice.MappedView view = ubo.currentBuffer().map(false, true)) {
            Std140Builder.intoBuffer(view.data()).putFloat(saturation).putFloat(contrast);
        }

        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "Sigma PvP grade", RenderPassLayouts.COLOR_ONLY, destination, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(gradePipeline(), pass.activeSubpass()));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", source, sampler);
            pass.setUniform("SigmaPvpGrade", ubo.currentBuffer());
            pass.draw(3, 1, 0, 0);
        }

        ubo.rotate();
    }

    private static void blurPass(GpuTextureView current, GpuTextureView previous, GpuTextureView destination, float weight) {
        MappableRingBuffer ubo = blurUbo;
        if (ubo == null) {
            ubo = blurUbo = new MappableRingBuffer(() -> "Sigma PvP blur", 130, BLUR_SIZE);
        }

        try (GpuBufferSlice.MappedView view = ubo.currentBuffer().map(false, true)) {
            Std140Builder.intoBuffer(view.data()).putFloat(weight);
        }

        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
                .createRenderPass(() -> "Sigma PvP motion blur", RenderPassLayouts.COLOR_ONLY, destination, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(blurPipeline(), pass.activeSubpass()));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("InSampler", current, sampler);
            pass.setUniform("PrevSampler", previous, sampler);
            pass.setUniform("SigmaPvpBlur", ubo.currentBuffer());
            pass.draw(3, 1, 0, 0);
        }

        ubo.rotate();
    }

    private static RenderPipeline gradePipeline() {
        if (gradePipeline == null) {
            gradePipeline = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                    .withLocation(id("pipeline/pvp_color_grade"))
                    .withVertexShader(Identifier.withDefaultNamespace("core/screentriangle"))
                    .withFragmentShader(id("pvp/color_grade"))
                    .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
                    .withBindGroupLayout(GRADE_PARAMS)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .build();
        }

        return gradePipeline;
    }

    private static RenderPipeline blurPipeline() {
        if (blurPipeline == null) {
            blurPipeline = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                    .withLocation(id("pipeline/pvp_motion_blur"))
                    .withVertexShader(Identifier.withDefaultNamespace("core/screentriangle"))
                    .withFragmentShader(id("pvp/motion_blur"))
                    .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
                    .withBindGroupLayout(PREV_SAMPLER)
                    .withBindGroupLayout(BLUR_PARAMS)
                    .withColorTargetState(ColorTargetState.DEFAULT)
                    .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                    .build();
        }

        return blurPipeline;
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(NAMESPACE, path);
    }

    /** A color texture the size of the main target, recreated (and cleared) on resize. */
    private static final class Target {
        private final String label;
        private @Nullable GpuTexture texture;
        private @Nullable GpuTextureView view;
        boolean justCreated;

        Target(String label) {
            this.label = label;
        }

        GpuTextureView ensure(int width, int height) {
            this.justCreated = false;
            if (this.texture == null || this.texture.getWidth(0) != width || this.texture.getHeight(0) != height) {
                if (this.view != null) {
                    this.view.close();
                }

                if (this.texture != null) {
                    this.texture.close();
                }

                this.texture = RenderSystem.getDevice().createTexture(this.label,
                        GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                        GpuFormat.RGBA8_UNORM, width, height, 1, 1);
                this.view = RenderSystem.getDevice().createTextureView(this.texture);
                RenderSystem.getDevice().createCommandEncoder().clearColorTexture(this.texture, new Vector4f(0.0F));
                this.justCreated = true;
            }

            return this.view;
        }
    }
}
