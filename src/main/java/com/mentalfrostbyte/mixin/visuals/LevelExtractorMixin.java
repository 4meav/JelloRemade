package com.mentalfrostbyte.mixin.visuals;

import com.mentalfrostbyte.jello.visuals.CameraController;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * NoRender screen effects, removed from the extracted player state so the renderer never sees them: nausea and portal
 * wobble, the totem animation, the in-block, water and fire overlays. Freecam also drops the in-block overlay (it comes
 * from the player's head, not the camera).
 */
@Mixin(LevelExtractor.class)
public abstract class LevelExtractorMixin {
    @Inject(method = "extractPlayerState", at = @At("TAIL"))
    private void sigma$noRender(Camera camera, DeltaTracker deltaTracker, float worldPartialTicks, PlayerRenderState state, CallbackInfo ci) {
        if (VisualsHooks.noNausea) {
            state.nauseaEffectIntensity = 0.0F;
        }

        if (VisualsHooks.noPortalOverlay) {
            state.portalEffectIntensity = 0.0F;
        }

        if (VisualsHooks.noTotemAnimation) {
            state.itemActivation = null;
        }

        CameraController controller = VisualsHooks.camera;
        if (VisualsHooks.noBlockOverlay || controller != null && controller.ownsPosition()) {
            state.blockOverlay = null;
        }

        if (VisualsHooks.noWaterOverlay) {
            state.waterOverlay = null;
        }

        if (VisualsHooks.noFireOverlay) {
            state.isOnFire = false;
        }
    }
}
