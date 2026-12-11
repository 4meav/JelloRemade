package com.mentalfrostbyte.mixin.render.dev;

import com.mentalfrostbyte.compat.dev.CompatTestScreen;
import com.mentalfrostbyte.compat.dev.WorldTest;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Development-only: automatic opening and screenshot of the compat test screen (temporary, lane F2). */
@Mixin(Minecraft.class)
abstract class MinecraftDevMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigma$compatTestTick(CallbackInfo ci) {
        CompatTestScreen.tick((Minecraft) (Object) this);
        WorldTest.tick((Minecraft) (Object) this);
    }
}
