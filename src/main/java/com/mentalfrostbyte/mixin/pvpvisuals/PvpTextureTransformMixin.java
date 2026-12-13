package com.mentalfrostbyte.mixin.pvpvisuals;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mentalfrostbyte.jello.module.impl.render.pvp.GlintColorizer;
import net.minecraft.client.renderer.rendertype.TextureTransform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Glint Colorizer "Speed": the glint scroll speed option is multiplied by the module's setting. */
@Mixin(TextureTransform.class)
public abstract class PvpTextureTransformMixin {
    @ModifyExpressionValue(
        method = "setupGlintTexturing",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/state/OptionsRenderState;glintSpeed:D")
    )
    private static double sigma$pvpGlintSpeed(double speed) {
        return speed * GlintColorizer.speedMultiplier();
    }
}
