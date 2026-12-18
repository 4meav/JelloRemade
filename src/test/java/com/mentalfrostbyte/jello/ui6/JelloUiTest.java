package com.mentalfrostbyte.jello.ui6;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The style pins: {@link JelloUi#jello5} and {@link JelloUi#jello6}, alone and inside each other. No game: Jello 6 is chosen. */
class JelloUiTest {
    private static final int ACCENT5 = 0x3B99FD;
    private static final int ACCENT6 = 0x3D99F6;

    private static int accent() {
        return Ui6Tokens.color("accent") & 0xFFFFFF;
    }

    @Test
    void eachPinDrawsItsStyleAndLetsGo() {
        assertEquals(JelloUi.Style.JELLO6, JelloUi.style());
        JelloUi.jello6(() -> {
            assertTrue(JelloUi.isPinned());
            assertTrue(JelloUi.isUi6());
            assertEquals(ACCENT6, accent());
        });
        JelloUi.jello5(() -> {
            assertTrue(JelloUi.isPinned());
            assertFalse(JelloUi.isUi6());
            assertEquals(ACCENT5, accent());
        });
        assertFalse(JelloUi.isPinned());
        assertEquals(JelloUi.Style.JELLO6, JelloUi.style());
        assertEquals(ACCENT6, accent());
    }

    @Test
    void anInnerPinRestoresTheOuterStyle() {
        List<String> seen = new ArrayList<>();
        JelloUi.jello5(() -> {
            JelloUi.jello6(() -> {
                seen.add(JelloUi.style().id() + " " + Integer.toHexString(accent()));
                JelloUi.jello5(() -> seen.add(JelloUi.style().id() + " " + Integer.toHexString(accent())));
                seen.add(JelloUi.style().id() + " " + Integer.toHexString(accent()));
            });
            seen.add(JelloUi.style().id() + " " + Integer.toHexString(accent()));
            JelloUi.jello5(() -> seen.add(JelloUi.style().id()));
            assertTrue(JelloUi.isPinned());
        });
        assertEquals(List.of("jello6 3d99f6", "jello5 3b99fd", "jello6 3d99f6", "jello5 3b99fd", "jello5"), seen);
        assertFalse(JelloUi.isPinned());
        assertEquals(JelloUi.Style.JELLO6, JelloUi.style());
    }

    @Test
    void aThrowStillRestoresTheStyle() {
        JelloUi.jello5(() -> {
            assertThrows(IllegalStateException.class, () -> JelloUi.jello6(() -> {
                throw new IllegalStateException("draw failed");
            }));
            assertEquals(JelloUi.Style.JELLO5, JelloUi.style());
            assertEquals(ACCENT5, accent());
        });
        assertThrows(IllegalStateException.class, () -> JelloUi.jello6(() -> {
            throw new IllegalStateException("draw failed");
        }));
        assertFalse(JelloUi.isPinned());
        assertEquals(ACCENT6, accent());
    }

    @Test
    void anotherThreadKeepsTheChosenStyle() throws InterruptedException {
        JelloUi.Style[] other = new JelloUi.Style[1];
        JelloUi.jello5(() -> {
            Thread thread = new Thread(() -> other[0] = JelloUi.style());
            thread.start();
            try {
                thread.join();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });
        assertEquals(JelloUi.Style.JELLO6, other[0]);
    }
}
