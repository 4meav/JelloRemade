package com.mentalfrostbyte.jello.module.impl.misc;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mentalfrostbyte.mixin.misc.DisconnectedScreenAccessor;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.jetbrains.annotations.Nullable;

/**
 * Reconnects to the last server after a disconnect (P0, Meteor parity).
 * <p>Upstream hooked {@code ClientPlayNetHandler.onDisconnect} and reconnected at once, and only knew the server from
 * {@code EventLoadWorld} while enabled. Here:
 * <ul>
 *   <li>The last server is captured on every {@code ConnectScreen.startConnecting} (mixin
 *   {@code mixin.misc.ConnectScreenMixin}), so failed connects (server restarting) are retried too, and the button
 *   works even if the module was never enabled. Joining singleplayer clears it.</li>
 *   <li>The auto reconnect waits {@code Delay} seconds on the {@link DisconnectedScreen} (Fabric screen events, no
 *   mixin into the screen). 0 = the old immediate behaviour.</li>
 *   <li>The "Reconnect" button on the disconnected screen is lane C2's UI; it calls the static hooks below.</li>
 * </ul>
 */
public class AutoReconnect extends Module {
	private static boolean hooksRegistered;
	private static @Nullable ServerData lastServer;
	private static @Nullable ServerAddress lastAddress;
	/** The disconnected screen whose countdown runs, or null. */
	private static @Nullable DisconnectedScreen countdownScreen;
	private static int ticksLeft = -1;

	public AutoReconnect() {
		super(ModuleCategory.MISC, "AutoReconnect", "Automatically reconnects you to the server if you got disconnected");
		this.registerSetting(new BooleanSetting("One time", "Reconnect only once before disabling AutoReconnect", false));
		this.registerSetting(new BooleanSetting("Reconnect button", "Show reconnect button on the disconnected screen", true));
		// New: upstream reconnected instantly, which hammers a restarting server.
		this.registerSetting(new NumberSetting<Float>("Delay", "Seconds to wait before reconnecting", 5.0F, 0.0F, 30.0F, 0.5F));
		registerHooks();
	}

	private static synchronized void registerHooks() {
		if (hooksRegistered) {
			return;
		}
		hooksRegistered = true;
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> onScreenInit(screen));
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			if (client.getCurrentServer() == null) {
				// Singleplayer: never "reconnect" to the multiplayer server from before.
				lastServer = null;
				lastAddress = null;
			}
		});
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> cancelCountdown());
	}

	private static @Nullable AutoReconnect instance() {
		return Client.getInstance().getModule(AutoReconnect.class);
	}

	// ---- hooks -------------------------------------------------------------------------------------------------

	/** From {@code ConnectScreenMixin} at the head of {@code ConnectScreen.startConnecting}. */
	public static void onStartConnecting(ServerAddress address, ServerData data) {
		lastAddress = address;
		lastServer = data;
	}

	/** C2: show the "Reconnect" button (old behaviour: independent of the module's enabled state). */
	public static boolean showReconnectButton() {
		AutoReconnect module = instance();
		return module != null && module.getBooleanValueFromSettingName("Reconnect button");
	}

	/** C2: the button is active only when a server is known. */
	public static boolean canReconnect() {
		return lastServer != null && lastAddress != null;
	}

	/** C2: "Reconnect", or "Reconnect (4)" while the countdown runs. */
	public static String getReconnectButtonLabel() {
		return ticksLeft > 0 && countdownScreen != null ? JelloText.t("modtext.autoreconnect.buttonCountdown", "Reconnect ({0})", (ticksLeft + 19) / 20) : JelloText.t("modtext.autoreconnect.button", "Reconnect");
	}

	/** C2's button and the countdown: reconnect, returning to {@code screen}'s parent on cancel or failure. */
	public static void reconnect(DisconnectedScreen screen) {
		cancelCountdown();
		if (!canReconnect()) {
			return;
		}
		Screen parent = ((DisconnectedScreenAccessor) screen).sigmaMisc$getParent();
		ConnectScreen.startConnecting(parent, Minecraft.getInstance(), lastAddress, lastServer, false, null);
	}

	// ---- countdown ---------------------------------------------------------------------------------------------

	private static void onScreenInit(Screen screen) {
		if (!(screen instanceof DisconnectedScreen disconnected)) {
			return;
		}

		// Fabric clears per-screen events on every init (resize too): always re-register, restart only for a new screen.
		ScreenEvents.afterTick(screen).register(AutoReconnect::onScreenTick);
		ScreenEvents.remove(screen).register(removed -> {
			if (removed == countdownScreen) {
				cancelCountdown();
			}
		});

		if (disconnected == countdownScreen) {
			return;
		}

		cancelCountdown();
		AutoReconnect module = instance();
		if (module == null || !module.isEnabled() || !canReconnect()) {
			return;
		}
		// b5-proxy (board 06): a proxy failure that needs a fix (a wrong password, the wrong type) waits for the player:
		// trying again can't help.
		com.mentalfrostbyte.jello.network.proxy.ProxyException proxyFailure = com.mentalfrostbyte.jello.network.proxy.ProxyRoutes.lastFailure();
		if (proxyFailure != null && proxyFailure.failure().needsAFix()) {
			return;
		}

		countdownScreen = disconnected;
		ticksLeft = Math.max(0, Math.round(module.getNumberValueBySettingName("Delay") * 20.0F));
	}

	private static void onScreenTick(Screen screen) {
		if (screen != countdownScreen || ticksLeft < 0) {
			return;
		}
		if (ticksLeft-- > 0) {
			return;
		}

		DisconnectedScreen disconnected = countdownScreen;
		AutoReconnect module = instance();
		String reason = ((DisconnectedScreenAccessor) disconnected).sigmaMisc$getDetails().reason().getString();
		reconnect(disconnected);
		MinecraftUtil.addChatMessage(JelloText.t("modtext.autoreconnect.reconnected", "AutoReconnect - reconnected you after you were: {0}", reason));
		if (module != null && module.getBooleanValueFromSettingName("One time")) {
			MinecraftUtil.addChatMessage(JelloText.t("modtext.autoreconnect.disabled", "AutoReconnect - disabled module after reconnecting"));
			module.setEnabled(false);
		}
	}

	private static void cancelCountdown() {
		countdownScreen = null;
		ticksLeft = -1;
	}

	@Override
	public void onDisable() {
		cancelCountdown();
	}
}
