package com.mentalfrostbyte.jello.util.game;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;

/**
 * Mixin-style interface giving implementors a {@code mc} constant, as upstream. {@code Minecraft.instance} is
 * assigned at the very top of the {@code Minecraft} constructor, before Fabric entrypoints run, so the constant
 * is never null for Sigma code.
 */
public interface MinecraftUtil {

	Minecraft mc = Minecraft.getInstance();

	/**
	 * Prints a client-side line to the chat HUD (never sent to the server).
	 * 26.3: {@code mc.ingameGUI.getChatGUI().printChatMessage(..)} → {@code mc.gui.hud.getChat().addClientSystemMessage(..)}.
	 */
	static void addChatMessage(String text) {
		addChatMessage(Component.literal(text));
	}

	static void addChatMessage(Component component) {
		mc.gui.hud.getChat().addClientSystemMessage(component);
	}

	/**
	 * Sends a chat line (or a {@code /command}) to the server. Upstream sent a raw unsigned {@code CChatMessagePacket};
	 * 26.3 chat is signed, so this goes through {@link ClientPacketListener#sendChat}/{@link ClientPacketListener#sendCommand}.
	 */
	static void sendChatMessage(String text) {
		ClientPacketListener connection = mc.getConnection();
		if (connection == null) {
			return;
		}
		if (text.startsWith("/")) {
			connection.sendCommand(text.substring(1));
		} else {
			connection.sendChat(text);
		}
	}
}
