package com.mentalfrostbyte.mixin.visuals;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mentalfrostbyte.jello.visuals.CameraController;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Mouse look: Zoom scales the sensitivity; Freecam/FreeLook take the turn for the camera instead of the player.
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void sigma$turn(LocalPlayer player, double xo, double yo, Operation<Void> original) {
        if (VisualsHooks.zoomScaleSensitivity) {
            float zoom = VisualsHooks.zoom();
            if (zoom > 1.0001F) {
                xo /= zoom;
                yo /= zoom;
            }
        }

        CameraController camera = VisualsHooks.camera;
        if (camera != null && camera.capturesLook()) {
            camera.turn(xo, yo);
        } else {
            original.call(player, xo, yo);
        }
    }
}
