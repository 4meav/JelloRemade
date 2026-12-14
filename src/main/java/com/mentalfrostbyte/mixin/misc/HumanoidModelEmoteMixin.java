package com.mentalfrostbyte.mixin.misc;

import com.mentalfrostbyte.jello.cosmetics.EmotePlayer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Emotes: after vanilla poses a humanoid model, the local player's (and the Wardrobe preview's) emote bends it. Armour
 * models pose from the same state, so armour follows.
 */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelEmoteMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void sigma$emote(HumanoidRenderState state, CallbackInfo ci) {
        EmotePlayer.apply((HumanoidModel<?>) (Object) this, state);
    }
}
