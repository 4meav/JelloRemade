package com.mentalfrostbyte.mixin.visx;

import com.mentalfrostbyte.jello.module.impl.render.visx.TotemPops;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lane VISX: entity events to {@link TotemPops} (totem pops and deaths). At TAIL, so only on the client thread (the
 * Netty-thread call leaves through {@code ensureRunningOnSameThread}) and after vanilla's own handling.
 */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerVisxMixin {
    @Inject(method = "handleEntityEvent", at = @At("TAIL"))
    private void sigmaVisx$entityEvent(ClientboundEntityEventPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Entity entity = packet.getEntity(mc.level);
        if (entity != null) {
            TotemPops.onEntityEvent(entity, packet.getEventId());
        }
    }
}
