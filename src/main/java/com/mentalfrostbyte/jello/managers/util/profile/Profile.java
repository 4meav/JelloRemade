package com.mentalfrostbyte.jello.managers.util.profile;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.system.other.GsonUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * A saved module configuration ({@code sigma5/profiles/<name>.profile}): {@code {"modConfig": {...}, "name": "..."}}.
 * <p>Quick-switch extras, written only when set so an untouched profile file stays as 1.16 wrote it (1.16 ignores
 * them): {@code "servers"}, the server addresses that switch to this profile on join ({@link ProfileRules}), and
 * {@code "modulesOnly"}, which makes loading it turn modules on and off without changing their settings.
 * <p>Module entries live in {@code moduleConfig.mods}. An entry matches a module by its current name or, for renamed
 * modules, a legacy name (the current name wins). Upstream bugs not ported:
 * <ul>
 *   <li>{@code disableNonGuiModules} read the name with {@code getAsJsonObject("name")} on a string, which throws
 *   {@code ClassCastException} (not the caught {@code JsonParseException}), so it crashed on any non-empty profile.</li>
 *   <li>{@code updateModuleConfig} appended a second entry instead of replacing the module's entry, and hit an
 *   {@code assert}/NPE when the profile had no {@code mods} array.</li>
 *   <li>{@code getModuleConfig} threw on a non-object entry; it is skipped.</li>
 * </ul>
 */
public class Profile {
	public JsonObject moduleConfig;
	public String profileName;
	/** Server rules ({@link ProfileRules}): joining a matching server switches to this profile. Never null. */
	public List<String> servers = new ArrayList<>();
	/** Loading turns modules on and off as saved but keeps every module's current settings. */
	public boolean modulesOnly;

	public Profile() {
	}

	public Profile(String profileName, JsonObject moduleConfig) {
		this.profileName = profileName;
		this.moduleConfig = moduleConfig;
	}

	public Profile(String profileName, Profile profile) {
		this(profileName, profile.moduleConfig);
	}

	/**
	 * Reads {@code modConfig}, {@code name}, {@code servers} and {@code modulesOnly}; a missing or mistyped field gives
	 * an empty config, a null name, no rules or false.
	 */
	public Profile loadFromJson(JsonObject json) {
		JsonObject config = GsonUtil.getJSONObjectOrNull(json, "modConfig");
		this.moduleConfig = config != null ? config : new JsonObject();
		this.profileName = GsonUtil.getStringOrDefault(json, "name", null);
		this.servers = new ArrayList<>();
		JsonElement servers = json.get("servers");
		if (servers != null && servers.isJsonArray()) {
			for (JsonElement server : servers.getAsJsonArray()) {
				String rule = server.isJsonPrimitive() && server.getAsJsonPrimitive().isString() ? ProfileRules.normalizeRule(server.getAsString()) : null;
				if (rule != null && !this.servers.contains(rule)) {
					this.servers.add(rule);
				}
			}
		}
		JsonElement modulesOnly = json.get("modulesOnly");
		this.modulesOnly = modulesOnly != null && modulesOnly.isJsonPrimitive() && modulesOnly.getAsJsonPrimitive().isBoolean() && modulesOnly.getAsBoolean();
		return this;
	}

	public JsonObject saveToJson(JsonObject json) {
		json.add("modConfig", this.moduleConfig);
		json.addProperty("name", this.profileName);
		if (!this.servers.isEmpty()) {
			JsonArray servers = new JsonArray();
			this.servers.forEach(servers::add);
			json.add("servers", servers);
		}
		if (this.modulesOnly) {
			json.addProperty("modulesOnly", true);
		}
		return json;
	}

	/** Upstream returns null (the Classic profile has no stored defaults). */
	public JsonObject getDefaultConfig() {
		return null;
	}

	/** The new profile shares this one's {@code moduleConfig} object, as upstream. */
	public Profile cloneWithName(String newName) {
		return new Profile(newName, this.moduleConfig);
	}

	/**
	 * A copy named {@code newName} with its own module config and the "modules only" flag. Server rules are not
	 * copied: two profiles with the same rule would fight over the server.
	 */
	public Profile duplicate(String newName) {
		Profile copy = new Profile(newName, this.moduleConfig == null ? new JsonObject() : this.moduleConfig.deepCopy());
		copy.modulesOnly = this.modulesOnly;
		return copy;
	}

	/** Sets {@code "enabled": false} on every entry whose module is not a GUI or render module. */
	public void disableNonGuiModules() {
		ModuleManager moduleManager = Client.getInstance().moduleManager;
		JsonArray mods = this.getMods(false);
		if (moduleManager == null || mods == null) {
			return;
		}
		for (JsonElement element : mods) {
			String name = entryName(element);
			Module module = name != null ? moduleManager.getModuleByName(name) : null;
			if (module != null && !isGuiOrRender(module)) {
				element.getAsJsonObject().addProperty("enabled", false);
			}
		}
	}

	/**
	 * Replaces {@code module}'s entry with {@code newConfig}, except for GUI and render modules, whose existing entry
	 * is kept. A module without an entry gets {@code newConfig} appended.
	 */
	public void updateModuleConfig(JsonObject newConfig, Module module) {
		JsonArray mods = this.getMods(true);
		int index = this.indexOf(mods, module);
		if (index < 0) {
			mods.add(newConfig);
		} else if (!isGuiOrRender(module)) {
			mods.set(index, newConfig);
		}
	}

	/** {@code module}'s entry, or null when there is none. */
	public JsonObject getModuleConfig(Module module) {
		JsonArray mods = this.getMods(false);
		int index = mods == null ? -1 : this.indexOf(mods, module);
		return index < 0 ? null : mods.get(index).getAsJsonObject();
	}

	private JsonArray getMods(boolean create) {
		if (this.moduleConfig == null) {
			if (!create) {
				return null;
			}
			this.moduleConfig = new JsonObject();
		}
		JsonElement mods = this.moduleConfig.get("mods");
		if (mods != null && mods.isJsonArray()) {
			return mods.getAsJsonArray();
		}
		if (!create) {
			return null;
		}
		JsonArray array = new JsonArray();
		this.moduleConfig.add("mods", array);
		return array;
	}

	/** Index of the entry named like {@code module}, else of one under a legacy name, else -1. */
	private int indexOf(JsonArray mods, Module module) {
		int legacyIndex = -1;
		for (int i = 0; i < mods.size(); i++) {
			String name = entryName(mods.get(i));
			if (module.getName().equals(name)) {
				return i;
			}
			if (legacyIndex < 0 && name != null && module.getLegacyNames().contains(name)) {
				legacyIndex = i;
			}
		}
		return legacyIndex;
	}

	private static String entryName(JsonElement element) {
		if (element == null || !element.isJsonObject()) {
			return null;
		}
		return GsonUtil.getStringOrDefault(element.getAsJsonObject(), "name", null);
	}

	private static boolean isGuiOrRender(Module module) {
		ModuleCategory category = module.getCategoryBasedOnMode();
		return category == ModuleCategory.GUI || category == ModuleCategory.RENDER;
	}
}
