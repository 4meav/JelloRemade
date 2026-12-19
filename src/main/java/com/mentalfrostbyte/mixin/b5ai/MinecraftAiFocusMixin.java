package com.mentalfrostbyte.mixin.b5ai;

import com.mentalfrostbyte.jello.ai.jobs.JelloAiStartup;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lane b5-ai-engine: the window losing focus doesn't open the game menu while a Jello AI job plans or works. Once the
 * job is over, vanilla's half second starts and the game pauses as it would have.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftAiFocusMixin {
    @Shadow
    private long lastActiveTime;

    @Inject(method = "pauseIfInactive", at = @At("HEAD"), cancellable = true)
    private void b5ai$keepRunning(CallbackInfo ci) {
        if (JelloAiStartup.keepsWorldRunning()) {
            this.lastActiveTime = Util.getMillis();
            ci.cancel();
        }
    }
}
