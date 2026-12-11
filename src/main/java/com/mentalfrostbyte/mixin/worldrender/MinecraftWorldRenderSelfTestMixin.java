package com.mentalfrostbyte.mixin.worldrender;

import com.mentalfrostbyte.jello.module.impl.render.worldrender.dev.WorldRenderSelfTest;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drives {@link WorldRenderSelfTest} (dev runs with SIGMA_M4_TEST_OUT only). */
@Mixin(Minecraft.class)
public abstract class MinecraftWorldRenderSelfTestMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigmaWorldRender$selfTest(CallbackInfo ci) {
        if (WorldRenderSelfTest.ENABLED) {
            WorldRenderSelfTest.tick((Minecraft) (Object) this);
        }
    }
}
