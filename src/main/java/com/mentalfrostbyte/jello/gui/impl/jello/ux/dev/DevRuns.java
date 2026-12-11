package com.mentalfrostbyte.jello.gui.impl.jello.ux.dev;

import com.mentalfrostbyte.jello.debug.capture.CaptureRunner;

import java.util.Map;

/**
 * TODO(release-remove): tells whether a dev harness or capture drives this run, so first-run popups (the welcome
 * tour) stay away from harnesses that wait for {@code screen == null}.
 */
public final class DevRuns {
    private DevRuns() {
    }

    /** True for UX's harness, lane V's capture, or any {@code SIGMA_*_TEST*} / {@code SIGMA_*_CAPTURE*} variable. */
    public static boolean automated() {
        return UxDevHarness.active() || CaptureRunner.ENABLED || automatedEnv(System.getenv());
    }

    /** True when a non-empty variable in {@code env} names a harness (see {@link #isHarnessVariable}). */
    static boolean automatedEnv(Map<String, String> env) {
        for (Map.Entry<String, String> e : env.entrySet()) {
            if (e.getValue() != null && !e.getValue().isEmpty() && isHarnessVariable(e.getKey())) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@code SIGMA_} followed by a {@code TEST} or {@code CAPTURE} word: {@code SIGMA_UX_TEST}, {@code SIGMA_M4_TEST_OUT}
     * (lanes that start on the output folder alone), {@code SIGMA_HUD_CAPTURE}, {@code SIGMA_CAPTURE_SCENARIO}.
     */
    static boolean isHarnessVariable(String name) {
        if (name == null || !name.startsWith("SIGMA_")) {
            return false;
        }
        String[] words = name.split("_");
        for (int i = 1; i < words.length; i++) {
            if (words[i].equals("TEST") || words[i].equals("CAPTURE")) {
                return true;
            }
        }
        return false;
    }
}
