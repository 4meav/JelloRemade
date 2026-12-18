package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AiSpotlightTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    @Test
    void goPhrasesNameThePlace() {
        assertEquals("village", AiSpotlight.goWhere("go to village"));
        assertEquals("village", AiSpotlight.goWhere("go to the village"));
        assertEquals("home", AiSpotlight.goWhere("go home"));
        assertEquals("old mine", AiSpotlight.goWhere("goto old mine"));
        assertEquals("storage", AiSpotlight.goWhere("take me to storage"));
        assertNull(AiSpotlight.goWhere("gold"));
        assertNull(AiSpotlight.goWhere("go"));
    }
}
