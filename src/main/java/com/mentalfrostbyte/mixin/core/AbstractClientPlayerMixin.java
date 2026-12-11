package com.mentalfrostbyte.mixin.core;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mentalfrostbyte.jello.event.impl.game.network.EventGetLocationSkin;
import com.mentalfrostbyte.jello.event.impl.player.EventGetFovModifier;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import team.sdhq.eventBus.EventBus;

/**
 * E42 {@link EventGetLocationSkin}: a player's skin lookup; cancel gives the default skin (and its model).
 * E39 {@link EventGetFovModifier}: the camera player's FOV modifier (speed, flying, bow, spyglass), replaced by
 * {@code fovModifier}.
 */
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

    @ModifyReturnValue(method = "getFieldOfViewModifier", at = @At("RETURN"))
    private float sigma$getFovModifier(float modifier) {
        if (!EventBus.hasListeners(EventGetFovModifier.class)) {
            return modifier;
        }

        EventGetFovModifier event = new EventGetFovModifier(modifier);
        EventBus.call(event);
        return event.fovModifier;
    }
}
