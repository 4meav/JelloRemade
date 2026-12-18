package com.mentalfrostbyte.jello.module.impl.player.b5qol;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GuiScaleMathTest {
    @Test
    void smallerIsAlwaysAsAsked() {
        assertEquals(0.75F, GuiScaleMath.fit(0.75F, 480, 270, 176, 166));
        assertEquals(1.0F, GuiScaleMath.fit(1.0F, 100, 100, 176, 166));
    }

    @Test
    void largerStopsWhereThePanelStillFits() {
        // 1600 x 880 at GUI scale 4 is 400 x 220: a 176 x 166 inventory fits up to (220 - 8) / 166
        assertEquals((220 - 8.0F) / 166, GuiScaleMath.fit(1.5F, 400, 220, 176, 166), 1e-6);
        assertEquals(1.25F, GuiScaleMath.fit(1.25F, 960, 540, 176, 166));
        // a panel that is already too big is never shrunk for that
        assertEquals(1.0F, GuiScaleMath.fit(1.5F, 200, 150, 176, 166));
    }

    @Test
    void theMouseMapsOntoTheScaledScreen() {
        // drawn at 2x around 240: the point drawn at 340 is 50 right of the middle on the screen itself
        assertEquals(290.0, GuiScaleMath.unscale(340.0, 240.0, 2.0F), 1e-9);
        assertEquals(240.0, GuiScaleMath.unscale(240.0, 240.0, 0.5F), 1e-9);
        assertEquals(140.0, GuiScaleMath.unscale(190.0, 240.0, 0.5F), 1e-9);
    }
}
