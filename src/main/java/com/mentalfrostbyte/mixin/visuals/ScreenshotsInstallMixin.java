package com.mentalfrostbyte.mixin.visuals;

import com.mentalfrostbyte.jello.screenshots.Screenshots;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Installs Jello's screenshots (Spotlight results, the pause-menu button) on the first client tick. */
@Mixin(Minecraft.class)
public abstract class ScreenshotsInstallMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void sigmaVisuals$installScreenshots(CallbackInfo ci) {
        Screenshots.install();
    }
}
