package com.mentalfrostbyte.mixin.worldrender;

import com.mentalfrostbyte.jello.module.impl.render.BlockSelection;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** BlockSelection "Hide Vanilla": drops the vanilla block outline after it was extracted for this frame. */
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorBlockOutlineMixin {
    @Inject(method = "extractBlockOutline", at = @At("TAIL"))
    private void sigmaWorldRender$hideBlockOutline(Camera camera, LevelRenderState levelRenderState, CallbackInfo ci) {
        if (BlockSelection.hidesVanillaOutline()) {
            levelRenderState.blockOutlineRenderState = null;
        }
    }
}
