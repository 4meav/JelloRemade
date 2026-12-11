package com.mentalfrostbyte.mixin.menus;

import com.mentalfrostbyte.jello.gui.impl.others.Reconnect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Remembers the server of every connection attempt for the disconnected screen's "Reconnect" button. */
@Mixin(ConnectScreen.class)
public abstract class ConnectScreenMixin {

    @Inject(method = "startConnecting", at = @At("HEAD"))
    private static void sigma$recordServer(Screen parent, Minecraft minecraft, ServerAddress hostAndPort, ServerData data,
                                           boolean isQuickPlay, @Nullable TransferState transferState, CallbackInfo ci) {
        Reconnect.record(hostAndPort, data);
    }
}
