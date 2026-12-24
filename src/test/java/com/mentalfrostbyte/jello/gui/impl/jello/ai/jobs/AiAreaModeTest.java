package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiAreaModeTest {
    @Test
    void theWheelGoesRound() {
        assertEquals(AiAreaMode.FILL, AiAreaMode.CLEAR.turn(1));
        assertEquals(AiAreaMode.CLEAR, AiAreaMode.REPLACE.turn(1));
        assertEquals(AiAreaMode.REPLACE, AiAreaMode.CLEAR.turn(-1));
    }

    @Test
    void everyShapeHasItsTile() {
        for (JobSpec.Fill.Shape shape : JobSpec.Fill.Shape.values()) {
            assertEquals(shape, AiAreaMode.of(shape).shape);
        }
    }

    @Test
    void theSearchReadsNamesAndIds() {
        assertTrue(AiBlockPicker.matches("minecraft:oak_planks", "Oak Planks", "oak pl"));
        assertTrue(AiBlockPicker.matches("minecraft:oak_planks", "Eichenholzbretter", "oak_planks"));
        assertFalse(AiBlockPicker.matches("minecraft:oak_log", "Oak Log", "oak pl"));
    }
}
