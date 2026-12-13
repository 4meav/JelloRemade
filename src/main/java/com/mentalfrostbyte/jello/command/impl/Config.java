package com.mentalfrostbyte.jello.command.impl;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.util.client.ClientMode;

import java.util.List;
import java.util.Locale;

/**
 * {@code .config load|save|remove|list [name]}: profile management. Names are lower-cased, as upstream.
 * <p>Fix vs upstream: {@code save} stored the same JSON object in the current profile and the new one, so later
 * changes to one leaked into the other; the new profile gets its own copy.
 */
public class Config extends Command {
	private static final List<String> SAVE = List.of("add", "create", "new", "save");
	private static final List<String> REMOVE = List.of("remove", "delete", "del", "rem");

	public Config() {
		super("config", "Manage configs", "configs", "profiles", "profile");
		this.registerSubCommands("load", "save", "remove", "list");
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0 || args[0].getCommandType() != CommandType.TEXT) {
			throw new CommandException();
		}
		if (args.length > 2) {
			throw new CommandException("Too many arguments");
		}

		ProfileManager profiles = Client.getInstance().moduleManager.getConfigurationManager();
		String action = args[0].getArguments().toLowerCase(Locale.ROOT);
		String name = args.length == 2 ? args[1].getArguments().toLowerCase(Locale.ROOT) : null;
		String noun = noun();

		if (action.equals("list")) {
			executor.send("§l" + profiles.getAllConfigs().size() + " " + noun + " :");
			for (Profile profile : profiles.getAllConfigs()) {
				boolean current = profiles.getCurrentConfig() == profile;
				if (Client.getInstance().clientMode != ClientMode.CLASSIC || !current) {
					executor.send((current ? "§n" : "") + profile.profileName);
				}
			}
		} else if (action.equals("load")) {
			if (name == null) {
				executor.send("Usage : .config load <name>");
				return;
			}
			Profile profile = profiles.getConfigByName(name);
			if (profile == null) {
				executor.send(noun + " not found!");
			} else {
				profiles.loadConfig(profile);
				executor.send(noun + " was loaded!");
			}
		} else if (SAVE.contains(action)) {
			if (name == null) {
				executor.send("Usage : .config save <name>");
				return;
			}
			Profile current = profiles.getCurrentConfig();
			if (current != null) {
				current.moduleConfig = Client.getInstance().moduleManager.writeModulesOver(current.moduleConfig);
			}
			Profile overwritten = profiles.getConfigByName(name);
			JsonObject modules = Client.getInstance().moduleManager.writeModulesOver(overwritten != null ? overwritten.moduleConfig : null);
			profiles.removeConfig(name);
			profiles.saveConfig(new Profile(name, modules.deepCopy()));
			executor.send("Saved " + noun);
		} else if (REMOVE.contains(action)) {
			if (name == null) {
				executor.send("Usage : .config remove <name>");
				return;
			}
			executor.send(profiles.removeConfig(name) ? "Removed " + noun : noun + " not found!");
		} else {
			throw new CommandException();
		}
	}

	private static String noun() {
		return Client.getInstance().clientMode.isJello() ? "Profile" : "Config";
	}
}
