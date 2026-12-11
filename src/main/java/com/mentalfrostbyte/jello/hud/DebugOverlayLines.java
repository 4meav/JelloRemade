package com.mentalfrostbyte.jello.hud;

/**
 * Line count of the debug screen's right column, captured by {@code mixin.hud.DebugScreenOverlayMixin} each time the
 * overlay draws. Jello ActiveMods starts below it while F3 is open (1.16 read
 * {@code overlayDebug.debugInfoRight.size()}). One frame old, which is invisible.
 */
public final class DebugOverlayLines {
    static volatile int rightLines;

    private DebugOverlayLines() {
    }

    public static int rightLineCount() {
        return rightLines;
    }

    /** Called from the mixin only. */
    public static void setRightLineCount(int count) {
        rightLines = count;
    }
}
