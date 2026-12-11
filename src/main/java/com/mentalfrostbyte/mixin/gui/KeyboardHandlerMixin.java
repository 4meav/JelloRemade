package com.mentalfrostbyte.mixin.gui;

import com.mentalfrostbyte.jello.gui.host.DevKeys;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Development keys only (see {@link DevKeys}); a no-op in a normal launch. */
@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void sigma$devKeys(long handle, int action, KeyEvent event, CallbackInfo ci) {
        if (DevKeys.onKey(handle, action, event)) {
            ci.cancel();
        }
    }
}
