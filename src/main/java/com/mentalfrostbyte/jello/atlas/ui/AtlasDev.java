package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.atlas.Atlas;
import com.mentalfrostbyte.jello.atlas.data.AtlasSettings;
import com.mentalfrostbyte.jello.atlas.party.AtlasParty;
import com.mentalfrostbyte.jello.atlas.party.DemoPartyFeed;
import com.mentalfrostbyte.jello.atlas.route.RouteSession;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.waypoint.impl.JsonWaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Locale;

/**
 * The {@code atlas …} commands of the screenshot scenarios ({@code debug.capture.CaptureRunner}): set up waypoints,
 * a party, a route and snapshots, and switch boards. Development only.
 */
public final class AtlasDev {
    private static long waitSince;

    private AtlasDev() {
    }

    /**
     * Runs one command.
     *
     * @return false to be asked again next frame (waiting for drawing to finish), true when done
     */
    public static boolean run(Minecraft mc, String line) {
        String[] a = line.trim().split("\\s+");
        Atlas atlas = Atlas.get();
        switch (a[0]) {
            case "open" -> {
                AtlasScreen screen = new AtlasScreen(null);
                mc.gui.setScreen(screen);
                if (a.length > 1) {
                    board(screen, a[1]);
                }
            }
            case "board" -> board(screen(mc), a[1]);
            case "zoom-sweep" -> {
                // zoom-sweep <from> <to> <ms> <label>: eases the zoom from one value to the other and logs the frame times
                if (!sweep(screen(mc), Double.parseDouble(a[1]), Double.parseDouble(a[2]), Long.parseLong(a[3]), a[4])) {
                    return false;
                }
            }
            case "storage" -> {
                if (!StorageDev.run(mc, a)) {
                    return false;
                }
            }
            case "seed" -> {
                if (!SeedDev.run(mc, a)) {
                    return false;
                }
            }
            case "close" -> mc.gui.setScreen(null);
            case "demo" -> AtlasParty.install(new DemoPartyFeed(mc.player.blockPosition()));
            case "member-ping" -> ((DemoPartyFeed) AtlasParty.current()).memberPing(number(a[1]), number(a[2]), 600_000);
            case "waypoint-clear" -> {
                WaypointStore store = WaypointStore.current();
                List.copyOf(store.all()).forEach(w -> store.remove(w.id()));
            }
            case "waypoint" -> {
                // atlas waypoint <name_with_underscores> <x> <y> <z> <rrggbb> <icon> [type] [overworld|nether]
                WaypointStore store = WaypointStore.current();
                Waypoint waypoint = Waypoint.create(a[1].replace('_', ' '), new BlockPos(number(a[2]), number(a[3]), number(a[4])),
                        a.length > 8 ? dimension(a[8]) : Level.OVERWORLD, 0xFF000000 | Integer.parseInt(a[5], 16), a[6],
                        a.length > 7 ? Waypoint.Type.valueOf(a[7].toUpperCase(Locale.ROOT)) : Waypoint.Type.MANUAL);
                store.add(waypoint);
            }
            case "portal" -> {
                // atlas portal <x> <y> <z> <netherX> <netherY> <netherZ>
                WaypointStore store = WaypointStore.current();
                Waypoint over = Waypoint.create("Portal to Nether", new BlockPos(number(a[1]), number(a[2]), number(a[3])),
                        Level.OVERWORLD, 0xFF8E3FE0, "portal", Waypoint.Type.PORTAL);
                Waypoint under = Waypoint.create("Portal to Overworld", new BlockPos(number(a[4]), number(a[5]), number(a[6])),
                        Level.NETHER, 0xFF8E3FE0, "portal", Waypoint.Type.PORTAL);
                store.add(over);
                store.add(under);
                if (store instanceof JsonWaypointStore json) {
                    json.link(over.id(), under.id());
                }
            }
            case "hold-snapshots" -> atlas.holdSnapshots();
            case "snapshot" -> atlas.maybeSnapshot(mc, number(a[1]), true);
            case "snapshot-wait" -> {
                return atlas.snapshots() == null || !atlas.snapshots().busy();
            }
            case "route" -> {
                // atlas route <name> <x> <y> <z> [overworld|nether]; the first starts a route, later ones add stops
                RouteSession route = atlas.route();
                ResourceKey<Level> dim = a.length > 5 ? dimension(a[5]) : Level.OVERWORLD;
                String name = a[1].replace('_', ' ');
                // a saved waypoint of that name brings its own colour, as picking it on the map does
                int color = WaypointStore.current().all().stream().filter(w -> w.name().equals(name))
                        .findFirst().map(Waypoint::color).orElse(Style.accent());
                RouteSession.Stop stop = new RouteSession.Stop(name, dim,
                        new BlockPos(number(a[2]), number(a[3]), number(a[4])), color);
                if (route.isEmpty()) {
                    route.start(atlas.store(), new RouteSession.Stop("Home", mc.level.dimension(), mc.player.blockPosition(), Style.accent()), stop);
                } else {
                    route.add(atlas.store(), stop);
                }
            }
            case "route-clear" -> atlas.route().clear();
            // a goto as the map's Go here starts one: atlas goto <x> <z>
            case "goto" -> com.mentalfrostbyte.jello.pathing.PathingService.get().goTo(new net.minecraft.core.BlockPos(number(a[1]), 64, number(a[2])),
                    mc.level.dimension(), new com.mentalfrostbyte.jello.pathing.GotoOptions(
                            com.mentalfrostbyte.jello.pathing.GotoOptions.Precision.XZ_ONLY, 2, false, false, "Map point"));
            case "goto-stop" -> com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services.stopPathing();
            case "route-wait" -> {
                return !atlas.route().isPlanning();
            }
            case "slice" -> screen(mc).sliceY = a[1].equals("off") ? null : number(a[1]);
            case "layer" -> {
                AtlasSettings settings = atlas.settings();
                boolean on = a[2].equals("on");
                switch (a[1]) {
                    case "biomes" -> settings.biomes = on;
                    case "grid" -> settings.grid = on;
                    case "light" -> settings.light = on;
                    case "players" -> settings.players = on;
                    case "routes" -> settings.routes = on;
                    case "contours" -> settings.contours = on;
                    case "poster-grid" -> settings.posterGrid = on;
                    default -> throw new IllegalArgumentException("unknown layer " + a[1]);
                }
            }
            case "style" -> atlas.settings().style = AtlasSettings.Style.valueOf(a[1].toUpperCase(Locale.ROOT));
            case "area" -> atlas.settings().area = AtlasSettings.Area.valueOf(a[1].toUpperCase(Locale.ROOT));
            case "zoom" -> screen(mc).camera.jumpZoom(Double.parseDouble(a[1]));
            case "center" -> screen(mc).camera.jump(Double.parseDouble(a[1]), Double.parseDouble(a[2]));
            case "select" -> {
                String name = a[1].replace('_', ' ');
                AtlasScreen screen = screen(mc);
                WaypointStore.current().all().stream().filter(w -> w.name().equals(name)).findFirst()
                        .ifPresent(w -> screen.selected = w.id());
            }
            case "menu" -> screen(mc).map.openMenuAt(number(a[1]), number(a[2]));
            case "menu-close" -> screen(mc).closeMenu();
            case "ping" -> {
                AtlasScreen screen = screen(mc);
                screen.ping(new BlockPos(number(a[1]), 70, number(a[2])), screen.dim);
            }
            case "save-poster" -> screen(mc).poster().save();
            case "wait" -> {
                // until tiles, relief and poster have finished drawing (at most 20 s)
                long now = System.currentTimeMillis();
                if (waitSince == 0) {
                    waitSince = now;
                }
                if (now - waitSince < 1200 || now - waitSince < 20_000 && screen(mc).busy()) {
                    return false;
                }
                waitSince = 0;
            }
            default -> throw new UnsupportedOperationException("atlas " + a[0]);
        }
        return true;
    }

    private static long sweepStart;
    private static long sweepLast;
    private static final List<Long> SWEEP = new java.util.ArrayList<>();

    private static boolean sweep(AtlasScreen screen, double from, double to, long ms, String label) {
        long now = System.nanoTime();
        if (sweepStart == 0) {
            sweepStart = sweepLast = now;
            SWEEP.clear();
            screen.camera.jumpZoom(from);
            return false;
        }
        SWEEP.add(now - sweepLast);
        sweepLast = now;
        double t = Math.min(1, (now - sweepStart) / 1.0E6 / ms);
        screen.camera.jumpZoom(from * Math.pow(to / from, t));
        if (t < 1) {
            return false;
        }
        long[] frames = SWEEP.stream().mapToLong(Long::longValue).sorted().toArray();
        double total = (now - sweepStart) / 1.0E6;
        org.apache.logging.log4j.LogManager.getLogger("Jello").info(
                "[atlas] zoom-sweep {}: zoom {} -> {}, {} frames in {} ms ({} fps), p50 {} ms, p95 {} ms, p99 {} ms, max {} ms, "
                        + "frames over 50 ms: {}, heap {} MB", label, from, to, frames.length, Math.round(total),
                Math.round(frames.length / (total / 1000)), ms(frames, 0.5), ms(frames, 0.95), ms(frames, 0.99), ms(frames, 1),
                java.util.Arrays.stream(frames).filter(f -> f > 50_000_000L).count(),
                (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20);
        sweepStart = 0;
        return true;
    }

    private static String ms(long[] sorted, double q) {
        if (sorted.length == 0) {
            return "-";
        }
        long v = sorted[Math.min(sorted.length - 1, (int) Math.floor(q * (sorted.length - 1)))];
        return String.format(Locale.ROOT, "%.1f", v / 1.0E6);
    }

    private static AtlasScreen screen(Minecraft mc) {
        if (mc.gui.screen() instanceof AtlasScreen screen) {
            return screen;
        }
        throw new IllegalStateException("the Atlas is not open");
    }

    private static void board(AtlasScreen screen, String name) {
        if (name.equals("nether")) {
            screen.show(AtlasScreen.Board.HOME);
            screen.showDimension(Level.NETHER);
        } else {
            screen.show(AtlasScreen.Board.valueOf(name.toUpperCase(Locale.ROOT)));
        }
    }

    private static ResourceKey<Level> dimension(String name) {
        return name.equals("nether") ? Level.NETHER : name.equals("end") ? Level.END : Level.OVERWORLD;
    }

    private static int number(String text) {
        return Integer.parseInt(text);
    }
}
