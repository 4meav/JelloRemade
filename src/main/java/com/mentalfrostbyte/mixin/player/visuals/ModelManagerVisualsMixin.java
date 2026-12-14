package com.mentalfrostbyte.mixin.player.visuals;

import com.mentalfrostbyte.jello.optivisuals.OptiVisuals;
import net.minecraft.client.resources.model.ModelManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Visuals: registers the model plugin and the tick before Minecraft's first resource load. */
@Mixin(ModelManager.class)
public abstract class ModelManagerVisualsMixin {
    @Inject(method = "<init>", at = @At("TAIL"))
    private void sigmaVisuals$start(CallbackInfo ci) {
        OptiVisuals.start();
    }
}
