package com.mentalfrostbyte.mixin.player.visuals;

import com.mentalfrostbyte.jello.optivisuals.VisualsAnimations;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Visuals, Animated textures, Mob spawners off: the mob inside holds still and no flames come out. */
@Mixin(BaseSpawner.class)
public abstract class BaseSpawnerVisualsMixin {
    @Shadow
    private double spin;
    @Shadow
    private double oSpin;

    @Inject(method = "clientTick", at = @At("HEAD"), cancellable = true)
    private void sigmaVisuals$still(Level level, BlockPos pos, CallbackInfo ci) {
        if (!VisualsAnimations.spawnersAnimate()) {
            this.oSpin = this.spin;
            ci.cancel();
        }
    }
}
