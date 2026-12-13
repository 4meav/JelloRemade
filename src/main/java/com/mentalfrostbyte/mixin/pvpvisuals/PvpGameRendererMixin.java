package com.mentalfrostbyte.mixin.pvpvisuals;

import com.mentalfrostbyte.jello.module.impl.render.pvp.PvpPostProcess;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Motion Blur and Color Saturation: run on the finished world frame, after the game's own post effects, before the HUD. */
@Mixin(GameRenderer.class)
public abstract class PvpGameRendererMixin {
    @Inject(method = "applyPostEffects", at = @At("TAIL"))
    private void sigma$pvpPostEffects(CallbackInfo ci) {
        PvpPostProcess.apply(((GameRenderer) (Object) this).mainRenderTarget());
    }
}
