package com.mentalfrostbyte.jello.managers;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.system.FileUtil;
import net.fabricmc.loader.api.FabricLoader;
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
			client.moduleManager.load(config.moduleConfig);
		}
		client.saveClientData();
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
