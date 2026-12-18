package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.compat.via.TargetVersion;
import com.mentalfrostbyte.jello.compat.via.ViaCompat;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * {@code .server}: the current server's address, brand, version and protocol, your ping and the player count;
 * {@code .server copy} copies the address to the clipboard. New in the port (lane CMD). Reads only what the client
 * already has (no ping packet is sent): the version comes from the server list ping when the server was joined from
 * the list, else the version the client speaks (ViaFabricPlus' target when it is installed).
 */
public class ServerInfo extends SuggestingCommand {
	public ServerInfo() {
		super("server", () -> JelloText.t("command.server.desc", "Show info about the current server"), "serverinfo", "ip");
		this.registerSubCommands("copy");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length > 1 || args.length == 1 && !args[0].getArguments().equalsIgnoreCase("copy")) {
			throw new CommandException(args.length > 1
					? JelloText.t("command.tooManyArgs", "Too many arguments")
					: JelloText.t("command.server.unknownOption", "Unknown option \"{0}\"", args[0].getArguments()));
		}
		ClientPacketListener connection = mc.getConnection();
		if (connection == null || mc.player == null) {
			throw new CommandException(JelloText.t("command.server.notConnected", "You are not connected to a server"));
		}
		ServerData server = connection.getServerData();
		IntegratedServer integrated = mc.getSingleplayerServer();

		if (args.length == 1) {
			if (server == null || mc.isLocalServer()) {
				throw new CommandException(JelloText.t("command.server.noAddress", "There is no server address in singleplayer"));
			}
			mc.keyboardHandler.setClipboard(server.ip);
			executor.send(JelloText.t("command.server.copied", "Copied §f{0}§7 to the clipboard", server.ip));
			return;
		}

		if (mc.isLocalServer() && integrated != null) {
			executor.send(integrated.isPublished()
					? JelloText.t("command.server.singleLan", "Server: §fSingleplayer§7 ({0}, open to LAN on port {1})", integrated.getWorldData().getLevelName(), integrated.getPort())
					: JelloText.t("command.server.single", "Server: §fSingleplayer§7 ({0})", integrated.getWorldData().getLevelName()));
		} else if (server != null) {
			executor.send(JelloText.t("command.server.line", "Server: §f{0}", server.ip) + (server.name.isBlank() || server.name.equals(server.ip) ? "" : "§7 (" + server.name + ")"));
		} else {
			executor.send(JelloText.t("command.server.line", "Server: §f{0}", connection.getConnection().getRemoteAddress()));
		}
		String brand = connection.serverBrand();
		executor.send(JelloText.t("command.server.brand", "Brand: §f{0}", brand == null || brand.isBlank() ? JelloText.t("command.server.unknown", "unknown") : brand));
		executor.send(JelloText.t("command.server.version", "Version: §f{0}", version(server, mc.isLocalServer())));
		PlayerInfo self = connection.getPlayerInfo(mc.player.getUUID());
		executor.send(JelloText.t("command.server.ping", "Ping: §f{0}", mc.isLocalServer()
				? JelloText.t("command.server.pingLocal", "0 ms (local)")
				: self == null ? JelloText.t("command.server.unknown", "unknown") : JelloText.t("command.server.pingMs", "{0} ms", self.getLatency())));
		executor.send(JelloText.t("command.server.players", "Players: §f{0}", players(connection.getOnlinePlayers().size(), server)));
	}

	/** "1.21.4 (protocol 769)", from the server list ping, else the version this client speaks. */
	private static String version(@Nullable ServerData server, boolean local) {
		if (!local && server != null && server.version != null && server.protocol > 0 && !server.version.getString().isBlank()
				&& server.protocol != SharedConstants.getProtocolVersion()) {
			return JelloText.t("command.server.protocol", "{0} (protocol {1})", server.version.getString(), server.protocol);
		}
		TargetVersion target = local ? TargetVersion.NATIVE : ViaCompat.targetVersion();
		return describe(target.name(), target.protocol(), !target.isNative() ? ViaCompat.modName() : null);
	}

	/** {@code via}: the multi-version mod translating, or null. */
	static String describe(String name, int protocol, String via) {
		return JelloText.t("command.server.protocol", "{0} (protocol {1})", name, protocol)
				+ (via != null ? JelloText.t("command.server.via", " via {0}", via) : "");
	}

	/** "3 online" or "3 online / 20 max" when the server list ping gave a maximum. */
	static String players(int online, @Nullable ServerData server) {
		return JelloText.t("command.server.online", "{0} online", online)
				+ (server != null && server.players != null && server.players.max() > 0 ? JelloText.t("command.server.max", " / {0} max", server.players.max()) : "");
	}

	@Override
	protected List<String> suggestions(List<String> previous) {
		return previous.isEmpty() ? List.of("copy") : List.of();
	}
}
