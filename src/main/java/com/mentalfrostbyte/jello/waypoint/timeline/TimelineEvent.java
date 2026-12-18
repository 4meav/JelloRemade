package com.mentalfrostbyte.jello.waypoint.timeline;

import com.mentalfrostbyte.jello.i18n.JelloText;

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

        /** {@link #title}, translated. */
        public String titleText() {
            return switch (this) {
                case DEATH -> JelloText.t("waypoints.timeline.kind.death", "Death");
                case CONTAINER -> JelloText.t("waypoints.timeline.kind.container", "Container");
                case WAYPOINT -> JelloText.t("waypoints.timeline.kind.waypoint", "Waypoint");
                case JOB -> "Baritone";
                case CHAIN -> JelloText.t("waypoints.timeline.kind.chain", "Chain");
                case CHAT -> JelloText.t("waypoints.timeline.kind.chat", "Chat");
                case MET -> JelloText.t("waypoints.timeline.kind.met", "Met");
                case DIMENSION -> JelloText.t("waypoints.timeline.kind.dimension", "Dimension");
                case JOIN -> JelloText.t("waypoints.timeline.kind.joined", "Joined");
                case LEAVE -> JelloText.t("waypoints.timeline.kind.left", "Left");
            };
        }
    }
}
