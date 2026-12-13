package com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Where the ClickGUI profile switcher goes: the top right, below the watermark and status pill when they are in the way. */
class ProfileSwitcherPlacementTest {
    private static final int H = 30;

    private static int[] watermark() {
        return new int[]{0, 0, 170, 104};
    }

    /** The status pill's reserved box at its default place: 460 wide, top centre, 8 down, 32 high. */
    private static int[] statusPill(int screenW) {
        return new int[]{(screenW - 460) / 2, 8, 460, 32};
    }

    @Test
    void wideWindowKeepsTheTopRight() {
        assertArrayEquals(new int[]{1070, 8}, ProfileSwitcher.place(1280, 200, H, List.of(watermark(), statusPill(1280))));
    }

    @Test
    void justClearOfTheStatusPillStaysAtTheTop() {
        // 800 wide: the pill's box ends at 630, a 150-wide switcher starts at 640 (10 apart, the gap is 8).
        assertArrayEquals(new int[]{640, 8}, ProfileSwitcher.place(800, 150, H, List.of(watermark(), statusPill(800))));
    }

    @Test
    void narrowWindowMovesBelowTheStatusPill() {
        assertArrayEquals(new int[]{630, 48}, ProfileSwitcher.place(800, 160, H, List.of(watermark(), statusPill(800))));
        assertArrayEquals(new int[]{480, 48}, ProfileSwitcher.place(640, 150, H, List.of(watermark(), statusPill(640))));
    }

    @Test
    void veryNarrowWindowMovesBelowTheWatermarkToo() {
        assertArrayEquals(new int[]{140, 112}, ProfileSwitcher.place(300, 150, H, List.of(watermark(), statusPill(300))));
    }

    @Test
    void debugScreenCentredWatermarkAndAMovedStatusPill() {
        int[] centredWatermark = {1280 / 2 - 85, 0, 170, 104};
        assertArrayEquals(new int[]{1070, 8}, ProfileSwitcher.place(1280, 200, H, List.of(centredWatermark, statusPill(1280))));
        int[] pillTopRight = {1280 - 460 - 8, 8, 460, 32};
        assertArrayEquals(new int[]{1070, 48}, ProfileSwitcher.place(1280, 200, H, List.of(watermark(), pillTopRight)));
    }

    @Test
    void neverOverlapsAReservedBoxAtAnyWidth() {
        for (int screenW = 200; screenW <= 2560; screenW += 10) {
            for (int width = 130; width <= 300; width += 17) {
                List<int[]> boxes = List.of(watermark(), statusPill(screenW));
                int[] at = ProfileSwitcher.place(screenW, width, H, boxes);
                assertTrue(at[0] >= 10, "x at " + screenW);
                for (int[] box : boxes) {
                    boolean overlaps = at[0] < box[0] + box[2] && at[0] + width > box[0] && at[1] < box[1] + box[3] && at[1] + H > box[1];
                    assertFalse(overlaps, "width " + width + " in a " + screenW + " window overlaps " + List.of(box[0], box[1], box[2], box[3]));
                }
            }
        }
    }
}
