package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.managers.ProfileAutoSwitch;
import com.mentalfrostbyte.jello.managers.ProfileManager;
import com.mentalfrostbyte.jello.managers.dev.ProfileDevHarness;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandArguments;
import com.mentalfrostbyte.jello.managers.util.command.ChatCommandExecutor;
import com.mentalfrostbyte.jello.managers.util.command.CommandException;
import com.mentalfrostbyte.jello.managers.util.command.CommandType;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.managers.util.profile.ProfileRules;
import com.mentalfrostbyte.jello.util.client.ClientMode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code .config load|save|remove|list [name]}: profile management (aliases {@code .profile}, {@code .profiles},
 * {@code .configs}). Names given to {@code save} are lower-cased, as upstream; lookups ignore case.
 * <p>New subcommands for quick switching:
 * <ul>
 *   <li>{@code rename <name> <new name>}, {@code copy <name>}</li>
 *   <li>{@code bind <name> [key|none]}: a key that switches to the profile (keys typed as for {@code .bind})</li>
 *   <li>{@code server <name> [add|remove <address|here>]}: server rules; {@code *.hypixel.net} and
 *   {@code singleplayer} work, and {@code here} is the server you are on</li>
 *   <li>{@code modulesonly <name> [on|off]}: loading turns modules on and off without changing their settings</li>
 *   <li>{@code code [name] [keybinds]}, {@code import [code]}: config codes ({@code ConfigCodeCommand})</li>
 * </ul>
 * Fixes vs upstream: {@code save} stored the same JSON object in the current profile and the new one, so later
 * changes to one leaked into the other; the new profile gets its own copy. Saving over an existing profile removed it
 * first, which switched away from it when it was current (or kept a second copy when it was the only one); it is now
 * updated in place, keeping its key and server rules.
 */
public class Config extends SuggestingCommand {
	private static final List<String> SAVE = List.of("add", "create", "new", "save");
	private static final List<String> REMOVE = List.of("remove", "delete", "del", "rem");
	private static final List<String> SUBCOMMANDS = List.of("load", "save", "remove", "list", "rename", "copy", "bind", "server", "modulesonly", "code", "import");

	public Config() {
		super("config", "Manage configs", "configs", "profiles", "profile");
		this.registerSubCommands("load", "save", "remove", "list", "rename", "copy", "bind", "server", "modulesonly", "code", "import");
		// TODO(release-remove): the module presets dev harness (SIGMA_PROFILE_TEST, development launches only).
		ProfileDevHarness.installIfRequested();
	}

	@Override
	public void run(String message, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length == 0 || args[0].getCommandType() != CommandType.TEXT) {
			throw new CommandException();
		}

		ProfileManager profiles = Client.getInstance().moduleManager.getConfigurationManager();
		String action = args[0].getArguments().toLowerCase(Locale.ROOT);
		switch (action) {
			case "rename" -> this.rename(profiles, args, executor);
			case "copy", "duplicate" -> this.copy(profiles, args, executor);
			case "bind" -> this.bind(profiles, args, executor);
			case "server", "servers" -> this.server(profiles, args, executor);
			case "modulesonly" -> this.modulesOnly(profiles, args, executor);
			// Config codes (b5-modules-b): .config code [name] [keybinds] and .config import [code].
			case "code" -> com.mentalfrostbyte.jello.module.impl.player.b5qol.ConfigCodeCommand.code(profiles, args, executor);
			case "import" -> com.mentalfrostbyte.jello.module.impl.player.b5qol.ConfigCodeCommand.importCode(args);
			default -> this.legacy(profiles, action, args, executor);
		}
	}

	/** load, save, remove and list, as upstream. */
	private void legacy(ProfileManager profiles, String action, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length > 2) {
			throw new CommandException("Too many arguments");
		}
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
			if (!ProfileManager.isValidName(name)) {
				throw new CommandException("Not a valid " + noun.toLowerCase(Locale.ROOT) + " name");
			}
			Profile current = profiles.getCurrentConfig();
			if (current != null) {
				current.moduleConfig = Client.getInstance().moduleManager.writeModulesOver(current.moduleConfig);
			}
			Profile overwritten = profiles.getConfigByName(name);
			if (overwritten != null) {
				if (overwritten != current) {
					overwritten.moduleConfig = Client.getInstance().moduleManager.writeModulesOver(overwritten.moduleConfig).deepCopy();
				}
				profiles.saveConfigFile(overwritten);
			} else {
				profiles.saveConfig(new Profile(name, Client.getInstance().moduleManager.writeModulesOver(null).deepCopy()));
			}
			executor.send("Saved " + noun);
		} else if (REMOVE.contains(action)) {
			if (name == null) {
				executor.send("Usage : .config remove <name>");
				return;
			}
			Profile profile = profiles.getConfigByName(name);
			executor.send(profile != null && profiles.removeConfig(profile.profileName) ? "Removed " + noun : noun + " not found!");
		} else {
			throw new CommandException();
		}
	}

	private void rename(ProfileManager profiles, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length != 3) {
			throw new CommandException("Usage: .config rename <name> <new name>");
		}
		Profile profile = find(profiles, args[1]);
		String oldName = profile.profileName;
		String refused = profiles.renameConfig(profile, args[2].getArguments());
		if (refused != null) {
			throw new CommandException(refused);
		}
		executor.send("Renamed " + oldName + " to " + profile.profileName);
	}

	private void copy(ProfileManager profiles, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length != 2) {
			throw new CommandException("Usage: .config copy <name>");
		}
		Profile copy = profiles.duplicateConfig(find(profiles, args[1]));
		executor.send("Copied to " + copy.profileName);
	}

	private void bind(ProfileManager profiles, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length < 2 || args.length > 3) {
			throw new CommandException("Usage: .config bind <name> [key|none]");
		}
		Profile profile = find(profiles, args[1]);
		KeyManager keys = Client.getInstance().moduleManager.getKeyManager();
		if (args.length == 2) {
			String key = keys.getKeybindForProfile(profile.profileName);
			executor.send(key == null ? profile.profileName + " is not bound" : profile.profileName + " is bound to: " + Bind.displayName(key));
			return;
		}
		String typed = args[2].getArguments().toLowerCase(Locale.ROOT);
		if (typed.equals("none")) {
			keys.unbindProfile(profile.profileName);
			executor.send("Keybind was reset for " + profile.profileName);
			return;
		}
		String keyName = Bind.keyName(typed);
		if (keyName == null) {
			throw new CommandException("Key " + args[2].getArguments() + " not found");
		}
		keys.bindProfile(keyName, profile.profileName);
		executor.send("Key " + args[2].getArguments() + " now switches to " + profile.profileName);
	}

	private void server(ProfileManager profiles, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length != 2 && args.length != 4) {
			throw new CommandException("Usage: .config server <name> [add|remove <address|here>]");
		}
		Profile profile = find(profiles, args[1]);
		if (args.length == 2) {
			executor.send(profile.servers.isEmpty()
					? profile.profileName + " has no server rules"
					: profile.profileName + " switches on: " + String.join(", ", profile.servers));
			return;
		}
		String typed = args[3].getArguments();
		if (typed.equalsIgnoreCase("here")) {
			typed = ProfileAutoSwitch.target(mc);
			if (typed == null) {
				throw new CommandException("Not on a server or in a world");
			}
		}
		String rule = ProfileRules.normalizeRule(typed);
		if (rule == null) {
			throw new CommandException("Not a server address: " + args[3].getArguments());
		}
		switch (args[2].getArguments().toLowerCase(Locale.ROOT)) {
			case "add" -> {
				if (!profile.servers.contains(rule)) {
					profile.servers.add(rule);
				}
				executor.send(profile.profileName + " now switches on " + rule);
			}
			case "remove", "delete" -> {
				if (!profile.servers.remove(rule)) {
					throw new CommandException(profile.profileName + " has no rule " + rule);
				}
				executor.send("Removed " + rule + " from " + profile.profileName);
			}
			default -> throw new CommandException("Usage: .config server <name> [add|remove <address|here>]");
		}
		profiles.saveConfigFile(profile);
	}

	private void modulesOnly(ProfileManager profiles, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length < 2 || args.length > 3) {
			throw new CommandException("Usage: .config modulesonly <name> [on|off]");
		}
		Profile profile = find(profiles, args[1]);
		if (args.length == 3) {
			switch (args[2].getArguments().toLowerCase(Locale.ROOT)) {
				case "on", "true" -> profile.modulesOnly = true;
				case "off", "false" -> profile.modulesOnly = false;
				default -> throw new CommandException("Usage: .config modulesonly <name> [on|off]");
			}
			profiles.saveConfigFile(profile);
		}
		executor.send(profile.profileName + (profile.modulesOnly
				? " only turns modules on and off"
				: " loads modules and their settings"));
	}

	private static Profile find(ProfileManager profiles, ChatCommandArguments name) throws CommandException {
		Profile profile = profiles.getConfigByName(name.getArguments());
		if (profile == null) {
			throw new CommandException(noun() + " " + name.getArguments() + " not found");
		}
		return profile;
	}

	@Override
	protected List<String> suggestions(List<String> previous) {
		if (previous.isEmpty()) {
			return SUBCOMMANDS;
		}
		String action = previous.getFirst().toLowerCase(Locale.ROOT);
		ProfileManager profiles = Client.getInstance().moduleManager.getConfigurationManager();
		if (previous.size() == 1) {
			if (action.equals("list") || SAVE.contains(action) && !action.equals("save")) {
				return List.of();
			}
			List<String> names = new ArrayList<>();
			profiles.getAllConfigs().forEach(profile -> names.add(profile.profileName));
			return names;
		}
		Profile profile = profiles.getConfigByName(previous.get(1));
		return switch (action) {
			case "bind" -> previous.size() == 2 ? List.of("none") : List.of();
			case "modulesonly" -> previous.size() == 2 ? List.of("on", "off") : List.of();
			case "server", "servers" -> {
				if (previous.size() == 2) {
					yield List.of("add", "remove");
				}
				if (previous.size() == 3 && previous.get(2).equalsIgnoreCase("remove") && profile != null) {
					yield profile.servers;
				}
				yield previous.size() == 3 ? List.of("here", ProfileRules.SINGLEPLAYER) : List.of();
			}
			default -> List.of();
		};
	}

	private static String noun() {
		return Client.getInstance().clientMode.isJello() ? "Profile" : "Config";
	}
}
