package com.mentalfrostbyte.mixin.worldrender;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The model transforms of {@code LivingEntityRenderer.submit}, for {@code ModelWireframe} (Jello Shadow ESP). */
@Mixin(LivingEntityRenderer.class)
public interface LivingEntityRendererInvoker {
    @Invoker("setupRotations")
    void sigmaWorldRender$setupRotations(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float entityScale);

    @Invoker("scale")
    void sigmaWorldRender$scale(LivingEntityRenderState state, PoseStack poseStack);
}
