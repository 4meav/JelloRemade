package com.mentalfrostbyte.mixin.misc.dev;

import com.mentalfrostbyte.jello.module.impl.misc.dev.M7DevCheck;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** TODO(release-remove): drives the in-game M7 module check. Inert unless {@code SIGMA_M7_TEST} is set. */
@Mixin(Minecraft.class)
abstract class MinecraftM7DevMixin {
	@Inject(method = "tick", at = @At("TAIL"))
	private void sigmaMisc$m7DevCheckTick(CallbackInfo ci) {
		M7DevCheck.tick((Minecraft) (Object) this);
	}
}
