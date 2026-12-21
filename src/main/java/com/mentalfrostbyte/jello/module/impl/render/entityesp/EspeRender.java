package com.mentalfrostbyte.jello.module.impl.render.entityesp;

import com.mentalfrostbyte.Client;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.phase.TranslucentFeatureRenderPhase;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Render-thread glue between the {@code mixin.espe} hooks and the Chams / SkeletonESP modules.
 * <ol>
 *     <li>Extraction ({@code EntityRenderer.extractRenderState} TAIL): every entity's render state gets its chams
 *     colour and skeleton flag as Fabric render-state data, written every frame so nothing goes stale.</li>
 *     <li>Submission ({@code EntityRenderDispatcher.submit}, around {@code renderer.submit}): the flags of the entity
 *     being submitted are made current, only while the level renders ({@code RenderSystem.isRenderingLevel}), so GUI
 *     entity previews are untouched.</li>
 *     <li>{@code SubmitNodeCollection.submitModel / submitItem} TAIL: every model part of that entity (body, armor,
 *     crystal) is submitted again into the shared see-through phase; see {@link ChamsRenderTypes}. For the body model
 *     of a humanoid, SkeletonESP's bone segments are computed from the posed model and the submit pose.</li>
 * </ol>
 */
public final class EspeRender {
    /** Chams ARGB colour of this entity, 0 for none. */
    public static final RenderStateDataKey<Integer> CHAMS = RenderStateDataKey.create(() -> "sigma:espe_chams");
    /** Whether SkeletonESP draws this entity. */
    public static final RenderStateDataKey<Boolean> SKELETON = RenderStateDataKey.create(() -> "sigma:espe_skeleton");

    private static final int FULL_BRIGHT = 15728880;

    private static @Nullable EntityRenderer<?, ?> currentRenderer;
    private static int currentChams;
    private static boolean currentSkeleton;
    private static boolean currentIsItem;

    /** Camera-relative bone segments of this frame, 6 floats per segment; filled during submission. */
    private static final List<float[]> skeletons = new ArrayList<>();
    /** Chams submits of this frame (dev harness check). */
    private static int chamsSubmits;
    private static int lastChamsSubmits;

    private EspeRender() {
    }

    /** {@code EntityRenderer.extractRenderState} TAIL, for every entity extraction. */
    public static void onExtract(Entity entity, EntityRenderState state) {
        Client client = Client.getInstance();
        Chams chams = client != null ? client.getModule(Chams.class) : null;
        SkeletonESP skeleton = client != null ? client.getModule(SkeletonESP.class) : null;
        int color = chams != null && chams.isEnabled() ? chams.colorFor(entity) : 0;
        boolean bones = skeleton != null && skeleton.isEnabled() && skeleton.isTarget(entity);
        // Unset reads as 0 / false ({@link #begin}): a state that never had either gets no data map (one less allocation
        // per entity per frame while both modules are off); one that had them is overwritten, so nothing goes stale.
        if (color != 0 || state.getData(CHAMS) != null) {
            state.setData(CHAMS, color);
        }
        if (bones || state.getData(SKELETON) != null) {
            state.setData(SKELETON, bones);
        }
    }

    /**
     * {@code LevelExtractor.isEntityVisible}: true when an entity the section occlusion graph hides must still be
     * extracted, because chams or the skeleton show it through walls. The frustum check still applies.
     */
    public static boolean forceVisible(Entity entity) {
        Client client = Client.getInstance();
        if (client == null) {
            return false;
        }
        Chams chams = client.getModule(Chams.class);
        if (chams != null && chams.isEnabled() && chams.colorFor(entity) != 0) {
            return true;
        }
        SkeletonESP skeleton = client.getModule(SkeletonESP.class);
        return skeleton != null && skeleton.isEnabled() && skeleton.isTarget(entity)
                && skeleton.getBooleanValueFromSettingName("Through Walls");
    }

    /** {@code LevelRenderer.submitFeatures} HEAD: a new frame's submission starts. */
    public static void beginFrame() {
        skeletons.clear();
        lastChamsSubmits = chamsSubmits;
        chamsSubmits = 0;
    }

    /** Before {@code renderer.submit(state, ...)} in the dispatcher (entity submits do not nest). */
    public static void begin(EntityRenderer<?, ?> renderer, EntityRenderState state) {
        boolean level = com.mojang.blaze3d.systems.RenderSystem.isRenderingLevel;
        currentRenderer = renderer;
        currentChams = level ? state.getDataOrDefault(CHAMS, 0) : 0;
        currentSkeleton = level && state.getDataOrDefault(SKELETON, false);
        currentIsItem = state instanceof ItemEntityRenderState;
    }

    /** After {@code renderer.submit}, also when it threw. */
    public static void end() {
        currentRenderer = null;
        currentChams = 0;
        currentSkeleton = false;
        currentIsItem = false;
    }

    /** {@code SubmitNodeCollection.submitModel} TAIL. Never submits through the collector again (no recursion). */
    public static <S> void onModel(TranslucentFeatureRenderPhase seeThrough, Model<? super S> model, S state, PoseStack poseStack,
                                   RenderType renderType, int tintedColor, @Nullable UvMapping uvMapping) {
        if (currentChams != 0 && !renderType.isOutline()) {
            Chams chams = Client.getInstance().getModule(Chams.class);
            RenderType chamsType = chams != null ? ChamsRenderTypes.forModel(renderType, chams) : null;
            if (chamsType != null) {
                boolean textured = ChamsRenderTypes.isTextured(chamsType);
                int tint = textured ? net.minecraft.util.ARGB.multiply(tintedColor, currentChams) : currentChams;
                seeThrough.submit(new ModelFeatureRenderer.Submit<>(chamsType, poseStack.last().copy(), model, state,
                        FULL_BRIGHT, OverlayTexture.NO_OVERLAY, tint, textured ? uvMapping : null, null));
                chamsSubmits++;
            }
        }

        if (currentSkeleton && currentRenderer instanceof LivingEntityRenderer<?, ?, ?> living && living.getModel() == model
                && model instanceof HumanoidModel<?> humanoid && state instanceof HumanoidRenderState humanoidState) {
            skeletons.add(SkeletonESP.bones(humanoid, humanoidState, poseStack.last().pose()));
        }
    }

    /**
     * {@code SubmitNodeCollection.submitItem} TAIL: dropped items only. Items get the vanilla item outline render
     * type (flat, opaque, no depth): a textured item would need its own item feature renderer.
     */
    public static void onItem(TranslucentFeatureRenderPhase seeThrough, PoseStack poseStack, ItemDisplayContext displayContext,
                              ItemQuads quads) {
        if (currentChams != 0 && currentIsItem && !quads.isEmpty()) {
            seeThrough.submit(new ItemFeatureRenderer.Submit(poseStack.last().copy(), displayContext, FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, net.minecraft.util.ARGB.opaque(currentChams),
                    ItemStackRenderState.LayerRenderState.EMPTY_TINTS, quads.all(), ItemStackRenderState.FoilType.NONE));
            chamsSubmits++;
        }
    }

    /** This frame's skeletons (render thread, read in EventRender3D). */
    public static List<float[]> skeletons() {
        return skeletons;
    }

    /** Chams submits of the last complete frame. */
    public static int lastChamsSubmits() {
        return lastChamsSubmits;
    }
}
