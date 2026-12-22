package com.mentalfrostbyte.mixin.render.dev;

import com.mentalfrostbyte.compat.dev.WorldTest;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Development-only: drives the compat world test (temporary, lane B). */
@Mixin(Minecraft.class)
abstract class MinecraftDevMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigma$compatTestTick(CallbackInfo ci) {
        WorldTest.tick((Minecraft) (Object) this);
    }
}
