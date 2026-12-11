package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.util.profile.Profile;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.system.other.GsonUtil;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Preset profiles. Upstream downloaded the list and the files from {@code jelloconnect.sigmaclient.cloud}, a server we
 * do not control; the port serves the presets upstream already bundled (but never loaded) from the jar, with no
 * network access. The class name is kept so the profile GUI ports unchanged.
 * <p>The files go in {@code src/main/resources/assets/sigma/profiles/} (copied from upstream
 * {@code src/main/resources/profiles/}; assets lane). A missing file is left out of the list.
 * <p>Renamed: the {@code OnlineProfileListener} constructor parameter is now a {@code Consumer<List<String>>}.
 */
public class OnlineProfilesManager {
	public static final List<String> BUNDLED = List.of("BlocksMC", "Intave", "Old Hypixel", "Old LibreCraft", "Old Mineland", "Old Minemenclub", "Old NoRules", "Old Vulcan");
	private static final String RESOURCE_DIR = "/assets/sigma/profiles/";

	public static List<String> cachedOnlineProfiles;

	/** Calls {@code listener} with the preset names (synchronously: they come from the jar). */
	public OnlineProfilesManager(Consumer<List<String>> listener) {
		if (cachedOnlineProfiles == null) {
			cachedOnlineProfiles = this.fetchOnlineProfiles();
		}
		listener.accept(cachedOnlineProfiles);
	}

	/** Names of the presets present in the jar. */
	public List<String> fetchOnlineProfiles() {
		List<String> names = new ArrayList<>();
		for (String name : BUNDLED) {
			if (OnlineProfilesManager.class.getResource(RESOURCE_DIR + name + ".profile") != null) {
				names.add(name);
			}
		}
		return names;
	}

	/** The preset's JSON ({@code {"name": .., "modConfig": {..}}}), or an empty object if it is missing or broken. */
	public JsonObject fetchProfileConfig(String profileName) {
		try (InputStream stream = OnlineProfilesManager.class.getResourceAsStream(RESOURCE_DIR + profileName + ".profile")) {
			if (stream == null) {
				return new JsonObject();
			}
			try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
				return JsonParser.parseReader(reader).getAsJsonObject();
			}
		} catch (IOException | RuntimeException exception) {
			return new JsonObject();
		}
	}

	/**
	 * A copy of {@code baseProfile} named {@code profileName} with every non-GUI, non-render module disabled, then
	 * each module the preset configures replaced by the preset's entry (GUI and render modules keep the base's).
	 * <p>Upstream shared the base profile's JSON, so disabling modules also changed the current profile; this copies
	 * it. A missing preset gives the base with its non-GUI modules disabled instead of a crash.
	 */
	public Profile createProfileFromOnlineConfig(Profile baseProfile, String profileName) {
		JsonObject base = baseProfile != null && baseProfile.moduleConfig != null ? baseProfile.moduleConfig.deepCopy() : new JsonObject();
		Profile newProfile = new Profile(profileName, base);
		newProfile.disableNonGuiModules();

		JsonObject preset = GsonUtil.getJSONObjectOrNull(this.fetchProfileConfig(profileName), "modConfig");
		ModuleManager moduleManager = Client.getInstance().moduleManager;
		if (preset != null && moduleManager != null) {
			Profile settings = new Profile("settings", preset);
			for (Module module : moduleManager.getModuleMap().values()) {
				JsonObject moduleConfig = settings.getModuleConfig(module);
				if (moduleConfig != null) {
					newProfile.updateModuleConfig(moduleConfig, module);
				}
			}
		}
		return newProfile;
	}
}
