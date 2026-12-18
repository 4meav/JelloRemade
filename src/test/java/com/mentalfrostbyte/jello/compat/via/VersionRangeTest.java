package com.mentalfrostbyte.jello.compat.via;

import net.minecraft.SharedConstants;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The mode-select screen's version range (lane b5-splash) from version lists like the add-ons report. */
class VersionRangeTest {
    private static final TargetVersion V26_4_1 = TargetVersion.release(TargetVersion.NATIVE.protocol() + 3, "26.4.1");
    private static final TargetVersion AUTO = TargetVersion.autoDetect(-2, "Auto Detect");
    private static final TargetVersion APRIL = TargetVersion.special(1, "3D Shareware", TargetVersion.V1_13_2, 1);
    private static final TargetVersion CLASSIC = TargetVersion.of(TargetVersion.Era.CLASSIC, 7, "c0.28-c0.30");
    private static final TargetVersion LEGACY_1_6_4 = TargetVersion.of(TargetVersion.Era.RELEASE_INITIAL, 78, "1.6.4");

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
    }

    @Test
    void viaFabricReachesOneEightToTwentySixFour() {
        // ViaFabric lists newest first, with auto-detect; ViaBackwards adds 26.4.1
        VersionRange range = VersionRange.of(List.of(AUTO, V26_4_1, TargetVersion.NATIVE, TargetVersion.V1_21_9,
                TargetVersion.V1_16_4, TargetVersion.V1_12_2, TargetVersion.V1_9, TargetVersion.V1_8));
        assertTrue(range.multi());
        assertEquals("1.8", range.low());
        assertEquals("26.4", range.high());
        assertEquals("1.8 – 26.4", range.label());
    }

    @Test
    void viaFabricPlusReachesClassicButNamesOneEight() {
        VersionRange range = VersionRange.of(List.of(CLASSIC, LEGACY_1_6_4, TargetVersion.V1_7_2, TargetVersion.V1_8,
                APRIL, TargetVersion.V26_2, TargetVersion.NATIVE, AUTO));
        assertEquals("1.8", range.low());
        assertEquals(VersionRange.shortName(TargetVersion.NATIVE), range.high());
    }

    @Test
    void withoutAnAddOnOnlyTheGamesOwnVersion() {
        VersionRange range = VersionRange.of(List.of(TargetVersion.NATIVE));
        assertFalse(range.multi());
        assertEquals(VersionRange.shortName(TargetVersion.NATIVE), range.label());
        assertEquals(range.label(), VersionRange.of(List.of()).label());
        assertEquals(range.label(), VersionRange.of(List.of(AUTO, APRIL)).label());
    }

    @Test
    void aListThatStopsAboveOneEightNamesItsOwnOldest() {
        VersionRange range = VersionRange.of(List.of(TargetVersion.NATIVE, TargetVersion.V1_16_4, TargetVersion.V1_12_2));
        assertEquals("1.12", range.low());
    }

    @Test
    void shortNamesKeepMajorAndMinor() {
        assertEquals("1.8", VersionRange.shortName(TargetVersion.V1_8));
        assertEquals("1.16", VersionRange.shortName(TargetVersion.V1_16_4));
        assertEquals("1.21", VersionRange.shortName(TargetVersion.V1_21));
        assertEquals("26.1", VersionRange.shortName(TargetVersion.V26_1));
        assertEquals("26.2", VersionRange.shortName(TargetVersion.V26_2));
        assertEquals("26.4", VersionRange.shortName(V26_4_1));
    }

    @Test
    void hints() {
        assertEquals(VersionRange.Hint.OFF, VersionRange.hint(false, false, TargetVersion.NATIVE));
        assertEquals(VersionRange.Hint.NATIVE, VersionRange.hint(true, true, TargetVersion.NATIVE));
        assertEquals(VersionRange.Hint.NONE, VersionRange.hint(true, true, AUTO));
        assertEquals(VersionRange.Hint.NONE, VersionRange.hint(true, true, TargetVersion.V1_8));
        // installed but Jello cannot reach it: no advice it could get wrong
        assertEquals(VersionRange.Hint.NONE, VersionRange.hint(true, false, TargetVersion.NATIVE));
    }
}
