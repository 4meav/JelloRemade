package com.mentalfrostbyte.mixin.pvpqol;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.module.impl.player.qol.UnfocusedFPS;
import com.mojang.blaze3d.platform.FramerateLimitTracker;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** UnfocusedFPS: caps the limit vanilla computes while the window is unfocused or minimized. */
@Mixin(FramerateLimitTracker.class)
abstract class FramerateLimitTrackerMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @ModifyReturnValue(method = "getFramerateLimit", at = @At("RETURN"))
    private int sigmaPvpQol$cap(int limit) {
        UnfocusedFPS module = UnfocusedFPS.active();
        if (module == null) {
            return limit;
        }
        Window window = this.minecraft.getWindow();
        return window == null ? limit : module.cap(limit, window.isIconified(), window.isFocused());
    }
}
