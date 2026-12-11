package com.mentalfrostbyte.jello.pathing;

/** Notified on the client thread whenever {@link PathingService#status()} changes state or goal (C5). */
@FunctionalInterface
public interface PathListener {
	void onStatusChanged(PathStatus previous, PathStatus current);
}
