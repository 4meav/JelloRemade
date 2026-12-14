package com.mentalfrostbyte.mixin.visuals;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Cape: the local player's skin gets {@link VisualsHooks#capeTexture} as its cape. Upstream called
 * {@code setLocationOfCape}; 26.3 reads the cape from the {@link PlayerSkin} record, so the record is rebuilt.
 */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
    @ModifyReturnValue(method = "getSkin", at = @At("RETURN"))
    private PlayerSkin sigmaVisuals$cape(PlayerSkin skin) {
        // Lane M7: the Wardrobe's cape when the Cape module sets none.
        Identifier cape = VisualsHooks.capeTexture != null ? VisualsHooks.capeTexture : VisualsHooks.wardrobeCapeTexture;
        if (cape == null || (Object) this != Minecraft.getInstance().player) {
            return skin;
        }

        return new PlayerSkin(skin.body(), new ClientAsset.ResourceTexture(cape, cape), skin.elytra(), skin.model(), skin.secure());
    }
}
