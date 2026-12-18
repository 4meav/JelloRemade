package com.mentalfrostbyte.mixin.proxy;

import com.mentalfrostbyte.jello.network.proxy.ProxyNoAddonsWarning;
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
 * No Addons mode: a join that would use a proxy in Jello asks first ({@link ProxyNoAddonsWarning}). Every join starts here
 * (server list, direct connect, quick play, AutoReconnect); a transfer is the server moving you on and is never stopped.
 */
@Mixin(ConnectScreen.class)
public abstract class ConnectScreenProxyMixin {
    @Inject(method = "startConnecting", at = @At("HEAD"), cancellable = true)
    private static void jelloProxy$warnNoAddons(Screen parent, Minecraft minecraft, ServerAddress hostAndPort, ServerData data,
                                                boolean isQuickPlay, @Nullable TransferState transferState, CallbackInfo ci) {
        if (transferState == null && ProxyNoAddonsWarning.intercept(parent, minecraft, hostAndPort, data, isQuickPlay)) {
            ci.cancel();
        }
    }
}
