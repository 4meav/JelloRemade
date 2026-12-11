package com.mentalfrostbyte.mixin.worldrender;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EntityGlow;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * ESP glow (VanillaESP, ShadowESP outline): 26.3 {@code EntityRenderer#extractRenderState} sets
 * {@code state.outlineColor = minecraft.shouldEntityAppearGlowing(entity) ? ARGB.opaque(entity.getTeamColor()) : 0}.
 * Both calls are wrapped so ESP can add glowing entities and give them its own colour, client-side only.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin<T extends Entity, S extends EntityRenderState> {
    @ModifyExpressionValue(
            method = "extractRenderState",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;shouldEntityAppearGlowing(Lnet/minecraft/world/entity/Entity;)Z")
    )
    private boolean sigma$espGlow(boolean original, T entity, S state, float partialTicks) {
        return EntityGlow.isGlowing(entity, original);
    }

    @ModifyExpressionValue(
            method = "extractRenderState",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getTeamColor()I")
    )
    private int sigma$espGlowColor(int original, T entity, S state, float partialTicks) {
        return EntityGlow.color(entity, original);
    }
}
