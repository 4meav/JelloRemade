package com.mentalfrostbyte.mixin.player.visuals;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.optivisuals.DynamicLights;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Visuals, Dynamic lights: entities (and what they hold) are lit by the dynamic light where they stand. */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererVisualsMixin {
    @ModifyReturnValue(method = "getBlockLightLevel", at = @At("RETURN"))
    private int sigmaVisuals$dynamicLight(int light, Entity entity, BlockPos pos) {
        return Math.max(light, DynamicLights.blockLight(pos));
    }
}
