package com.mentalfrostbyte.mixin.visuals;

import com.mentalfrostbyte.jello.visuals.dev.VisualsSelfTest;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drives {@link VisualsSelfTest} (dev runs with SIGMA_M5_TEST_OUT only). */
@Mixin(Minecraft.class)
public abstract class MinecraftSelfTestMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigmaVisuals$selfTest(CallbackInfo ci) {
        if (VisualsSelfTest.ENABLED) {
            VisualsSelfTest.tick((Minecraft) (Object) this);
        }
    }
}
