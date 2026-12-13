package com.mentalfrostbyte.jello.module.impl.misc.hypixel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Small helpers shared by the Hypixel modules: server detection, sending chat through the client's normal (signed)
 * path, and reading click events out of messages. Main thread only.
 */
public final class Hypixel {
	private Hypixel() {
	}

	/** True while connected to a Hypixel server (hypixel.net and its subdomains). */
	public static boolean isOnHypixel() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return false;
		}
		ServerData server = mc.getCurrentServer();
		if (server == null || server.ip == null) {
			return false;
		}
		String host = server.ip.toLowerCase(Locale.ROOT).trim();
		int colon = host.indexOf(':');
		if (colon >= 0) {
			host = host.substring(0, colon);
		}
		while (host.endsWith(".")) {
			host = host.substring(0, host.length() - 1);
		}
		return host.equals("hypixel.net") || host.endsWith(".hypixel.net");
	}

	/**
	 * Sends a chat line, or a command when it starts with "/", through {@code ClientPacketListener} so 26.3 signs it
	 * as usual. Control characters are stripped and the line is cut to 256 characters.
	 */
	public static void send(String message) {
		Minecraft mc = Minecraft.getInstance();
		ClientPacketListener connection = mc.getConnection();
		if (connection == null || mc.player == null) {
			return;
		}
		String clean = StringUtil.trimChatMessage(StringUtil.filterText(message)).strip();
		if (clean.isEmpty()) {
			return;
		}
		if (clean.startsWith("/")) {
			String command = Commands.trimOptionalPrefix(clean);
			if (!command.isEmpty()) {
				connection.sendCommand(command);
			}
		} else {
			connection.sendChat(clean);
		}
	}

	/** Every {@code run_command} click action in the message, in order. */
	public static List<String> runCommands(Component message) {
		List<String> commands = new ArrayList<>();
		collect(message, commands);
		return commands;
	}

	private static void collect(Component component, List<String> commands) {
		if (component.getStyle().getClickEvent() instanceof ClickEvent.RunCommand(String command)) {
			commands.add(command);
		}
		for (Component sibling : component.getSiblings()) {
			collect(sibling, commands);
		}
	}

	/** The message as plain text with any leftover section-sign codes removed. */
	public static String plain(Component message) {
		return message.getString().replaceAll("§.", "");
	}
}
