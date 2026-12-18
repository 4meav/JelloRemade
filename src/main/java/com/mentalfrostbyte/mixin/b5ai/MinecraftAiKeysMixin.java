package com.mentalfrostbyte.mixin.b5ai;

import com.mentalfrostbyte.jello.ai.keys.AiKeys;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lane b5-ai-ux: registers Jello AI's key binds ({@link AiKeys}) just before the game builds its options, which read
 * the binds and refuse new ones after (Fabric's key mapping API); the lane has no client entrypoint of its own.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftAiKeysMixin {
    @Inject(method = "<init>", at = @At(value = "NEW", target = "net/minecraft/client/Options"))
    private void b5ai$registerKeys(CallbackInfo ci) {
        AiKeys.register();
    }
}
