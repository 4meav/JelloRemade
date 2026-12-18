package com.mentalfrostbyte.jello.gui.impl.jello.baritone;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.Chunk;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathListener;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.schematic.BuildProgress;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.build.SchematicBuilder;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainRunner;
import com.mentalfrostbyte.jello.waypoint.impl.AutoWaypoints;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * The one place lane W2's screens reach the C5/C6 contracts, plus the small formatting helpers every
 * screen shares. If the accessor names change at contracts-v1, only this file changes.
 */
public final class W2Services {
    private static final Minecraft mc = Minecraft.getInstance();

    private W2Services() {
    }

    // ---- contracts ----

    /** C5. Never null: {@code PathingService.UNAVAILABLE} until W1 installs the Baritone backend. */
    public static PathingService pathing() {
        return PathingService.get();
    }

    private static final long FINISHED_SHOWN_MS = 8000L;
    private static @Nullable PathingService listened;
    private static PathStatus lastFinished = PathStatus.IDLE;
    private static long finishedAt;
    /** The service is IDLE the moment a session ends; ARRIVED/FAILED/CANCELLED only reach listeners, so keep the last one. */
    private static final PathListener FINISHED = (previous, current) -> {
        PathStatus.State state = current.state();
        if (state == PathStatus.State.ARRIVED || state == PathStatus.State.FAILED || state == PathStatus.State.CANCELLED) {
            lastFinished = current;
            finishedAt = System.currentTimeMillis();
        } else if (current.isActive()) {
            lastFinished = PathStatus.IDLE;
        }
    };

    /** {@link PathingService#status()} for the Hub: while idle, the session that just ended stays shown for 8 s. */
    public static PathStatus displayStatus() {
        PathingService service = pathing();
        if (service != listened) {
            if (listened != null) {
                listened.removeListener(FINISHED);
            }
            service.addListener(FINISHED);
            listened = service;
        }
        PathStatus live = service.status();
        if (live.state() == PathStatus.State.IDLE && lastFinished.state() != PathStatus.State.IDLE
                && System.currentTimeMillis() - finishedAt < FINISHED_SHOWN_MS) {
            return lastFinished;
        }
        return live;
    }

    /** C6. Never null: an in-memory store until W1 installs the per-world store. */
    public static WaypointStore waypoints() {
        return WaypointStore.current();
    }

    /**
     * The map image around {@code centre}, {@code size} (even) chunks wide: a snapshot, null when no world is loaded.
     * W1's {@code WaypointsManager.getMapImage} (upstream method30003).
     */
    public static @Nullable Chunk mapTile(ChunkPos centre, int size) {
        var manager = Client.getInstance().waypointsManager;
        return manager == null ? null : manager.getMapImage(centre, size);
    }

    /** Changes whenever a chunk image is added or replaced, or the world changes: fetch {@link #mapTile} again. */
    public static int mapRevision() {
        var manager = Client.getInstance().waypointsManager;
        return manager == null ? 0 : manager.getMapRevision();
    }

    /** Chunks whose map image changed after revision {@code since}, into {@code out}; -1 means fetch a whole image. */
    public static int mapChangesSince(int since, long[] out) {
        var manager = Client.getInstance().waypointsManager;
        return manager == null ? -1 : manager.getMapChangesSince(since, out);
    }

    /** One chunk's map image (16x16 RGB, rows along X), or null if not sampled. */
    public static byte @Nullable [] mapChunk(long chunkKey) {
        var manager = Client.getInstance().waypointsManager;
        return manager == null ? null : manager.getMapChunk(chunkKey);
    }

    /** The chunk images of a {@link #mapTile} window (for building the image on another thread); false without a world. */
    public static boolean mapWindow(ChunkPos centre, int size, byte[][] out) {
        var manager = Client.getInstance().waypointsManager;
        return manager != null && manager.collectMapWindow(centre, size, out);
    }

    /** Samples the loaded chunks again so the map re-renders (upstream {@code waypointsManager.field36375.clear()}). */
    public static void refreshMap() {
        var manager = Client.getInstance().waypointsManager;
        if (manager != null) {
            manager.refreshMap();
        }
    }

    /**
     * A Baritone job rather than a goto: mining, following, exploring, farming, clearing, a schematic build or a
     * {@code .b} command. Its goal is already a phrase ("Building Test hut", "Mining 1 block type"). C5 stamps only
     * gotos with their start time and a goal position.
     */
    public static boolean isJob(PathStatus status) {
        return status.isActive() && status.startedAtMs() == 0L && status.goalPos() == null;
    }

    /** Lane SCHEM's progress of the schematic Baritone is building, or null when no build runs or nothing is counted yet. */
    public static @Nullable BuildProgress buildProgress() {
        if (!pathing().isBuilding() || !SchematicBuilder.get().isRunning()) {
            return null;
        }
        BuildProgress progress = SchematicManager.get().progress();
        return progress.total() > 0 ? progress : null;
    }

    public static boolean hasBaritone() {
        return pathing().isAvailable();
    }

    /** The Goto button on a waypoint: "Go back" on a death waypoint (W1's death toast points here), else {@link #gotoLabel()}. */
    public static String gotoLabel(@Nullable Waypoint waypoint) {
        return waypoint != null && waypoint.type() == Waypoint.Type.DEATH ? JelloText.t("pathing.screen.hub.goBack", "Go back") : gotoLabel();
    }

    /** "Goto" with Baritone, "Guide" without (plan section 8 (7)). */
    public static String gotoLabel() {
        return hasBaritone() ? JelloText.t("pathing.screen.w2.goto", "Goto") : JelloText.t("pathing.screen.w2.guide", "Guide");
    }

    /** One-click Goto on a waypoint: NEAR 2 by default, XZ only when Y is unknown (plan section 8 (2)). */
    public static GotoHandle gotoWaypoint(Waypoint waypoint) {
        GotoOptions.Precision precision = waypoint.yKnown() ? GotoOptions.Precision.NEAR : GotoOptions.Precision.XZ_ONLY;
        return pathing().goTo(waypoint, new GotoOptions(precision, 2, false, false, waypoint.name()));
    }

    /** True while the pathing goal is this waypoint (its Goto button turns into Stop). */
    public static boolean isActiveGoal(Waypoint waypoint) {
        PathStatus status = pathing().status();
        return status.isActive() && waypoint.pos().equals(status.goalPos()) && waypoint.dim().equals(status.goalDimension());
    }

    /**
     * Goto on a waypoint, or Stop when it is already the goal; a death waypoint goes back with W1's
     * {@link AutoWaypoints#goBack} (through a portal when it is in the other dimension). Returns the failure reason, or null.
     */
    public static @Nullable String gotoOrStop(Waypoint waypoint) {
        if (isActiveGoal(waypoint)) {
            stopPathing();
            return null;
        }
        GotoHandle handle = waypoint.type() == Waypoint.Type.DEATH ? AutoWaypoints.goBack(waypoint) : gotoWaypoint(waypoint);
        return handle.accepted() ? null : handle.failureReason();
    }

    /** The Stop buttons: ends a running chain (its later steps never run), then stops pathing. */
    public static void stopPathing() {
        ChainRunner.get().cancel(JelloText.t("pathing.screen.chain.stopped", "Stopped"), false);
        pathing().stop();
    }

    /** An accepted handle for starts that report a boolean (follow, mine); cancel stops pathing. */
    public static GotoHandle acceptedHandle() {
        return new GotoHandle() {
            @Override
            public boolean accepted() {
                return true;
            }

            @Override
            public @Nullable String failureReason() {
                return null;
            }

            @Override
            public void cancel() {
                pathing().stop();
            }
        };
    }

    // ---- player and world ----

    public static boolean inWorld() {
        return mc.player != null && mc.level != null;
    }

    public static BlockPos playerPos() {
        return mc.player != null ? mc.player.blockPosition() : BlockPos.ZERO;
    }

    public static ResourceKey<Level> playerDimension() {
        return mc.level != null ? mc.level.dimension() : Level.OVERWORLD;
    }

    public static float playerYaw() {
        return mc.player != null ? mc.player.getYRot() : 0.0F;
    }

    // ---- formatting ----

    public static String dimensionName(@Nullable ResourceKey<Level> dimension) {
        return dimensionName(dimension, true);
    }

    private static String dimensionName(@Nullable ResourceKey<Level> dimension, boolean translate) {
        if (dimension == null) {
            return "";
        } else if (dimension == Level.OVERWORLD) {
            return translate ? JelloText.t("pathing.screen.w2.dim.overworld", "Overworld") : "Overworld";
        } else if (dimension == Level.NETHER) {
            return translate ? JelloText.t("pathing.screen.w2.dim.nether", "Nether") : "Nether";
        } else if (dimension == Level.END) {
            return translate ? JelloText.t("pathing.screen.w2.dim.end", "End") : "End";
        }

        String path = dimension.identifier().getPath().replace('_', ' ');
        return path.isEmpty() ? "?" : Character.toUpperCase(path.charAt(0)) + path.substring(1);
    }

    /** "120 64 -30", or "120 ~ -30" when Y is unknown. */
    public static String formatCoords(BlockPos pos, boolean yKnown) {
        return pos.getX() + " " + (yKnown ? Integer.toString(pos.getY()) : "~") + " " + pos.getZ();
    }

    /** "x 120  y 64  z -30" for the light 14 px detail lines (old rows used "x:120 z:-30"). */
    public static String formatCoordsLabelled(BlockPos pos, boolean yKnown) {
        return yKnown
                ? "x:" + pos.getX() + " y:" + pos.getY() + " z:" + pos.getZ()
                : "x:" + pos.getX() + " z:" + pos.getZ();
    }

    /** 20 ticks a second: "42s", "3:07", "1h 05m"; "–" when unknown. */
    public static String formatEta(double ticks) {
        if (ticks < 0 || Double.isNaN(ticks) || Double.isInfinite(ticks)) {
            return "-";
        }

        long seconds = Math.round(ticks / 20.0);
        if (seconds < 60) {
            return JelloText.t("pathing.screen.w2.eta.seconds", "{0}s", seconds);
        } else if (seconds < 3600) {
            return seconds / 60 + ":" + String.format(Locale.ROOT, "%02d", seconds % 60);
        }

        return JelloText.t("pathing.screen.w2.eta.hours", "{0}h {1}m", seconds / 3600, String.format(Locale.ROOT, "%02d", seconds % 3600 / 60));
    }

    /** "312 m", "4.8 km"; "–" when unknown. */
    public static String formatDistance(double blocks) {
        if (blocks < 0 || Double.isNaN(blocks)) {
            return "-";
        } else if (blocks < 1000) {
            return JelloText.t("pathing.screen.w2.distance.m", "{0} m", Math.round(blocks));
        }

        return JelloText.t("pathing.screen.w2.distance.km", "{0} km", String.format(Locale.ROOT, "%.1f", blocks / 1000.0));
    }

    /** Straight-line distance from the player, with Overworld/Nether conversion; -1 for the End or no world. */
    public static double distanceTo(BlockPos pos, ResourceKey<Level> dimension, boolean yKnown) {
        if (!inWorld()) {
            return -1;
        }

        BlockPos target = convert(pos, dimension, playerDimension());
        if (target == null) {
            return -1;
        }

        BlockPos me = playerPos();
        double dx = target.getX() - me.getX();
        double dz = target.getZ() - me.getZ();
        double dy = yKnown ? target.getY() - me.getY() : 0;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Overworld ↔ Nether conversion with Math.floorDiv (Meteor's truncating "/" is off by one for negatives,
     * plan section 8 (3)). Same dimension returns pos; anything involving another dimension returns null.
     */
    public static @Nullable BlockPos convert(BlockPos pos, ResourceKey<Level> from, ResourceKey<Level> to) {
        if (from == to) {
            return pos;
        } else if (from == Level.OVERWORLD && to == Level.NETHER) {
            return new BlockPos(Math.floorDiv(pos.getX(), 8), pos.getY(), Math.floorDiv(pos.getZ(), 8));
        } else if (from == Level.NETHER && to == Level.OVERWORLD) {
            return new BlockPos(pos.getX() * 8, pos.getY(), pos.getZ() * 8);
        }

        return null;
    }

    /** What Share and Copy put out: "Home: 120 64 -30 (Overworld)". */
    public static String shareText(Waypoint waypoint) {
        return waypoint.name() + ": " + formatCoords(waypoint.pos(), waypoint.yKnown()) + " (" + dimensionName(waypoint.dim(), false) + ")";
    }

    // ---- input parsing ----

    /**
     * Parses "x z", "x y z", "x, y, z" or "x / y / z". "~" means the player's coordinate, "~5" an offset from it.
     * Returns {x, y, z} with y = Integer.MIN_VALUE when it was not given (Y unknown), or null when it does not parse.
     */
    public static int @Nullable [] parseCoords(String text) {
        if (text == null) {
            return null;
        }

        String[] parts = text.trim().replace(",", " ").replace("/", " ").split("\\s+");
        if (parts.length != 2 && parts.length != 3) {
            return null;
        }

        BlockPos me = playerPos();
        Integer x = parseAxis(parts[0], me.getX());
        Integer y = parts.length == 3 ? parseAxis(parts[1], me.getY()) : Integer.valueOf(Integer.MIN_VALUE);
        Integer z = parseAxis(parts[parts.length - 1], me.getZ());
        return x == null || y == null || z == null ? null : new int[]{x, y, z};
    }

    /** One axis: an integer, "~" or "~offset"; null when it does not parse. Also used by the Goto screen's X/Y/Z fields. */
    public static @Nullable Integer parseAxis(String part, int relativeTo) {
        String trimmed = part.trim();
        try {
            if (trimmed.startsWith("~")) {
                return trimmed.length() == 1 ? relativeTo : relativeTo + Integer.parseInt(trimmed.substring(1));
            }

            return Integer.parseInt(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---- clipboard and chat ----

    public static void copyToClipboard(String text) {
        mc.keyboardHandler.setClipboard(text);
    }

    public static String clipboard() {
        String text = mc.keyboardHandler.getClipboard();
        return text == null ? "" : text;
    }

    /** Sends a plain chat line (Share, after the user confirmed the preview). False outside a server connection. */
    public static boolean sendChat(String text) {
        if (mc.getConnection() == null) {
            return false;
        }

        mc.getConnection().sendChat(text);
        return true;
    }
}
