package com.mentalfrostbyte.mixin.player.dev;

import com.mentalfrostbyte.jello.module.impl.item.dev.M3DevCheck;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Development-only: drives the in-game M3 module check (temporary, lane M3). Inert unless {@code SIGMA_M3_TEST} is set. */
@Mixin(Minecraft.class)
abstract class MinecraftM3DevMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigmaPlayer$m3DevCheckTick(CallbackInfo ci) {
        M3DevCheck.tick((Minecraft) (Object) this);
    }
}
