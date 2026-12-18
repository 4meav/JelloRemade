package com.mentalfrostbyte.mixin.b5splash;

import com.mentalfrostbyte.jello.gui.loading.LoadingFacts;
import com.mentalfrostbyte.jello.gui.loading.LoadingScreens;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The loading screens are drawn in place of the vanilla screen's whole drawing (background, widgets and tooltips), which
 * keeps every vanilla object and its logic. Esc does what the boards say on the screens where it is shown.
 */
@Mixin(Screen.class)
public abstract class LoadingScreenMixin {
    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"), cancellable = true)
    private void b5splash$draw(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (LoadingScreens.draw((Screen) (Object) this, graphics)) {
            ci.cancel();
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void b5splash$escape(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (LoadingScreens.keyPressed((Screen) (Object) this, event)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void b5splash$removed(CallbackInfo ci) {
        if ((Object) this instanceof LevelLoadingScreen) {
            LoadingFacts.levelScreenClosed();
        }
    }
}
