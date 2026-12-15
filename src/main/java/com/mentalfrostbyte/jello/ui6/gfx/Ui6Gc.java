package com.mentalfrostbyte.jello.ui6.gfx;

import java.util.ArrayDeque;

/**
 * Deferred release of GPU objects.
 *
 * <p>GUI elements are recorded during the frame and drawn afterwards, and they hold the texture views they will sample. A
 * view closed while a recorded element still points at it would break that frame, so a texture that is replaced (a
 * resized backdrop, a full atlas page, an evicted font size) is not closed at once but retired here and closed about a
 * second later, when every frame that could have recorded it has been drawn.
 */
public final class Ui6Gc {
    private static final long DELAY_NANOS = 1_000_000_000L;

    private record Item(long due, Runnable close) {
    }

    private static final ArrayDeque<Item> PENDING = new ArrayDeque<>();

    private Ui6Gc() {
    }

    /** Runs {@code close} on the render thread about a second from now. */
    public static void retire(Runnable close) {
        synchronized (PENDING) {
            PENDING.add(new Item(System.nanoTime() + DELAY_NANOS, close));
        }
    }

    /** Closes what is due. Called once per UI 6 frame. */
    public static void tick() {
        long now = System.nanoTime();
        synchronized (PENDING) {
            while (!PENDING.isEmpty() && PENDING.peekFirst().due() - now <= 0L) {
                try {
                    PENDING.pollFirst().close().run();
                } catch (RuntimeException e) {
                    // A texture that is already closed is not worth failing a frame for.
                }
            }
        }
    }
}
