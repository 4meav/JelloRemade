package com.mentalfrostbyte.mixin.via.dev;

import com.mentalfrostbyte.jello.compat.via.ViaDevCheck;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** TODO(release-remove): drives lane VIA's in-game check. Inert unless {@code SIGMA_VIA_TEST} is set. */
@Mixin(Minecraft.class)
abstract class MinecraftViaDevMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigmaVia$devCheckTick(CallbackInfo ci) {
        ViaDevCheck.tick((Minecraft) (Object) this);
    }
}
