package com.mentalfrostbyte.jello.module.impl.world.b5;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoLightTest {
    @Test
    void aDarkCaveIsSpawnable() {
        assertTrue(AutoLight.spawnable(0, 0, 0, true));
    }

    @Test
    void aLitSpotIsNot() {
        assertFalse(AutoLight.spawnable(5, 0, 0, true));
        assertTrue(AutoLight.spawnable(5, 0, 7, true));
    }

    @Test
    void daylightCountsOnlyWhenAskedTo() {
        assertFalse(AutoLight.spawnable(0, 15, 0, true));
        assertTrue(AutoLight.spawnable(0, 15, 0, false));
        assertTrue(AutoLight.spawnable(0, 4, 0, true));
    }
}
