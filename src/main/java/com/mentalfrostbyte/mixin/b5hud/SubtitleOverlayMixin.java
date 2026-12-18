package com.mentalfrostbyte.mixin.b5hud;

import com.mentalfrostbyte.jello.module.impl.gui.b5hud.Captions;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.SubtitleOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captions (beta 5): vanilla's subtitle box is not drawn while Captions draws its own. */
@Mixin(SubtitleOverlay.class)
public abstract class SubtitleOverlayMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", at = @At("HEAD"), cancellable = true)
    private void sigma$captionsReplaceSubtitles(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (Captions.replacesVanilla()) {
            ci.cancel();
        }
    }
}
