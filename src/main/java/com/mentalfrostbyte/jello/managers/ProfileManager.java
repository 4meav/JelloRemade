package com.mentalfrostbyte.jello.managers;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.managers.util.profile.ProfileRules;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.system.FileUtil;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Module-configuration profiles in {@code sigma5/profiles/*.profile}.
 * <p>Differences from upstream: every write is atomic, and {@link #saveAndReplaceConfigs()} no longer deletes every
 * profile file before rewriting them (a crash in between lost all profiles); it rewrites each profile and then deletes
 * only the files of removed profiles. Profile names that are not valid file names are rejected.
 * <p>{@link #loadProfile(String)} no longer loads the modules: {@link ModuleManager#loadProfileFromJSON} does that
 * after it.
 * <p>Quick switching (new): {@link #switchTo} is {@link #loadConfig} plus a "Profile: name" toast, for the profile
 * keybinds, the ClickGUI switcher, the Spotlight and {@link ProfileAutoSwitch}. A profile marked "modules only"
 * loads its on/off states over the current settings. Nothing here runs for a user who sets none of it.
 */
public class ProfileManager {
	private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Profiles");
	private static final String EXTENSION = ".profile";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private final List<Profile> savedConfigs = new ArrayList<>();
	private final Path directory;
	private Profile currentConfigs;

	public ProfileManager() {
		this(FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("profiles"));
		ProfileAutoSwitch.install();
		// Jello Legit: modules a server's rules ban are off while there (same join and leave events).
		com.mentalfrostbyte.jello.network.ServerLocks.install();
	}

	/** The live profile manager, or null before a mode is picked. */
	public static @Nullable ProfileManager current() {
		ModuleManager modules = Client.getInstance().moduleManager;
		return modules != null ? modules.getConfigurationManager() : null;
	}

	public ProfileManager(Path directory) {
		this.directory = directory;
	}

	/** True if {@code name} can be a file name on every platform (no separators, no {@code ..}, not blank). */
	public static boolean isValidName(String name) {
		return name != null && !name.isBlank() && !name.contains("..") && name.chars().noneMatch(c -> "/\\:*?\"<>|".indexOf(c) >= 0 || c < 32);
	}

	/** Adds {@code config} first in the list and writes its file. */
	public void saveConfig(Profile config) {
		this.savedConfigs.add(0, config);
		try {
			this.write(config);
		} catch (IOException exception) {
			throw new RuntimeException("Failed to save config: " + config.profileName, exception);
		}
	}

	/** Adds {@code config} to the list without writing it. */
	public void listOnly(Profile config) {
		this.savedConfigs.add(config);
	}

	public void removeConfig(Profile config) {
		this.savedConfigs.remove(config);
	}

	/**
	 * Removes {@code config} unless it is the last profile (or Classic's profile in Classic mode); if it was current,
	 * the first remaining profile is loaded. Returns whether it was removed.
	 */
	public boolean checkConfig(Profile config) {
		if (Client.getInstance().clientMode == ClientMode.CLASSIC && ModuleManager.CLASSIC_PROFILE.equals(config.profileName)) {
			return false;
		}
		if (this.savedConfigs.size() <= 1) {
			return false;
		}
		this.savedConfigs.remove(config);
		KeyManager keys = keyManager();
		if (keys != null && this.getConfigByName(config.profileName) == null) {
			keys.unbindProfile(config.profileName);
		}
		if (config == this.currentConfigs) {
			this.loadConfig(this.savedConfigs.getFirst());
		}
		return true;
	}

	public boolean removeConfig(String configName) {
		for (Profile profile : new ArrayList<>(this.savedConfigs)) {
			if (profile.profileName.equals(configName) && this.checkConfig(profile)) {
				return true;
			}
		}
		return false;
	}

	public Profile getConfigByName(String name) {
		for (Profile profile : this.savedConfigs) {
			if (profile.profileName.equalsIgnoreCase(name)) {
				return profile;
			}
		}
		return null;
	}

	public boolean getConfigByCaseInsensitiveName(String name) {
		return this.getConfigByName(name) != null;
	}

	/**
	 * Reads every {@code .profile} file and makes {@code name} current; creates an empty profile named {@code name}
	 * (or "Default") if there is none. Unreadable files are skipped and logged. The name comes from the file name.
	 */
	public void loadProfile(String name) throws IOException {
		Files.createDirectories(this.directory);
		this.savedConfigs.clear();
		this.currentConfigs = null;
		try (DirectoryStream<Path> files = Files.newDirectoryStream(this.directory, path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXTENSION))) {
			for (Path file : files) {
				String fileName = file.getFileName().toString();
				try {
					JsonObject json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
					Profile profile = new Profile().loadFromJson(json);
					profile.profileName = fileName.substring(0, fileName.length() - EXTENSION.length());
					this.savedConfigs.add(profile);
					if (profile.profileName.equalsIgnoreCase(name)) {
						this.currentConfigs = profile;
					}
				} catch (JsonParseException | IllegalStateException | IOException exception) {
					LOGGER.warn("Unable to load profile from {}", fileName, exception);
				}
			}
		}

		if (this.currentConfigs == null) {
			String fallback = name == null || name.isEmpty() ? "Default" : name;
			this.currentConfigs = new Profile(fallback, new JsonObject());
			this.savedConfigs.add(this.currentConfigs);
		}
	}

	/**
	 * Stores the current module state in the current profile, writes every listed profile, then deletes the files of
	 * profiles no longer listed.
	 */
	public void saveAndReplaceConfigs() throws IOException {
		ModuleManager modules = Client.getInstance().moduleManager;
		if (modules != null && this.currentConfigs != null) {
			this.currentConfigs.moduleConfig = modules.writeModulesOver(this.currentConfigs.moduleConfig);
		}
		Files.createDirectories(this.directory);
		Set<String> kept = new HashSet<>();
		for (Profile profile : this.savedConfigs) {
			if (this.write(profile)) {
				kept.add((profile.profileName + EXTENSION).toLowerCase(Locale.ROOT));
			}
		}
		try (DirectoryStream<Path> files = Files.newDirectoryStream(this.directory, path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(EXTENSION))) {
			for (Path file : files) {
				if (!kept.contains(file.getFileName().toString().toLowerCase(Locale.ROOT))) {
					Files.deleteIfExists(file);
				}
			}
		}
	}

	public Profile getCurrentConfig() {
		return this.currentConfigs;
	}

	/**
	 * Saves the current module state into the current profile, switches to {@code config} and loads its modules. In
	 * Classic mode the current profile stays "Classic": {@code config}'s modules are loaded into it.
	 * <p>Upstream set the Classic profile's modules to {@code getDefaultConfig()}, which is always null, before
	 * loading; dropped. TODO(F4): reset the Click GUI's per-module offsets here (upstream
	 * {@code ModuleSettingInitializr.modOffsetMap}).
	 */
	public void loadConfig(Profile config) {
		Client client = Client.getInstance();
		client.saveClientData();

		if (client.clientMode != ClientMode.CLASSIC) {
			this.currentConfigs = config;
			client.config.addProperty("profile", config.profileName);
		} else {
			client.config.addProperty("profile", ModuleManager.CLASSIC_PROFILE);
		}

		if (client.moduleManager != null) {
			client.moduleManager.load(config.modulesOnly ? client.moduleManager.withEnabledFrom(config.moduleConfig) : config.moduleConfig);
		}
		client.saveClientData();
	}

	/**
	 * Quick switch: {@link #loadConfig} and a "Profile: name" toast saying why ({@code reason}: "Keybind", "Joined
	 * mc.hypixel.net", ...). Switching to the current profile only shows the toast.
	 */
	public void switchTo(Profile profile, String reason) {
		if (profile != this.currentConfigs) {
			this.loadConfig(profile);
		} else {
			reason = JelloText.t("notify.profile.alreadyActive", "Already active");
		}
		toast(profile, reason);
	}

	/** The "Profile: name" toast, {@code reason} as its message. */
	public static void toast(Profile profile, String reason) {
		NotificationManager notifications = Client.getInstance().notificationManager;
		if (notifications != null) {
			notifications.send(new Notification(JelloText.t("notify.profile.title", "Profile: {0}", profile.profileName), reason));
		}
	}

	/** {@link #switchTo} by name; false when there is no such profile. */
	public boolean switchTo(String name, String reason) {
		Profile profile = this.getConfigByName(name);
		if (profile == null) {
			return false;
		}
		this.switchTo(profile, reason);
		return true;
	}

	/**
	 * Renames {@code profile}: its file, its keybind and, when it is current, the config's {@code "profile"} key.
	 * Returns why it was refused (invalid name, name taken), or null when renamed.
	 */
	public @Nullable String renameConfig(Profile profile, String newName) {
		String name = newName == null ? "" : newName.trim();
		if (!isValidName(name)) {
			return JelloText.t("notify.profile.invalidName", "Not a valid profile name");
		}
		Profile existing = this.getConfigByName(name);
		if (existing != null && existing != profile) {
			return JelloText.t("notify.profile.exists", "A profile named {0} already exists", existing.profileName);
		}
		String oldName = profile.profileName;
		profile.profileName = name;
		KeyManager keys = keyManager();
		if (keys != null) {
			keys.renameProfile(oldName, name);
		}
		if (profile == this.currentConfigs && Client.getInstance().config != null && Client.getInstance().clientMode != ClientMode.CLASSIC) {
			Client.getInstance().config.addProperty("profile", name);
		}
		try {
			this.saveAndReplaceConfigs();
		} catch (IOException | RuntimeException exception) {
			LOGGER.warn("Could not save the renamed profile {}", name, exception);
		}
		return null;
	}

	/** Adds a copy of {@code profile} named "name Copy n" right after it and writes it ({@link Profile#duplicate}). */
	public Profile duplicateConfig(Profile profile) {
		int n = 1;
		while (this.getConfigByName(profile.profileName + " Copy " + n) != null) {
			n++;
		}
		ModuleManager modules = Client.getInstance().moduleManager;
		if (profile == this.currentConfigs && modules != null) {
			// The current profile's saved config lags behind the live modules until the next save.
			profile.moduleConfig = modules.writeModulesOver(profile.moduleConfig);
		}
		Profile copy = profile.duplicate(profile.profileName + " Copy " + n);
		int index = this.savedConfigs.indexOf(profile);
		this.savedConfigs.add(index < 0 ? this.savedConfigs.size() : index + 1, copy);
		this.writeQuietly(copy);
		return copy;
	}

	/** Writes one profile's file (after changing its rules or flags). */
	public void saveConfigFile(Profile profile) {
		this.writeQuietly(profile);
	}

	/**
	 * The profile whose server rules best match {@code target} (a server address or {@link ProfileRules#SINGLEPLAYER}),
	 * or null when none does. Ties go to the profile listed first.
	 */
	public @Nullable Profile findForServer(String target) {
		Profile best = null;
		int bestScore = -1;
		for (Profile profile : this.savedConfigs) {
			String rule = ProfileRules.bestMatch(profile.servers, target);
			if (rule != null && ProfileRules.specificity(rule) > bestScore) {
				best = profile;
				bestScore = ProfileRules.specificity(rule);
			}
		}
		return best;
	}

	private void writeQuietly(Profile profile) {
		try {
			this.write(profile);
		} catch (IOException exception) {
			LOGGER.warn("Could not save profile {}", profile.profileName, exception);
		}
	}

	private static @Nullable KeyManager keyManager() {
		ModuleManager modules = Client.getInstance().moduleManager;
		return modules != null ? modules.getKeyManager() : null;
	}

	public List<Profile> getAllConfigs() {
		return this.savedConfigs;
	}

	public Path getDirectory() {
		return this.directory;
	}

	/** Returns false (and logs) for a name that cannot be a file name. */
	private boolean write(Profile profile) throws IOException {
		if (!isValidName(profile.profileName)) {
			LOGGER.warn("Not saving profile with invalid name {}", profile.profileName);
			return false;
		}
		Files.createDirectories(this.directory);
		FileUtil.writeAtomically(this.directory.resolve(profile.profileName + EXTENSION), GSON.toJson(profile.saveToJson(new JsonObject())));
		return true;
	}
}
