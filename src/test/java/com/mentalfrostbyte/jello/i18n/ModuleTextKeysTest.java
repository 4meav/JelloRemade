package com.mentalfrostbyte.jello.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.managers.ModuleRegistry;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Every module's words on screen have a key in {@code en.json} ({@link ModuleText}): names, descriptions, categories,
 * settings and the settings of every mode, in every client mode.
 *
 * <p>Reports keys missing from {@code en.json}; with {@code JELLO_I18N_MODULES_WRITE=1} in the environment it adds
 * them instead, keeping every key already there. Fails when one key would need two English texts.
 */
class ModuleTextKeysTest {
    private static final Path ENGLISH = Path.of("src/main/resources/assets/sigma/i18n/en.json");

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void englishFileHasEveryModuleWord() throws IOException {
        Map<String, String> code = new TreeMap<>();
        List<String> conflicts = new ArrayList<>();
        for (ClientMode mode : ClientMode.values()) {
            for (Module module : ModuleRegistry.create(mode)) {
                ModuleText.keys(module).forEach((key, english) -> add(code, conflicts, key, english, mode + " " + module.getName()));
                add(code, conflicts, "module.category." + ModuleText.id(module.getCategory().name()), module.getCategory().name(), mode.name());
            }
        }
        assertTrue(conflicts.isEmpty(), "Keys with two English texts:\n" + String.join("\n", conflicts));

        String text = Files.readString(ENGLISH, StandardCharsets.UTF_8);
        Map<String, String> file = new TreeMap<>();
        for (Map.Entry<String, JsonElement> entry : JsonParser.parseString(text).getAsJsonObject().entrySet()) {
            file.put(entry.getKey(), entry.getValue().getAsString());
        }
        List<String> missing = new ArrayList<>();
        List<String> changed = new ArrayList<>();
        code.forEach((key, english) -> {
            String saved = file.get(key);
            if (saved == null) {
                missing.add(key);
            } else if (!saved.equals(english)) {
                changed.add(key);
            }
        });
        if ("1".equals(System.getenv("JELLO_I18N_MODULES_WRITE"))) {
            missing.forEach(key -> file.put(key, code.get(key)));
            JsonObject out = new JsonObject();
            file.forEach(out::addProperty);
            String json = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(out) + "\n";
            Files.writeString(ENGLISH, text.contains("\r\n") ? json.replace("\n", "\r\n") : json, StandardCharsets.UTF_8);
            System.out.println("en.json: " + missing.size() + " module keys added, " + file.size() + " keys");
            return;
        }
        if (!missing.isEmpty() || !changed.isEmpty()) {
            System.out.println("en.json is behind the modules: " + missing.size() + " keys missing " + missing.subList(0, Math.min(20, missing.size()))
                    + ", " + changed.size() + " changed " + changed + ". Run JELLO_I18N_MODULES_WRITE=1 gradlew test --tests *ModuleTextKeysTest");
        }
    }

    @Test
    void keysAreBuiltFromTheEnglishNames() {
        assertEquals("killaura", ModuleText.id("KillAura"));
        assertEquals("auto_jump", ModuleText.slug(" Auto  Jump! "));
        assertEquals("hit_range_blocks", ModuleText.slug("Hit range (blocks)"));
        assertEquals("Combat", ModuleText.category(ModuleCategory.COMBAT));
    }

    @Test
    void commandsFindModulesByEnglishOrFormerNames() {
        List<Module> modules = ModuleRegistry.create(ClientMode.JELLO);
        Module sprint = modules.stream().filter(m -> m.getName().equals("AutoSprint")).findFirst().orElseThrow();
        assertSame(sprint, ModuleText.find(modules, "autosprint"));
        assertSame(sprint, ModuleText.find(modules, "Auto Sprint"));
        assertSame(sprint, ModuleText.find(modules, "Sprint"));
        assertNull(ModuleText.find(modules, "NoSuchModule"));
    }

    private static void add(Map<String, String> code, List<String> conflicts, String key, String english, String where) {
        String previous = code.putIfAbsent(key, english);
        if (previous != null && !previous.equals(english)) {
            conflicts.add(key + ": \"" + previous + "\" and \"" + english + "\" (" + where + ")");
        }
    }
}
