package com.mentalfrostbyte.jello.util.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShortcutsTest {
    @Test
    void macIsToldFromOsName() {
        assertTrue(Shortcuts.isMac("Mac OS X"));
        assertTrue(Shortcuts.isMac("macOS"));
        assertFalse(Shortcuts.isMac("Windows 11"));
        assertFalse(Shortcuts.isMac("Linux"));
    }

    @Test
    void labels() {
        assertEquals("⌘F", Shortcuts.label(true, "F"));
        assertEquals("Ctrl+F", Shortcuts.label(false, "F"));
    }
}
