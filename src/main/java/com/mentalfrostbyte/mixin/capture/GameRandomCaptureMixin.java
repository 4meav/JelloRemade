package com.mentalfrostbyte.mixin.capture;

import com.mentalfrostbyte.jello.debug.capture.CaptureRunner;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.buttons.snake.Class8455;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.BirdGroup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Lane V capture mode (development only): Bird's pipe gaps and Snake's food come from the capture's seeded random stream,
 * as the old fork's {@code CaptureClock.random()} at the same two call sites.
 */
@Mixin(value = {BirdGroup.class, Class8455.class}, remap = false)
public class GameRandomCaptureMixin {
    @Redirect(method = "*", at = @At(value = "INVOKE", target = "Ljava/lang/Math;random()D"), require = 1)
    private double sigma$captureRandom() {
        return CaptureRunner.random();
    }
}
