package com.mentalfrostbyte.jello.module.impl.render.entityesp;

import com.mentalfrostbyte.mixin.espe.RenderSetupAccessor;
import com.mentalfrostbyte.mixin.espe.RenderTypeAccessor;
import com.mentalfrostbyte.mixin.espe.TextureBindingAccessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PolygonMode;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Render types for {@link Chams}. Both pipelines have <b>no depth state</b>, which the 26.x "See through features"
 * pass requires (it binds only the main colour target, after the whole level, outline pass included; vanilla uses it
 * for see-through name tags). Compiled lazily on first use, like Sigma's uncommon world pipelines, so a missing
 * feature cannot break the resource reload.
 * <ul>
 *     <li>Textured: the vanilla entity shader ({@code core/entity}, ALPHA_CUTOUT, per-face lighting, lightmap and
 *     overlay) over the part's own texture, translucent blend; the alpha comes from the vertex tint.</li>
 *     <li>Flat: {@code core/position_color} with the debug-filled snippet; the model writes the tint as vertex
 *     colour, so colour and alpha are the chams colour.</li>
 * </ul>
 * "Fill" off swaps in a wireframe polygon mode (when the device supports it; quads show their diagonal).
 */
public final class ChamsRenderTypes {
    private static final String NAMESPACE = "sigma";
    /** [wire][textured]; built on first use. */
    private static final RenderPipeline[][] PIPELINES = new RenderPipeline[2][2];
    private static final Map<Identifier, RenderType>[] TEXTURED = newMaps();
    private static final RenderType[] FLAT = new RenderType[2];

    private ChamsRenderTypes() {
    }

    @SuppressWarnings("unchecked")
    private static Map<Identifier, RenderType>[] newMaps() {
        return new Map[]{new HashMap<>(), new HashMap<>()};
    }

    /**
     * The chams render type standing in for {@code original}, or null to skip it: outline types, glint and other
     * texture-scrolling overlays (energy swirl), and (textured mode) parts without a {@code Sampler0} texture.
     */
    public static @Nullable RenderType forModel(RenderType original, Chams chams) {
        RenderSetup setup = ((RenderTypeAccessor) original).sigma$state();
        if (((RenderSetupAccessor) (Object) setup).sigma$textureTransform() != TextureTransform.DEFAULT_TEXTURING) {
            return null;
        }
        int wire = chams.getBooleanValueFromSettingName("Fill") || !RenderSystem.isWireframeAvailable() ? 0 : 1;
        if (!chams.isTextured()) {
            RenderType flat = FLAT[wire];
            if (flat == null) {
                flat = RenderType.create("sigma_espe_chams_flat" + (wire == 1 ? "_wire" : ""),
                        RenderSetup.builder(pipeline(wire == 1, false)).createRenderSetup());
                FLAT[wire] = flat;
            }
            return flat;
        }
        Object binding = ((RenderSetupAccessor) (Object) setup).sigma$textures().get("Sampler0");
        if (binding == null) {
            return null;
        }
        Identifier texture = ((TextureBindingAccessor) binding).sigma$location();
        return TEXTURED[wire].computeIfAbsent(texture, location -> RenderType.create(
                "sigma_espe_chams_textured" + (wire == 1 ? "_wire" : ""),
                RenderSetup.builder(pipeline(wire == 1, true))
                        .withTexture("Sampler0", location)
                        .useLightmap()
                        .useOverlay()
                        .createRenderSetup()));
    }

    public static boolean isTextured(RenderType type) {
        return type.pipeline() == PIPELINES[0][1] || type.pipeline() == PIPELINES[1][1];
    }

    private static RenderPipeline pipeline(boolean wire, boolean textured) {
        int w = wire ? 1 : 0;
        int t = textured ? 1 : 0;
        RenderPipeline pipeline = PIPELINES[w][t];
        if (pipeline == null) {
            RenderPipeline.Builder builder;
            if (textured) {
                builder = RenderPipeline.builder(RenderPipelines.ENTITY_SNIPPET)
                        .withShaderDefine("ALPHA_CUTOUT", 0.1F)
                        .withShaderDefine("PER_FACE_LIGHTING")
                        .withBindGroupLayout(BindGroupLayouts.SAMPLER1)
                        .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT));
            } else {
                builder = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET);
            }
            builder.withLocation(Identifier.fromNamespaceAndPath(NAMESPACE,
                            "pipeline/espe_chams_" + (textured ? "textured" : "flat") + (wire ? "_wire" : "")))
                    .withCull(!wire)
                    .withDepthStencilState(Optional.empty());
            if (wire) {
                builder.withPolygonMode(PolygonMode.WIREFRAME);
            }
            pipeline = builder.build();
            PIPELINES[w][t] = pipeline;
        }
        return pipeline;
    }
}
