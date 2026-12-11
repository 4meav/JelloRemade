package com.mentalfrostbyte.jello.managers;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.module.impl.item.AutoTools;
import com.mentalfrostbyte.jello.module.impl.item.ChestStealer;
import com.mentalfrostbyte.jello.module.impl.item.InvManager;
import com.mentalfrostbyte.jello.module.impl.player.FastEat;
import com.mentalfrostbyte.jello.module.impl.player.NoViewReset;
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
 * (In this package for ModuleManager's package-private test constructor.) Parity decision for lane M3's renamed
 * modules: the 1.16 name is the display name, config key and ClickGUI row; the name of earlier builds is an alias that
 * still loads settings and keybinds. 1.16's settings come first, in 1.16 order, and the modules start off, as in 1.16.
 */
class M3ParityNamesTest {
    @TempDir
    Path profileDir;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void autoToolsKeepsItsOneSixteenNameAndRow() {
        AutoTools autoTools = new AutoTools();
        assertRow(autoTools, "AutoTools", ModuleCategory.ITEM, List.of("AutoTool"));
        assertEquals(List.of("Inv Mode", "Prefer", "Anti Break", "Switch Back"), settings(autoTools));
    }

    @Test
    void invManagerKeepsItsOneSixteenNameAndRow() {
        InvManager invManager = new InvManager();
        assertRow(invManager, "InvManager", ModuleCategory.ITEM, List.of("InventoryTweaks"));
        assertEquals(List.of("Mode", "Delay", "Block Cap", "Clean Type", "Fake Items", "Cleaner", "Sword", "Tools",
                "Archery", "Food", "Heads", "Auto Shield"), settings(invManager));
    }

    @Test
    void fastEatKeepsItsOneSixteenNameAndRow() {
        FastEat fastEat = new FastEat();
        assertRow(fastEat, "FastEat", ModuleCategory.PLAYER, List.of("FastUse"));
        assertEquals(List.of("Mode", "Speed", "Fast Place", "Reduce Delay"), settings(fastEat));
    }

    @Test
    void noViewResetKeepsItsOneSixteenNameAndRow() {
        NoViewReset noViewReset = new NoViewReset();
        assertRow(noViewReset, "NoViewReset", ModuleCategory.PLAYER, List.of("NoRotate"));
        assertEquals(List.of(), settings(noViewReset));
    }

    /** ChestStealer was its own 1.16 row next to InvManager, and still is. */
    @Test
    void chestStealerKeepsItsOwnOneSixteenRow() {
        ChestStealer chestStealer = new ChestStealer();
        assertRow(chestStealer, "ChestStealer", ModuleCategory.ITEM, List.of());
        assertEquals(List.of("Aura", "Ignore Junk", "Fix ViaVersion", "Close", "Delay", "First Item"), settings(chestStealer));
    }

    @Test
    void theNewNamesLoadAsAliasesAndSaveUnderTheOneSixteenNames() {
        AutoTools autoTools = new AutoTools();
        InvManager invManager = new InvManager();
        FastEat fastEat = new FastEat();
        NoViewReset noViewReset = new NoViewReset();
        List<Module> modules = List.of(autoTools, invManager, fastEat, noViewReset);
        ModuleManager manager = new ModuleManager(() -> new ProfileManager(this.profileDir));
        manager.registerModules(modules);
        try {
            assertSame(autoTools, manager.getModuleByName("AutoTool"));
            assertSame(autoTools, manager.getModuleByName("AutoTools"));
            assertSame(invManager, manager.getModuleByName("InventoryTweaks"));
            assertSame(invManager, manager.getModuleByName("InvManager"));
            assertSame(fastEat, manager.getModuleByName("FastUse"));
            assertSame(fastEat, manager.getModuleByName("FastEat"));
            assertSame(noViewReset, manager.getModuleByName("NoRotate"));
            assertSame(noViewReset, manager.getModuleByName("NoViewReset"));

            manager.loadProfileFromJSON(JsonParser.parseString("""
                    {"mods": [{"name": "AutoTool", "enabled": false, "options": [{"name": "Inv Mode", "value": "OpenInv"}]},
                              {"name": "InventoryTweaks", "enabled": false, "options": [{"name": "Sword", "value": false}]},
                              {"name": "FastUse", "enabled": false, "options": [{"name": "Fast Place", "value": true}]},
                              {"name": "NoRotate", "enabled": false, "options": []}],
                     "keybinds": [{"type": "mod", "target": "AutoTool", "keyName": "key.keyboard.t"},
                                  {"type": "mod", "target": "InventoryTweaks", "keyName": "key.keyboard.i"},
                                  {"type": "mod", "target": "FastUse", "keyName": "key.keyboard.u"},
                                  {"type": "mod", "target": "NoRotate", "keyName": "key.keyboard.r"}]}
                    """).getAsJsonObject(), false);
            assertEquals("OpenInv", autoTools.getStringSettingValueByName("Inv Mode"));
            assertFalse(invManager.getBooleanValueFromSettingName("Sword"));
            assertTrue(fastEat.getBooleanValueFromSettingName("Fast Place"));
            assertEquals("key.keyboard.t", manager.getKeyManager().getKeybindFor(autoTools));
            assertEquals("key.keyboard.i", manager.getKeyManager().getKeybindFor(invManager));
            assertEquals("key.keyboard.u", manager.getKeyManager().getKeybindFor(fastEat));
            assertEquals("key.keyboard.r", manager.getKeyManager().getKeybindFor(noViewReset));

            String saved = manager.writeModules(new JsonObject()).toString();
            for (String oneSixteen : List.of("AutoTools", "InvManager", "FastEat", "NoViewReset")) {
                assertTrue(saved.contains("\"name\":\"" + oneSixteen + "\""), saved);
            }
            for (String alias : List.of("AutoTool", "InventoryTweaks", "FastUse", "NoRotate")) {
                assertFalse(saved.contains("\"name\":\"" + alias + "\""), saved);
            }
        } finally {
            for (Module module : modules) {
                EventBus.unregister(module);
            }
        }
    }

    private static void assertRow(Module module, String name, ModuleCategory category, List<String> legacyNames) {
        assertEquals(name, module.getName());
        assertEquals(category, module.getCategoryBasedOnMode());
        assertEquals(legacyNames, module.getLegacyNames());
        assertFalse(module.isEnabled(), name + " starts off, as in 1.16");
    }

    private static List<String> settings(Module module) {
        return new ArrayList<>(module.getSettingMap().keySet());
    }
}
