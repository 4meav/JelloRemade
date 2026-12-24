package com.mentalfrostbyte.jello.ai.dev;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.JelloAi;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.api.QueuedJob;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiAreaScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiGoToScreen;
import org.jspecify.annotations.Nullable;
import net.minecraft.client.Minecraft;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.core.BlockPos;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Jello AI's dev harness (AI-10), driven by the capture runner's {@code ai} command:
 * <ul>
 *   <li>{@code ai fake <state>}: installs {@link AiFakeEngine} in a board state: idle, goto, mining, paused, safety,
 *       stuck, done, guide (Jello Legit where the rules ban bots), guiding (that guide line running, board 26), preview
 *       (a route previewed in the world, board 25), ask / warn (the next start asks the rules question). Paths run from
 *       where the player stands, on the ground.</li>
 *   <li>{@code ai toast stash|arrive|missed}: the engine's stash, "arrived at Home" and "didn't get to Village" events (board 24).</li>
 *   <li>{@code ai atlas goto <x> <z> | menu off | area <x1> <z1> <x2> <z2> | leave}: Jello AI on the open Atlas (boards 16 and
 *       17); see {@code AiAtlasDev}.</li>
 *   <li>{@code ai real}: back to the installed engine (or the idle facade).</li>
 *   <li>{@code ai mob fight|around|away|low|long [plan]}: the engine's message about a mob on the job that runs.</li>
 *   <li>{@code ai open hub}: opens a Jello AI screen.</li>
 *   <li>{@code ai store board|many|offline|empty|unreachable|loading|hold <0..1>|break|real}: the plugin store's made-up list;
 *       {@code ai open store [id]} opens it.</li>
 *   <li>{@code ai reports}: made-up reports and a time away, for the Reports screen and the menu's card; {@code ai place <name> <x>
 *       <y> <z>}: a saved place.</li>
 * </ul>
 */
public final class AiDevHarness {
    private static AiFakeEngine fake;

    private AiDevHarness() {
    }

    /** The job is in this phase ("done"), or its farm at this stage ("storing"): what {@code ai-until} waits for. */
    public static boolean at(String what) {
        AiStatus s = JelloAi.get().status();
        return s.phase().name().equalsIgnoreCase(what) || s.phase() == AiStatus.Phase.RUNNING && s.farming() != null
                && s.farming().stage().name().equalsIgnoreCase(what);
    }

    public static void run(Minecraft mc, String arg) {
        String[] a = arg.trim().split("\\s+");
        switch (a[0]) {
            case "fake" -> fake(mc, a.length > 1 ? a[1] : "idle");
            case "real" -> {
                JelloAi.install(null);
                fake = null;
            }
            case "open" -> open(a.length > 1 ? a[1] : "hub", a.length > 2 ? arg.trim().split("\\s+", 3)[2] : null);
            case "page" -> com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub.go( // ai page <HubPage>: the Jello Hub
                    com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage.valueOf(a[1].toUpperCase(java.util.Locale.ROOT)));
            case "places" -> places();
            case "place" -> WaypointStore.current().add(Waypoint.create(a[1], new BlockPos(Integer.parseInt(a[2]), Integer.parseInt(a[3]),
                    Integer.parseInt(a[4])), AiFakeEngine.OVERWORLD, 0xFF34C759, WaypointIcons.PIN, Waypoint.Type.MANUAL));
            case "webhook" -> com.mentalfrostbyte.jello.ai.report.AiReports.get().setWebhook("https://discord.com/api/webhooks/100000000000000000/"
                    + "NOT-A-REAL-WEBHOOK-".repeat(4)); // a made-up address: a capture run keeps it in memory and never sends
            case "reports" -> AiReportFakes.stage(mc); // the Reports screen's board (r11), with the pictures real jobs here took
            case "pick" -> pick(mc, a);
            case "schem" -> schem(mc, a, arg);
            case "mob" -> mob(mc, a.length > 1 ? a[1] : "fight", a.length > 2);
            case "farmchest" -> { // the farm's chest gets its name, as the boards have it, or the one given
                BlockPos chest = com.mentalfrostbyte.jello.ai.farm.FarmScan.around(mc.player.blockPosition(), 20).nearestChest();
                WaypointStore.current().add(Waypoint.create(a.length > 1 ? arg.trim().split("\\s+", 2)[1] : "Farm chest", chest,
                        AiFakeEngine.OVERWORLD, 0xFFA0692F, WaypointIcons.STASH, Waypoint.Type.STASH));
            }
            case "preview" -> engine0(mc).previewMode = a.length > 1 ? a[1] : "";
            case "elytra" -> {
                if (a.length > 1 && a[1].equals("flying")) { // the Trip strip's flight (r2-t1): Home 1,240 m, cruising
                    flying(mc, a.length > 2 && a[2].equals("stopped")); // "stopped": stopped mid-air, landing first
                } else if (a.length > 2 && a[1].equals("ended")) { // a flight from Jello AI ended: landed | stopped | failed
                    var outcome = com.mentalfrostbyte.jello.ai.api.ElytraFlight.Ending.Outcome.valueOf(a[2].toUpperCase(java.util.Locale.ROOT));
                    String line = switch (outcome) {
                        case LANDED -> "Landed 7 blocks from Village";
                        case STOPPED -> "Autopilot off: you're flying";
                        case FAILED -> "No safe place to land nearby: you're flying";
                    };
                    double left = outcome == com.mentalfrostbyte.jello.ai.api.ElytraFlight.Ending.Outcome.LANDED ? -1 : 186;
                    com.mentalfrostbyte.jello.ai.render.AiToasts.flight(System.nanoTime(), "Village", switch (outcome) {
                        case LANDED -> JobRecord.Outcome.DONE;
                        case STOPPED -> JobRecord.Outcome.STOPPED;
                        case FAILED -> JobRecord.Outcome.FAILED;
                    }, line, left);
                } else {
                    elytra(a.length > 1 && a[1].equals("off") ? arg.trim().split("\\s+", 3).length > 2
                            ? arg.trim().split("\\s+", 3)[2] : "Not ready" : null);
                }
            }
            case "trip" -> com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs.setTripStrip(a.length < 2 || !a[1].equals("off"));
            case "answers" -> { // Settings › Server rules (m08): the board's three example answers
                AiSettings set = JelloAi.get().settings();
                set.setServerAnswer("play.example.net", true);
                set.setServerAnswer("mc.friends.org", false);
                set.setRulesAcknowledged("survival.lan", true);
            }
            case "toast" -> toast(a.length > 1 ? a[1] : "stash");
            case "look" -> com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs.setPathLook(a.length > 1 && a[1].equals("ribbon")
                    ? com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs.PathLook.RIBBON
                    : com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLookPrefs.PathLook.WAYMARKS);
            case "atlas" -> com.mentalfrostbyte.jello.atlas.ui.AiAtlasDev.run(mc, arg.trim().substring(5));
            case "store" -> { // the plugin store with a made-up list: see StoreFake.run
                try {
                    com.mentalfrostbyte.jello.plugin.store.StoreFake.run(arg.trim().substring(6));
                } catch (java.io.IOException e) {
                    throw new IllegalStateException(e);
                }
            }
            case "engine" -> AiEngineDev.run(mc, arg.trim().substring(6)); // b5-ai-engine: the real engine
            default -> throw new UnsupportedOperationException("ai " + a[0]);
        }
    }

    /** {@code ai pick wheel <by>}, {@code ai pick 1|2|both|show|fill [x y z x y z]}: the Area screen open now, its corners set, then its Select, Pick both or Show. */
    private static void pick(Minecraft mc, String[] a) {
        if (a[1].equals("wheel")) { // the mouse wheel over the game, through the event the mouse handler sends
            team.sdhq.eventBus.EventBus.call(new com.mentalfrostbyte.jello.event.impl.game.action.EventMouse(Double.parseDouble(a[2])));
            return;
        }

        if (!(mc.gui.screen() instanceof AiAreaScreen screen)) {
            throw new IllegalStateException("no Area screen");
        }

        int[] v = new int[6];
        for (int i = 0; i < 6 && a.length > 7; i++) {
            v[i] = Integer.parseInt(a[i + 2]);
        }

        BlockPos c1 = a.length > 7 ? new BlockPos(v[0], v[1], v[2]) : null;
        BlockPos c2 = a.length > 7 ? new BlockPos(v[3], v[4], v[5]) : null;
        screen.corners(c1, c2);
        switch (a[1]) {
            case "1", "2" -> com.mentalfrostbyte.jello.ai.render.AiAreaPick.select(screen, Integer.parseInt(a[1]), c1, c2);
            case "both" -> com.mentalfrostbyte.jello.ai.render.AiAreaPick.both(screen);
            case "show" -> com.mentalfrostbyte.jello.ai.render.AiAreaPick.show(screen, c1, c2);
            default -> {
            }
        }
    }

    /** {@code ai schem load <x> <y> <z> <file>}, {@code ai schem build|open|log}: the loaded schematic, for the build job. */
    private static void schem(Minecraft mc, String[] a, String arg) {
        var manager = com.mentalfrostbyte.jello.schematic.SchematicManager.get();
        switch (a[1]) {
            case "load" -> {
                manager.refresh();
                manager.select(arg.trim().split("\\s+", 6)[5], new BlockPos(Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4])));
            }
            case "build" -> com.mojang.logging.LogUtils.getLogger().info("[schem] build started: {}",
                    com.mentalfrostbyte.jello.schematic.build.SchematicBuilder.get().start(manager.activeView(), false));
            // {@code ai schem swap oak spruce}, {@code repeat 2 east 1 [mirror]}, {@code gather}, {@code needs}: as .schematic has them
            case "swap" -> com.mojang.logging.LogUtils.getLogger().info("[schem] {}", com.mentalfrostbyte.jello.schematic.SchematicHelper.get()
                    .swap(a[2], a[3], a.length > 4));
            case "repeat" -> com.mojang.logging.LogUtils.getLogger().info("[schem] {}", com.mentalfrostbyte.jello.schematic.SchematicHelper.get()
                    .repeat(com.mentalfrostbyte.jello.schematic.Repeat.row(net.minecraft.core.Direction.byName(a[3]), Integer.parseInt(a[2]),
                            a.length > 4 ? Integer.parseInt(a[4]) : 0).mirrored(a.length > 5)));
            case "gather" -> com.mojang.logging.LogUtils.getLogger().info("[schem] {}", com.mentalfrostbyte.jello.schematic.SchematicHelper.get().gather());
            case "needs" -> com.mentalfrostbyte.jello.schematic.SchematicHelper.get().whenReady(plan -> plan.rows().forEach(row ->
                    com.mojang.logging.LogUtils.getLogger().info("[schem] needs {} {}: {}", row.need(), row.item(), row.text())));
            case "open" -> mc.gui.setScreen(new com.mentalfrostbyte.jello.gui.impl.jello.schematic.SchematicsHolder(
                    net.minecraft.network.chat.Component.literal("Schematics")));
            case "log" -> com.mojang.logging.LogUtils.getLogger().info("[schem] {} {} job {}", manager.progress(),
                    com.mentalfrostbyte.jello.schematic.build.SchematicBuilder.get().state(), JelloAi.get().status().phase());
            default -> throw new UnsupportedOperationException("ai schem " + a[1]);
        }
    }

    /** The boards' places as waypoints of the capture world (once). */
    private static void places() {
        WaypointStore store = WaypointStore.current();
        Object[][] places = {
                {"Home", 120, 64, -30, 0x3D99F6, WaypointIcons.HOME, Waypoint.Type.MANUAL},
                {"Village", 412, 64, -180, 0x34C759, WaypointIcons.PIN, Waypoint.Type.MANUAL},
                {"Old Mine", -640, 23, 410, 0xF5A524, WaypointIcons.PIN, Waypoint.Type.MANUAL},
                {"Portal (Nether hub)", 96, 70, -12, 0x8E3FE0, WaypointIcons.PORTAL, Waypoint.Type.PORTAL},
                {"Death 14:05", 88, -41, -265, 0xE5534B, WaypointIcons.DEATH, Waypoint.Type.DEATH},
                {"Ravine", 260, 30, -90, 0x14998A, WaypointIcons.PIN, Waypoint.Type.MANUAL},
                {"Storage", 118, 64, -22, 0x3D99F6, WaypointIcons.STASH, Waypoint.Type.STASH},
                {"Cherry grove", 840, 92, 300, 0xE8508F, WaypointIcons.PIN, Waypoint.Type.MANUAL}};
        for (Object[] p : places) {
            String name = (String) p[0];
            if (store.all().stream().noneMatch(w -> w.name().equals(name))) {
                store.add(Waypoint.create(name, new BlockPos((int) p[1], (int) p[2], (int) p[3]), AiFakeEngine.OVERWORLD,
                        0xFF000000 | (int) p[4], (String) p[5], (Waypoint.Type) p[6]));
            }
        }
    }

    private static void open(String what, @Nullable String pick) {
        switch (what) {
            case "hub" -> AiScreens.openHub();
            case "mine" -> AiScreens.mine(AiScreens.hub(null), false);
            case "farm" -> AiScreens.farm(AiScreens.hub(null), false);
            // {@code ai open schematics [swap|repeat|materials]}
            case "schematics" -> Minecraft.getInstance().gui.setScreen(new com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiSchematicsScreen(AiScreens.hub(null))
                    .tab(pick == null ? com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiSchematicsScreen.Tab.PLACE
                            : com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiSchematicsScreen.Tab.valueOf(pick.trim().toUpperCase(java.util.Locale.ROOT))));
            case "farmbox" -> { // Farm setup on Box, with the farm the dev world has
                BlockPos at = Minecraft.getInstance().player.blockPosition();
                AiScreens.edit(AiScreens.hub(null), new JobSpec.Farm(at.offset(-14, -2, 3), at.offset(13, 2, 19),
                        List.of(JobSpec.Crop.WHEAT, JobSpec.Crop.CARROTS), true, null, false, true, ""), false);
            }
            case "queue" -> AiScreens.queue(AiScreens.hub(null));
            case "design" -> AiScreens.design(AiScreens.hub(null));
            case "storage" -> { // {@code ai open storage [room|sort|keep]}
                AiScreens.storage(AiScreens.hub(null));
                if (pick != null && Minecraft.getInstance().gui.screen() instanceof com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiStorageScreen screen) {
                    screen.on(com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiStorageScreen.Tab.valueOf(pick.trim().toUpperCase(java.util.Locale.ROOT)));
                }
            }
            case "reports" -> AiScreens.reports(AiScreens.hub(null));
            case "trade" -> { // "ai open trade buy mending book", "ai open trade sell"
                AiScreens.trade(AiScreens.hub(null), false);
                if (pick != null && Minecraft.getInstance().gui.screen() instanceof com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiTradeScreen screen) {
                    String[] parts = pick.trim().split("\\s+", 2);
                    screen.type(!parts[0].equals("sell"), parts.length > 1 ? parts[1] : "");
                }
            }
            case "settings" -> AiScreens.settings(AiScreens.hub(null), pick == null ? 0 : Integer.parseInt(pick.trim()));
            case "area" -> {
                AiScreens.area(AiScreens.hub(null), false);
                if (Minecraft.getInstance().gui.screen() instanceof AiAreaScreen screen && Minecraft.getInstance().player != null) {
                    BlockPos at = Minecraft.getInstance().player.blockPosition().offset(4, -2, 4);
                    screen.corners(at, at.offset(12, -11, 12));
                }
            }
            case "goto" -> {
                AiScreens.goTo(AiScreens.hub(null), false);
                if (pick != null && Minecraft.getInstance().gui.screen() instanceof AiGoToScreen screen) {
                    for (String part : pick.split("\\|")) {
                        screen.pick(part.trim());
                    }
                }
            }
            case "store" -> { // the plugin store (r01), or one plugin's page (r02): "ai open store jello-seedcracker"
                Minecraft mc = Minecraft.getInstance();
                var store = new com.mentalfrostbyte.jello.gui.impl.jello.store.PluginStoreScreen(null);
                if (pick != null) {
                    store.show(pick.trim());
                }
                mc.gui.setScreen(store);
            }
            case "spotgo" -> { // Spotlight Go to (r2-g7/g8): "ai open spotgo vill|0" types "vill", selects row 0
                String[] parts = pick == null ? new String[]{""} : pick.split("\\|");
                com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs.AiGoToSpotlight.open(parts[0].equals("-") ? "" : parts[0],
                        parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 0);
            }
            default -> throw new UnsupportedOperationException("ai open " + what);
        }
    }

    /** Board 24's other two toasts: a stash trip, then arriving at Home. */
    private static void toast(String what) {
        if (fake == null) {
            return;
        }

        long now = System.currentTimeMillis();
        switch (what) {
            case "stash" -> fake.fireStashed(1652, new JobSpec.Place("Storage", new BlockPos(118, 64, -22), AiFakeEngine.OVERWORLD));
            case "arrive" -> fake.fireFinished(fake.record(AiFakeEngine.place("Home", 120, 64, -30), JobRecord.Outcome.DONE, null,
                    now - 95_000L, now, 120, Map.of(), null));
            case "missed" -> fake.fireFinished(fake.record(AiFakeEngine.place("Village", 412, 64, -180), JobRecord.Outcome.FAILED,
                    above(), now - 95_000L, now, 120, Map.of(), null));
            case "auto" -> fake.fireAutoAnswered(AiChoice.SKIP_THEM, com.mentalfrostbyte.jello.i18n.JelloText.t("ai.farm.autoSkipped",
                    "Stuck for 30 s, so it skips the crops it can't reach until the next round"));
            default -> throw new UnsupportedOperationException("ai toast " + what);
        }
    }

    /** {@code path} with each block set on the ground (the top of the terrain), where that chunk is loaded. */
    static List<BlockPos> ground(Minecraft mc, List<BlockPos> path) {
        if (mc.level == null) {
            return path;
        }

        List<BlockPos> out = new java.util.ArrayList<>(path.size());
        for (BlockPos p : path) {
            int y = mc.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ());
            out.add(y > mc.level.getMinY() + 1 ? new BlockPos(p.getX(), y, p.getZ()) : p);
        }

        return out;
    }

    /** Two wandering lines joined at {@code via}. */
    private static List<BlockPos> through(BlockPos from, BlockPos via, BlockPos to, float wobble) {
        List<BlockPos> path = new java.util.ArrayList<>(AiFakeEngine.line(from, via, wobble, 1));
        List<BlockPos> rest = AiFakeEngine.line(via, to, wobble, 4);
        path.addAll(rest.subList(1, rest.size()));
        return path;
    }

    /**
     * {@code v} with the detail the engine will give (b5-ai-engine's RouteDetail): walking, PLACE where a block to place
     * is under the path, DIG where a block to break is on it, and a time per node at walking speed.
     */
    private static RouteView detailed(RouteView v) {
        List<BlockPos> path = v.path();
        int n = path.size();
        if (n < 2) {
            return v;
        }

        java.util.Set<BlockPos> place = new java.util.HashSet<>(v.toPlace());
        java.util.Set<BlockPos> dig = new java.util.HashSet<>(v.toBreak());
        com.mentalfrostbyte.jello.ai.api.RouteDetail.Move[] moves = new com.mentalfrostbyte.jello.ai.api.RouteDetail.Move[n];
        float[] ticks = new float[n];
        for (int i = 0; i < n; i++) {
            BlockPos at = path.get(i);
            moves[i] = place.contains(at.below()) ? com.mentalfrostbyte.jello.ai.api.RouteDetail.Move.PLACE
                    : dig.contains(at) || dig.contains(at.above()) ? com.mentalfrostbyte.jello.ai.api.RouteDetail.Move.DIG
                    : com.mentalfrostbyte.jello.ai.api.RouteDetail.Move.WALK;
            if (i > 0) {
                double step = Math.sqrt(at.distSqr(path.get(i - 1)));
                ticks[i] = ticks[i - 1] + (float) (step / 4.3 * 20.0) + (moves[i] == com.mentalfrostbyte.jello.ai.api.RouteDetail.Move.WALK ? 0 : 8);
            }
        }

        return new RouteView(v.state(), v.dimension(), path, v.rough(), v.index(), v.toBreak(), v.toPlace(), v.goal(), v.nextDig(),
                v.seenOres(), v.blockedAt(), v.withBreaking(), v.distance(), v.etaTicks(), v.climb(), v.maxDrop(), v.swims(), v.lavaNear(),
                v.planMillis(), v.note(), v.failure(),
                com.mentalfrostbyte.jello.ai.api.RouteDetail.of(moves, ticks, List.of(), List.of()));
    }

    private static com.mentalfrostbyte.jello.ai.api.@org.jspecify.annotations.Nullable ElytraFlight realFlight;

    /**
     * Go to's "Fly there isn't ready" (r2-g3): stands in an autopilot that refuses with {@code reason}; null puts the
     * real one back.
     */
    private static void elytra(@org.jspecify.annotations.Nullable String reason) {
        com.mentalfrostbyte.jello.ai.api.ElytraFlight now = com.mentalfrostbyte.jello.ai.api.ElytraFlight.get();
        if (reason == null) {
            if (realFlight != null) {
                com.mentalfrostbyte.jello.ai.api.ElytraFlight.install(realFlight);
                realFlight = null;
            }

            return;
        }

        if (realFlight == null) {
            realFlight = now;
        }

        com.mentalfrostbyte.jello.ai.api.ElytraFlight.install(new com.mentalfrostbyte.jello.ai.api.ElytraFlight() {
            @Override
            public boolean ready() {
                return false;
            }

            @Override
            public String unavailableReason() {
                return reason;
            }

            @Override
            public com.mentalfrostbyte.jello.ai.api.StartResult flyTo(BlockPos pos, boolean yKnown, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim,
                                     String label) {
                return com.mentalfrostbyte.jello.ai.api.StartResult.refused(reason);
            }

            @Override
            public boolean flying() {
                return false;
            }

            @Override
            public void stop() {
            }
        });
    }

    /**
     * A stand-in autopilot that is flying (for the Trip strip, r2-t1): Home 1,240 m ahead on the player's heading, 0:41
     * left, cruising at Y 186 over ground at most 134, two rough rocket points ahead. {@code ai elytra on} puts the real one back.
     */
    private static void flying(Minecraft mc, boolean stopped) {
        if (realFlight == null) {
            realFlight = com.mentalfrostbyte.jello.ai.api.ElytraFlight.get();
        }

        double x = mc.player == null ? 0.0 : mc.player.getX();
        double z = mc.player == null ? 0.0 : mc.player.getZ();
        double yaw = Math.toRadians(mc.player == null ? 0.0 : mc.player.getYRot());
        double dx = -Math.sin(yaw);
        double dz = Math.cos(yaw);
        double tx = x + dx * 1240.0;
        double tz = z + dz * 1240.0;
        java.util.List<Integer> ground = new java.util.ArrayList<>();
        for (int i = 0; i < 80; i++) {
            ground.add(80 + (int) Math.round(22.0 * Math.sin(i / 6.0) + 14.0 * Math.sin(i / 2.3) + (i > 40 && i < 52 ? 30.0 : 0.0)));
        }

        var view = new com.mentalfrostbyte.jello.ai.api.FlightView(stopped ? com.mentalfrostbyte.jello.ai.api.FlightView.Phase.LAND
                : com.mentalfrostbyte.jello.ai.api.FlightView.Phase.CRUISE, stopped ? com.mentalfrostbyte.jello.ai.api.FlightView.Note.STOPPED
                : com.mentalfrostbyte.jello.ai.api.FlightView.Note.NONE, tx, tz, "Home", null,
                new com.mentalfrostbyte.jello.ai.api.FlightView.Course(com.mentalfrostbyte.jello.ai.api.FlightView.Course.Shape.STRAIGHT, tx, tz,
                        0.0, 0.0, 0.0), 186, 134, 300,
                new com.mentalfrostbyte.jello.ai.api.FlightView.Profile(x, z, dx, dz, 8, ground), 1240.0, 41, 23, 4, 2, 312, 41,
                java.util.List.of(new com.mentalfrostbyte.jello.ai.api.FlightView.RoughRocketPoint(x + dx * 300, z + dz * 300, 300.0),
                        new com.mentalfrostbyte.jello.ai.api.FlightView.RoughRocketPoint(x + dx * 600, z + dz * 600, 600.0),
                        new com.mentalfrostbyte.jello.ai.api.FlightView.RoughRocketPoint(x + dx * 900, z + dz * 900, 900.0)));
        com.mentalfrostbyte.jello.ai.api.ElytraFlight.install(new com.mentalfrostbyte.jello.ai.api.ElytraFlight() {
            @Override
            public boolean ready() {
                return true;
            }

            @Override
            public String unavailableReason() {
                return null;
            }

            @Override
            public com.mentalfrostbyte.jello.ai.api.StartResult flyTo(BlockPos pos, boolean yKnown,
                    net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, String label) {
                return com.mentalfrostbyte.jello.ai.api.StartResult.refused("Flying already");
            }

            @Override
            public boolean flying() {
                return true;
            }

            @Override
            public void stop() {
            }

            @Override
            public com.mentalfrostbyte.jello.ai.api.FlightView view() {
                return view;
            }
        });
    }

    /** The fake engine as it is (no reset), installing it first if needed. */
    private static AiFakeEngine engine0(Minecraft mc) {
        if (fake == null) {
            return engine(mc);
        }

        return fake;
    }

    private static AiFakeEngine engine(Minecraft mc) {
        if (fake == null) {
            fake = new AiFakeEngine();
        }

        JelloAi.install(fake);
        fake.reset();
        fake.origin = mc.player != null ? mc.player.blockPosition() : BlockPos.ZERO;
        return fake;
    }

    private static String above() {
        return com.mentalfrostbyte.jello.i18n.JelloText.t("ai.goto.above", "No way down: stopped {0} blocks above", 86);
    }

    /**
     * What the engine says about a mob now, on the job that runs: "ai mob fight", and "ai mob around plan" while it plans;
     * "ai mob keep" is the stop for low health that gets away from one with a long name, "ai mob noboat" a boat that failed,
     * "ai mob noboatround" one that failed where it keeps out of water, "ai mob back|stash|retry" blocks that came back, a trip to the chest and another try.
     */
    private static void mob(Minecraft mc, String what, boolean planning) {
        AiFakeEngine f = engine0(mc);
        AiStatus s = f.status;
        String name = (what.equals("long") || what.equals("keep") ? net.minecraft.world.entity.EntityTypes.ZOMBIFIED_PIGLIN : net.minecraft.world.entity.EntityTypes.HUSK)
                .getDescription().getString();
        String said = switch (what) {
            case "around" -> com.mentalfrostbyte.jello.i18n.JelloText.t("ai.trip.aroundMob", "Going around a mob");
            case "away", "long" -> com.mentalfrostbyte.jello.i18n.JelloText.t("ai.safety.away", "Getting away: {0}", name);
            case "low" -> com.mentalfrostbyte.jello.i18n.JelloText.t("ai.safety.lowHealthAway", "Low health: getting away first");
            case "keep" -> com.mentalfrostbyte.jello.i18n.JelloText.t("ai.safety.keepAway", "Low health, keeping away: {0}", name);
            case "back" -> com.mentalfrostbyte.jello.i18n.JelloText.t("ai.area.cameBack", "Some blocks came back: digging them again");
            case "stash" -> com.mentalfrostbyte.jello.i18n.JelloText.t("ai.mine.stashTrip", "Inventory full: taking it to {0}", "Storage");
            case "retry" -> com.mentalfrostbyte.jello.i18n.JelloText.t("ai.trip.retry", "{0}: trying again",
                    com.mentalfrostbyte.jello.i18n.JelloText.t("ai.trip.comesBack", "A block keeps coming back"));
            case "noboat" -> com.mentalfrostbyte.jello.i18n.JelloText.t("ai.trip.noBoat", "The boat didn't work, swimming instead");
            case "noboatround" -> com.mentalfrostbyte.jello.i18n.JelloText.t("ai.trip.noBoatRound",
                    "The boat didn't work, looking for a way round");
            default -> com.mentalfrostbyte.jello.i18n.JelloText.t("ai.fight.fighting", "Fighting: {0}", name);
        };
        boolean keep = what.equals("keep");
        f.status = new AiStatus(keep ? AiStatus.Phase.SAFETY_STOP : planning ? AiStatus.Phase.PLANNING : s.phase(), s.jobId(), s.job(), s.engine(),
                s.stepKind(), s.step(), s.steps(), s.etaTicks(), s.distanceLeft(), s.toBreak(), s.toPlace(), s.startedAtMs(), said, s.mining(),
                s.supplies(), keep ? new AiStatus.SafetyStop(AiStatus.SafetyStop.Reason.LOW_HEALTH, null, said) : s.safetyStop(),
                s.stuck(), s.finished(), s.againstRules(), keep ? List.of(AiChoice.RESUME, AiChoice.GO_HOME, AiChoice.STOP) : s.choices(), s.farming());
    }

    private static void fake(Minecraft mc, String state) {
        AiFakeEngine f = engine(mc);
        long now = System.currentTimeMillis();
        BlockPos me = f.origin;
        switch (state) {
            case "idle" -> {
            }
            case "goto" -> {
                JobSpec.GoTo village = AiFakeEngine.place("Village", 412, 64, -180);
                BlockPos goal = me.offset(260, 0, -150);
                List<BlockPos> path = ground(mc, through(me.offset(-110, 0, 40), me, goal, 14.0F));
                int index = AiFakeEngine.line(me.offset(-110, 0, 40), me, 14.0F, 1).size() - 1;
                f.route = detailed(new RouteView(RouteView.State.READY, AiFakeEngine.OVERWORLD, path, List.of(), index,
                        List.of(path.get(index + 20), path.get(index + 21)), List.of(), goal, List.of(), List.of(), null, List.of(),
                        412, 1440, 6, 3, false, false, 40, "Crosses the river at the ford; no drops over 3, no lava within 4.", null));
                f.status = new AiStatus(AiStatus.Phase.RUNNING, 7, village, "Jello AI 1.0", AiStatus.StepKind.SEGMENT, 2, 4, 1440, 287,
                        2, 0, now - 61_000L,
                        "Planned 412 m in 0.04 s. Two leaves block the path at the river; Jello breaks them with your axe. No water, no drops over 3.",
                        null, null, null, null, null, false, List.of());
                f.queue.add(new QueuedJob(8, AiFakeEngine.iron(), now));
                f.queue.add(new QueuedJob(9, AiFakeEngine.place("Home", 120, 64, -30), now));
            }
            case "mining", "paused" -> {
                f.status = mining(state.equals("paused") ? AiStatus.Phase.PAUSED : AiStatus.Phase.RUNNING, now, null, List.of());
                f.route = miningRoute(mc, me);
                f.queue.add(new QueuedJob(8, AiFakeEngine.iron(), now));
                f.queue.add(new QueuedJob(9, AiFakeEngine.place("Home", 120, 64, -30), now));
            }
            case "queue" -> { // board 11: mining now, four jobs next
                f.status = mining(AiStatus.Phase.RUNNING, now, null, List.of());
                JobSpec.Mine iron = AiFakeEngine.iron();
                f.queue.add(new QueuedJob(8, new JobSpec.Mine(iron.blocks(), iron.quantity(), iron.pattern(), iron.y(), iron.branchEvery(),
                        iron.branchLength(), iron.width(), iron.height(), net.minecraft.core.Direction.EAST, iron.keepOtherOres(), iron.rules(),
                        iron.label()), now));
                f.queue.add(new QueuedJob(9, AiFakeEngine.place("Home", 120, 64, -30), now));
                f.queue.add(new QueuedJob(10, new JobSpec.Stash(new JobSpec.Place("Storage", new BlockPos(96, 64, -40), AiFakeEngine.OVERWORLD),
                        "Storage"), now));
                f.queue.add(new QueuedJob(11, new JobSpec.Explore(net.minecraft.core.Direction.NORTH, 2000, "north"), now));
            }
            case "safety" -> {
                AiStatus.SafetyStop stop = new AiStatus.SafetyStop(AiStatus.SafetyStop.Reason.LAVA, new BlockPos(118, -54, -302),
                        "lava flowing into the tunnel");
                f.status = mining(AiStatus.Phase.SAFETY_STOP, now, stop,
                        List.of(AiChoice.SEAL_AND_GO, AiChoice.DIG_AROUND, AiChoice.GO_HOME, AiChoice.STOP));
                f.route = miningRoute(mc, me);
                f.queue.add(new QueuedJob(8, AiFakeEngine.iron(), now));
                f.queue.add(new QueuedJob(9, AiFakeEngine.place("Home", 120, 64, -30), now));
            }
            case "fly" -> { // a Fly job in the air (with "ai elytra flying"): the HUD card offers no N Pause
                JobSpec.Fly home = new JobSpec.Fly(new BlockPos(120, 64, -30), AiFakeEngine.OVERWORLD, true, "Home",
                        com.mentalfrostbyte.jello.ai.api.ElytraFlight.TakeOff.FROM_HERE);
                f.status = new AiStatus(AiStatus.Phase.RUNNING, 12, home, "Jello AI 1.0", AiStatus.StepKind.NONE, 0, 0, 820, 1240, 0, 0,
                        now - 9_000L, null, null, null, null, null, null, false, List.of());
            }
            case "air" -> { // the engine's note on a safety stop: out of air under water, swimming up
                AiStatus.SafetyStop stop = new AiStatus.SafetyStop(AiStatus.SafetyStop.Reason.WATER, me, "Out of air: swimming up");
                f.status = mining(AiStatus.Phase.SAFETY_STOP, now, stop, List.of(AiChoice.RESUME, AiChoice.STOP));
                f.route = miningRoute(mc, me);
            }
            case "short" -> { // a mining job that ended short: 2 of 4 iron ore, none more known nearby
                JobSpec.Mine iron = new JobSpec.Mine(List.of("minecraft:iron_ore", "minecraft:deepslate_iron_ore"), 4,
                        JobSpec.Pattern.NEAREST_KNOWN, 16, 3, 24, 1, 2, null, true, AiFakeEngine.rules(), "4 iron ore");
                Map<String, Integer> loot = new LinkedHashMap<>();
                loot.put("minecraft:raw_iron", 2);
                loot.put("minecraft:coal", 9);
                AiStatus.Mining m = new AiStatus.Mining("minecraft:iron_ore", 2, 4, AiFakeEngine.kept(), 61, 0, 0, 0, 1, 52);
                JobRecord rec = f.record(iron, JobRecord.Outcome.DONE, "No more known iron ore nearby", now - 94_000L, now, 58, loot, m);
                f.history.addFirst(rec);
                f.status = new AiStatus(AiStatus.Phase.DONE, rec.id(), rec.spec(), "Jello AI 1.0", AiStatus.StepKind.NONE, 0, 0, -1, -1,
                        0, 0, rec.startedAtMs(), null, m, null, null, null, rec, false, List.of());
            }
            case "missed" -> { // a trip that ended above its place: the card's last line and the Hub say why
                JobRecord rec = f.record(AiFakeEngine.place("Village", 412, 64, -180), JobRecord.Outcome.FAILED, above(), now - 95_000L, now, 120,
                        Map.of(), null);
                f.history.addFirst(rec);
                f.status = new AiStatus(AiStatus.Phase.DONE, rec.id(), rec.spec(), "Jello AI 1.0", AiStatus.StepKind.NONE, 0, 0, -1, -1,
                        0, 0, rec.startedAtMs(), null, null, null, null, null, rec, false, List.of());
            }
            case "stuck", "stuck-clause", "stuck-next" -> { // "stuck-clause": a translated reason of two parts; the card shows the first
                JobSpec.GoTo mine = new JobSpec.GoTo(new BlockPos(-640, 23, 410), AiFakeEngine.OVERWORLD, true, "Old Mine",
                        JobSpec.Precision.NEAR, 2, true, false);
                BlockPos goal = me.offset(-150, 0, 70);
                BlockPos at = me.offset(-60, 0, 30);
                List<BlockPos> path = ground(mc, AiFakeEngine.line(me, at, 8.0F, 2));
                at = path.getLast();
                List<BlockPos> around = ground(mc, AiFakeEngine.line(at, goal, 10.0F, 5));
                f.route = new RouteView(RouteView.State.FAILED, AiFakeEngine.OVERWORLD, path, List.of(), path.size() - 1, List.of(),
                        List.of(), goal, List.of(), List.of(), at, around, -1, -1, 0, 0, false, false, 60, null, "No way in");
                AiStatus.Stuck stuck = new AiStatus.Stuck(state.equals("stuck") ? "The cave mouth is fenced in." : above(),
                        true, List.of(new AiStatus.Stuck.Attempt(AiStatus.Stuck.Attempt.Kind.AGAIN, 2),
                        new AiStatus.Stuck.Attempt(AiStatus.Stuck.Attempt.Kind.WIDER, 4),
                        new AiStatus.Stuck.Attempt(AiStatus.Stuck.Attempt.Kind.COLUMN, 0)), at, 96);
                f.status = new AiStatus(AiStatus.Phase.STUCK, 11, mine, "Jello AI 1.0", AiStatus.StepKind.NONE, 0, 0, -1, -1, 0, 0,
                        now - 95_000L, null, null, null, null, stuck, null, false,
                        // "stuck-next": as the engine asks with jobs queued behind a Go to
                        List.of(AiChoice.ALLOW_BREAKING, state.equals("stuck-next") ? AiChoice.NEXT_JOB : AiChoice.GUIDE_ME, AiChoice.STOP));
                f.queue.add(new QueuedJob(8, AiFakeEngine.iron(), now));
                f.queue.add(new QueuedJob(9, AiFakeEngine.place("Home", 120, 64, -30), now));
            }
            case "done" -> {
                Map<String, Integer> loot = new LinkedHashMap<>();
                loot.put("minecraft:diamond", 41);
                loot.put("minecraft:raw_iron", 47);
                loot.put("minecraft:raw_gold", 12);
                loot.put("minecraft:redstone", 96);
                loot.put("minecraft:lapis_lazuli", 51);
                loot.put("minecraft:coal", 30);
                loot.put("minecraft:emerald", 2);
                loot.put("minecraft:raw_copper", 64);
                AiStatus.Mining m = new AiStatus.Mining("minecraft:diamond", 41, 32, AiFakeEngine.kept(), 1204, 31, 1, 1, 2, -58);
                JobRecord rec = f.record(AiFakeEngine.diamonds(), JobRecord.Outcome.DONE, null, now - 1_122_000L, now, 640, loot, m);
                f.history.addFirst(rec);
                f.status = new AiStatus(AiStatus.Phase.DONE, rec.id(), rec.spec(), "Jello AI 1.0", AiStatus.StepKind.NONE, 0, 0, -1, -1,
                        0, 0, rec.startedAtMs(), null, m, null, null, null, rec, false, List.of());
            }
            case "farm-preview" -> f.preview(JobSpec.Farm.around(f.origin, 20, List.of(), true, null, false, false, "all crops"));
            case "farm", "farm-replant", "farm-store", "farm-round", "farm-wait", "farm-done", "farm-seeds", "farm-stuck" -> AiFarmFakes.set(mc, f, state, now);
            case "guide" -> {
                f.legit = true;
                f.farm = new Permission(Permission.Value.GUIDE_ONLY, "Hypixel", "Bots are not allowed");
                f.walk = new Permission(Permission.Value.GUIDE_ONLY, "Hypixel", "Bots are not allowed");
                f.mine = new Permission(Permission.Value.OFF, "Hypixel", "Bots are not allowed");
            }
            case "ask" -> {
                f.legit = true;
                f.askNext = Permission.Value.ASK;
            }
            case "guiding" -> { // board 26: the guide line running where the rules ban bots
                f.legit = true;
                f.walk = new Permission(Permission.Value.GUIDE_ONLY, "hypixel.net", "Bots are not allowed");
                f.mine = new Permission(Permission.Value.OFF, "hypixel.net", "Bots are not allowed");
                JobSpec.GoTo village = AiFakeEngine.place("Village", 412, 64, -180);
                BlockPos goal = me.offset(330, 0, -250);
                List<BlockPos> path = ground(mc, AiFakeEngine.line(me, goal, 20.0F, 6));
                f.route = detailed(new RouteView(RouteView.State.READY, AiFakeEngine.OVERWORLD, path, List.of(), 0, List.of(), List.of(), goal,
                        List.of(), List.of(), null, List.of(), 468, 2950, 4, 2, false, false, 30, null, null));
                f.status = new AiStatus(AiStatus.Phase.GUIDING, 31, village, "Guide", AiStatus.StepKind.NONE, 0, 0, 2600, 412, 0, 0,
                        now - 40_000L, null, null, null, null, null, null, false, List.of());
            }
            case "preview" -> { // board 25: a route previewed in the world, a bridge over water
                JobSpec.GoTo village = AiFakeEngine.place("Village", 412, 64, -180);
                BlockPos goal = me.offset(-60, 0, 400);
                List<BlockPos> path = ground(mc, AiFakeEngine.line(me, goal, 12.0F, 3));
                List<BlockPos> bridge = new java.util.ArrayList<>();
                for (int i = 9; i < 16 && i < path.size(); i++) {
                    bridge.add(path.get(i).below());
                }

                BlockPos wall = path.get(Math.min(path.size() - 1, 40));
                f.previewSpec = village;
                f.preview = detailed(new RouteView(RouteView.State.READY, AiFakeEngine.OVERWORLD, path, List.of(), 0, List.of(wall, wall.above()),
                        bridge, goal, List.of(), List.of(), null, List.of(), 412, 2500, 6, 2, false, false, 40,
                        "Bridges the pond; no drops over 3.", null));
            }
            case "warn" -> f.askNext = Permission.Value.WARN;
            case "legit" -> f.legit = true;
            default -> throw new UnsupportedOperationException("ai fake " + state);
        }
    }

    /**
     * Board 21's marks around the player: the face ahead to dig next (the first solid block in the way, the job's tunnel
     * size), and the job's ores within 8 blocks outside that face as seen ores (two blocks on the left wall when there are none).
     */
    private static RouteView miningRoute(Minecraft mc, BlockPos me) {
        net.minecraft.core.Direction facing = mc.player != null ? mc.player.getDirection() : net.minecraft.core.Direction.NORTH;
        net.minecraft.core.Direction left = facing.getCounterClockWise();
        JobSpec.Mine spec = AiFakeEngine.diamonds();
        BlockPos face = me.relative(facing, 4);
        for (int d = 1; d <= 20 && mc.level != null; d++) {
            if (!mc.level.getBlockState(me.relative(facing, d)).isAir()) {
                face = me.relative(facing, d);
                break;
            }
        }

        List<BlockPos> next = new java.util.ArrayList<>();
        for (int up = 0; up < spec.height(); up++) {
            for (int across = 0; across < spec.width(); across++) {
                next.add(face.relative(left.getOpposite(), across).above(up));
            }
        }

        List<BlockPos> ores = new java.util.ArrayList<>();
        if (mc.level != null) {
            for (BlockPos p : BlockPos.betweenClosed(me.offset(-8, -4, -8), me.offset(8, 4, 8))) {
                String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(p).getBlock()).toString();
                if (spec.blocks().contains(id) && !next.contains(p)) {
                    ores.add(p.immutable());
                }
            }
        }

        if (ores.isEmpty()) {
            BlockPos wall = me.relative(facing, 4).relative(left, 2);
            ores = List.of(wall, wall.above());
        }

        return new RouteView(RouteView.State.READY, AiFakeEngine.OVERWORLD, List.of(), List.of(), 0, List.of(), List.of(), null, next,
                ores, null, List.of(), -1, -1, 0, 0, false, false, 20, null, null);
    }

    private static AiStatus mining(AiStatus.Phase phase, long now, AiStatus.SafetyStop stop, List<AiChoice> choices) {
        AiStatus.Mining m = new AiStatus.Mining("minecraft:diamond", 14, 32, AiFakeEngine.kept(), 512, 14, 0,
                phase == AiStatus.Phase.SAFETY_STOP ? 1 : 0, 0, -58);
        return new AiStatus(phase, 21, AiFakeEngine.diamonds(), "Jello AI 1.0", AiStatus.StepKind.BRANCH, 6, 12, -1, -1, 0, 0,
                now - 724_000L, null, m, AiFakeEngine.supplies(), stop, null, null, false, choices);
    }
}
