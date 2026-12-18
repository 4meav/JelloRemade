package com.mentalfrostbyte.jello.network.ping;

/**
 * The ping key's timing, apart from the game so a test can drive it: a tap (let go within 200 ms) pings, a hold opens
 * the wheel, a second tap within 350 ms of the first turns that ping into Danger. Fed once a client tick with whether
 * the key was pressed since the last tick and whether it is down now.
 */
public final class PingKey {
    public static final long HOLD_MILLIS = 200L;
    public static final long DOUBLE_MILLIS = 350L;

    public enum Action {
        NONE,
        /** The key went down: fix the target now, so turning the camera does not move it. */
        PRESS,
        TAP,
        /** A second tap soon after a tap. */
        DOUBLE_TAP,
        WHEEL
    }

    private boolean down;
    private long downAt;
    private boolean wheelOpened;
    private long tappedAt = Long.MIN_VALUE / 2;
    /** A tap that went down and up between two ticks, still to report after its PRESS. */
    private boolean quickTap;
    /** After {@link #cancel}: nothing until the key is up again. */
    private boolean waitUp;

    /**
     * @param pressed   the key was pressed since the last call
     * @param isDown    the key is down now
     * @param wheel     "Hold for the wheel" is on
     * @param doubleTap "Double-tap for Danger" is on
     */
    public Action update(boolean pressed, boolean isDown, long now, boolean wheel, boolean doubleTap) {
        if (this.waitUp) {
            if (isDown) {
                return Action.NONE;
            }
            this.waitUp = false;
            pressed = false;
        }
        if (this.quickTap) {
            this.quickTap = false;
            return this.released(now, doubleTap);
        }
        if (!this.down && (pressed || isDown)) {
            this.down = true;
            this.downAt = now;
            this.wheelOpened = false;
            // down and up again between two ticks: report the press now and the tap next time
            this.quickTap = !isDown;
            return Action.PRESS;
        }
        if (this.down && !isDown) {
            return this.wheelOpened ? this.reset() : this.released(now, doubleTap);
        }
        if (this.down && wheel && !this.wheelOpened && now - this.downAt >= HOLD_MILLIS) {
            this.wheelOpened = true;
            return Action.WHEEL;
        }
        return Action.NONE;
    }

    private Action released(long now, boolean doubleTap) {
        this.down = false;
        boolean second = doubleTap && this.downAt - this.tappedAt <= DOUBLE_MILLIS;
        // a third tap starts over rather than counting as another second tap
        this.tappedAt = second ? Long.MIN_VALUE / 2 : now;
        return second ? Action.DOUBLE_TAP : Action.TAP;
    }

    private Action reset() {
        this.down = false;
        this.wheelOpened = false;
        this.tappedAt = Long.MIN_VALUE / 2;
        return Action.NONE;
    }

    /** Forgets a press in progress (a screen opened, the world changed); a key still held does nothing until let go. */
    public void cancel() {
        this.quickTap = false;
        this.waitUp = true;
        this.reset();
    }

    public boolean isDown() {
        return this.down;
    }
}
