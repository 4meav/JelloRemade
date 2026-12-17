package com.mentalfrostbyte.jello.gui.impl.jello.multiplayer;

import com.mentalfrostbyte.jello.compat.via.TargetVersion;
import com.mentalfrostbyte.jello.compat.via.TestVersions;
import net.minecraft.SharedConstants;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The Jello Portal on Jello Multiplayer: its rows, where the list opens, and the panel's version line. */
class VersionPickerTest {
    private static TargetVersion AUTO;
    private static TargetVersion BETA_1_7_3;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        AUTO = TestVersions.autoDetect();
        BETA_1_7_3 = TestVersions.beta173();
    }

    @Test
    void rowsAreAutoDetectThenReleasesNewestFirst() {
        List<TargetVersion> available = List.of(BETA_1_7_3, TargetVersion.V1_7_2, TargetVersion.V1_8, TargetVersion.V1_12_2,
                AUTO, TargetVersion.NATIVE);
        assertEquals(List.of(AUTO, TargetVersion.NATIVE, TargetVersion.V1_12_2, TargetVersion.V1_8, TargetVersion.V1_7_2),
                VersionPicker.rows(available, TargetVersion.V1_8), "beta stays in ViaFabricPlus' own screen");
        assertEquals(List.of(AUTO, TargetVersion.NATIVE, TargetVersion.V1_8, BETA_1_7_3),
                VersionPicker.rows(List.of(AUTO, TargetVersion.V1_8, TargetVersion.NATIVE), BETA_1_7_3),
                "the current version is listed even when it is not a release");
    }

    @Test
    void theListOpensOnTheCurrentVersion() {
        assertEquals(0, VersionPicker.firstRowFor(0, 30, 9), "the top row");
        assertEquals(0, VersionPicker.firstRowFor(3, 30, 9));
        assertEquals(6, VersionPicker.firstRowFor(10, 30, 9), "the current row near the middle");
        assertEquals(21, VersionPicker.firstRowFor(29, 30, 9), "the last rows fill the list");
        assertEquals(0, VersionPicker.firstRowFor(4, 5, 9), "a short list never scrolls");
    }

    @Test
    void thePanelSaysWhatTheServerJoinsWith() {
        assertEquals("1.8.x", VersionPicker.joinsWith(TargetVersion.V1_12_2, TargetVersion.V1_8), "a server's pin wins");
        assertEquals("found when you join", VersionPicker.joinsWith(AUTO, null));
        assertEquals(TargetVersion.V1_12_2.name(), VersionPicker.joinsWith(TargetVersion.V1_12_2, null));
        assertEquals("Auto-detect", VersionPicker.name(AUTO));
    }
}
