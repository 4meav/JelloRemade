package com.mentalfrostbyte.mixin.pvpchat;

import com.mentalfrostbyte.jello.module.impl.misc.hypixel.NameLines;
import com.mentalfrostbyte.jello.module.impl.misc.hypixel.NameLinesHolder;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Extra name tag lines (LevelHead, Team View). Lines are collected while the render state is extracted, only for
 * entities whose name tag vanilla keeps ({@code state.nameTag != null}), and submitted after the name, one
 * line height apart. They are submitted without the see-through pass, so walls hide them.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererNameLinesMixin {
    private static final float LINE_STEP = 9.0F * 1.15F * 0.025F;

    @Inject(
            method = "extractNameTags(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;FDD)V",
            at = @At("RETURN")
    )
    private void sigma$collectNameLines(Entity entity, EntityRenderState state, float partialTicks, double maxDistance, double sneakDistance, CallbackInfo ci) {
        List<Component> lines = state.nameTag == null ? List.of() : NameLines.collect(entity);
        ((NameLinesHolder) state).sigma$setNameLines(lines);
    }

    @Inject(
            method = "submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;I)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V")
    )
    private void sigma$submitNameLines(EntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera, int yOffset, CallbackInfo ci) {
        List<Component> lines = ((NameLinesHolder) state).sigma$getNameLines();
        if (state.nameTag == null || lines.isEmpty()) {
            return;
        }
        for (Component line : lines) {
            poseStack.translate(0.0F, LINE_STEP, 0.0F);
            collector.submitNameTag(poseStack, state.nameTagAttachment, yOffset, line, false, state.lightCoords, camera);
        }
    }
}
