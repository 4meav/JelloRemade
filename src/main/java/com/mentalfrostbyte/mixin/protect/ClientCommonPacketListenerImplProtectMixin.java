package com.mentalfrostbyte.mixin.protect;

import com.mentalfrostbyte.jello.module.impl.misc.protect.NoResourcePack;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** NoResourcePack: answers a server resource pack instead of downloading or prompting, on the client thread. */
@Mixin(ClientCommonPacketListenerImpl.class)
abstract class ClientCommonPacketListenerImplProtectMixin {
    @Shadow
    @Final
    protected Connection connection;

    @Shadow
    @Final
    protected @Nullable ServerData serverData;

    @Inject(
            method = "handleResourcePackPush",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V",
                    shift = At.Shift.AFTER
            ),
            cancellable = true
    )
    private void sigmaProtect$ignorePack(ClientboundResourcePackPushPacket packet, CallbackInfo ci) {
        if (NoResourcePack.onPush(packet, this.connection, this.serverData)) {
            ci.cancel();
        }
    }
}
