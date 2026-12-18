package com.mentalfrostbyte.mixin.visuals;

import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import com.mentalfrostbyte.compat.MthCompat;

/**
 * Old LowFire: the first-person fire quads are drawn with alpha 0.14 instead of 0.9.
 */
@Mixin(ScreenEffectRenderer.class)
public abstract class ScreenEffectRendererMixin {
    @ModifyArg(
        method = "buildFireQuad",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ScreenEffectRenderer;buildSpriteQuad(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Matrix4f;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;FFFFFI)V"
        ),
        index = 8
    )
    private static int sigma$fireAlpha(int color) {
        float alpha = VisualsHooks.fireOverlayAlpha;
        if (alpha < 0.0F) {
            return color;
        }

        return Math.round(MthCompat.clamp(alpha, 0.0F, 1.0F) * 255.0F) << 24 | color & 0xFFFFFF;
    }
}
