package com.mentalfrostbyte.compat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** MthCompat keeps Minecraft 26.3's Mth.clamp results, including min > max (where Math.clamp throws). */
class MthCompatTest {
    @Test
    void inRangeAndAtTheEnds() {
        assertEquals(5, MthCompat.clamp(5, 0, 10));
        assertEquals(0, MthCompat.clamp(-3, 0, 10));
        assertEquals(10, MthCompat.clamp(12, 0, 10));
        assertEquals(7L, MthCompat.clamp(7L, 0L, 9L));
        assertEquals(0.5F, MthCompat.clamp(0.5F, 0.0F, 1.0F));
        assertEquals(1.0, MthCompat.clamp(3.0, 0.0, 1.0));
        assertEquals(-1.0, MthCompat.clamp(-2.0, -1.0, 1.0));
    }

    @Test
    void minAboveMaxAsIn263() {
        // int/long: max wins (min(max(v, min), max))
        assertEquals(2, MthCompat.clamp(5, 8, 2));
        assertEquals(2, MthCompat.clamp(-5, 8, 2));
        assertEquals(2L, MthCompat.clamp(5L, 8L, 2L));
        // float/double: below min gives min, otherwise min(v, max)
        assertEquals(8.0F, MthCompat.clamp(5.0F, 8.0F, 2.0F));
        assertEquals(2.0F, MthCompat.clamp(9.0F, 8.0F, 2.0F));
        assertEquals(8.0, MthCompat.clamp(5.0, 8.0, 2.0));
    }

    @Test
    void nanPassesThroughLikeMth() {
        // NaN < min is false, Math.min(NaN, max) is NaN
        assertTrue(Float.isNaN(MthCompat.clamp(Float.NaN, 0.0F, 1.0F)));
        assertTrue(Double.isNaN(MthCompat.clamp(Double.NaN, 0.0, 1.0)));
    }
}
