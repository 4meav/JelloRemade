package com.mentalfrostbyte.jello.module.impl.gui.pvp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** {@link PackDisplay}: "Max packs" is read as the number it is stored as. */
class PackDisplayTest {
    @Test
    void maxPacksReadsTheNumberSetting() {
        PackDisplay display = new PackDisplay();
        assertEquals(5, display.maxPacks());
        display.getSettingMap().get(PackDisplay.MAX).setCurrentValue(12.0F);
        assertEquals(12, display.maxPacks());
    }
}
