package com.mentalfrostbyte.mixin.capture;

import com.mentalfrostbyte.jello.debug.capture.CaptureRunner;
import com.mentalfrostbyte.jello.gui.impl.jello.mainmenu.MainMenuScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Random;

/**
 * Lane V capture mode (development only): the main menu's floating bubbles come from the capture random stream, as the
 * old fork's {@code CaptureClock.newRandom()} does, so {@code seed n} before {@code open mainmenu} places them identically
 * in both clients.
 */
@Mixin(value = MainMenuScreen.class, remap = false)
abstract class MainMenuScreenCaptureMixin {
    @Redirect(method = "<init>", at = @At(value = "NEW", target = "java/util/Random"))
    private Random sigma$captureRandom() {
        return CaptureRunner.newRandom();
    }
}
