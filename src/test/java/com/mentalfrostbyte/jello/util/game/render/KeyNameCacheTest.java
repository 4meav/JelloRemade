package com.mentalfrostbyte.jello.util.game.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/** The cached key labels are the labels the uncached code gives, for every code, on the first call and after. */
class KeyNameCacheTest {
    @Test
    void cachedNamesMatchTheUncachedOnes() {
        for (int code = -2000; code <= 2000; code++) {
            String expected = RenderUtil.computeKeyName(code);
            assertEquals(expected, RenderUtil.getKeyName(code), "code " + code);
            assertEquals(expected, RenderUtil.getKeyName(code), "code " + code + " again");
        }
        assertEquals(RenderUtil.computeKeyName(Integer.MIN_VALUE), RenderUtil.getKeyName(Integer.MIN_VALUE));
        assertEquals(RenderUtil.computeKeyName(Integer.MAX_VALUE), RenderUtil.getKeyName(Integer.MAX_VALUE));
        assertSame(RenderUtil.getKeyName(87), RenderUtil.getKeyName(87));
    }
}
