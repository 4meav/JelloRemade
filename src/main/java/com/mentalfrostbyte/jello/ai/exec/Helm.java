package com.mentalfrostbyte.jello.ai.exec;

/**
 * Steers a boat with its two keys (CR-B5-AI-BOATS). A vanilla boat keeps turning after a key is let go: a spin of one
 * degree a tick coasts about nine more. So the helm looks at where the bow will end up, and taps. Pure.
 */
final class Helm {
    /** Degrees a boat still turns for each degree a tick it spins (water keeps 0.9 of it every tick). */
    static final double COAST = 9;
    /** Degrees one tick of a key turns the boat in all. */
    static final double TAP = 10;
    /** More off than this: turn first, then row. */
    static final double TURN_FIRST = 45;

    /** Ticks a key is held, and let go after that: one and one, or a person's pace in Jello Legit. */
    private final int hold;
    private final int rest;
    private int key;
    private int left;
    private boolean row;

    Helm(boolean legit) {
        this.hold = legit ? 2 : 1;
        this.rest = legit ? 3 : 0;
    }

    /**
     * One tick.
     *
     * @param off  degrees from the bow to where it should point, positive clockwise (right)
     * @param spin degrees the boat turned in the last tick
     */
    void tick(double off, double spin) {
        double end = off - spin * COAST;
        this.row = Math.abs(off) < TURN_FIRST;
        if (this.left > 0) {
            this.left--;
            if (this.left < this.rest) {
                this.key = 0;
            }
            return;
        }
        this.key = Math.abs(end) <= TAP * this.hold * 0.55 ? 0 : end > 0 ? 1 : -1;
        this.left = this.key == 0 ? 0 : this.hold + this.rest - 1;
    }

    boolean left() {
        return this.key < 0;
    }

    boolean right() {
        return this.key > 0;
    }

    boolean row() {
        return this.row;
    }
}
