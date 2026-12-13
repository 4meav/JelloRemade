package com.mentalfrostbyte.mixin.misc;

import com.mentalfrostbyte.compat.gl.GuiEntityAlphaPip;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererPlayerModelMixin {
	/** As {@code render.GameRendererMixin}: Fabric's picture-in-picture registry closes when the GuiRenderer exists. */
	@Inject(method = "<init>", at = @At(value = "NEW", target = "net/minecraft/client/gui/render/GuiRenderer"))
	private void sigma$registerFadingEntityRenderer(CallbackInfo ci) {
		GuiEntityAlphaPip.register();
	}
}
