package com.mentalfrostbyte.mixin.render.dev;

import com.mentalfrostbyte.compat.dev.WorldTest;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Development-only: F8 toggles the compat world test (temporary, lane B). */
@Mixin(KeyboardHandler.class)
abstract class KeyboardHandlerDevMixin {
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void sigma$compatWorldTestKey(long handle, int action, KeyEvent event, CallbackInfo ci) {
        WorldTest.onKey(action, event.key());
    }
}
