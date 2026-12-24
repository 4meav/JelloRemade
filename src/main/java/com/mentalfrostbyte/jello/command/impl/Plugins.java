package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.plugin.store.PluginStore;
import com.mentalfrostbyte.jello.plugin.store.StoreEntry;
import com.mentalfrostbyte.jello.plugin.store.StoreView;
import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * {@code .plugins [store | install <id> | update <id> | remove <id>]}: the plugin store in chat. {@code store} (or
 * nothing) lists its plugins and looks for a newer list for the next time.
 */
public class Plugins extends SuggestingCommand {
	public Plugins() {
		super("plugins", () -> JelloText.t("command.plugins.desc", "Get, update and remove Jello plugins"));
		this.registerSubCommands("store", "install", "update", "remove");
	}

	@Override
	protected List<String> suggestions(List<String> previous) {
		if (previous.isEmpty()) {
			return List.of("store", "install", "update", "remove");
		}
		if (previous.size() > 1) {
			return List.of();
		}
		return PluginStore.get().view().plugins().stream().filter(p -> switch (previous.getFirst().toLowerCase(Locale.ROOT)) {
			case "install" -> p.canInstall();
			case "update" -> p.canUpdate();
			case "remove" -> p.canRemove();
			default -> false;
		}).map(StoreEntry::id).toList();
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		String what = args.length == 0 ? "store" : args[0].getArguments().toLowerCase(Locale.ROOT);
		if (what.equals("store")) {
			if (args.length > 1) {
				throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
			}
			list(executor);
			return;
		}
		if (!List.of("install", "update", "remove").contains(what)) {
			throw new CommandException();
		}
		if (args.length != 2) {
			throw new CommandException(args.length > 2 ? JelloText.t("command.tooManyArgs", "Too many arguments")
					: JelloText.t("command.plugins.which", "Say which plugin, by its id in .plugins store"));
		}
		PluginStore store = PluginStore.get();
		String id = args[1].getArguments().toLowerCase(Locale.ROOT);
		CompletableFuture<PluginStore.Result> answer = switch (what) {
			case "install" -> store.install(id);
			case "update" -> store.update(id);
			default -> store.remove(id);
		};
		if (!what.equals("remove")) {
			executor.send(JelloText.t("command.plugins.wait", "One moment..."));
		}
		answer.thenAccept(result -> mc.execute(() -> MinecraftUtil.addChatMessage(CommandManager.CHAT_PREFIX + " "
				+ (result.ok() ? "" : "§c") + result.message())));
	}

	private static void list(ChatCommandExecutor executor) {
		StoreView view = PluginStore.get().view();
		PluginStore.get().refresh();
		switch (view.source()) {
			case LOADING -> executor.send(JelloText.t("command.plugins.loading", "Getting the store's list. Try again in a moment."));
			case NONE -> executor.send(JelloText.t("store.fail.noList", "The store's list isn't here yet. Check your internet connection."));
			case OFFLINE -> executor.send(JelloText.t("command.plugins.offline", "Offline: this is the last list Jello got."));
			case READY -> {
				if (view.plugins().isEmpty()) {
					executor.send(JelloText.t("command.plugins.empty", "The store has no plugins yet."));
				}
			}
		}
		for (StoreEntry plugin : view.plugins()) {
			String version = plugin.listing() != null ? plugin.listing().version() : plugin.installed();
			executor.send("§f" + plugin.title() + " " + version + "§7 (" + plugin.id() + ") - " + state(plugin));
			if (plugin.listing() != null) {
				executor.send(JelloText.t("command.plugins.about", "{0} (by {1})", plugin.listing().summary(), plugin.listing().author()));
			}
			if (plugin.canInstall() && !plugin.listing().notes().isEmpty()) {
				executor.send(plugin.listing().notes());
			}
			if (!plugin.message().isEmpty()) {
				executor.send(plugin.message());
			}
		}
	}

	private static String state(StoreEntry plugin) {
		return switch (plugin.state()) {
			case AVAILABLE -> JelloText.t("store.state.available", "Available");
			case DOWNLOADING -> JelloText.t("store.state.downloading", "Downloading");
			case INSTALLED -> JelloText.t("store.state.installed", "Installed");
			case UPDATE_READY -> JelloText.t("store.state.update", "Update ready");
			case WAITING_FOR_RESTART -> JelloText.t("store.state.waiting", "Waiting for restart");
			case NOT_COMPATIBLE -> JelloText.t("store.state.incompatible", "Not compatible");
			case FAILED -> JelloText.t("store.state.failed", "Failed");
		};
	}
}
