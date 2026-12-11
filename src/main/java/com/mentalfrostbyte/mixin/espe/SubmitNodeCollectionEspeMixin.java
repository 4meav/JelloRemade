package com.mentalfrostbyte.mixin.espe;

import com.mentalfrostbyte.jello.module.impl.render.entityesp.EspeRender;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.feature.phase.TranslucentFeatureRenderPhase;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.world.item.ItemDisplayContext;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Chams / SkeletonESP choke point: every entity model part (body, armor and other layers, end crystal) ends in
 * {@code submitModel}, every item in {@code submitItem}. After vanilla queued its own submits, {@link EspeRender}
 * adds the chams copy to the shared see-through phase and records skeleton bones.
 */
@Mixin(SubmitNodeCollection.class)
public abstract class SubmitNodeCollectionEspeMixin {
    @Shadow
    @Final
    public TranslucentFeatureRenderPhase seeThrough;

    @Inject(method = "submitModel", at = @At("TAIL"))
    private <S> void sigma$espeModel(Model<? super S> model, S state, PoseStack poseStack, RenderType renderType, int lightCoords,
                                     int overlayCoords, int tintedColor, @Nullable UvMapping uvMapping, int outlineColor,
                                     CallbackInfo ci) {
        EspeRender.onModel(this.seeThrough, model, state, poseStack, renderType, tintedColor, uvMapping);
    }

    @Inject(method = "submitItem", at = @At("TAIL"))
    private void sigma$espeItem(PoseStack poseStack, ItemDisplayContext displayContext, int lightCoords, int overlayCoords,
                                int outlineColor, int[] tintLayers, ItemQuads quads, ItemStackRenderState.FoilType foilType,
                                CallbackInfo ci) {
        EspeRender.onItem(this.seeThrough, poseStack, displayContext, quads);
    }
}
