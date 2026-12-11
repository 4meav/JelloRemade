package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OnlineProfilesManagerTest {

	@Test
	void everyBundledPresetIsInTheJarAndParses() {
		List<String> seen = new ArrayList<>();
		OnlineProfilesManager manager = new OnlineProfilesManager(seen::addAll);
		assertEquals(OnlineProfilesManager.BUNDLED, seen);
		for (String name : OnlineProfilesManager.BUNDLED) {
			JsonObject json = manager.fetchProfileConfig(name);
			assertTrue(json.has("modConfig") && json.getAsJsonObject("modConfig").has("mods"), name);
		}
	}

	@Test
	void missingPresetIsEmpty() {
		assertEquals(new JsonObject(), new OnlineProfilesManager(names -> { }).fetchProfileConfig("Nope"));
	}
}
