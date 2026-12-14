package com.mentalfrostbyte.mixin.player.visuals;

import com.mentalfrostbyte.jello.optivisuals.AnimatedGroup;
import com.mentalfrostbyte.jello.optivisuals.VisualsAnimations;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Visuals, Animated textures: a sprite whose chip is off keeps its current frame. */
@Mixin(SpriteContents.AnimationState.class)
public abstract class AnimationStateVisualsMixin implements AnimatedGroup {
    @Unique
    private int sigmaVisuals$chip;

    @Override
    public int sigma$chip() {
        return this.sigmaVisuals$chip;
    }

    @Override
    public void sigma$setChip(int chip) {
        this.sigmaVisuals$chip = chip;
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void sigmaVisuals$freeze(CallbackInfo ci) {
        if (!VisualsAnimations.spriteTicks(this.sigmaVisuals$chip)) {
            ci.cancel();
        }
    }
}
