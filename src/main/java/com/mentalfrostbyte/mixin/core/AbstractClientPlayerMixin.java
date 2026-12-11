package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.event.impl.game.network.EventGetLocationSkin;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import team.sdhq.eventBus.EventBus;

/** E42 {@link EventGetLocationSkin}: a player's skin lookup; cancel gives the default skin (and its model). */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {

    @ModifyReturnValue(method = "getSkin", at = @At("RETURN"))
    private PlayerSkin sigma$getLocationSkin(PlayerSkin skin) {
        if (!EventBus.hasListeners(EventGetLocationSkin.class)) {
            return skin;
        }

        EventGetLocationSkin event = new EventGetLocationSkin();
        EventBus.call(event);
        return event.isCancelled() ? DefaultPlayerSkin.get(((AbstractClientPlayer) (Object) this).getUUID()) : skin;
    }
}
