package com.mentalfrostbyte.jello.gui.impl.jello.via;

import com.mentalfrostbyte.jello.compat.via.TargetVersion;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortalLayoutTest {
    private static final int TITLE = 82; // "Play Multiplayer" in the vanilla font
    private static final int LABEL = 62; // "Jello Portal:"

    /** ViaFabricPlus' header button at its default RIGHT_TOP spot. */
    private static PortalLayout.Box vfpRightTop(int width) {
        return new PortalLayout.Box(width - 98 - 5, 5, 98, 20);
    }

    @Test
    void wideScreenUsesTheUpstreamOffsets() {
        PortalLayout.Placement placement = PortalLayout.compute(640, TITLE, LABEL, List.of());
        assertEquals(320 + 40, placement.sliderX());
        assertEquals(PortalLayout.SLIDER_WIDTH, placement.sliderWidth());
        assertEquals(320 - 30, placement.labelX());
        assertEquals(320 - 146, placement.titleX());
        assertTrue(placement.showSlider() && placement.showLabel() && placement.showTitle());
    }

    @Test
    void wideScreenLeavesRoomForViaFabricPlusButton() {
        PortalLayout.Placement placement = PortalLayout.compute(960, TITLE, LABEL, List.of(vfpRightTop(960)));
        assertEquals(480 + 40, placement.sliderX(), "no overlap, so the upstream spot");
    }

    @Test
    void narrowScreenSlidesLeftOfViaFabricPlusButton() {
        for (int width : new int[]{427, 456, 480}) {
            PortalLayout.Box button = vfpRightTop(width);
            PortalLayout.Placement placement = PortalLayout.compute(width, TITLE, LABEL, List.of(button));
            assertTrue(placement.showSlider());
            assertTrue(placement.sliderX() + placement.sliderWidth() <= button.x() - 2, "slider clear of the button at " + width);
            assertTrue(placement.showLabel(), "label at " + width);
            assertTrue(placement.labelX() + LABEL <= placement.sliderX());
            assertTrue(placement.showTitle(), "title at " + width);
            assertTrue(placement.titleX() + TITLE <= placement.labelX());
            assertTrue(placement.titleX() >= 4);
        }
    }

    @Test
    void smallestScreenDropsTheTitleFirst() {
        PortalLayout.Placement placement = PortalLayout.compute(320, TITLE, LABEL, List.of(vfpRightTop(320)));
        assertTrue(placement.showSlider());
        assertTrue(placement.showLabel());
        assertFalse(placement.showTitle());
    }

    @Test
    void leftButtonHidesAnOverlappedTitle() {
        PortalLayout.Placement placement = PortalLayout.compute(427, TITLE, LABEL, List.of(new PortalLayout.Box(5, 5, 98, 20)));
        assertTrue(placement.showSlider() && placement.showLabel());
        assertFalse(placement.showTitle(), "title would sit under the left button");
    }

    @Test
    void noRoomAtAllHidesThePortal() {
        PortalLayout.Placement placement = PortalLayout.compute(200, TITLE, LABEL,
                List.of(new PortalLayout.Box(5, 5, 98, 20), new PortalLayout.Box(110, 5, 85, 20)));
        assertFalse(placement.showSlider());
        assertFalse(placement.showLabel());
    }

    @Test
    void sliderOffersReleasesAndAutoDetect() {
        List<TargetVersion> available = List.of(TargetVersion.V1_7_2, TargetVersion.V1_8, TargetVersion.V1_12_2, TargetVersion.NATIVE);
        List<TargetVersion> stops = PortalLayout.sliderVersions(available, TargetVersion.V1_8);
        assertEquals(available, stops);

        List<TargetVersion> withCurrentMissing = PortalLayout.sliderVersions(List.of(TargetVersion.V1_8), TargetVersion.V1_12_2);
        assertEquals(List.of(TargetVersion.V1_8, TargetVersion.V1_12_2, TargetVersion.NATIVE), withCurrentMissing,
                "the current choice and native always get a stop");
    }
}
