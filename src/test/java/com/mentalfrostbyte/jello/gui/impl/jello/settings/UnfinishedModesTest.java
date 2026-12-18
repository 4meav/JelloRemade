package com.mentalfrostbyte.jello.gui.impl.jello.settings;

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
