package com.mentalfrostbyte.mixin.visuals;

import com.mentalfrostbyte.jello.ai.exec.MoveKeys;
import com.mentalfrostbyte.jello.visuals.CameraController;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Freecam: once per client tick the movement keys fly the camera, and the player gets no input (it stands still, as
 * the old Freecam's eaten key presses did). While Jello AI walks, the key mappings are its walk: the keys the player
 * really holds fly the camera, and the player keeps Jello AI's input.
 */
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {
    @Inject(method = "tick", at = @At("TAIL"))
    private void sigma$freecamInput(CallbackInfo ci) {
        CameraController camera = VisualsHooks.camera;
        MoveKeys.Share share = MoveKeys.share();
        if (camera == null || share == MoveKeys.Share.PLAYER) {
            return;
        }

        if (share == MoveKeys.Share.BOTH) {
            MoveKeys.fly(camera);
            return;
        }

        Input keys = this.keyPresses;
        camera.tick(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), keys.shift());
        this.keyPresses = Input.EMPTY;
        this.moveVector = Vec2.ZERO;
    }
}
