package com.mentalfrostbyte.jello.gui.impl.jello.ux.dev;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DevRunsTest {
    @Test
    void harnessSwitchesCount() {
        assertTrue(DevRuns.isHarnessVariable("SIGMA_UX_TEST"));
        assertTrue(DevRuns.isHarnessVariable("SIGMA_M2_TEST"));
        assertTrue(DevRuns.isHarnessVariable("SIGMA_GUI_MASK_TEST"));
        assertTrue(DevRuns.isHarnessVariable("SIGMA_HUD_CAPTURE"));
    }

    @Test
    void outputFoldersCountForLanesThatStartOnThemAlone() {
        assertTrue(DevRuns.isHarnessVariable("SIGMA_M4_TEST_OUT"));
        assertTrue(DevRuns.isHarnessVariable("SIGMA_M5_TEST_OUT"));
        assertTrue(DevRuns.isHarnessVariable("SIGMA_HUD_CAPTURE_MODE"));
        assertTrue(DevRuns.isHarnessVariable("SIGMA_CAPTURE_SCENARIO"));
    }

    @Test
    void otherVariablesDoNot() {
        assertFalse(DevRuns.isHarnessVariable("SIGMA_GUI_MASK_WRITE"));
        assertFalse(DevRuns.isHarnessVariable("SIGMA_TESTS_OUT"));
        assertFalse(DevRuns.isHarnessVariable("SIGMA_LATEST"));
        assertFalse(DevRuns.isHarnessVariable("SIGMA_CAPTURED"));
        assertFalse(DevRuns.isHarnessVariable("SIGMA"));
        assertFalse(DevRuns.isHarnessVariable("UX_TEST"));
        assertFalse(DevRuns.isHarnessVariable("MY_SIGMA_UX_TEST"));
        assertFalse(DevRuns.isHarnessVariable("PATH"));
        assertFalse(DevRuns.isHarnessVariable(null));
    }

    @Test
    void environmentNeedsANonEmptyHarnessVariable() {
        Map<String, String> env = new HashMap<>();
        env.put("PATH", "C:\\Windows");
        env.put("JAVA_HOME", "C:\\jdk");
        env.put("SIGMA_GUI_MASK_WRITE", "1");
        assertFalse(DevRuns.automatedEnv(env));

        env.put("SIGMA_UX_TEST", "");
        assertFalse(DevRuns.automatedEnv(env), "an empty value is not a harness run");

        env.put("SIGMA_HUD_CAPTURE", "C:\\out");
        assertTrue(DevRuns.automatedEnv(env));
    }

    @Test
    void emptyEnvironmentIsAPlayerRun() {
        assertFalse(DevRuns.automatedEnv(Map.of()));
    }
}
