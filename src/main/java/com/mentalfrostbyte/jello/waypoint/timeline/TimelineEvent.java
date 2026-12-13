package com.mentalfrostbyte.jello.waypoint.timeline;

/**
 * A pinned moment of the timeline: where you were (always your own position) and what happened. {@code detail} is the
 * death cause, the container's contents, the chat line, or null.
 */
public record TimelineEvent(long t, Kind kind, double x, double y, double z, String label, String detail) {
    public enum Kind {
        DEATH("Death"),
        CONTAINER("Container"),
        WAYPOINT("Waypoint"),
        JOB("Baritone"),
        CHAIN("Chain"),
        CHAT("Chat"),
        MET("Met"),
        DIMENSION("Dimension"),
        JOIN("Joined"),
        LEAVE("Left");

        public final String title;

        Kind(String title) {
            this.title = title;
        }
    }
}
