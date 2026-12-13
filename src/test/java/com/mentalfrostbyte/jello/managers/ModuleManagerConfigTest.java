package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.config.ConfigIO;
import com.mentalfrostbyte.jello.gui.impl.jello.KeyManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.InDevelopment;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ColorSetting;
import com.mentalfrostbyte.jello.module.settings.impl.InputSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.settings.impl.SpeedRampSetting;
import com.mentalfrostbyte.jello.module.settings.impl.StringListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.SubOptionSetting;
import com.mentalfrostbyte.jello.event.impl.player.EventUpdate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.sdhq.eventBus.EventBus;
import team.sdhq.eventBus.annotations.EventTarget;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleManagerConfigTest {
    static class KillAura extends Module {
        int updates;

        KillAura() {
            super(ModuleCategory.COMBAT, "KillAura", "Attacks entities");
            this.registerSetting(new NumberSetting<Float>("Range", "Reach", 3.7F, 2.8F, 8.0F, 0.01F));
            this.registerSetting(new ModeSetting("Mode", "Mode", 0, "Single", "Switch", "Multi"));
            this.registerSetting(new BooleanSetting("Players", "Target players", true));
            this.registerSetting(new InputSetting("Name", "Name", "Sigma"));
            this.registerSetting(new ColorSetting("Color", "Color", 0xFF00FF00));
            this.registerSetting(new SpeedRampSetting("Ramp", "Ramp", 1F, 2F, 3F, 4F));
            this.registerSetting(new BooleanListSetting("Blocks", "Blocks", true));
            this.registerSetting(new StringListSetting("Names", "Names", "a"));
            this.registerSetting(new SubOptionSetting("Sub", "Sub", false,
                    new BooleanSetting("Child", "Child", false),
                    new NumberSetting<Float>("Amount", "Amount", 1F, 0F, 10F, 1F)));
        }

        @EventTarget
        void onUpdate(EventUpdate event) {
            this.updates++;
        }
    }

    static class GamePlay extends Module {
        GamePlay() {
            super(ModuleCategory.MISC, "GamePlay", "Game helpers");
        }
    }

    static class VanillaFly extends Module {
        VanillaFly() {
            super(ModuleCategory.MOVEMENT, "Vanilla", "Vanilla fly");
            this.registerSetting(new NumberSetting<Float>("Speed", "Speed", 1F, 0.1F, 5F, 0.1F));
        }
    }

    static class MotionFly extends Module {
        int updates;

        MotionFly() {
            super(ModuleCategory.MOVEMENT, "Motion", "Motion fly");
            this.registerSetting(new BooleanSetting("Glide", "Glide", false));
        }

        @EventTarget
        void onUpdate(EventUpdate event) {
            this.updates++;
        }
    }

    static class Fly extends ModuleWithModuleSettings {
        Fly(VanillaFly vanilla, MotionFly motion) {
            super(ModuleCategory.MOVEMENT, "Fly", "Fly", vanilla, motion);
        }
    }

    @InDevelopment
    static class Stub extends Module {
        Stub() {
            super(ModuleCategory.WORLD, "Stub", "Not done");
        }
    }

    private final KillAura killAura = new KillAura();
    private final VanillaFly vanilla = new VanillaFly();
    private final MotionFly motion = new MotionFly();
    private final Fly fly = new Fly(this.vanilla, this.motion);
    private final Stub stub = new Stub();

    @TempDir
    Path profileDir;

    private ModuleManager manager() {
        ModuleManager manager = new ModuleManager(() -> new ProfileManager(this.profileDir));
        manager.registerModules(List.of(this.killAura, new GamePlay(), new GamePlay(), this.fly, this.stub));
        return manager;
    }

    @AfterEach
    void cleanBus() {
        for (Module module : List.of(this.killAura, this.fly, this.vanilla, this.motion, this.stub)) {
            EventBus.unregister(module);
        }
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    @Test
    void registersSortedWithoutDuplicates() {
        ModuleManager manager = this.manager();
        assertEquals(List.of("Fly", "GamePlay", "KillAura", "Stub"), manager.getModules().stream().map(Module::getName).toList());
        assertSame(this.killAura, manager.getModuleByClass(KillAura.class));
        assertSame(this.fly, manager.getModuleByName("Fly"));
        assertNull(manager.getModuleByName("killaura"), "names match exactly");
        assertEquals(1, manager.getModulesByCategory(ModuleCategory.MOVEMENT).size());
    }

    @Test
    void loadsAnOldStyleConfig() {
        ModuleManager manager = this.manager();
        manager.load(json("""
                {"mods": [
                  {"name": "KillAura", "enabled": true, "allowed": true, "options": [
                    {"name": "Range", "value": 4.2},
                    {"name": "Mode", "value": "Multi"},
                    {"name": "Players", "value": "false"},
                    {"name": "Name", "value": "Jello"},
                    {"name": "Color", "value": -16776961, "rainbow": true},
                    {"name": "Ramp", "value": ["5.0", 6, 7.5, 8]},
                    {"name": "Blocks", "value": ["minecraft:stone", "minecraft:dirt"]},
                    {"name": "Sub", "value": true, "children": [{"name": "Child", "value": true}, {"name": "Amount", "value": "7"}]},
                    {"name": "Unknown", "value": 1}
                  ]},
                  {"name": "GamePlay", "enabled": "false", "allowed": true, "options": []},
                  {"name": "NoSuchModule", "enabled": true},
                  {"name": "Fly", "enabled": "true", "options": [{"name": "Type", "value": "Motion"}],
                   "sub-options": {"Vanilla": [{"name": "Speed", "value": 2.5}], "Motion": [{"name": "Glide", "value": true}]}},
                  {"name": "Stub", "enabled": true}
                ]}
                """));

        assertTrue(this.killAura.isEnabled());
        assertEquals(4.2F, this.killAura.getNumberValueBySettingName("Range"), 1e-6);
        assertEquals("Multi", this.killAura.getStringSettingValueByName("Mode"));
        assertFalse(this.killAura.getBooleanValueFromSettingName("Players"));
        assertEquals("Jello", this.killAura.getStringSettingValueByName("Name"));
        ColorSetting color = (ColorSetting) this.killAura.getSettingMap().get("Color");
        assertTrue(color.rainbow);
        assertEquals(-16776961, color.currentValue);
        assertEquals(List.of(5F, 6F, 7.5F, 8F), floats(((SpeedRampSetting) this.killAura.getSettingMap().get("Ramp")).getValues()));
        assertEquals(List.of("minecraft:stone", "minecraft:dirt"), this.killAura.getSettingMap().get("Blocks").getCurrentValue());
        SubOptionSetting sub = (SubOptionSetting) this.killAura.getSettingMap().get("Sub");
        assertTrue(sub.getCurrentValue());
        assertEquals(true, sub.getSubSettings().get(0).getCurrentValue(), "sub-option children load (old client never did)");
        assertEquals(7F, sub.getSubSettings().get(1).getCurrentValue());

        assertFalse(manager.getModuleByName("GamePlay").isEnabled(), "\"false\" string");

        assertTrue(this.fly.isEnabled());
        assertSame(this.motion, this.fly.parentModule);
        assertTrue(this.motion.isEnabled());
        assertFalse(this.vanilla.isEnabled());
        assertEquals(2.5F, this.vanilla.getNumberValueBySettingName("Speed"), 1e-6);
        assertTrue(this.motion.getBooleanValueFromSettingName("Glide"));

        assertFalse(this.stub.isEnabled(), "@InDevelopment modules never enable");

        // Only enabled modules (and the active mode) are on the bus.
        EventBus.call(new EventUpdate());
        assertEquals(1, this.killAura.updates);
        assertEquals(1, this.motion.updates);
    }

    @Test
    void roundTripsThroughSaveAndLoad() {
        ModuleManager manager = this.manager();
        this.killAura.setState(true);
        this.killAura.getSettingMap().get("Range").setCurrentValue(5.5F);
        this.killAura.setSetting("Mode", "Switch");
        ((NumberSetting<?>) ((SubOptionSetting) this.killAura.getSettingMap().get("Sub")).getSubSettings().get(1)).setCurrentValue(9F);
        this.fly.setSetting("Type", "Motion");
        this.motion.getSettingMap().get("Glide").setCurrentValue(true);

        JsonObject saved = manager.writeModules(new JsonObject());
        String text = saved.toString();

        ModuleManager reloaded = this.manager();
        reloaded.load(json(text));
        assertTrue(this.killAura.isEnabled());
        assertEquals(5.5F, this.killAura.getNumberValueBySettingName("Range"), 1e-6);
        assertEquals("Switch", this.killAura.getStringSettingValueByName("Mode"));
        assertEquals(9F, ((SubOptionSetting) this.killAura.getSettingMap().get("Sub")).getSubSettings().get(1).getCurrentValue());
        assertFalse(this.fly.isEnabled());
        assertEquals("Motion", this.fly.getStringSettingValueByName("Type"));
        assertTrue(this.motion.getBooleanValueFromSettingName("Glide"));
    }

    @Test
    void loadResetsModulesMissingFromTheConfig() {
        ModuleManager manager = this.manager();
        this.killAura.setState(true);
        this.killAura.getSettingMap().get("Range").setCurrentValue(6F);
        manager.load(json("{\"mods\": []}"));
        assertFalse(this.killAura.isEnabled());
        assertEquals(3.7F, this.killAura.getNumberValueBySettingName("Range"), 1e-6);
        EventBus.call(new EventUpdate());
        assertEquals(0, this.killAura.updates);
    }

    @Test
    void inDevelopmentModulesCannotBeEnabled() {
        this.stub.setEnabled(true);
        assertFalse(this.stub.isEnabled());
        this.stub.setState(true);
        this.stub.setEnabledBasic(true);
        this.stub.toggle();
        assertFalse(this.stub.isEnabled());
        assertTrue(this.stub.isInDevelopment());
        assertFalse(this.killAura.isInDevelopment());
    }

    @Test
    void missingSettingNamesFailSoftly() {
        assertFalse(this.killAura.getBooleanValueFromSettingName("Sprint"));
        assertEquals(-1F, this.killAura.getNumberValueBySettingName("Nope"));
        assertNull(this.killAura.getStringSettingValueByName("Nope"));
    }

    @Test
    void keybindsMigrateFromGlfwCodesAndSaveByName() {
        ModuleManager manager = this.manager();
        manager.loadProfileFromJSON(json("""
                {"mods": [],
                 "keybinds": [
                   {"type": "mod", "target": "KillAura", "key": 82},
                   {"type": "screen", "target": "Click GUI", "key": 344},
                   {"type": "mod", "target": "Fly", "key": 2},
                   {"type": "mod", "target": "GamePlay", "keyName": "key.keyboard.f6"},
                   {"type": "mod", "target": "NoSuchModule", "key": 70},
                   {"type": "mod", "target": "Stub", "key": -1}
                 ]}
                """), false);

        KeyManager keys = manager.getKeyManager();
        assertEquals("key.keyboard.r", keys.getKeybindFor(this.killAura));
        assertEquals("key.keyboard.right.shift", keys.getKeybindFor(KeyManager.CLICK_GUI_SCREEN));
        assertEquals("key.mouse.middle", keys.getKeybindFor(this.fly));
        assertEquals("key.keyboard.f6", keys.getKeybindFor(manager.getModuleByName("GamePlay")));
        assertNull(keys.getKeybindFor(this.stub));
        assertEquals(KeyManager.DEFAULT_BARITONE_HUB_KEY, keys.getKeybindFor(KeyManager.BARITONE_HUB_SCREEN), "a config from before the Hub gets its key");
        assertEquals(KeyManager.DEFAULT_SPOTLIGHT_KEY, keys.getKeybindFor(KeyManager.SPOTLIGHT_SCREEN), "a config from before Spotlight gets its key");
        assertEquals(KeyManager.DEFAULT_MAPS_KEY, keys.getKeybindFor(KeyManager.MAPS_SCREEN), "a config from before Maps gets M");
        assertEquals(7, keys.getBinds().size());
        assertEquals(1, keys.getBindedObjects("key.keyboard.r").size());

        JsonObject saved = new JsonObject();
        manager.saveAll(saved);
        JsonArray binds = saved.getAsJsonArray("keybinds");
        assertEquals(7, binds.size());
        JsonObject first = binds.get(0).getAsJsonObject();
        assertEquals("key.keyboard.r", first.get("keyName").getAsString());
        assertEquals(82, first.get("key").getAsInt(), "the GLFW code is still written for older clients");
        assertNotNull(saved.getAsJsonArray("mods"));
    }

    @Test
    void defaultScreenKeysFillGapsAndCtrlSpaceMovesOffSprint() {
        ModuleManager manager = this.manager();
        manager.loadProfileFromJSON(json("""
                {"mods": [],
                 "keybinds": [
                   {"type": "screen", "target": "Command Palette", "keyName": "ctrl+key.keyboard.space"}
                 ]}
                """), false);
        KeyManager keys = manager.getKeyManager();
        assertEquals(KeyManager.DEFAULT_CLICK_GUI_KEY, keys.getKeybindFor(KeyManager.CLICK_GUI_SCREEN), "a config with no Click GUI entry gets Right Shift");
        assertEquals(KeyManager.DEFAULT_SPOTLIGHT_KEY, keys.getKeybindFor(KeyManager.SPOTLIGHT_SCREEN), "the old Ctrl+Space default moves, onto the Spotlight");
        assertNull(keys.getKeybindFor(KeyManager.COMMAND_PALETTE_SCREEN), "the old name is folded into the Spotlight");

        manager.loadProfileFromJSON(json("""
                {"mods": [], "keybinds": [{"type": "screen", "target": "Click GUI", "keyName": "key.keyboard.unknown"}]}
                """), false);
        assertNull(manager.getKeyManager().getKeybindFor(KeyManager.CLICK_GUI_SCREEN), "an explicit unbind is kept");

        manager.loadProfileFromJSON(json("{\"mods\": []}"), false);
        assertEquals(KeyManager.DEFAULT_CLICK_GUI_KEY, manager.getKeyManager().getKeybindFor(KeyManager.CLICK_GUI_SCREEN), "a profile with no keybinds gets the defaults");
    }

    @Test
    void commandPaletteBindsBecomeTheSpotlights() {
        ModuleManager manager = this.manager();
        manager.loadProfileFromJSON(json("""
                {"mods": [], "keybinds": [{"type": "screen", "target": "Command Palette", "keyName": "key.keyboard.k"}]}
                """), false);
        KeyManager keys = manager.getKeyManager();
        assertEquals("key.keyboard.k", keys.getKeybindFor(KeyManager.SPOTLIGHT_SCREEN), "a palette key opens the Spotlight");
        assertNull(keys.getKeybindFor(KeyManager.COMMAND_PALETTE_SCREEN));
        assertTrue(keys.getBindedObjects(KeyManager.DEFAULT_SPOTLIGHT_KEY).isEmpty(), "no second default once the palette had a key");

        JsonObject saved = new JsonObject();
        manager.saveAll(saved);
        manager.loadProfileFromJSON(saved, false);
        assertEquals("key.keyboard.k", manager.getKeyManager().getKeybindFor(KeyManager.SPOTLIGHT_SCREEN), "saved and read back as the Spotlight");

        manager.loadProfileFromJSON(json("""
                {"mods": [], "keybinds": [{"type": "screen", "target": "Command Palette", "keyName": "key.keyboard.unknown"}]}
                """), false);
        assertNull(manager.getKeyManager().getKeybindFor(KeyManager.SPOTLIGHT_SCREEN), "an unbound palette leaves the Spotlight unbound");
    }

    @Test
    void spotlightAndCommandPaletteKeysBothKeepWorking() {
        ModuleManager manager = this.manager();
        manager.loadProfileFromJSON(json("""
                {"mods": [],
                 "keybinds": [
                   {"type": "screen", "target": "Spotlight", "keyName": "key.keyboard.j"},
                   {"type": "screen", "target": "Command Palette", "keyName": "key.keyboard.grave.accent"}
                 ]}
                """), false);
        KeyManager keys = manager.getKeyManager();
        assertEquals("key.keyboard.j", keys.getKeybindFor(KeyManager.SPOTLIGHT_SCREEN));
        assertEquals(KeyManager.DEFAULT_SPOTLIGHT_KEY, keys.getKeybindFor(KeyManager.COMMAND_PALETTE_SCREEN), "the palette key stays as a second bind");
        assertEquals(KeyManager.SPOTLIGHT_SCREEN, KeyManager.canonicalScreen(KeyManager.COMMAND_PALETTE_SCREEN), "and opens the Spotlight");
        assertEquals(KeyManager.CLICK_GUI_SCREEN, KeyManager.canonicalScreen(KeyManager.CLICK_GUI_SCREEN));

        // a 1.16 config with its own Spotlight key, from before the palette: ` opens it too
        manager.loadProfileFromJSON(json("""
                {"mods": [], "keybinds": [{"type": "screen", "target": "Spotlight", "keyName": "key.keyboard.j"}]}
                """), false);
        keys = manager.getKeyManager();
        assertEquals("key.keyboard.j", keys.getKeybindFor(KeyManager.SPOTLIGHT_SCREEN));
        assertEquals(KeyManager.DEFAULT_SPOTLIGHT_KEY, keys.getKeybindFor(KeyManager.COMMAND_PALETTE_SCREEN));
    }

    @Test
    void freshConfigBindsRightShiftToClickGuiAndBToTheBaritoneHub() {
        ModuleManager manager = this.manager();
        manager.loadProfileFromJSON(new JsonObject(), true);
        assertEquals(KeyManager.DEFAULT_CLICK_GUI_KEY, manager.getKeyManager().getKeybindFor(KeyManager.CLICK_GUI_SCREEN));
        assertEquals(KeyManager.DEFAULT_BARITONE_HUB_KEY, manager.getKeyManager().getKeybindFor(KeyManager.BARITONE_HUB_SCREEN));
    }

    @Test
    void anOlderConfigGetsTheHubKeyUnlessItIsTakenOrTheHubWasUnbound() {
        ModuleManager manager = this.manager();
        manager.loadProfileFromJSON(json("""
                {"mods": [], "keybinds": [{"type": "screen", "target": "Click GUI", "keyName": "key.keyboard.right.shift"}]}
                """), false);
        assertEquals(KeyManager.DEFAULT_BARITONE_HUB_KEY, manager.getKeyManager().getKeybindFor(KeyManager.BARITONE_HUB_SCREEN));

        manager.loadProfileFromJSON(json("""
                {"mods": [], "keybinds": [{"type": "mod", "target": "KillAura", "keyName": "key.keyboard.b"}]}
                """), false);
        assertNull(manager.getKeyManager().getKeybindFor(KeyManager.BARITONE_HUB_SCREEN), "B already has a bind");
        assertEquals("key.keyboard.b", manager.getKeyManager().getKeybindFor(this.killAura));

        manager.loadProfileFromJSON(json("{\"mods\": []}"), false);
        assertEquals(KeyManager.DEFAULT_BARITONE_HUB_KEY, manager.getKeyManager().getKeybindFor(KeyManager.BARITONE_HUB_SCREEN), "no keybinds at all");
    }

    @Test
    void anUnboundHubStaysUnboundAcrossSaveAndLoad() {
        ModuleManager manager = this.manager();
        manager.loadProfileFromJSON(new JsonObject(), true);
        manager.getKeyManager().unbind(KeyManager.BARITONE_HUB_SCREEN);

        JsonObject saved = new JsonObject();
        manager.saveAll(saved);
        manager.loadProfileFromJSON(saved, false);
        assertNull(manager.getKeyManager().getKeybindFor(KeyManager.BARITONE_HUB_SCREEN));
        assertEquals(KeyManager.DEFAULT_CLICK_GUI_KEY, manager.getKeyManager().getKeybindFor(KeyManager.CLICK_GUI_SCREEN));
    }

    @Test
    void rebindingReplacesTheOldBind() {
        KeyManager keys = new KeyManager(false);
        keys.bindModule("key.keyboard.r", this.killAura);
        keys.bindModule("key.keyboard.k", this.killAura);
        assertEquals("key.keyboard.k", keys.getKeybindFor(this.killAura));
        assertTrue(keys.getBindedObjects("key.keyboard.r").isEmpty());
        keys.unbind(this.killAura);
        assertNull(keys.getKeybindFor(this.killAura));
    }

    @Test
    void theCurrentProfileSuppliesModulesAndIsSavedBack() throws IOException {
        Files.writeString(this.profileDir.resolve("PvP.profile"), """
                {"modConfig": {"mods": [{"name": "KillAura", "enabled": true, "options": [{"name": "Range", "value": 5.0}]}]}}
                """, StandardCharsets.UTF_8);

        ModuleManager manager = this.manager();
        manager.loadProfileFromJSON(json("""
                {"profile": "PvP", "mods": [{"name": "KillAura", "enabled": false}]}
                """), false);
        assertTrue(this.killAura.isEnabled(), "the profile wins over the config's mods");
        assertEquals(5F, this.killAura.getNumberValueBySettingName("Range"), 1e-6);
        assertEquals("PvP", manager.getConfigurationManager().getCurrentConfig().profileName);

        this.killAura.getSettingMap().get("Range").setCurrentValue(4F);
        JsonObject saved = new JsonObject();
        manager.saveAll(saved);
        assertEquals("PvP", saved.get("profile").getAsString());
        String written = Files.readString(this.profileDir.resolve("PvP.profile"), StandardCharsets.UTF_8);
        JsonObject profile = JsonParser.parseString(written).getAsJsonObject();
        assertEquals(4F, profile.getAsJsonObject("modConfig").getAsJsonArray("mods").asList().stream()
                .map(element -> element.getAsJsonObject())
                .filter(mod -> mod.get("name").getAsString().equals("KillAura"))
                .findFirst().orElseThrow()
                .getAsJsonArray("options").asList().stream()
                .map(element -> element.getAsJsonObject())
                .filter(option -> option.get("name").getAsString().equals("Range"))
                .findFirst().orElseThrow()
                .get("value").getAsFloat(), 1e-6);
    }

    @Test
    void aNewProfileFallsBackToTheConfigMods() {
        ModuleManager manager = this.manager();
        manager.loadProfileFromJSON(json("""
                {"mods": [{"name": "KillAura", "enabled": true}]}
                """), false);
        assertTrue(this.killAura.isEnabled());
        assertEquals(ModuleManager.DEFAULT_PROFILE, manager.getConfigurationManager().getCurrentConfig().profileName);
    }

    static class Sprint extends Module {
        Sprint() {
            super(ModuleCategory.MOVEMENT, "Sprint", "Sprints for you");
            this.addLegacyName("AutoSprint");
            this.addLegacyName("Sprint");
            this.registerSetting(new BooleanSetting("Keep Sprint", "Keep sprinting after a hit", false));
        }
    }

    @Test
    void anOldNameLoadsIntoTheRenamedModule() {
        Sprint sprint = new Sprint();
        assertEquals(List.of("AutoSprint"), sprint.getLegacyNames(), "own name and duplicates are ignored");
        ModuleManager manager = new ModuleManager(() -> new ProfileManager(this.profileDir));
        manager.registerModules(List.of(this.killAura, sprint));
        try {
            assertSame(sprint, manager.getModuleByName("AutoSprint"));
            assertSame(sprint, manager.getModuleByName("Sprint"));

            manager.loadProfileFromJSON(json("""
                    {"mods": [{"name": "AutoSprint", "enabled": true, "options": [{"name": "Keep Sprint", "value": true}]}],
                     "keybinds": [{"type": "mod", "target": "AutoSprint", "keyName": "key.keyboard.v"}]}
                    """), false);
            assertTrue(sprint.isEnabled());
            assertTrue(sprint.getBooleanValueFromSettingName("Keep Sprint"));
            assertEquals("key.keyboard.v", manager.getKeyManager().getKeybindFor(sprint));

            // Saved under the new name only.
            JsonObject saved = manager.writeModules(new JsonObject());
            assertTrue(saved.toString().contains("\"name\":\"Sprint\""));
            assertFalse(saved.toString().contains("AutoSprint"));

            // When both names are present, the entry under the current name wins, in either order.
            manager.loadProfileFromJSON(json("""
                    {"mods": [{"name": "Sprint", "enabled": false}, {"name": "AutoSprint", "enabled": true}],
                     "keybinds": [{"type": "mod", "target": "Sprint", "keyName": "key.keyboard.b"},
                                  {"type": "mod", "target": "AutoSprint", "keyName": "key.keyboard.v"}]}
                    """), false);
            assertFalse(sprint.isEnabled());
            assertEquals("key.keyboard.b", manager.getKeyManager().getKeybindFor(sprint));
        } finally {
            EventBus.unregister(sprint);
        }
    }

    @Test
    void configWritesAreAtomicAndCorruptFilesAreKept(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("sigma5").resolve("config.json");
        assertNull(ConfigIO.read(file));

        JsonObject config = json("{\"profile\": \"Default\"}");
        ConfigIO.write(file, config);
        assertEquals(config, ConfigIO.read(file));
        try (var listing = Files.list(file.getParent())) {
            assertEquals(1, listing.count(), "no temp files left behind");
        }

        Files.writeString(file, "{not json", StandardCharsets.UTF_8);
        assertNull(ConfigIO.read(file));
        try (var listing = Files.list(file.getParent())) {
            assertTrue(listing.anyMatch(p -> p.getFileName().toString().startsWith("config.json.corrupt-")));
        }
    }

    private static List<Float> floats(float[] values) {
        return List.of(values[0], values[1], values[2], values[3]);
    }
}
