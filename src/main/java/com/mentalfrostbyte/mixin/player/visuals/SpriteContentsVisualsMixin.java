package com.mentalfrostbyte.mixin.player.visuals;

import com.mentalfrostbyte.jello.optivisuals.AnimatedGroup;
import com.mentalfrostbyte.jello.optivisuals.VisualsAnimations;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Visuals, Animated textures: tags each animated sprite's state with its chip once, when the atlas makes it. */
@Mixin(SpriteContents.class)
public abstract class SpriteContentsVisualsMixin {
    @Shadow
    @Final
    private Identifier name;

    @Inject(method = "createAnimationState", at = @At("RETURN"))
    private void sigmaVisuals$tagChip(GpuBufferSlice ubo, int index, CallbackInfoReturnable<SpriteContents.AnimationState> cir) {
        SpriteContents.AnimationState state = cir.getReturnValue();
        if (state != null) {
            ((AnimatedGroup) (Object) state).sigma$setChip(VisualsAnimations.spriteChip(this.name));
        }
    }
}
