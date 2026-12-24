package com.mentalfrostbyte.jello.ai.plan;

/**
 * Move costs in game ticks, from vanilla speeds (plan 3.2): walking 4.317 blocks a second, sprinting 5.612, ladders
 * about 2.35 up, swimming about 2.2.
 */
public final class Costs {
    private Costs() {
    }

    public static final double WALK = 20 / 4.317;
    public static final double SPRINT = 20 / 5.612;
    public static final double DIAGONAL = Math.sqrt(2);
    public static final double LADDER_UP = 20 / 2.35;
    public static final double LADDER_DOWN = 20 / 3.0;
    public static final double SWIM = 9.0;
    public static final double DIVE = 14.0;
    /** Sprint-swimming (vanilla's swimming pose): about 3.9 blocks a second, at the surface or under it. */
    public static final double SWIM_SPRINT = 20 / 3.9;
    /** Sprint-swimming a level step under the surface: a little dearer than at it, for the air. */
    public static final double DIVE_SPRINT = SWIM_SPRINT * 1.4;
    /**
     * Ticks of air a swimmer has before the safety monitor stops it: vanilla's 300, less the third the monitor keeps.
     * About 40 blocks of sprint-swimming.
     */
    public static final double AIR_TICKS = 200;
    /** A step under water more than half a bar of swimming from air: on a stretch longer than one bar. */
    public static final double NO_AIR = 40.0;
    /** Rowing a boat over open water: 8 blocks a second, and a little for steering. */
    public static final double BOAT = 2.7;
    /** Putting a boat on the water, getting in, and up to speed. */
    public static final double BOAT_IN = 55.0;
    /** Getting out, breaking the boat and picking it up. */
    public static final double BOAT_OUT = 60.0;
    /** Taking a water bucket in hand before a long drop, and scooping the water up again after it. */
    public static final double BUCKET = 30.0;
    /** Extra for a jump up one block. */
    public static final double JUMP = 2.5;
    /** Extra for opening a door or gate. */
    public static final double OPEN = 2.0;
    /** Vanilla's delay between finishing one block and starting the next. */
    public static final double BREAK_DELAY = 5.0;
    /** Sneaking to the edge and placing a floor block. */
    public static final double BRIDGE = 12.0;
    /** Jump and place underneath. */
    public static final double TOWER = 10.0;
    /** Lava within a block of the feet or head. */
    public static final double NEAR_LAVA = 40.0;
    /** Breaking a block with water beside it (it floods in). */
    public static final double NEAR_WATER = 30.0;
    /** Something that hurts on touch beside the path. */
    public static final double NEAR_AVOID = 10.0;
    /** Into water off a floor a fall tramples, or out of it onto one: the hop out can trample it. Worth a long way round. */
    public static final double OVER_SOFT = 150.0;
    /** "Keep out of water": water steps cost this many times more. */
    public static final double AVOID_WATER_FACTOR = 4.0;
    /** Soul sand, honey, cobweb. */
    public static final double SLOW_FACTOR = 3.0;

    /** Ticks to fall {@code blocks} from standing (free fall from rest, vanilla gravity and drag). */
    public static double fall(int blocks) {
        if (blocks <= 0) {
            return 0;
        }
        double y = 0;
        double v = 0;
        int ticks = 0;
        while (y < blocks && ticks < 400) {
            v = (v + 0.08) * 0.98;
            y += v;
            ticks++;
        }
        return ticks;
    }
}
