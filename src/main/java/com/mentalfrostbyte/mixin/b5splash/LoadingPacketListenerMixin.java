package com.mentalfrostbyte.mixin.b5splash;

import com.mentalfrostbyte.jello.gui.loading.LoadingFacts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A session starts (login), and a dimension change, read before the game replaces the player: where from, where to,
 * and whether through a portal (board L4). Both run on the game thread, after vanilla's hand-over from the network.
 */
@Mixin(ClientPacketListener.class)
public abstract class LoadingPacketListenerMixin {
    private static final String ON_GAME_THREAD = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V";

    @Inject(method = "handleLogin", at = @At(value = "INVOKE", target = ON_GAME_THREAD, shift = At.Shift.AFTER))
    private void b5splash$login(ClientboundLoginPacket packet, CallbackInfo ci) {
        LoadingFacts.joined(packet.commonPlayerSpawnInfo().dimension());
    }

    @Inject(method = "handleRespawn", at = @At(value = "INVOKE", target = ON_GAME_THREAD, shift = At.Shift.AFTER))
    private void b5splash$respawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
        LoadingFacts.respawning(packet.commonPlayerSpawnInfo().dimension(), Minecraft.getInstance().player);
    }
}
