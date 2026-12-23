package com.mentalfrostbyte.jello.pathing;

/** Which engine builds schematics (the Schematics screen's "Build with", CR-B5-AI-BUILD). */
public enum BuildEngine {
    /** The engine that digs: Jello AI, unless Baritone is picked in Jello AI's settings. */
    AUTO,
    JELLO,
    BARITONE
}
