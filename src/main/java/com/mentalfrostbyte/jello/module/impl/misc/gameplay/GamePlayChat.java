package com.mentalfrostbyte.jello.module.impl.misc.gameplay;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.util.StringUtil;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Chat helpers for GamePlay and its modes. Upstream read {@code SChatPacket} of type SYSTEM/CHAT; on 26.x server
 * messages (kill feeds, "play again" lines) arrive as {@link ClientboundSystemChatPacket}, and the action bar is its
 * {@code overlay} flavour, which is skipped. Signed player chat is never a server announcement and is ignored.
 */
public final class GamePlayChat {
	private GamePlayChat() {
	}

	/** The text of a non-overlay system chat packet, else null. */
	public static @Nullable Component systemChat(Packet<?> packet) {
		return packet instanceof ClientboundSystemChatPacket chat && !chat.overlay() ? chat.content() : null;
	}

	/**
	 * The message part of a player chat line (without the sender), the way upstream saw {@code ChatType.CHAT} lines:
	 * the server's unsigned replacement if any, else the signed body. Null for any other packet.
	 */
	public static @Nullable Component playerChat(Packet<?> packet) {
		if (packet instanceof ClientboundPlayerChatPacket chat) {
			return chat.unsignedContent().orElseGet(() -> Component.literal(chat.body().content()));
		}
		return packet instanceof ClientboundDisguisedChatPacket disguised ? disguised.message() : null;
	}

	/**
	 * Every {@code run_command} click action in the message, in order. Upstream only looked at the root's direct
	 * siblings; this walks the whole tree (servers nest the clickable part).
	 */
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

	/**
	 * Sends a chat line, or a command when it starts with "/" (upstream {@code MinecraftUtil.sendChatMessage}). Control
	 * characters and section signs are stripped and the line is cut to 256 characters, so a server never kicks for
	 * illegal characters (one Miniblox AutoL line contains NULs). Main thread only.
	 */
	public static void send(String message) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection == null || Minecraft.getInstance().player == null) {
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
}
