package com.mentalfrostbyte.mixin.b5splash;

import com.mentalfrostbyte.jello.gui.loading.LoadingScreens;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Question U5-2, switched off ({@code LoadingSwitches.PACK_APPLY_IN_BAR}): a server pack's reload overlay draws the
 * joining screen, whose bar says "Applying the resource pack". Off, no overlay is ever marked and this does nothing.
 */
@Mixin(LoadingOverlay.class)
public abstract class LoadingOverlayMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void b5splash$drawJoining(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (LoadingScreens.drawUnder((LoadingOverlay) (Object) this, graphics)) {
            ci.cancel();
        }
    }
}
