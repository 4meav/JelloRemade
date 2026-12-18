package com.mentalfrostbyte.jello.studio.play;

import com.mentalfrostbyte.jello.studio.export.Exporter;
import com.mentalfrostbyte.mixin.replay.StudioTargetsAccessor;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Optional;
import net.minecraft.client.renderer.RenderPassLayouts;

/**
 * Studio's two GPU passes, both run right after the world is drawn and before the hand, the HUD and screens: depth of
 * field on the game's own target, and the copy the editor's preview shows.
 */
public final class StudioRender {
	private static final Logger LOGGER = LogUtils.getLogger();

	private static final RenderPipeline OPAQUE = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("sigma", "pipeline/studio_opaque"))
			.withVertexShader(Identifier.withDefaultNamespace("core/screentriangle"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("sigma", "core/studio_opaque"))
			.withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
			.withColorTargetState(ColorTargetState.DEFAULT)
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.build();

	private static final RenderPipeline DOF = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
			.withLocation(Identifier.fromNamespaceAndPath("sigma", "pipeline/studio_dof"))
			.withVertexShader(Identifier.withDefaultNamespace("core/screentriangle"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("sigma", "core/studio_dof"))
			.withBindGroupLayout(BindGroupLayout.builder()
					.withUniform("DofInfo", UniformType.UNIFORM_BUFFER)
					.withUniform("Sampler0", UniformType.COMBINED_IMAGE_SAMPLER)
					.withUniform("Sampler1", UniformType.COMBINED_IMAGE_SAMPLER)
					.build())
			.withColorTargetState(ColorTargetState.DEFAULT)
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.build();

	/** The preview is copied while a screen keeps asking for it. */
	private static long previewAskedAt;
	private static @Nullable TextureTarget preview;
	private static boolean previewFilled;
	private static @Nullable TextureTarget scratch;
	private static @Nullable GpuBuffer dofInfo;
	private static boolean previewBroken;
	private static float previewScale = 1.0F;
	private static boolean offscreen;
	private static long insetAskedAt;
	private static int insetFrame;
	private static TextureTarget @Nullable [] insetTargets;
	private static boolean insetFilled;
	private static boolean dofBroken;

	private StudioRender() {
	}

	/** True while a world is being drawn off screen; Studio screens sit that extraction out. */
	public static boolean offscreen() {
		return offscreen;
	}

	/** One world render at a chosen size into the given targets, leaving the window's untouched. */
	public static void drawWorld(Minecraft mc, RenderTarget main, RenderTarget hud) {
		GameRenderer renderer = mc.gameRenderer;
		StudioTargetsAccessor targets = (StudioTargetsAccessor) renderer;
		RenderTarget oldMain = renderer.mainRenderTarget();
		RenderTarget oldHud = targets.sigma$hud3DTarget();
		Window window = mc.getWindow();
		int width = window.getWidth();
		int height = window.getHeight();
		window.setWidth(main.width);
		window.setHeight(main.height);
		targets.sigma$setMainRenderTarget(main);
		targets.sigma$setHud3DTarget(hud);
		offscreen = true;
		try {
			DeltaTracker delta = mc.getDeltaTracker();
			renderer.update(delta);
			renderer.extract(delta, true);
			renderer.renderLevel();
		} finally {
			offscreen = false;
			window.setWidth(width);
			window.setHeight(height);
			targets.sigma$setMainRenderTarget(oldMain);
			targets.sigma$setHud3DTarget(oldHud);
		}
	}

	/** Targets of a size, in the formats the game's own use. */
	public static TextureTarget[] targets(Minecraft mc, String label, int width, int height) {
		RenderTarget main = mc.gameRenderer.mainRenderTarget();
		RenderTarget hud = ((StudioTargetsAccessor) mc.gameRenderer).sigma$hud3DTarget();
		return new TextureTarget[]{
				new TextureTarget(label, width, height, main.getColorTexture().getFormat(), main.getDepthTexture().getFormat()),
				// The game's hand target keeps depth only, so it has no colour format to copy.
				new TextureTarget(label + " hand", width, height, hud.getColorTexture() == null ? null : hud.getColorTexture().getFormat(),
						hud.getDepthTexture().getFormat())
		};
	}

	// ---- the camera-view inset ----

	public static void requestInset() {
		insetAskedAt = System.nanoTime();
	}

	public static @Nullable GpuTextureView insetView() {
		return insetTargets != null && insetFilled ? insetTargets[0].getColorTextureView() : null;
	}

	/** At the start of a frame: draws the path camera's view for the inset, a few times a second. */
	public static void beforeFrame(Minecraft mc) {
		Director director = Director.active();
		if (director == null || mc.level == null || System.nanoTime() - insetAskedAt > 250_000_000L
				|| ++insetFrame % 4 != 0 || director.project().camera.isEmpty()) {
			return;
		}
		try {
			if (insetTargets == null) {
				insetTargets = targets(mc, "Jello Studio inset", 480, 270);
			}
			director.peek(true);
			drawWorld(mc, insetTargets[0], insetTargets[1]);
			insetFilled = true;
		} catch (RuntimeException e) {
			LOGGER.warn("Studio: cannot draw the camera view", e);
			insetAskedAt = 0L;
		} finally {
			director.peek(false);
		}
	}

	public static void requestPreview() {
		previewAskedAt = System.nanoTime();
	}

	/** 0.5 copies the preview at half resolution. */
	public static void previewScale(float scale) {
		previewScale = scale;
	}

	public static float previewScale() {
		return previewScale;
	}

	/** The last world frame, or null before there is one. */
	public static @Nullable GpuTextureView previewView() {
		return preview != null && previewFilled ? preview.getColorTextureView() : null;
	}

	public static int previewWidth() {
		return preview == null ? 16 : preview.width;
	}

	public static int previewHeight() {
		return preview == null ? 9 : preview.height;
	}

	/** Forgets the preview (another project, or the editor closing), so no stale frame shows. */
	public static void clearPreview() {
		previewFilled = false;
	}

	public static void afterWorld(RenderTarget main, CameraRenderState camera) {
		Director director = Director.active();
		if (director == null || main.getColorTextureView() == null) {
			return;
		}
		double[] lens = director.lens();
		if (lens != null && !dofBroken) {
			depthOfField(main, camera, (float) lens[0], (float) lens[1]);
		}
		Exporter.afterWorld(main);
		if (!offscreen && System.nanoTime() - previewAskedAt < 250_000_000L && !previewBroken) {
			copyPreview(main);
		}
	}

	private static TextureTarget fit(@Nullable TextureTarget old, String label, RenderTarget like) {
		if (old != null && old.width == like.width && old.height == like.height) {
			return old;
		}
		if (old != null) {
			old.destroyBuffers();
		}
		return new TextureTarget(label, like.width, like.height, like.getColorTexture().getFormat(),
				like.getDepthTexture().getFormat());
	}

	private static void copyPreview(RenderTarget main) {
		try {
			int width = Math.max(16, Math.round(main.width * previewScale));
			int height = Math.max(9, Math.round(main.height * previewScale));
			if (preview == null || preview.width != width || preview.height != height) {
				if (preview != null) {
					preview.destroyBuffers();
				}
				preview = new TextureTarget("Jello Studio preview", width, height, main.getColorTexture().getFormat(),
						main.getDepthTexture().getFormat());
			}
			GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
			try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
					.createRenderPass(() -> "Jello Studio preview", RenderPassLayouts.COLOR_ONLY, preview.getColorTextureView(), Optional.empty())) {
				pass.setPipeline(RenderSystem.getCompiledPipeline(OPAQUE, pass.activeSubpass()));
				RenderSystem.bindDefaultUniforms(pass);
				pass.setUniform("InSampler", main.getColorTextureView(), sampler);
				pass.draw(3, 1, 0, 0);
			}
			previewFilled = true;
		} catch (RuntimeException e) {
			LOGGER.error("Studio: the preview cannot be drawn", e);
			previewBroken = true;
		}
	}

	private static void depthOfField(RenderTarget main, CameraRenderState camera, float focus, float aperture) {
		float strength = Math.min(26.0F, Math.max(0.0F, 34.0F / Math.max(1.0F, aperture) - 2.0F)) * main.height / 1080.0F;
		if (strength < 0.75F || main.getDepthTextureView() == null) {
			return;
		}
		try {
			scratch = fit(scratch, "Jello Studio depth of field", main);
			// A perspective depth is a + b / distance; a and b come straight out of the projection matrix.
			Matrix4f projection = camera.projectionMatrix;
			boolean zeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
			float a = zeroToOne ? -projection.m22() : (1.0F - projection.m22()) / 2.0F;
			float b = zeroToOne ? projection.m32() : projection.m32() / 2.0F;
			if (dofInfo == null) {
				dofInfo = RenderSystem.getDevice().createBuffer(() -> "Jello Studio lens",
						GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 32L);
			}
			ByteBuffer data = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder());
			data.putFloat(Math.max(0.5F, focus)).putFloat(strength).putFloat(a).putFloat(b);
			data.putFloat(1.0F / main.width).putFloat(1.0F / main.height).putFloat(0.0F).putFloat(0.0F);
			data.flip();
			RenderSystem.getDevice().createCommandEncoder().writeToBuffer(dofInfo.slice(), data);
			GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
			GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
			try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
					.createRenderPass(() -> "Jello Studio depth of field", RenderPassLayouts.COLOR_ONLY, scratch.getColorTextureView(), Optional.empty())) {
				pass.setPipeline(RenderSystem.getCompiledPipeline(DOF, pass.activeSubpass()));
				RenderSystem.bindDefaultUniforms(pass);
				pass.setUniform("DofInfo", dofInfo);
				pass.setUniform("Sampler0", main.getColorTextureView(), linear);
				pass.setUniform("Sampler1", main.getDepthTextureView(), nearest);
				pass.draw(3, 1, 0, 0);
			}
			main.copyColorFrom(scratch);
		} catch (RuntimeException e) {
			LOGGER.error("Studio: depth of field is off, the pass failed", e);
			dofBroken = true;
		}
	}
}
