package com.mentalfrostbyte.mixin.worldrender;

import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.SpawnProofing;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells {@link SpawnProofing} which 16-block sections changed: every block change, light update and chunk arrival on
 * the client ends in this one private method, so the view re-checks those sections only.
 */
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorSectionDirtyMixin {
    @Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"))
    private void sigmaWorldRender$spawnProofingDirty(int x, int y, int z, boolean playerChanged, CallbackInfo ci) {
        SpawnProofing.markDirty(x, y, z);
    }
}
