package com.mentalfrostbyte.jello.managers.util.profile;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.util.system.other.GsonUtil;

/**
 * A saved module configuration ({@code sigma5/profiles/<name>.profile}): {@code {"modConfig": {...}, "name": "..."}}.
 * <p>TODO(merge): {@code disableNonGuiModules()}, {@code updateModuleConfig(JsonObject, Module)} and
 * {@code getModuleConfig(Module)} need F1's {@code Module}/{@code ModuleManager}. Upstream bugs not to port:
 * <ul>
 *   <li>{@code disableNonGuiModules} read the name with {@code getAsJsonObject("name")} on a string, which throws
 *   {@code ClassCastException} (not the caught {@code JsonParseException}), so it crashed on any non-empty profile.</li>
 *   <li>{@code updateModuleConfig} appended a second entry instead of replacing the module's entry, and hit an
 *   {@code assert}/NPE when the profile had no {@code mods} array.</li>
 * </ul>
 */
public class Profile {
	public JsonObject moduleConfig;
	public String profileName;

	public Profile() {
	}

	public Profile(String profileName, JsonObject moduleConfig) {
		this.profileName = profileName;
		this.moduleConfig = moduleConfig;
	}

	public Profile(String profileName, Profile profile) {
		this(profileName, profile.moduleConfig);
	}

	/** Reads {@code modConfig} and {@code name}; a missing or mistyped field gives an empty config or a null name. */
	public Profile loadFromJson(JsonObject json) {
		JsonObject config = GsonUtil.getJSONObjectOrNull(json, "modConfig");
		this.moduleConfig = config != null ? config : new JsonObject();
		this.profileName = GsonUtil.getStringOrDefault(json, "name", null);
		return this;
	}

	public JsonObject saveToJson(JsonObject json) {
		json.add("modConfig", this.moduleConfig);
		json.addProperty("name", this.profileName);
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
}
