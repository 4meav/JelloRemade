package com.mentalfrostbyte.jello.compat.via;

import net.minecraft.SharedConstants;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.mentalfrostbyte.jello.data.JelloData;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The mode-select screen's version range (lane b5-splash) from version lists like the add-ons report. */
class VersionRangeTest {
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
        VersionRange range = VersionRange.of(List.of(AUTO, TargetVersion.V26_4_1, TargetVersion.V26_4, TargetVersion.V1_21_9,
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
        assertEquals("26.4", range.high());
    }

    @Test
    void withoutAnAddOnOnlyTheGamesOwnVersion() {
        VersionRange range = VersionRange.of(List.of(TargetVersion.NATIVE));
        assertFalse(range.multi());
        // in full: 26.4.1 speaks a protocol of its own, so "26.4" would claim 26.4 servers it cannot join
        assertEquals("26.4.1", range.label());
        assertEquals("26.4.1", VersionRange.ownVersion());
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
        assertEquals("26.4", VersionRange.shortName(TargetVersion.V26_4_1));
    }

    @Test
    void hints() {
        assertEquals(VersionRange.Hint.OFF, VersionRange.hint(false, false, TargetVersion.NATIVE, true));
        assertEquals(VersionRange.Hint.NATIVE, VersionRange.hint(true, true, TargetVersion.NATIVE, true));
        assertEquals(VersionRange.Hint.NONE, VersionRange.hint(true, true, AUTO, true));
        assertEquals(VersionRange.Hint.NONE, VersionRange.hint(true, true, TargetVersion.V1_8, true));
        // installed but Jello cannot reach it: no advice it could get wrong
        assertEquals(VersionRange.Hint.NONE, VersionRange.hint(true, false, TargetVersion.NATIVE, true));
    }

    @Test
    void noTurnItOnLineWhenThisReleaseHasNoViaFabric() {
        // 26.4.1: no ViaFabric build yet, so the launcher's Mods page has nothing to turn on
        assertEquals(VersionRange.Hint.NONE, VersionRange.hint(false, false, TargetVersion.NATIVE, false));
        // a dev run has no add-on list at all
        assertFalse(VersionRange.viaFabricShips());
    }

    @Test
    void readsTheShippedAddOnList() throws IOException {
        String with = "{\"schema\":1,\"mods\":[{\"id\":\"sodium\"},{\"id\":\"viafabric\"}]}";
        String without = "{\"schema\":1,\"mods\":[{\"id\":\"sodium\"},{\"id\":\"lithium\"}]}";
        assertTrue(VersionRange.lists(new ByteArrayInputStream(with.getBytes(StandardCharsets.UTF_8)), "viafabric"));
        assertFalse(VersionRange.lists(new ByteArrayInputStream(without.getBytes(StandardCharsets.UTF_8)), "viafabric"));
    }

    @Test
    void theDataAddOnListWinsForANewEnoughClient(@TempDir Path dir) throws Exception {
        byte[] list = "{\"schema\":\"jello-addons/1\",\"minecraft\":\"26.4.1\",\"mods\":[{\"id\":\"viafabric\"}]}".getBytes(StandardCharsets.UTF_8);
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(list));
        JelloData.Index index = JelloData.parseIndex("{\"schema\":\"jello-data/1\",\"revision\":3,\"parts\":[{\"kind\":\"addons\",\"minecraft\":\"26.4.1\","
                + "\"client_min\":\"6.0.0-beta.5\",\"file\":\"addons-26.4.1.r3.json\",\"sha256\":\"" + sha + "\",\"size\":" + list.length + "}]}");
        Files.write(dir.resolve("addons-26.4.1.r3.json"), list);
        try {
            JelloData.useForTests(dir, index, "6.0.0-beta.5", "26.4.1");
            assertTrue(VersionRange.viaFabricShips(), "the data's list has ViaFabric");
            JelloData.useForTests(dir, index, "6.0.0-beta.4", "26.4.1");
            assertFalse(VersionRange.viaFabricShips(), "too old a client: the jar's list (none in a dev run)");
            JelloData.useForTests(dir, index, "6.0.0-beta.5", "26.4");
            assertFalse(VersionRange.viaFabricShips(), "another Minecraft version's list is not used");
            Files.write(dir.resolve("addons-26.4.1.r3.json"), "{\"mods\":[]}".getBytes(StandardCharsets.UTF_8));
            JelloData.useForTests(dir, index, "6.0.0-beta.5", "26.4.1");
            assertFalse(VersionRange.viaFabricShips(), "a file that doesn't match the index is not used");
        } finally {
            JelloData.useForTests(null, null, null, null);
        }
    }
}
