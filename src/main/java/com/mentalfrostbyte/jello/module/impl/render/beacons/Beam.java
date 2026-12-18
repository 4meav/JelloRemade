package com.mentalfrostbyte.jello.module.impl.render.beacons;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.core.BlockPos;

import java.util.Locale;

/**
 * One waypoint's beam. {@link Beacons} refills the slots from the store every tick and reuses them, and the labels are
 * rebuilt only when their text changes, so a frame allocates nothing here.
 */
final class Beam {
    /** Walking speed (blocks per second) and a detour allowance, for the look card's estimate. */
    private static final double WALK_SPEED = 4.317;
    private static final double DETOUR = 1.15;

    Waypoint waypoint;
    /** The beam's base: the waypoint block's centre at its Y (the surface for X/Z-only waypoints). */
    double x;
    double y;
    double z;
    float red;
    float green;
    float blue;

    // ---- this frame, from the world pass ----
    /** The base relative to the camera. */
    double dx;
    double dy;
    double dz;
    /** Distance from the camera to the base, and horizontally to the beam. */
    double dist;
    double flat;
    /** 0 when not drawn; fades in past "Hide within" and out at "Max distance". */
    float alpha;
    /** The core's width in blocks at its real distance (wider far away, so it stays visible). */
    float width;
    /** The tag's anchor, partway up the beam, on screen (Sigma units), and whether it is on screen. */
    float sx;
    float sy;
    boolean onScreen;
    /** Screen-space direction from the centre to the anchor, for the edge arrow (not normalised). */
    float dirX;
    float dirY;

    // ---- this frame, from the HUD pass ----
    boolean tagShown;
    boolean arrowShown;

    // ---- labels ----
    private String coords = "";
    private BlockPos coordsFor;
    private boolean coordsYKnown;
    private String distance = "";
    private String tagDistance = "";
    private int distanceMeters = -1;
    private String travel = "";
    private int travelKey = -1;

    void set(Waypoint waypoint, double baseY) {
        this.waypoint = waypoint;
        this.x = waypoint.pos().getX() + 0.5;
        this.y = baseY;
        this.z = waypoint.pos().getZ() + 0.5;
        int color = waypoint.color();
        this.red = (color >> 16 & 0xFF) / 255.0F;
        this.green = (color >> 8 & 0xFF) / 255.0F;
        this.blue = (color & 0xFF) / 255.0F;
    }

    int color() {
        return this.waypoint.color() | 0xFF000000;
    }

    /** "x 69 · y -60 · z 29" ("x 69 · z 29" without a known Y). */
    String coords() {
        BlockPos pos = this.waypoint.pos();
        if (!pos.equals(this.coordsFor) || this.coordsYKnown != this.waypoint.yKnown()) {
            this.coordsFor = pos;
            this.coordsYKnown = this.waypoint.yKnown();
            this.coords = this.coordsYKnown
                    ? "x " + pos.getX() + " · y " + pos.getY() + " · z " + pos.getZ()
                    : "x " + pos.getX() + " · z " + pos.getZ();
        }
        return this.coords;
    }

    /** "142 m" or "1.4 km". */
    String distance() {
        this.updateDistance();
        return this.distance;
    }

    /** "· 142 m", for tags and edge arrows. */
    String tagDistance() {
        this.updateDistance();
        return this.tagDistance;
    }

    private void updateDistance() {
        int meters = (int) Math.round(this.dist);
        if (meters != this.distanceMeters) {
            this.distanceMeters = meters;
            this.distance = meters < 1000 ? meters + " m" : String.format(Locale.ROOT, "%.1f km", meters / 1000.0);
            this.tagDistance = "· " + this.distance;
        }
    }

    /** "~ 9 s walking", "~ 4 min walking", "~ 1 h 20 min walking". */
    String travel() {
        int seconds = (int) Math.round(this.dist * DETOUR / WALK_SPEED);
        int key = seconds < 60 ? seconds : seconds < 3600 ? 100_000 + Math.round(seconds / 60.0F) : 200_000 + seconds / 60;
        if (key != this.travelKey) {
            this.travelKey = key;
            if (seconds < 60) {
                this.travel = JelloText.t("modtext.beacons.walkSeconds", "~ {0} s walking", seconds);
            } else if (seconds < 3600) {
                this.travel = JelloText.t("modtext.beacons.walkMinutes", "~ {0} min walking", Math.round(seconds / 60.0F));
            } else {
                this.travel = JelloText.t("modtext.beacons.walkHours", "~ {0} h {1} min walking", seconds / 3600, seconds / 60 % 60);
            }
        }
        return this.travel;
    }
}
