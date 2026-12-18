package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.gui.jello.hud.SpawnProofing;
import com.mentalfrostbyte.jello.module.impl.item.AutoMLG;
import com.mentalfrostbyte.jello.module.impl.item.sort.InventorySort;
import com.mentalfrostbyte.jello.module.impl.misc.hypixel.ChatTweaks;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.BossBarTweaks;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.ScoreboardTweaks;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.TitlesTweaks;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Beta 5 module fixes: a config saved under a module that another one took in (or under an old name) loads into the
 * module that has it now, in the style or setting it stands for, and is saved under the new name.
 */
class B5MergedModulesTest {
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

    private static String saved(ModuleManager manager) {
        return manager.writeModules(new JsonObject()).toString();
    }

    @Test
    void scoreboardRestyleLoadsAsTheJelloStyle() {
        ScoreboardTweaks scoreboard = new ScoreboardTweaks();
        ModuleManager manager = this.manager(scoreboard);
        manager.loadProfileFromJSON(json("""
                {"mods": [{"name": "Scoreboard Restyle", "enabled": true, "options": [{"name": "Keep server colours", "value": false}]}]}
                """), false);
        assertTrue(scoreboard.isEnabled());
        assertEquals("Jello", scoreboard.getStringSettingValueByName("Style"));
        assertFalse(scoreboard.getBooleanValueFromSettingName("Keep server colours"));
        assertTrue(saved(manager).contains("\"name\":\"Scoreboard\""));
        assertFalse(saved(manager).contains("Scoreboard Restyle"));
    }

    @Test
    void anOldEntryThatWasOffKeepsTheDefaults() {
        TitlesTweaks titles = new TitlesTweaks();
        ModuleManager manager = this.manager(titles);
        manager.loadProfileFromJSON(json("""
                {"mods": [{"name": "Titles Restyle", "enabled": false, "options": [{"name": "Size", "value": 1.5}]}]}
                """), false);
        assertFalse(titles.isEnabled());
        assertEquals("Vanilla", titles.getStringSettingValueByName("Style"));
    }

    @Test
    void bossBarStackLoadsAsTheStackedStyle() {
        BossBarTweaks bossBar = new BossBarTweaks();
        ModuleManager manager = this.manager(bossBar);
        assertSame(bossBar, manager.getModuleByName("BossBarStack"));
        manager.loadProfileFromJSON(json("""
                {"mods": [{"name": "BossBarStack", "enabled": true}]}
                """), false);
        assertTrue(bossBar.isEnabled());
        assertEquals("Stacked", bossBar.getStringSettingValueByName("Style"));
        bossBar.setState(false);
    }

    @Test
    void lightOverlayLoadsAsASpawnProofingLook() {
        SpawnProofing spawnProofing = new SpawnProofing();
        ModuleManager manager = this.manager(spawnProofing);
        manager.loadProfileFromJSON(json("""
                {"mods": [{"name": "LightOverlay", "enabled": true, "options": [{"name": "Mode", "value": "Box"}, {"name": "Range", "value": 12}]}]}
                """), false);
        assertTrue(spawnProofing.isEnabled());
        assertEquals("Box", spawnProofing.getStringSettingValueByName("Look"));
        assertTrue(spawnProofing.getBooleanValueFromSettingName("Always On"));
        assertEquals(12.0F, spawnProofing.getNumberValueBySettingName("Radius"));
    }

    @Test
    void chatCleanerAloneTurnsOnOnlyChatsSpamFilter() {
        ChatTweaks chat = new ChatTweaks();
        ModuleManager manager = this.manager(chat);
        assertSame(chat, manager.getModuleByName("ChatCleaner"));
        assertSame(chat, manager.getModuleByName("BetterChat"));
        manager.loadProfileFromJSON(json("""
                {"mods": [{"name": "ChatCleaner", "enabled": true}]}
                """), false);
        assertTrue(chat.isEnabled());
        assertTrue(chat.getBooleanValueFromSettingName("Spam filter"));
        assertFalse(chat.getBooleanValueFromSettingName("Timestamps"));
        assertFalse(chat.getBooleanValueFromSettingName("Player heads"));
        assertTrue(saved(manager).contains("\"name\":\"Chat\""));
    }

    @Test
    void chatKeepsItsSpamFilterOffByDefault() {
        ChatTweaks chat = new ChatTweaks();
        this.created.add(chat);
        assertFalse(chat.getBooleanValueFromSettingName("Spam filter"));
    }

    @Test
    void renamedModulesLoadTheirOldNames() {
        AutoMLG clutch = new AutoMLG();
        ModuleManager manager = this.manager(clutch);
        assertEquals("Clutch", clutch.getName());
        manager.loadProfileFromJSON(json("{\"mods\": [{\"name\": \"AutoMLG\", \"enabled\": true}]}"), false);
        assertTrue(clutch.isEnabled());
        assertTrue(saved(manager).contains("\"name\":\"Clutch\""));
        clutch.setState(false);

        InventorySort sort = new InventorySort();
        ModuleManager sorts = this.manager(sort);
        assertEquals("InventorySort", sort.getName());
        assertSame(sort, sorts.getModuleByName("Inventory Sort"));
    }
}
