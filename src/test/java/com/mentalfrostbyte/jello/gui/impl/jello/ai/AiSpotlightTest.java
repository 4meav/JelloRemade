package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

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

    @Test
    void farmPhrasesNameTheCropsAndWhetherToGoOn() {
        assertEquals(new AiSpotlight.Farming(List.of(JobSpec.Crop.WHEAT), false), AiSpotlight.farming("farm wheat"));
        assertEquals(new AiSpotlight.Farming(List.of(), false), AiSpotlight.farming("farm here"));
        assertEquals(new AiSpotlight.Farming(List.of(), false), AiSpotlight.farming("auto farm"));
        assertEquals(new AiSpotlight.Farming(List.of(JobSpec.Crop.CARROTS, JobSpec.Crop.POTATOES), false), AiSpotlight.farming("farm carrots and potatoes"));
        assertEquals(new AiSpotlight.Farming(List.of(), true), AiSpotlight.farming("keep farming"));
        assertEquals(new AiSpotlight.Farming(List.of(JobSpec.Crop.NETHER_WART), true), AiSpotlight.farming("keep farming nether wart"));
        assertNull(AiSpotlight.farming("farm bananas"));
        assertNull(AiSpotlight.farming("stop farming"));
        assertNull(AiSpotlight.farming("farmland"));
    }
}
