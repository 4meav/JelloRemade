package com.mentalfrostbyte.jello.pathing;

/** State-change callback, always on the client thread. Screens use it to animate state changes; they poll status() for numbers. */
@FunctionalInterface
public interface PathListener {
    void onStatusChanged(PathStatus previous, PathStatus current);
}
