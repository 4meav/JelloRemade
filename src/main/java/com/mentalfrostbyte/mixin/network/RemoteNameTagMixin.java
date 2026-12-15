package com.mentalfrostbyte.mixin.network;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.network.ui.PlayerTags;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Jello Network: no vanilla name tag under a player who has a Jello tag, so the two do not overlap. */
@Mixin(AvatarRenderer.class)
public abstract class RemoteNameTagMixin {
    @ModifyReturnValue(method = "shouldShowName(Lnet/minecraft/world/entity/Avatar;D)Z", at = @At("RETURN"))
    private boolean jelloNetwork$hideTagged(boolean shown, Avatar entity, double distanceSquared) {
        return shown && !PlayerTags.tagged(entity.getUUID());
    }
}
