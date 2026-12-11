package com.mentalfrostbyte.jello.waypoint;

/**
 * NEW (proposed, small). The icon keys a Waypoint's {@code icon} may hold, shared by W1's renderer/minimap
 * and W2's edit card. W2 draws them from existing Sigma textures; W1 may map them to its own sprites.
 * Unknown keys render as PIN.
 */
public final class WaypointIcons {
    public static final String PIN = "pin";
    public static final String HOME = "home";
    public static final String STAR = "star";
    public static final String DEATH = "death";
    public static final String PORTAL = "portal";
    public static final String STASH = "stash";
    public static final String FLAG = "flag";

    public static final String[] ALL = {PIN, HOME, STAR, FLAG, PORTAL, STASH, DEATH};

    private WaypointIcons() {
    }
}
