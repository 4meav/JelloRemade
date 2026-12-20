package com.mentalfrostbyte.jello.ai.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A toast's buttons stay inside it: tighter padding first, then a second row. */
class AiToastsTest {
    private static final float ROOM = 338.0F;

    @Test
    void shortButtonsKeepTheBoardsPadding() {
        float[] widths = {83.0F, 76.0F, 48.0F};
        assertEquals(16.0F, AiToasts.padding(widths, ROOM));
        assertEquals(1, AiToasts.rows(widths, ROOM));
    }

    @Test
    void longerButtonsTightenToFitOneRow() {
        float[] widths = {121.0F, 88.0F, 49.0F}; // "Take from chest", "Leave bare", "Stop"
        float pad = AiToasts.padding(widths, ROOM);
        assertTrue(pad >= 10.0F && pad < 16.0F, "padding " + pad);
        assertEquals(ROOM, 121.0F + 88.0F + 49.0F + 6.0F * pad + 12.0F, 0.01F);
        assertEquals(1, AiToasts.rows(widths, ROOM));
    }

    @Test
    void veryLongButtonsTakeASecondRow() {
        float[] widths = {160.0F, 120.0F, 60.0F};
        assertEquals(16.0F, AiToasts.padding(widths, ROOM));
        assertEquals(2, AiToasts.rows(widths, ROOM));
    }
}
