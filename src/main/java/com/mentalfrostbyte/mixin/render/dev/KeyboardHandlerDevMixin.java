package com.mentalfrostbyte.mixin.render.dev;

import com.mentalfrostbyte.compat.dev.CompatTestScreen;
import com.mentalfrostbyte.compat.dev.WorldTest;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Development-only: F7 opens the compat test screen (temporary, lane F2). */
@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerDevMixin {
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void sigma$openCompatTest(long handle, int action, KeyEvent event, CallbackInfo ci) {
        CompatTestScreen.onKey(action, event.key());
        WorldTest.onKey(action, event.key());
    }
}
