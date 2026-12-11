package com.mentalfrostbyte.mixin.protect.dev;

import com.mentalfrostbyte.jello.module.impl.misc.protect.dev.ProtectDevCheck;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** TODO(release-remove): drives the protect modules' dev check. Inert unless {@code SIGMA_PROTECT_TEST} is set. */
@Mixin(Minecraft.class)
abstract class MinecraftProtectDevMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigmaProtect$devTick(CallbackInfo ci) {
        ProtectDevCheck.tick((Minecraft) (Object) this);
    }
}
