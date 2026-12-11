package com.mentalfrostbyte.mixin.preview.dev;

import com.mentalfrostbyte.jello.preview.dev.PreviewDevCheck;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** TODO(release-remove): drives lane PREVIEW's dev harness. Inert unless {@code SIGMA_PREVIEW_TEST} is set. */
@Mixin(Minecraft.class)
abstract class MinecraftPreviewDevMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigmaPreview$devTick(CallbackInfo ci) {
        PreviewDevCheck.tick((Minecraft) (Object) this);
    }
}
