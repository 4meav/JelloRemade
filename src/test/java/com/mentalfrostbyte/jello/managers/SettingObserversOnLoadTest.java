package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.NumberSetting;
import com.mentalfrostbyte.jello.module.settings.impl.StringListSetting;
import com.mentalfrostbyte.jello.module.settings.impl.SubOptionSetting;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.sdhq.eventBus.EventBus;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CR-C2-2: a config or profile load runs every setting's observers once, after the values are applied, so caches
 * derived from settings (built in the constructor, before any load) and open editors follow the load.
 */
class SettingObserversOnLoadTest {
    /** Counts every observer call per setting, and whether the module was enabled at that point. */
    private static void countObservers(Module module, Map<String, Integer> calls, List<Boolean> enabledAtCall, Setting<?> setting) {
        setting.addObserver(changed -> {
            calls.merge(changed.getName(), 1, Integer::sum);
            enabledAtCall.add(module.isEnabled());
        });
    }

    /** Like C2's SoundBlocker: a block list cached in the constructor, kept current by an observer. */
    static class Blocker extends Module {
        final Map<String, Integer> calls = new HashMap<>();
        final List<Boolean> enabledAtCall = new ArrayList<>();
        final StringListSetting blocks = new StringListSetting("Blocks", "Blocked sounds", "minecraft:stone");
        final BooleanSetting child = new BooleanSetting("Child", "Child", false);
        List<String> blockList;
        Set<String> blocked;

        Blocker() {
            super(ModuleCategory.MISC, "Blocker", "Blocks sounds");
            this.registerSetting(this.blocks);
            this.registerSetting(new NumberSetting<Float>("Volume", "Volume", 1F, 0F, 1F, 0.1F));
            this.registerSetting(new SubOptionSetting("Group", "Group", false, this.child));
            this.blocks.addObserver(setting -> this.rebuild());
            this.rebuild();
            for (Setting<?> setting : List.of(this.blocks, this.getSettingMap().get("Volume"), this.getSettingMap().get("Group"), this.child)) {
                countObservers(this, this.calls, this.enabledAtCall, setting);
            }
        }

        private void rebuild() {
            this.blockList = this.blocks.getCurrentValue();
            this.blocked = Set.copyOf(this.blockList);
        }
    }

    static class VanillaFly extends Module {
        final Map<String, Integer> calls = new HashMap<>();

        VanillaFly() {
            super(ModuleCategory.MOVEMENT, "Vanilla", "Vanilla fly");
            this.registerSetting(new NumberSetting<Float>("Speed", "Speed", 1F, 0.1F, 5F, 0.1F));
            countObservers(this, this.calls, new ArrayList<>(), this.getSettingMap().get("Speed"));
        }
    }

    static class MotionFly extends Module {
        MotionFly() {
            super(ModuleCategory.MOVEMENT, "Motion", "Motion fly");
        }
    }

    static class Fly extends ModuleWithModuleSettings {
        final Map<String, Integer> calls = new HashMap<>();

        Fly(VanillaFly vanilla, MotionFly motion) {
            super(ModuleCategory.MOVEMENT, "Fly", "Fly", vanilla, motion);
            countObservers(this, this.calls, new ArrayList<>(), this.modeSetting);
        }
    }

    private final Blocker blocker = new Blocker();
    private final VanillaFly vanilla = new VanillaFly();
    private final Fly fly = new Fly(this.vanilla, new MotionFly());

    @TempDir
    Path profileDir;

    @AfterEach
    void cleanBus() {
        for (Module module : List.of(this.blocker, this.fly, this.vanilla)) {
            EventBus.unregister(module);
        }
    }

    private ModuleManager manager() {
        ModuleManager manager = new ModuleManager(() -> new ProfileManager(this.profileDir));
        manager.registerModules(List.of(this.blocker, this.fly));
        return manager;
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    private static final String BLOCKER_CONFIG = """
            {"name": "Blocker", "enabled": true, "options": [
              {"name": "Blocks", "value": ["minecraft:dirt", "minecraft:sand"]},
              {"name": "Volume", "value": 1.0},
              {"name": "Group", "value": true, "children": [{"name": "Child", "value": true}]}
            ]}
            """;

    @Test
    void aCacheBuiltInTheConstructorFollowsInitialize() {
        this.blocker.initialize(json(BLOCKER_CONFIG));

        assertEquals(Set.of("minecraft:dirt", "minecraft:sand"), this.blocker.blocked);
        assertSame(this.blocker.blocks.getCurrentValue(), this.blocker.blockList, "the cache holds the loaded list");
        assertEquals(Map.of("Blocks", 1, "Volume", 1, "Group", 1, "Child", 1), this.blocker.calls,
                "every loaded setting once, the unchanged Volume and the group's child included");
        assertTrue(this.blocker.isEnabled());
        assertEquals(List.of(false, false, false, false), this.blocker.enabledAtCall,
                "observers run before the module is enabled, so enable-only side effects stay with onEnable()");
    }

    @Test
    void anUnchangedListStillRefreshesTheCache() {
        // Same value as the default, but a new list: a cache keyed on the old instance would be stale.
        this.blocker.initialize(json("""
                {"name": "Blocker", "enabled": false, "options": [{"name": "Blocks", "value": ["minecraft:stone"]}]}
                """));

        assertSame(this.blocker.blocks.getCurrentValue(), this.blocker.blockList);
        assertEquals(1, this.blocker.calls.get("Blocks"));
    }

    @Test
    void aRepeatNotifyIsHarmless() {
        this.blocker.initialize(json(BLOCKER_CONFIG));
        Set<String> blocked = this.blocker.blocked;

        this.blocker.notifySettingObservers();
        this.blocker.notifySettingObservers();

        assertEquals(blocked, this.blocker.blocked);
        assertSame(this.blocker.blocks.getCurrentValue(), this.blocker.blockList);
        assertEquals(3, this.blocker.calls.get("Blocks"));
        assertTrue(this.blocker.isEnabled());
    }

    @Test
    void aConfigLoadNotifiesEachSettingOncePerLoad() {
        ModuleManager manager = this.manager();
        manager.load(json("""
                {"mods": [%s,
                  {"name": "Fly", "enabled": false, "options": [{"name": "Type", "value": "Motion"}],
                   "sub-options": {"Vanilla": [{"name": "Speed", "value": 2.5}]}}
                ]}
                """.formatted(BLOCKER_CONFIG)));

        assertEquals(Set.of("minecraft:dirt", "minecraft:sand"), this.blocker.blocked);
        assertEquals(Map.of("Blocks", 1, "Volume", 1, "Group", 1, "Child", 1), this.blocker.calls, "not again for the reset");
        assertEquals(Map.of("Type", 1), this.fly.calls);
        assertEquals(Map.of("Speed", 1), this.vanilla.calls, "a mode's settings are notified with its module");
        assertTrue(this.blocker.isEnabled());
    }

    @Test
    void aProfileWithoutTheModuleRestoresTheDefaultCache() {
        ModuleManager manager = this.manager();
        manager.load(json("{\"mods\": [" + BLOCKER_CONFIG + "]}"));
        this.blocker.calls.clear();
        this.fly.calls.clear();
        this.vanilla.calls.clear();

        manager.load(json("{\"mods\": []}"));

        assertEquals(Set.of("minecraft:stone"), this.blocker.blocked);
        assertSame(this.blocker.blocks.getCurrentValue(), this.blocker.blockList);
        assertEquals(Map.of("Blocks", 1, "Volume", 1, "Group", 1, "Child", 1), this.blocker.calls);
        assertEquals(Map.of("Type", 1), this.fly.calls);
        assertEquals(Map.of("Speed", 1), this.vanilla.calls);
    }

    @Test
    void aResetNotifiesWithTheDefaults() {
        this.blocker.initialize(json(BLOCKER_CONFIG));
        this.blocker.calls.clear();

        this.blocker.resetModuleState();

        assertEquals(Set.of("minecraft:stone"), this.blocker.blocked);
        assertEquals(Map.of("Blocks", 1, "Volume", 1, "Group", 1, "Child", 1), this.blocker.calls);
    }
}
