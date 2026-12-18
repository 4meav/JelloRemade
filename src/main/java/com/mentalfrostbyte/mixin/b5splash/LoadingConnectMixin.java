package com.mentalfrostbyte.mixin.b5splash;

import com.mentalfrostbyte.jello.gui.loading.LoadingFacts;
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

/** A new connection: the joining screen's server, and nothing kept from the last one. */
@Mixin(ConnectScreen.class)
public abstract class LoadingConnectMixin {
    @Inject(method = "startConnecting", at = @At("HEAD"))
    private static void b5splash$connecting(Screen parent, Minecraft minecraft, ServerAddress address, ServerData data,
                                            boolean quickPlay, @Nullable TransferState transfer, CallbackInfo ci) {
        LoadingFacts.connecting(data);
    }
}
