package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.command.SigmaCommandSource;
import com.mentalfrostbyte.jello.plugin.PluginManager;
import com.mentalfrostbyte.jello.command.impl.Baritone;
import com.mentalfrostbyte.jello.command.impl.Bind;
import com.mentalfrostbyte.jello.command.impl.ClearChat;
import com.mentalfrostbyte.jello.command.impl.Config;
import com.mentalfrostbyte.jello.command.impl.Damage;
import com.mentalfrostbyte.jello.command.impl.Dismount;
import com.mentalfrostbyte.jello.command.impl.Enchant;
import com.mentalfrostbyte.jello.command.impl.Enemy;
import com.mentalfrostbyte.jello.command.impl.EntityDesync;
import com.mentalfrostbyte.jello.command.impl.Friend;
import com.mentalfrostbyte.jello.command.impl.HClip;
import com.mentalfrostbyte.jello.command.impl.Help;
import com.mentalfrostbyte.jello.command.impl.Hud;
import com.mentalfrostbyte.jello.command.impl.InventoryCommand;
import com.mentalfrostbyte.jello.command.impl.MacroCommand;
import com.mentalfrostbyte.jello.command.impl.Panic;
import com.mentalfrostbyte.jello.command.impl.Peek;
import com.mentalfrostbyte.jello.command.impl.SaveMap;
import com.mentalfrostbyte.jello.command.impl.ServerInfo;
import com.mentalfrostbyte.jello.command.impl.Spectate;
import com.mentalfrostbyte.jello.command.impl.Schematics;
import com.mentalfrostbyte.jello.command.impl.Toggle;
import com.mentalfrostbyte.jello.command.impl.VClip;
import com.mentalfrostbyte.jello.command.impl.Waypoints;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import com.mentalfrostbyte.jello.managers.data.Manager;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.multiplayer.ClientPacketListener;
import team.sdhq.eventBus.annotations.EventTarget;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Client-side {@code .command} dispatcher (C9).
 * <p>Upstream cancelled the outgoing {@code CChatMessagePacket} in an {@code EventSendPacket} listener. 26.3 chat is
 * signed, so the port intercepts earlier with Fabric's {@link ClientSendMessageEvents#ALLOW_CHAT}, before anything is
 * signed or sent. Upstream's {@code CTabCompletePacket} cancel is gone: 26.3 only asks the server to complete lines
 * starting with {@code /}.
 * <p>Commands are Brigadier literals (name and every alias) built by {@link Command#build}.
 */
public class CommandManager extends Manager {
	public static final String CHAT_COMMAND_CHAR = ".";
	public static final String CHAT_PREFIX = "§f[§6Jello§f]§7";

	private static final ConcurrentLinkedQueue<Runnable> QUEUED = new ConcurrentLinkedQueue<>();
	private static boolean chatHookInstalled;
	/** Set while re-sending an escaped {@code ..message} so the hook lets it through. */
	private static boolean bypass;

	public final List<Command> commands = new ArrayList<>();
	private final CommandDispatcher<SigmaCommandSource> dispatcher = new CommandDispatcher<>();
	private boolean firstLine = true;

	/** Runs {@code runnable} on the next client tick (upstream: next {@code EventUpdate}). */
	public static void runRunnable(Runnable runnable) {
		QUEUED.add(runnable);
	}

	@Override
	public void init() {
		super.init();
		if (this.commands.isEmpty()) {
			this.registerCommands();
		}
		if (!chatHookInstalled) {
			chatHookInstalled = true;
			ClientSendMessageEvents.ALLOW_CHAT.register(message -> !this.handleChatMessage(message));
		}
	}

	/**
	 * Upstream's commands in upstream order, then the port's new ones. Dropped (research 03): Insult (abusive),
	 * KillPotion (griefing), HighDPI (obsolete). TODO(D): TP needs upstream's Hypixel PlayerFinder teleport; not ported
	 * yet.
	 */
	private void registerCommands() {
		this.register(new VClip());
		this.register(new HClip());
		this.register(new Damage());
		this.register(new ClearChat());
		this.register(new EntityDesync());
		this.register(new Peek());
		this.register(new Bind());
		this.register(new Help());
		this.register(new Friend());
		this.register(new Enemy());
		this.register(new Toggle());
		this.register(new Config());
		this.register(new Panic());
		this.register(new Enchant());
		this.register(new Baritone());
		this.register(new com.mentalfrostbyte.jello.command.impl.AiCommand()); // B5-AI: .ai, Jello AI in chat
		this.register(new Waypoints());
		this.register(new Hud());
		this.register(new ServerInfo());
		this.register(new Spectate());
		this.register(new Dismount());
		this.register(new InventoryCommand());
		this.register(new SaveMap());
		this.register(new MacroCommand());
		this.register(new com.mentalfrostbyte.jello.command.impl.Seed());
		this.register(new com.mentalfrostbyte.jello.command.impl.Locate());
		this.register(new Schematics());
		this.register(new com.mentalfrostbyte.jello.command.impl.Find());
		this.register(new com.mentalfrostbyte.jello.command.impl.Stats());
		// Render wave: Marker's building guides
		this.register(new com.mentalfrostbyte.jello.command.impl.MarkerCommand());
		this.register(new com.mentalfrostbyte.jello.command.impl.Plugins()); // the plugin store
	}

	/**
	 * The commands Jello Legit ({@link ClientMode#LEGIT}) keeps: client settings and harmless info. VClip, HClip,
	 * Damage, EntityDesync, Enchant, Spectate, Inventory, Macro, Seed, Locate, Baritone and Schematics are cheats or
	 * automation a server like Hypixel does not allow.
	 */
	private static final Set<String> LEGIT_COMMANDS = Set.of(
			"bind", "help", "friend", "enemy", "toggle", "config", "panic", "clearchat", "waypoint", "hud", "server",
			"peek", "dismount", "save-map", "stats", "plugins");

	/** Adds {@code command} and registers a Brigadier literal for its name and each alias. */
	public void register(Command command) {
		this.commands.add(command);
		this.dispatcher.register(command.build(LiteralArgumentBuilder.<SigmaCommandSource>literal(command.getName())
				.requires(source -> isAvailable(command))));
		for (String alias : command.getAlias()) {
			this.dispatcher.register(command.build(LiteralArgumentBuilder.<SigmaCommandSource>literal(alias)
					.requires(source -> isAvailable(command))));
		}
	}

	/** False for a command the current mode leaves out (Jello Legit keeps only {@link #LEGIT_COMMANDS}). */
	public static boolean isAvailable(Command command) {
		Boolean plugin = PluginManager.commandAvailable(command);
		if (plugin != null) {
			// A plugin's command: available while its plugin runs (in Jello Legit only Legit-safe plugins run).
			return plugin && Client.getInstance().clientMode != ClientMode.NOADDONS;
		}
		return Client.getInstance().clientMode != ClientMode.LEGIT || LEGIT_COMMANDS.contains(command.getName());
	}

	/** Looks a command available in this mode up by name, then by alias. */
	public Command getCommandByName(String name) {
		for (Command command : this.getCommands()) {
			if (command.getName().equals(name)) {
				return command;
			}
		}
		for (Command command : this.getCommands()) {
			for (String alias : command.getAlias()) {
				if (alias.equals(name)) {
					return command;
				}
			}
		}
		return null;
	}

	/** The commands available in the current mode. */
	public List<Command> getCommands() {
		return this.commands.stream().filter(CommandManager::isAvailable).toList();
	}

	public CommandDispatcher<SigmaCommandSource> getDispatcher() {
		return this.dispatcher;
	}

	public void invalidCommandMessage(String name) {
		MinecraftUtil.addChatMessage(this.getPrefix() + " " + JelloText.t("command.invalid", "Invalid command \"{0}\"", CHAT_COMMAND_CHAR + name));
		MinecraftUtil.addChatMessage(this.getPrefix() + " " + JelloText.t("command.useHelp", "Use \"{0}help\" for a list of commands.", CHAT_COMMAND_CHAR));
	}

	/** The full {@link #CHAT_PREFIX} on the first line of a command's output, eight spaces on the following lines. */
	public String getPrefix() {
		if (this.firstLine) {
			this.firstLine = false;
			return CHAT_PREFIX;
		}
		return "        §7";
	}

	/** Upstream {@code method30236}: the next {@link #getPrefix()} returns the full prefix again. */
	public void resetPrefix() {
		this.firstLine = true;
	}

	/** Upstream {@code method30237}: runs and clears everything queued with {@link #runRunnable}. */
	@EventTarget
	public void onUpdate(EventUpdate event) {
		this.runQueuedRunnables();
	}

	public void runQueuedRunnables() {
		Runnable runnable;
		while ((runnable = QUEUED.poll()) != null) {
			runnable.run();
		}
	}

	/**
	 * Handles one outgoing chat line. Returns {@code true} if it was consumed (a {@code .command}, or a
	 * {@code ..escaped} line that was re-sent as {@code .escaped}); {@code false} lets it go to the server.
	 */
	public boolean handleChatMessage(String message) {
		if (bypass || Client.getInstance().clientMode == ClientMode.NOADDONS || !message.startsWith(CHAT_COMMAND_CHAR)) {
			return false;
		}
		if (message.startsWith(CHAT_COMMAND_CHAR + CHAT_COMMAND_CHAR)) {
			ClientPacketListener connection = MinecraftUtil.mc.getConnection();
			if (connection != null) {
				bypass = true;
				try {
					connection.sendChat(message.substring(1));
				} finally {
					bypass = false;
				}
			}
			return true;
		}

		this.resetPrefix();
		String input = message.substring(CHAT_COMMAND_CHAR.length());
		String name = input.split(" ", 2)[0];
		Command command = this.getCommandByName(name);
		if (command == null) {
			this.invalidCommandMessage(name);
			return true;
		}

		MinecraftUtil.addChatMessage(" ");
		try {
			this.dispatcher.execute(input, this.newSource());
		} catch (CommandSyntaxException exception) {
			MinecraftUtil.addChatMessage(this.getPrefix() + " " + JelloText.t("command.error", "Error: {0}", exception.getMessage()));
		} catch (RuntimeException | LinkageError exception) {
			// A plugin's command that throws turns its plugin off; Jello's own commands fail as before.
			if (!PluginManager.reportCommandError(command, exception)) {
				throw exception;
			}
			MinecraftUtil.addChatMessage(this.getPrefix() + " " + JelloText.t("command.pluginFailed", "Error: the plugin's command failed. Details are in the log."));
		}
		MinecraftUtil.addChatMessage(" ");
		return true;
	}

	/**
	 * True for a chat line {@link #handleChatMessage} runs as a command: starts with {@code .} but not {@code ..}, and
	 * the client is not in NOADDONS mode. The chat box completes these lines from this manager (lane D's
	 * {@code CommandSuggestionsMixin}) instead of the server's command tree.
	 */
	public static boolean isCommandLine(String line) {
		return line.startsWith(CHAT_COMMAND_CHAR) && !line.startsWith(CHAT_COMMAND_CHAR + CHAT_COMMAND_CHAR)
				&& Client.getInstance().clientMode != ClientMode.NOADDONS;
	}

	/**
	 * Parses a whole chat line, the leading {@code .} included, for the chat box. Positions in the result (and in
	 * {@link #getSuggestions} ranges) are positions in {@code line}, as the chat box expects.
	 */
	public ParseResults<SigmaCommandSource> parse(String line) {
		StringReader reader = new StringReader(line);
		if (line.startsWith(CHAT_COMMAND_CHAR)) {
			reader.setCursor(CHAT_COMMAND_CHAR.length());
		}
		return this.dispatcher.parse(reader, this.newSource());
	}

	/** Brigadier completions at {@code cursor} (a position in the parsed line) for a {@link #parse} result. */
	public CompletableFuture<Suggestions> getSuggestions(ParseResults<SigmaCommandSource> parse, int cursor) {
		return this.dispatcher.getCompletionSuggestions(parse, cursor);
	}

	private SigmaCommandSource newSource() {
		return text -> MinecraftUtil.addChatMessage(this.getPrefix() + " " + text);
	}
}
