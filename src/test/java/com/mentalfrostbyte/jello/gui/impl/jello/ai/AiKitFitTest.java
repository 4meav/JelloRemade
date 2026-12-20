package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How a row of the Hub's buttons gets into the column (418 px): its sides close up, then the grey icons go, then two rows. */
class AiKitFitTest {
    private static final float W = 418.0F;

    @Test
    void aRowThatFitsStaysAsItIs() {
        assertEquals(new AiKit.Fit(0.0F, false, false), AiKit.Fit.of(357.0F, 3, 26.0F, W));
        assertEquals(new AiKit.Fit(0.0F, false, false), AiKit.Fit.of(W, 3, 26.0F, W));
    }

    @Test
    void theSidesCloseUpFirst() {
        AiKit.Fit fit = AiKit.Fit.of(442.0F, 3, 26.0F, W);
        assertEquals(4.0F, fit.close(), 0.001F);
        assertFalse(fit.bare());
        assertFalse(fit.two());
        assertEquals(W, 442.0F - 3 * 2 * fit.close(), 0.001F);
    }

    @Test
    void thenTheGreyButtonsIconsGo() {
        // about what "Allow breaking", "Next job" and "Stop" take in Portuguese
        AiKit.Fit fit = AiKit.Fit.of(460.0F, 3, 26.0F, W);
        assertTrue(fit.bare());
        assertFalse(fit.two());
        assertEquals(W, 460.0F - 26.0F - 3 * 2 * fit.close(), 0.001F);
        // without the icon there can be room to spare: the sides don't open
        assertEquals(new AiKit.Fit(0.0F, true, false), AiKit.Fit.of(440.0F, 0, 26.0F, W));
    }

    @Test
    void aLongRowBecomesTwo() {
        // the same three in Spanish, in Jello 6's medium letters, and a much longer row
        assertEquals(new AiKit.Fit(0.0F, false, true), AiKit.Fit.of(489.0F, 3, 26.0F, W));
        assertEquals(new AiKit.Fit(0.0F, false, true), AiKit.Fit.of(625.0F, 3, 26.0F, W));
        // nothing to leave out
        assertEquals(new AiKit.Fit(0.0F, false, true), AiKit.Fit.of(460.0F, 3, 0.0F, W));
    }
}
