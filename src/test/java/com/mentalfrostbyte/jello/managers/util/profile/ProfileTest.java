package com.mentalfrostbyte.jello.managers.util.profile;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.managers.ModuleRegistry;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileTest {
	private static Module sprint;
	private static Module esp;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (Module module : ModuleRegistry.create(ClientMode.JELLO)) {
			if (module.getName().equals("AutoSprint")) {
				sprint = module;
			} else if (module.getName().equals("ESP")) {
				esp = module;
			}
		}
	}

	private static Profile profile(String mods) {
		return new Profile("test", JsonParser.parseString("{\"mods\": " + mods + "}").getAsJsonObject());
	}

	private static JsonObject entry(String name, boolean enabled) {
		return JsonParser.parseString("{\"name\": \"" + name + "\", \"enabled\": " + enabled + "}").getAsJsonObject();
	}

	@Test
	void getModuleConfigPrefersTheCurrentNameOverALegacyOne() {
		Profile legacyOnly = profile("[{\"name\": \"Sprint\", \"enabled\": true}]");
		assertEquals("Sprint", legacyOnly.getModuleConfig(sprint).get("name").getAsString());

		Profile both = profile("[{\"name\": \"Sprint\"}, 3, {\"name\": \"AutoSprint\"}]");
		assertEquals("AutoSprint", both.getModuleConfig(sprint).get("name").getAsString());

		assertNull(profile("[]").getModuleConfig(sprint));
		assertNull(new Profile("empty", (JsonObject) null).getModuleConfig(sprint));
	}

	@Test
	void updateModuleConfigReplacesInsteadOfAppending() {
		Profile profile = profile("[{\"name\": \"AutoSprint\", \"enabled\": true}]");
		profile.updateModuleConfig(entry("AutoSprint", false), sprint);
		assertEquals(1, profile.moduleConfig.getAsJsonArray("mods").size());
		assertFalse(profile.getModuleConfig(sprint).get("enabled").getAsBoolean());
	}

	@Test
	void updateModuleConfigKeepsRenderEntriesAndAddsMissingOnes() {
		Profile profile = profile("[{\"name\": \"ESP\", \"enabled\": true}]");
		profile.updateModuleConfig(entry("ESP", false), esp);
		assertTrue(profile.getModuleConfig(esp).get("enabled").getAsBoolean());

		Profile empty = new Profile("empty", new JsonObject());
		empty.updateModuleConfig(entry("AutoSprint", true), sprint);
		assertEquals(1, empty.moduleConfig.getAsJsonArray("mods").size());
	}
}
