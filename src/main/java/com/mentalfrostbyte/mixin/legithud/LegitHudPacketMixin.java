package com.mentalfrostbyte.mixin.legithud;

import com.mentalfrostbyte.jello.module.impl.combat.pvp.JumpReset;
import com.mentalfrostbyte.jello.module.impl.gui.legit.PickupTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feeds Pickup Tracker and Jump Reset from packets the client already receives. Both handlers run twice: first on the
 * network thread, which only reschedules, then on the client thread, which is the call taken here.
 */
@Mixin(ClientPacketListener.class)
public abstract class LegitHudPacketMixin {
    @Inject(method = "handleTakeItemEntity", at = @At("HEAD"))
    private void sigmaLegitHud$pickup(ClientboundTakeItemEntityPacket packet, CallbackInfo ci) {
        if (Minecraft.getInstance().isSameThread()) {
            PickupTracker.onTake(packet);
        }
    }

    @Inject(method = "handleDamageEvent", at = @At("HEAD"))
    private void sigmaLegitHud$damage(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        if (Minecraft.getInstance().isSameThread()) {
            JumpReset.onDamage(packet);
        }
    }
}
