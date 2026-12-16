package com.mentalfrostbyte.mixin.network;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.cosmetics.RemoteCosmetics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Jello Network: another Jello user's Wardrobe cape, on vanilla's cape path. The local player's cape is
 * {@code AbstractClientPlayerMixin}'s.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class RemoteCapeMixin {
    @ModifyReturnValue(method = "getSkin", at = @At("RETURN"))
    private PlayerSkin jelloNetwork$cape(PlayerSkin skin) {
        Identifier cape = RemoteCosmetics.cape((AbstractClientPlayer) (Object) this);
        if (cape == null) {
            return skin;
        }

        return new PlayerSkin(skin.body(), new ClientAsset.ResourceTexture(cape, cape), skin.elytra(), skin.model(),
                skin.secure());
    }
}
