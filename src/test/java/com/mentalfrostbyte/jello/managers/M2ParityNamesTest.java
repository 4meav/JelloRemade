package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.player.AutoSprint;
import com.mentalfrostbyte.jello.module.impl.player.InvMove;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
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
 * (In this package for ModuleManager's package-private test constructor.) Parity decision for lane M2's renamed modules: the 1.16 name is the display name, config key and ClickGUI row; the
 * name of earlier builds is an alias that still loads settings and keybinds. 1.16's settings come first, in 1.16 order.
 */
class M2ParityNamesTest {
    @TempDir
    Path profileDir;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void autoSprintKeepsItsOneSixteenNameAndRow() {
        AutoSprint sprint = new AutoSprint();
        assertEquals("AutoSprint", sprint.getName());
        assertEquals(ModuleCategory.PLAYER, sprint.getCategoryBasedOnMode());
        assertEquals(List.of("Sprint"), sprint.getLegacyNames());
        assertEquals(List.of("NoJumpDelay", "Omni", "Keep Sprint"), new ArrayList<>(sprint.getSettingMap().keySet()));
    }

    @Test
    void invMoveKeepsItsOneSixteenNameAndRow() {
        InvMove invMove = new InvMove();
        assertEquals("InvMove", invMove.getName());
        assertEquals(ModuleCategory.PLAYER, invMove.getCategoryBasedOnMode());
        assertEquals(List.of("GUIMove"), invMove.getLegacyNames());
        assertEquals(List.of("AACP", "Hypixel", "Sigma GUIs", "Sneak"), new ArrayList<>(invMove.getSettingMap().keySet()));
    }

    @Test
    void theNewNamesLoadAsAliasesAndSaveUnderTheOneSixteenNames() {
        AutoSprint sprint = new AutoSprint();
        InvMove invMove = new InvMove();
        ModuleManager manager = new ModuleManager(() -> new ProfileManager(this.profileDir));
        manager.registerModules(List.of(sprint, invMove));
        try {
            assertSame(sprint, manager.getModuleByName("Sprint"));
            assertSame(sprint, manager.getModuleByName("AutoSprint"));
            assertSame(invMove, manager.getModuleByName("GUIMove"));
            assertSame(invMove, manager.getModuleByName("InvMove"));

            manager.loadProfileFromJSON(JsonParser.parseString("""
                    {"mods": [{"name": "Sprint", "enabled": false, "options": [{"name": "Omni", "value": true}]},
                              {"name": "GUIMove", "enabled": false, "options": [{"name": "AACP", "value": false}]}],
                     "keybinds": [{"type": "mod", "target": "Sprint", "keyName": "key.keyboard.v"},
                                  {"type": "mod", "target": "GUIMove", "keyName": "key.keyboard.g"}]}
                    """).getAsJsonObject(), false);
            assertTrue(sprint.getBooleanValueFromSettingName("Omni"));
            assertFalse(invMove.getBooleanValueFromSettingName("AACP"));
            assertEquals("key.keyboard.v", manager.getKeyManager().getKeybindFor(sprint));
            assertEquals("key.keyboard.g", manager.getKeyManager().getKeybindFor(invMove));

            String saved = manager.writeModules(new JsonObject()).toString();
            assertTrue(saved.contains("\"name\":\"AutoSprint\""), saved);
            assertTrue(saved.contains("\"name\":\"InvMove\""), saved);
            assertFalse(saved.contains("\"name\":\"Sprint\""), saved);
            assertFalse(saved.contains("\"name\":\"GUIMove\""), saved);
        } finally {
            for (Module module : List.of(sprint, invMove)) {
                EventBus.unregister(module);
            }
        }
    }
}
