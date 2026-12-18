package com.mentalfrostbyte.jello.command.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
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
		super("config", () -> JelloText.t("command.config.desc", "Manage configs"), "configs", "profiles", "profile");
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
			throw new CommandException(JelloText.t("command.tooManyArgs", "Too many arguments"));
		}
		String name = args.length == 2 ? args[1].getArguments().toLowerCase(Locale.ROOT) : null;
		String noun = noun();

		if (action.equals("list")) {
			executor.send("§l" + JelloText.t("command.config.listHeader", "{0} {1} :", profiles.getAllConfigs().size(), noun));
			for (Profile profile : profiles.getAllConfigs()) {
				boolean current = profiles.getCurrentConfig() == profile;
				if (Client.getInstance().clientMode != ClientMode.CLASSIC || !current) {
					executor.send((current ? "§n" : "") + profile.profileName);
				}
			}
		} else if (action.equals("load")) {
			if (name == null) {
				executor.send(JelloText.t("command.config.usageLoad", "Usage : .config load <name>"));
				return;
			}
			Profile profile = profiles.getConfigByName(name);
			if (profile == null) {
				executor.send(JelloText.t("command.config.notFoundBang", "{0} not found!", noun));
			} else {
				profiles.loadConfig(profile);
				executor.send(JelloText.t("command.config.loaded", "{0} was loaded!", noun));
			}
		} else if (SAVE.contains(action)) {
			if (name == null) {
				executor.send(JelloText.t("command.config.usageSave", "Usage : .config save <name>"));
				return;
			}
			if (!ProfileManager.isValidName(name)) {
				throw new CommandException(JelloText.t("command.config.invalidName", "Not a valid {0} name", noun.toLowerCase(Locale.ROOT)));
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
			executor.send(JelloText.t("command.config.saved", "Saved {0}", noun));
		} else if (REMOVE.contains(action)) {
			if (name == null) {
				executor.send(JelloText.t("command.config.usageRemove", "Usage : .config remove <name>"));
				return;
			}
			Profile profile = profiles.getConfigByName(name);
			executor.send(profile != null && profiles.removeConfig(profile.profileName)
					? JelloText.t("command.config.removed", "Removed {0}", noun)
					: JelloText.t("command.config.notFoundBang", "{0} not found!", noun));
		} else {
			throw new CommandException();
		}
	}

	private void rename(ProfileManager profiles, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length != 3) {
			throw new CommandException(JelloText.t("command.config.usageRename", "Usage: .config rename <name> <new name>"));
		}
		Profile profile = find(profiles, args[1]);
		String oldName = profile.profileName;
		String refused = profiles.renameConfig(profile, args[2].getArguments());
		if (refused != null) {
			throw new CommandException(refused);
		}
		executor.send(JelloText.t("command.config.renamed", "Renamed {0} to {1}", oldName, profile.profileName));
	}

	private void copy(ProfileManager profiles, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length != 2) {
			throw new CommandException(JelloText.t("command.config.usageCopy", "Usage: .config copy <name>"));
		}
		Profile copy = profiles.duplicateConfig(find(profiles, args[1]));
		executor.send(JelloText.t("command.config.copied", "Copied to {0}", copy.profileName));
	}

	private void bind(ProfileManager profiles, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length < 2 || args.length > 3) {
			throw new CommandException(JelloText.t("command.config.usageBind", "Usage: .config bind <name> [key|none]"));
		}
		Profile profile = find(profiles, args[1]);
		KeyManager keys = Client.getInstance().moduleManager.getKeyManager();
		if (args.length == 2) {
			String key = keys.getKeybindForProfile(profile.profileName);
			executor.send(key == null
					? JelloText.t("command.bind.notBound", "{0} is not bound", profile.profileName)
					: JelloText.t("command.bind.boundTo", "{0} is bound to: {1}", profile.profileName, Bind.displayName(key)));
			return;
		}
		String typed = args[2].getArguments().toLowerCase(Locale.ROOT);
		if (typed.equals("none")) {
			keys.unbindProfile(profile.profileName);
			executor.send(JelloText.t("command.config.bindReset", "Keybind was reset for {0}", profile.profileName));
			return;
		}
		String keyName = Bind.keyName(typed);
		if (keyName == null) {
			throw new CommandException(JelloText.t("command.bind.keyNotFound", "Key {0} not found", args[2].getArguments()));
		}
		keys.bindProfile(keyName, profile.profileName);
		executor.send(JelloText.t("command.config.keySwitches", "Key {0} now switches to {1}", args[2].getArguments(), profile.profileName));
	}

	private void server(ProfileManager profiles, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length != 2 && args.length != 4) {
			throw new CommandException(JelloText.t("command.config.usageServer", "Usage: .config server <name> [add|remove <address|here>]"));
		}
		Profile profile = find(profiles, args[1]);
		if (args.length == 2) {
			executor.send(profile.servers.isEmpty()
					? JelloText.t("command.config.noRules", "{0} has no server rules", profile.profileName)
					: JelloText.t("command.config.switchesOn", "{0} switches on: {1}", profile.profileName, String.join(", ", profile.servers)));
			return;
		}
		String typed = args[3].getArguments();
		if (typed.equalsIgnoreCase("here")) {
			typed = ProfileAutoSwitch.target(mc);
			if (typed == null) {
				throw new CommandException(JelloText.t("command.config.notOnServer", "Not on a server or in a world"));
			}
		}
		String rule = ProfileRules.normalizeRule(typed);
		if (rule == null) {
			throw new CommandException(JelloText.t("command.config.notAddress", "Not a server address: {0}", args[3].getArguments()));
		}
		switch (args[2].getArguments().toLowerCase(Locale.ROOT)) {
			case "add" -> {
				if (!profile.servers.contains(rule)) {
					profile.servers.add(rule);
				}
				executor.send(JelloText.t("command.config.nowSwitchesOn", "{0} now switches on {1}", profile.profileName, rule));
			}
			case "remove", "delete" -> {
				if (!profile.servers.remove(rule)) {
					throw new CommandException(JelloText.t("command.config.noRule", "{0} has no rule {1}", profile.profileName, rule));
				}
				executor.send(JelloText.t("command.config.ruleRemoved", "Removed {0} from {1}", rule, profile.profileName));
			}
			default -> throw new CommandException(JelloText.t("command.config.usageServer", "Usage: .config server <name> [add|remove <address|here>]"));
		}
		profiles.saveConfigFile(profile);
	}

	private void modulesOnly(ProfileManager profiles, ChatCommandArguments[] args, ChatCommandExecutor executor) throws CommandException {
		if (args.length < 2 || args.length > 3) {
			throw new CommandException(JelloText.t("command.config.usageModulesOnly", "Usage: .config modulesonly <name> [on|off]"));
		}
		Profile profile = find(profiles, args[1]);
		if (args.length == 3) {
			switch (args[2].getArguments().toLowerCase(Locale.ROOT)) {
				case "on", "true" -> profile.modulesOnly = true;
				case "off", "false" -> profile.modulesOnly = false;
				default -> throw new CommandException(JelloText.t("command.config.usageModulesOnly", "Usage: .config modulesonly <name> [on|off]"));
			}
			profiles.saveConfigFile(profile);
		}
		executor.send(profile.modulesOnly
				? JelloText.t("command.config.modulesOnlyOn", "{0} only turns modules on and off", profile.profileName)
				: JelloText.t("command.config.modulesOnlyOff", "{0} loads modules and their settings", profile.profileName));
	}

	private static Profile find(ProfileManager profiles, ChatCommandArguments name) throws CommandException {
		Profile profile = profiles.getConfigByName(name.getArguments());
		if (profile == null) {
			throw new CommandException(JelloText.t("command.config.notFound", "{0} {1} not found", noun(), name.getArguments()));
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
		return Client.getInstance().clientMode.isJello()
				? JelloText.t("command.config.nounProfile", "Profile")
				: JelloText.t("command.config.nounConfig", "Config");
	}
}
