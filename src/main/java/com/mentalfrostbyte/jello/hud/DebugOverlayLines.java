package com.mentalfrostbyte.jello.hud;

/**
 * Line count of the debug screen's right column, captured by {@code mixin.hud.DebugScreenOverlayMixin} each time the
 * overlay draws. Jello ActiveMods starts below it while F3 is open (1.16 read
 * {@code overlayDebug.debugInfoRight.size()}). One frame old, which is invisible.
 */
public final class DebugOverlayLines {
    static volatile int rightLines;
    private static volatile long drawnAt = Long.MIN_VALUE / 2;

    private DebugOverlayLines() {
    }

    public static int rightLineCount() {
        return rightLines;
    }

    /**
     * True while the debug screen is drawing text lines: F3, or lines pinned "Always on" (hitboxes and other
     * render-only entries add none). The watermark and the replay pill keep clear of them by default.
     */
    public static boolean shown() {
        return System.nanoTime() - drawnAt < 250_000_000L;
    }

    /** Called from the mixin only. */
    public static void noteLines() {
        drawnAt = System.nanoTime();
    }

    /** Called from the mixin only. */
    public static void setRightLineCount(int count) {
        rightLines = count;
    }
}
