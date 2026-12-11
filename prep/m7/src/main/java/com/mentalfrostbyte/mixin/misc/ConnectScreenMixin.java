package com.mentalfrostbyte.mixin.misc;

import com.mentalfrostbyte.jello.module.impl.misc.AutoReconnect;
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
 * AutoReconnect: remembers every server the client starts connecting to (server list, direct connect, quick play,
 * Realms, our own reconnect). Transfers keep the original entry: reconnecting goes back to where the user joined.
 */
@Mixin(ConnectScreen.class)
public abstract class ConnectScreenMixin {
	@Inject(method = "startConnecting", at = @At("HEAD"))
	private static void sigmaMisc$rememberServer(
		Screen parent, Minecraft minecraft, ServerAddress hostAndPort, ServerData data, boolean isQuickPlay,
		@Nullable TransferState transferState, CallbackInfo ci
	) {
		if (transferState == null) {
			AutoReconnect.onStartConnecting(hostAndPort, data);
		}
	}
}
