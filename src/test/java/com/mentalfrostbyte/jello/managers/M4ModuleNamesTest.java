package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.render.ChestESP;
import com.mentalfrostbyte.jello.module.impl.render.Projectiles;
import com.mentalfrostbyte.jello.module.impl.render.Search;
import com.mentalfrostbyte.jello.module.impl.render.jello.NameTags;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.sdhq.eventBus.EventBus;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Lane M4's modules keep their 1.16 names (parity decision 2026-12-11). The Meteor names they had for a while are
 * legacy names, so configs, profiles and keybinds saved under them still load, and are saved back under the 1.16 name.
 */
class M4ModuleNamesTest {
    /** Module class to {1.16 name, the newer name that is now a legacy name}. */
    private static final Map<Class<? extends Module>, List<String>> NAMES = Map.of(
            ChestESP.class, List.of("ChestESP", "StorageESP"),
            Search.class, List.of("Search", "BlockESP"),
            Projectiles.class, List.of("Projectiles", "Trajectories"),
            NameTags.class, List.of("NameTags", "Nametags"));

    @TempDir
    Path profileDir;

    /** Registry-backed settings (Search's block list) read BuiltInRegistries in module constructors. */
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Map<Class<? extends Module>, Module> registered(ClientMode mode) {
        Map<Class<? extends Module>, Module> found = new HashMap<>();
        for (Module module : ModuleRegistry.create(mode)) {
            if (NAMES.containsKey(module.getClass())) {
                found.put(module.getClass(), module);
            }
        }
        return found;
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    @Test
    void theModulesHaveTheir116NamesAndTheNewerNamesAsLegacyNames() {
        for (ClientMode mode : ClientMode.values()) {
            for (Module module : registered(mode).values()) {
                List<String> names = NAMES.get(module.getClass());
                assertEquals(names.get(0), module.getName(), mode + ": " + module.getClass().getSimpleName());
                assertEquals(List.of(names.get(1)), module.getLegacyNames(), mode + ": " + module.getName());
            }
        }
        assertEquals(NAMES.keySet(), registered(ClientMode.JELLO).keySet(), "all four are Jello modules");
    }

    @Test
    void configsAndKeybindsSavedUnderTheNewerNamesLoadIntoThe116Modules() {
        Map<Class<? extends Module>, Module> modules = registered(ClientMode.JELLO);
        Module chestEsp = modules.get(ChestESP.class);
        Module search = modules.get(Search.class);
        Module projectiles = modules.get(Projectiles.class);
        Module nameTags = modules.get(NameTags.class);
        ModuleManager manager = new ModuleManager(() -> new ProfileManager(this.profileDir));
        manager.registerModules(List.copyOf(modules.values()));
        try {
            for (Module module : modules.values()) {
                List<String> names = NAMES.get(module.getClass());
                assertSame(module, manager.getModuleByName(names.get(0)));
                assertSame(module, manager.getModuleByName(names.get(1)));
            }

            manager.loadProfileFromJSON(json("""
                    {"mods": [
                       {"name": "StorageESP", "enabled": true, "options": [{"name": "Show Barrels", "value": true}]},
                       {"name": "BlockESP", "enabled": true, "options": [{"name": "Chunk Range", "value": 9.0}]},
                       {"name": "Trajectories", "enabled": true},
                       {"name": "Nametags", "enabled": true, "options": [{"name": "Magnify", "value": false}]}],
                     "keybinds": [{"type": "mod", "target": "StorageESP", "keyName": "key.keyboard.c"},
                                  {"type": "mod", "target": "BlockESP", "keyName": "key.keyboard.x"},
                                  {"type": "mod", "target": "Trajectories", "keyName": "key.keyboard.j"},
                                  {"type": "mod", "target": "Nametags", "keyName": "key.keyboard.n"}]}
                    """), false);
            for (Module module : modules.values()) {
                assertTrue(module.isEnabled(), module.getName());
            }
            assertTrue(chestEsp.getBooleanValueFromSettingName("Show Barrels"));
            assertEquals(9.0F, search.getNumberValueBySettingName("Chunk Range"));
            assertFalse(nameTags.getBooleanValueFromSettingName("Magnify"));
            assertEquals("key.keyboard.c", manager.getKeyManager().getKeybindFor(chestEsp));
            assertEquals("key.keyboard.x", manager.getKeyManager().getKeybindFor(search));
            assertEquals("key.keyboard.j", manager.getKeyManager().getKeybindFor(projectiles));
            assertEquals("key.keyboard.n", manager.getKeyManager().getKeybindFor(nameTags));

            // Saved under the 1.16 names only.
            String saved = manager.writeModules(new JsonObject()).toString();
            for (List<String> names : NAMES.values()) {
                assertTrue(saved.contains("\"name\":\"" + names.get(0) + "\""), names.get(0));
                assertFalse(saved.contains("\"name\":\"" + names.get(1) + "\""), names.get(1));
            }

            // A config with both names (saved by this build after loading an older one): the 1.16 entry wins.
            manager.loadProfileFromJSON(json("""
                    {"mods": [{"name": "ChestESP", "enabled": false}, {"name": "StorageESP", "enabled": true},
                              {"name": "Nametags", "enabled": true}, {"name": "NameTags", "enabled": false}]}
                    """), false);
            assertFalse(chestEsp.isEnabled());
            assertFalse(nameTags.isEnabled());
        } finally {
            for (Module module : modules.values()) {
                EventBus.unregister(module);
            }
        }
    }
}
