package com.mentalfrostbyte.mixin.gui;

import com.mentalfrostbyte.jello.gui.host.MenuBlur;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sigma's menu blur replaces 26.3's own menu blur on the screens it covers ({@link MenuBlur}); the two never stack. */
@Mixin(Screen.class)
public abstract class ScreenMixin {

    @Inject(method = "extractBlurredBackground", at = @At("HEAD"), cancellable = true)
    private void sigma$menuBlurReplacesVanilla(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (MenuBlur.covers((Screen) (Object) this)) {
            ci.cancel();
        }
    }
}
