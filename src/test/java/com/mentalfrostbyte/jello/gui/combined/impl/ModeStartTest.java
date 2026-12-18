package com.mentalfrostbyte.jello.gui.combined.impl;

import com.mentalfrostbyte.jello.util.client.ClientMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** How Jello picks its start-up mode (lane b5-splash): the launcher's names and "Remember my choice" with Ctrl. */
class ModeStartTest {
    @Test
    void launcherAndSavedNames() {
        assertEquals(ClientMode.JELLO, ModeStart.parse("jello"));
        assertEquals(ClientMode.LEGIT, ModeStart.parse("legit"));
        assertEquals(ClientMode.LEGIT, ModeStart.parse("Jello-Legit"));
        assertEquals(ClientMode.LEGIT, ModeStart.parse("LEGIT"));
        assertEquals(ClientMode.NOADDONS, ModeStart.parse("noaddons"));
        assertEquals(ClientMode.NOADDONS, ModeStart.parse("NOADDONS"));
        assertEquals(ClientMode.NOADDONS, ModeStart.parse(" no-addons "));
        assertEquals(ClientMode.NOADDONS, ModeStart.parse("no_addons"));
    }

    @Test
    void unknownNamesAreIgnored() {
        assertNull(ModeStart.parse(null));
        assertNull(ModeStart.parse(""));
        assertNull(ModeStart.parse("classic"));
        assertNull(ModeStart.parse("INDETERMINATE"));
        assertNull(ModeStart.parse("sigma"));
    }

    @Test
    void ctrlSkipsTheRememberedMode() {
        assertEquals(ClientMode.LEGIT, ModeStart.decide(ClientMode.LEGIT, false));
        assertNull(ModeStart.decide(ClientMode.LEGIT, true));
        assertNull(ModeStart.decide(null, false));
        assertNull(ModeStart.decide(null, true));
    }
}
