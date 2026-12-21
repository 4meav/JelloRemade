package com.mentalfrostbyte.jello.atlas.hud;

import com.mentalfrostbyte.jello.module.impl.render.beacons.Beacons;
import com.mentalfrostbyte.jello.module.impl.render.jello.Waypoints;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Which waypoints the HUD shows: the map and compass show them all; in the world the old modules' options apply. */
final class HudWaypoints {
    /** Waypoints (without Beacons) draws this far, as before. */
    private static final double PLAIN_RANGE = 300.0;

    private HudWaypoints() {
    }

    /** A marker in the world: its ground centre, horizontal distance from the camera and opacity. */
    record Marked(Waypoint waypoint, Vec3 base, double distance, float alpha) {
    }

    /** Every visible waypoint of the dimension, for the minimap and compass. */
    static List<Waypoint> visible(ClientLevel level) {
        List<Waypoint> shown = new ArrayList<>();
        for (Waypoint waypoint : WaypointStore.current().inDimension(level.dimension())) {
            if (waypoint.visible()) {
                shown.add(waypoint);
            }
        }
        return shown;
    }

    /** Whether {@link #visible} has any, without making the list. */
    static boolean anyVisible(ClientLevel level) {
        for (Waypoint waypoint : WaypointStore.current().inDimension(level.dimension())) {
            if (waypoint.visible()) {
                return true;
            }
        }
        return false;
    }

    /** True while the Waypoints or the Beacons module asks for markers in the world. */
    static boolean anyWorldMarkers() {
        return beacons() != null || waypointsModule() != null;
    }

    static @Nullable Beacons beacons() {
        Beacons module = AtlasHudEntry.module(Beacons.class);
        return module != null && module.isEnabled() ? module : null;
    }

    private static @Nullable Waypoints waypointsModule() {
        Waypoints module = AtlasHudEntry.module(Waypoints.class);
        return module != null && module.isEnabled() ? module : null;
    }

    /** The markers to draw in the world, far ones first so near ones are on top. */
    static List<Marked> inWorld(ClientLevel level, Vec3 camera) {
        Beacons beacons = beacons();
        Waypoints waypoints = waypointsModule();
        List<Marked> marked = new ArrayList<>();
        if (beacons == null && waypoints == null) {
            return marked;
        }
        double min = 0.0;
        double max = PLAIN_RANGE;
        boolean fade = false;
        if (beacons != null) {
            min = beacons.getNumberValueBySettingName("Hide within");
            max = beacons.getNumberValueBySettingName("Max distance");
            fade = beacons.getBooleanValueFromSettingName("Fade far tags");
            if (beacons.getBooleanValueFromSettingName("Render distance only")) {
                max = Math.min(max, AtlasHudEntry.renderDistanceBlocks());
            }
        }
        List<Waypoint> all = new ArrayList<>(visible(level));
        if (waypoints != null) {
            all.addAll(waypoints.unspawnWaypoints(level.dimension()));
        }
        for (Waypoint waypoint : all) {
            if (beacons != null && (beacons.isHidden(waypoint.id()) || !typeShown(beacons, waypoint))) {
                continue;
            }
            BlockPos pos = waypoint.pos();
            double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
            double distance = Math.hypot(x - camera.x, z - camera.z);
            if (distance < min || distance > max) {
                continue;
            }
            float alpha = 1.0F;
            if (fade && distance > max * 0.5) {
                alpha = (float) Math.max(0.3, 1.0 - 0.7 * (distance - max * 0.5) / (max * 0.5));
            }
            int y = waypoint.yKnown() ? pos.getY() : surfaceY(level, pos);
            marked.add(new Marked(waypoint, new Vec3(x, y, z), distance, alpha));
        }
        marked.sort((a, b) -> Double.compare(b.distance(), a.distance()));
        return marked;
    }

    private static boolean typeShown(Beacons beacons, Waypoint waypoint) {
        return beacons.getBooleanValueFromSettingName(switch (waypoint.type()) {
            case DEATH -> "Deaths";
            case PORTAL -> "Portals";
            case LOGOUT -> "Logouts";
            case MANUAL, STASH -> "Waypoints";
        });
    }

    private static int surfaceY(ClientLevel level, BlockPos pos) {
        if (level.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false) == null) {
            return WaypointStore.LEGACY_Y;
        }
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
    }
}
