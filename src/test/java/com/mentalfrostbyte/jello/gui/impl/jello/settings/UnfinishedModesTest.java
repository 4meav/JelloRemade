package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.managers.ModuleRegistry;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnfinishedModesTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void unfinishedModesAreListedOnlyWhenShownOrCurrent() {
        int unfinished = 0;
        for (ClientMode mode : List.of(ClientMode.JELLO, ClientMode.CLASSIC, ClientMode.LEGIT)) {
            for (Module module : ModuleRegistry.create(mode)) {
                if (!(module instanceof ModuleWithModuleSettings parent) || parent.modeSetting == null) {
                    continue;
                }
                ModeSetting modes = parent.modeSetting;
                List<String> listed = UnfinishedModes.listed(parent, modes, false);
                for (String name : modes.getAvailableModes()) {
                    boolean wip = UnfinishedModes.unfinished(parent, name);
                    if (wip && mode == ClientMode.JELLO) {
                        unfinished++;
                    }
                    assertEquals(!wip || name.equals(modes.getCurrentValue()), listed.contains(name),
                            mode + " " + parent.getName() + " " + name);
                }
                assertFalse(listed.isEmpty(), parent.getName() + " lists no mode");
                assertEquals(modes.getAvailableModes(), UnfinishedModes.listed(parent, modes, true), parent.getName());
            }
        }
        System.out.println("Unfinished modes in Jello: " + unfinished);
        assertTrue(unfinished > 0);
    }

    /** "Show unfinished" saved on: a player's launch still lists none of them but the current mode, a developer's all. */
    @Test
    void savedOnListsUnfinishedModesOnlyInADevelopersLaunch() {
        JsonObject config = JsonParser.parseString("{\"jelloDev\": {\"showUnfinished\": true}}").getAsJsonObject();
        assertTrue(UnfinishedModes.saved(config));
        assertFalse(UnfinishedModes.saved(new JsonObject()));
        UnfinishedModes.setShow(UnfinishedModes.saved(config));
        try {
            int unfinished = 0;
            for (Module module : ModuleRegistry.create(ClientMode.JELLO)) {
                if (!(module instanceof ModuleWithModuleSettings parent) || parent.modeSetting == null) {
                    continue;
                }
                ModeSetting modes = parent.modeSetting;
                List<String> finished = modes.getAvailableModes().stream().filter(name -> !UnfinishedModes.unfinished(parent, name)).toList();
                for (String name : modes.getAvailableModes()) {
                    if (finished.contains(name)) {
                        continue;
                    }
                    unfinished++;
                    // The module uses this unfinished mode: it stays in the list, the other unfinished ones don't.
                    JsonObject current = new JsonObject();
                    current.addProperty("value", name);
                    modes.loadCurrentValueFromJSONObject(current);
                    List<String> player = UnfinishedModes.listed(parent, modes, UnfinishedModes.show(false));
                    List<String> expected = modes.getAvailableModes().stream().filter(mode -> finished.contains(mode) || mode.equals(name)).toList();
                    assertEquals(expected, player, parent.getName() + " on " + name);
                    assertEquals(modes.getAvailableModes(), UnfinishedModes.listed(parent, modes, UnfinishedModes.show(true)), parent.getName());
                }
                if (!finished.isEmpty()) {
                    JsonObject current = new JsonObject();
                    current.addProperty("value", finished.getFirst());
                    modes.loadCurrentValueFromJSONObject(current);
                    assertEquals(finished, UnfinishedModes.listed(parent, modes, UnfinishedModes.show(false)), parent.getName());
                }
            }
            assertTrue(unfinished > 0);
            assertTrue(UnfinishedModes.show(true), "a player's launch leaves the switch as it was saved");
        } finally {
            UnfinishedModes.setShow(false);
        }
    }

    @Test
    void labelsMarkUnfinishedModes() {
        for (Module module : ModuleRegistry.create(ClientMode.JELLO)) {
            if (module instanceof ModuleWithModuleSettings parent && parent.modeSetting != null) {
                List<String> all = parent.modeSetting.getAvailableModes();
                List<String> labels = UnfinishedModes.labels(parent, all);
                for (int i = 0; i < all.size(); i++) {
                    String expected = UnfinishedModes.unfinished(parent, all.get(i)) ? all.get(i) + " (WIP)" : all.get(i);
                    assertEquals(expected, labels.get(i));
                }
            }
        }
    }
}
