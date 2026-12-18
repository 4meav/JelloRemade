package com.mentalfrostbyte.jello.ai.dev;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.AiStatus;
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
 *       stuck, done, guide (Jello Legit where the rules ban bots), ask / warn (the next start asks the rules question).</li>
 *   <li>{@code ai real}: back to the installed engine (or the idle facade).</li>
 *   <li>{@code ai open hub}: opens a Jello AI screen.</li>
 * </ul>
 */
public final class AiDevHarness {
    private static AiFakeEngine fake;

    private AiDevHarness() {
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
            case "places" -> places();
            default -> throw new UnsupportedOperationException("ai " + a[0]);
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
            case "queue" -> AiScreens.queue(AiScreens.hub(null));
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
                    screen.pick(pick);
                }
            }
            default -> throw new UnsupportedOperationException("ai open " + what);
        }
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
                List<BlockPos> path = AiFakeEngine.line(me.offset(-110, 0, 40), goal, 26.0F, 1);
                int index = path.size() * 38 / 100;
                f.route = new RouteView(RouteView.State.READY, AiFakeEngine.OVERWORLD, path, List.of(), index,
                        List.of(path.get(index + 20), path.get(index + 21)), List.of(), goal, List.of(), List.of(), null, List.of(),
                        412, 1440, 6, 3, false, false, 40, "Crosses the river at the ford; no drops over 3, no lava within 4.", null);
                f.status = new AiStatus(AiStatus.Phase.RUNNING, 7, village, "Jello AI 1.0", AiStatus.StepKind.SEGMENT, 2, 4, 1440, 287,
                        2, 0, now - 61_000L,
                        "Planned 412 m in 0.04 s. Two leaves block the path at the river; Jello breaks them with your axe. No water, no drops over 3.",
                        null, null, null, null, null, false, List.of());
                f.queue.add(new QueuedJob(8, AiFakeEngine.iron(), now));
                f.queue.add(new QueuedJob(9, AiFakeEngine.place("Home", 120, 64, -30), now));
            }
            case "mining", "paused" -> {
                f.status = mining(state.equals("paused") ? AiStatus.Phase.PAUSED : AiStatus.Phase.RUNNING, now, null, List.of());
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
                f.queue.add(new QueuedJob(8, AiFakeEngine.iron(), now));
                f.queue.add(new QueuedJob(9, AiFakeEngine.place("Home", 120, 64, -30), now));
            }
            case "stuck" -> {
                JobSpec.GoTo mine = new JobSpec.GoTo(new BlockPos(-640, 23, 410), AiFakeEngine.OVERWORLD, true, "Old Mine",
                        JobSpec.Precision.NEAR, 2, true, false);
                BlockPos goal = me.offset(-150, 0, 70);
                BlockPos at = me.offset(-60, 0, 30);
                List<BlockPos> path = AiFakeEngine.line(me.offset(40, 0, -10), at, 8.0F, 2);
                List<BlockPos> around = AiFakeEngine.line(at, goal, 10.0F, 5);
                f.route = new RouteView(RouteView.State.FAILED, AiFakeEngine.OVERWORLD, path, List.of(), path.size() - 1, List.of(),
                        List.of(), goal, List.of(), List.of(), at, around, -1, -1, 0, 0, false, false, 60, null, "No way in");
                AiStatus.Stuck stuck = new AiStatus.Stuck("There is no way in without breaking blocks: the mine’s entrance is closed by stone.",
                        true, List.of(new AiStatus.Stuck.Attempt(AiStatus.Stuck.Attempt.Kind.AGAIN, 2),
                        new AiStatus.Stuck.Attempt(AiStatus.Stuck.Attempt.Kind.WIDER, 4),
                        new AiStatus.Stuck.Attempt(AiStatus.Stuck.Attempt.Kind.COLUMN, 0)), at, 96);
                f.status = new AiStatus(AiStatus.Phase.STUCK, 11, mine, "Jello AI 1.0", AiStatus.StepKind.NONE, 0, 0, -1, -1, 0, 0,
                        now - 95_000L, null, null, null, null, stuck, null, false,
                        List.of(AiChoice.ALLOW_BREAKING, AiChoice.GUIDE_ME, AiChoice.STOP));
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
            case "guide" -> {
                f.legit = true;
                f.walk = new Permission(Permission.Value.GUIDE_ONLY, "Hypixel", "Bots are not allowed");
                f.mine = new Permission(Permission.Value.OFF, "Hypixel", "Bots are not allowed");
            }
            case "ask" -> {
                f.legit = true;
                f.askNext = Permission.Value.ASK;
            }
            case "warn" -> f.askNext = Permission.Value.WARN;
            case "legit" -> f.legit = true;
            default -> throw new UnsupportedOperationException("ai fake " + state);
        }
    }

    private static AiStatus mining(AiStatus.Phase phase, long now, AiStatus.SafetyStop stop, List<AiChoice> choices) {
        AiStatus.Mining m = new AiStatus.Mining("minecraft:diamond", 14, 32, AiFakeEngine.kept(), 512, 14, 0,
                phase == AiStatus.Phase.SAFETY_STOP ? 1 : 0, 0, -58);
        return new AiStatus(phase, 21, AiFakeEngine.diamonds(), "Jello AI 1.0", AiStatus.StepKind.BRANCH, 6, 12, -1, -1, 0, 0,
                now - 724_000L, null, m, AiFakeEngine.supplies(), stop, null, null, false, choices);
    }
}
