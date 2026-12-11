package com.mentalfrostbyte.jello.util.game.player;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.client.multiplayer.ServerData;

import java.util.Locale;

/**
 * Server detection by address substring. Fully ported ({@code serverIP} → {@code ServerData.ip}).
 */
public class ServerUtil implements MinecraftUtil {

	public static boolean isMinemen() {
		return isOn("minemen.club");
	}

	public static boolean isCubecraft() {
		return isOn("cubecraft.net");
	}

	public static boolean isMineplex() {
		return isOn("mineplex.com");
	}

	public static boolean isHypixel() {
		return isOn("hypixel.net");
	}

	/** True on a remote server whose address contains {@code host} (case-insensitive). */
	public static boolean isOn(String host) {
		if (mc.getSingleplayerServer() != null) {
			return false;
		}
		ServerData server = mc.getCurrentServer();
		return server != null && server.ip != null && server.ip.toLowerCase(Locale.ROOT).contains(host);
	}
}
