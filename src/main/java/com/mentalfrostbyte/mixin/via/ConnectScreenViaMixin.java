package com.mentalfrostbyte.mixin.via;

import com.mentalfrostbyte.jello.network.ViaJoinWarning;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Jello Legit with ViaFabricPlus loaded: joining a server whose rules ban it waits for the "Join anyway" card
 * ({@link ViaJoinWarning}). Every join starts here (server list, direct connect, Orbit, quick play, AutoReconnect). A transfer
 * is the server moving you on, not a join you chose, so it is never stopped.
 */
@Mixin(ConnectScreen.class)
public abstract class ConnectScreenViaMixin {
    @Inject(method = "startConnecting", at = @At("HEAD"), cancellable = true)
    private static void sigmaVia$warnBannedServer(Screen parent, Minecraft minecraft, ServerAddress hostAndPort, ServerData data,
                                                  boolean isQuickPlay, @Nullable TransferState transferState, CallbackInfo ci) {
        if (transferState == null && ViaJoinWarning.intercept(parent, minecraft, hostAndPort, data, isQuickPlay)) {
            ci.cancel();
        }
    }
}
