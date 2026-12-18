package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.misc.AntiLevitation;
import com.mentalfrostbyte.jello.module.impl.misc.ChatCleaner;
import com.mentalfrostbyte.jello.module.impl.misc.FakeForge;
import com.mentalfrostbyte.jello.module.impl.misc.PacketDumper;
import com.mentalfrostbyte.jello.module.impl.world.FastBreak;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.sdhq.eventBus.EventBus;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Parity: the M7 modules that 1.16 had keep their 1.16 display names and start disabled, as there. The names they
 * had in this port before (BetterChat, SpeedMine, ...) are legacy names, so configs and keybinds saved under them
 * still load, and are saved under the 1.16 name from then on.
 */
class M7ParityNamesTest {
	private record Renamed(Supplier<Module> factory, String name, String alias) {}

	private static final List<Renamed> RENAMED = List.of(
		new Renamed(ChatCleaner::new, "ChatCleaner", "BetterChat"),
		new Renamed(FastBreak::new, "FastBreak", "SpeedMine"),
		new Renamed(FakeForge::new, "FakeForge", "ServerSpoof"),
		new Renamed(PacketDumper::new, "PacketDumper", "PacketLogger"),
		new Renamed(AntiLevitation::new, "AntiLevitation", "NoStatusEffects"));

	private final List<Module> created = new ArrayList<>();

	@TempDir
	Path profileDir;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@AfterEach
	void cleanBus() {
		for (Module module : this.created) {
			EventBus.unregister(module);
		}
	}

	private ModuleManager manager(Module module) {
		this.created.add(module);
		ModuleManager manager = new ModuleManager(() -> new ProfileManager(this.profileDir));
		manager.registerModules(List.of(module));
		return manager;
	}

	private static JsonObject json(String text) {
		return JsonParser.parseString(text).getAsJsonObject();
	}

	@Test
	void oneSixteenNamesDisabledByDefault() {
		for (Renamed renamed : RENAMED) {
			Module module = renamed.factory().get();
			assertEquals(renamed.name(), module.getName());
			// PacketDumper also has its 1.16 name, "Packet dumper", since beta 5 put it in CamelCase.
			assertEquals(renamed.alias(), module.getLegacyNames().getFirst(), renamed.name());
			assertFalse(module.isEnabled(), renamed.name() + " starts disabled, as in 1.16");
		}
	}

	@Test
	void betterChatConfigLoadsIntoChatCleaner() {
		ChatCleaner chatCleaner = new ChatCleaner();
		ModuleManager manager = manager(chatCleaner);
		assertSame(chatCleaner, manager.getModuleByName("ChatCleaner"));
		assertSame(chatCleaner, manager.getModuleByName("BetterChat"));

		manager.loadProfileFromJSON(json("""
			{"mods": [{"name": "BetterChat", "enabled": true, "options": [{"name": "Spam filter", "value": false}]}],
			 "keybinds": [{"type": "mod", "target": "BetterChat", "keyName": "key.keyboard.j"}]}
			"""), false);
		assertTrue(chatCleaner.isEnabled());
		assertFalse(chatCleaner.getBooleanValueFromSettingName("Spam filter"));
		assertEquals("key.keyboard.j", manager.getKeyManager().getKeybindFor(chatCleaner));

		String saved = manager.writeModules(new JsonObject()).toString();
		assertTrue(saved.contains("\"name\":\"ChatCleaner\""), saved);
		assertFalse(saved.contains("BetterChat"), saved);

		// A config with both names: the 1.16 name wins, in either order.
		manager.loadProfileFromJSON(json("""
			{"mods": [{"name": "BetterChat", "enabled": true}, {"name": "ChatCleaner", "enabled": false}]}
			"""), false);
		assertFalse(chatCleaner.isEnabled());
	}

	@Test
	void everyAliasLoadsItsConfig() {
		for (Renamed renamed : RENAMED) {
			Module module = renamed.factory().get();
			ModuleManager manager = manager(module);
			manager.loadProfileFromJSON(json("{\"mods\": [{\"name\": \"" + renamed.alias() + "\", \"enabled\": true}]}"), false);
			assertTrue(module.isEnabled(), renamed.alias() + " -> " + renamed.name());
			String saved = manager.writeModules(new JsonObject()).toString();
			assertTrue(saved.contains("\"name\":\"" + renamed.name() + "\""), saved);
			assertFalse(saved.contains(renamed.alias()), saved);
			module.setEnabled(false);
		}
	}
}
