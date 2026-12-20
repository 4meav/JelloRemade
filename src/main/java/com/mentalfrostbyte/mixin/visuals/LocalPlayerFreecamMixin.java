package com.mentalfrostbyte.mixin.visuals;

import com.mentalfrostbyte.jello.ai.exec.MoveKeys;
import com.mentalfrostbyte.jello.visuals.CameraController;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Freecam while something else drives the player. Baritone swaps {@code LocalPlayer.input} for its own
 * {@code PlayerMovementInput} while it paths, so {@link KeyboardInputMixin} (which flies the camera from
 * {@code KeyboardInput.tick}) never runs and the camera can't move. Here, right after the player's input ticked,
 * the movement keys fly the camera whenever the player's input is not the keyboard. The player keeps the other
 * input's moves (Baritone keeps walking), and the keys never reach the player.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerFreecamMixin {
    @Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/ClientInput;tick()V", shift = At.Shift.AFTER))
    private void sigma$freecamWhileDriven(CallbackInfo ci) {
        CameraController camera = VisualsHooks.camera;
        if (camera == null || !camera.capturesMovement() || ((LocalPlayer) (Object) this).input instanceof KeyboardInput) {
            return;
        }

        if (MoveKeys.share() == MoveKeys.Share.BOTH) {
            MoveKeys.fly(camera);
            return;
        }

        Options options = Minecraft.getInstance().options;
        camera.tick(
                options.keyUp.isDown(),
                options.keyDown.isDown(),
                options.keyLeft.isDown(),
                options.keyRight.isDown(),
                options.keyJump.isDown(),
                options.keyShift.isDown()
        );
    }
}
