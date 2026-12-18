package com.mentalfrostbyte.jello.pathing.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.RouteOverlay;
import com.mentalfrostbyte.jello.pathing.BuildSpec;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.pathing.PathingSettings;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.MapsScreen;
import com.mentalfrostbyte.jello.module.impl.render.Breadcrumbs;
import com.mentalfrostbyte.jello.module.impl.world.Timeline;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.timeline.TimelineScrubber;
import com.mentalfrostbyte.jello.waypoint.timeline.TimelineEvent;
import com.mentalfrostbyte.jello.waypoint.timeline.TimelineRecorder;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.waypoint.impl.AutoWaypoints;
import com.mentalfrostbyte.jello.waypoint.trail.BreadcrumbTrail;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.input.KeyEvent;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * DEV ONLY (remove before release, like F2's CompatTestScreen): drives the Phase 1 goto check without a person.
 * {@code SIGMA_W1_TEST=goto} creates (or opens) the world {@code w1-test} (survival, peaceful, fixed seed), adds an
 * XZ-only waypoint {@code SIGMA_W1_TEST_DIST} blocks east (default 2000), clicks "Goto" through
 * {@link PathingService}, logs the status every 5 s and saves screenshots to {@code SIGMA_W1_TEST_OUT}.
 * {@code SIGMA_W1_TEST_QUIT=1} closes the game when the goto ends or after {@code SIGMA_W1_TEST_MINUTES} (default 20).
 */
public final class PathingDevHarness {
    private static final String WORLD = "w1-test";
    private static final long SEED = 20261211L;

    private enum Phase { BOOT, JOINING, RUNNING, ENDING, DONE }

    private final int distance = intEnv("SIGMA_W1_TEST_DIST", 2000);
    private final int timeoutTicks = intEnv("SIGMA_W1_TEST_MINUTES", 20) * 60 * 20;
    private final boolean quit = "1".equals(System.getenv("SIGMA_W1_TEST_QUIT"));
    private final Path out;
    private String scenario = "goto";
    private BlockPos buildMin;
    private int trailStep;
    private int stepTicks;
    private BlockPos deathPos;
    private Waypoint timelineWaypoint;
    private BlockPos startPos;
    private Phase phase = Phase.BOOT;
    private int ticks;
    private int phaseTicks;
    private int shots;
    private PathStatus.State finalState;

    private PathingDevHarness(Path out) {
        this.out = out;
    }

    /** Called from WaypointsManager.init(); does nothing unless SIGMA_W1_TEST is set. */
    public static void installIfRequested() {
        String scenario = System.getenv("SIGMA_W1_TEST");
        if (scenario == null || scenario.isBlank()) {
            return;
        }
        String outEnv = System.getenv("SIGMA_W1_TEST_OUT");
        Path out = Path.of(outEnv != null && !outEnv.isBlank() ? outEnv : "w1-test-shots");
        PathingDevHarness harness = new PathingDevHarness(out);
        harness.scenario = scenario.trim();
        ClientTickEvents.END_CLIENT_TICK.register(harness::tick);
        log("installed: scenario=" + scenario + " distance=" + harness.distance + " out=" + out.toAbsolutePath());
    }

    private void tick(Minecraft mc) {
        this.ticks++;
        this.phaseTicks++;
        try {
            switch (this.phase) {
                case BOOT -> this.boot(mc);
                case JOINING -> this.joining(mc);
                case RUNNING -> this.running(mc);
                case ENDING -> this.ending(mc);
                case DONE -> {
                }
            }
        } catch (RuntimeException e) {
            log("harness error: " + e);
            Client.logger.error("[W1 test] harness failed", e);
            this.phase = Phase.DONE;
        }
    }

    private void boot(Minecraft mc) {
        mc.options.pauseOnLostFocus = false; // the run window loses focus while nobody watches; a paused world stops Baritone
        if (mc.level != null || mc.gui.overlay() != null || mc.gui.screen() == null || this.phaseTicks < 40) {
            return;
        }
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE && System.getenv("SIGMA_W1_TEST_MODE") != null) {
            ClientMode mode = ClientMode.valueOf(System.getenv("SIGMA_W1_TEST_MODE"));
            Client.getInstance().setupClient(mode);
            log("client mode " + mode);
        } else if ((this.scenario.equals("render") || this.scenario.equals("trail") || this.scenario.equals("timeline"))
                && Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.JELLO); // the route overlay and the status pill are Jello's
            log("client mode Jello");
        }
        if (mc.getLevelSource().levelExists(WORLD)) {
            log("opening existing world " + WORLD);
            mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.gui.setScreen(new TitleScreen()));
        } else {
            log("creating world " + WORLD + " seed " + SEED);
            LevelSettings settings = new LevelSettings(WORLD, GameType.SURVIVAL,
                    new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(SEED, true, false),
                    WorldPresets::createNormalWorldDimensions, new TitleScreen());
        }
        this.next(Phase.JOINING);
    }

    private void joining(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            this.phaseTicks = 0;
            return;
        }
        if (mc.player.isDeadOrDying()) {
            if (this.phaseTicks == 20) {
                mc.player.respawn(); // an earlier run quit on the death screen
                log("respawned");
            }
            if (this.phaseTicks > 60) {
                this.phaseTicks = 0;
            }
            return;
        }
        if (this.phaseTicks < 100) {
            return; // let chunks and Baritone settle
        }
        if (this.scenario.equals("build") && this.phaseTicks < 160) {
            if (this.phaseTicks == 100) {
                prepareBuild(mc);
            }
            return; // let the teleport and the inventory sync before Baritone looks
        }
        BlockPos feet = mc.player.blockPosition();
        BlockPos target = new BlockPos(feet.getX() + this.distance, WaypointStore.LEGACY_Y, feet.getZ());
        Waypoint waypoint = new Waypoint(UUID.randomUUID(), "W1 test +" + this.distance, target, false, Level.OVERWORLD,
                0xFF36A3FF, WaypointIcons.FLAG, Waypoint.Type.MANUAL, true);
        WaypointStore.current().add(waypoint);
        PathingService service = PathingService.get();
        if ("1".equals(System.getenv("SIGMA_W1_TEST_AUTOWALK")) && Client.getInstance().waypointsManager.getPathing() != null) {
            Client.getInstance().waypointsManager.getPathing().config().setGuideAutoWalk(true);
            log("guide auto-walk on");
        }
        if (this.scenario.equals("trail")) {
            Client.getInstance().moduleManager.getModuleByClass(Breadcrumbs.class).setState(true);
            mc.player.connection.sendCommand("spawnpoint @s ~ ~ ~"); // respawn where the walk starts
            log("Breadcrumbs on, spawn point set at " + feet.toShortString());
        }
        if (this.scenario.equals("timeline")) {
            Client.getInstance().moduleManager.getModuleByClass(Timeline.class).setState(true);
            TimelineRecorder.markOffered();
            this.timelineWaypoint = waypoint;
            this.startPos = feet;
            mc.player.connection.sendCommand("spawnpoint @s ~ ~ ~");
            mc.player.connection.sendCommand("setblock ~ ~ ~2 chest");
            mc.player.connection.sendCommand("item replace block ~ ~ ~2 container.0 with iron_ingot 12");
            mc.player.connection.sendCommand("item replace block ~ ~ ~2 container.1 with bread 5");
            mc.player.connection.sendCommand("item replace block ~ ~ ~2 container.2 with diamond 3");
            log("Timeline on, chest placed at " + feet.offset(0, 0, 2).toShortString());
        }
        log("backend="+ service.backendName() + " available=" + service.isAvailable() + " reason=" + service.unavailableReason());
        log("start " + feet.toShortString() + " -> " + target.getX() + " ~ " + target.getZ());
        boolean accepted;
        if (this.scenario.equals("build")) {
            // CR-SCHEM-1: a 3x1x3 cobblestone pad on the ground three blocks east of the player (open air above).
            BlockPos min = feet.offset(3, 0, -1);
            this.buildMin = min;
            BuildSpec spec = new BuildSpec() {
                @Override
                public BlockPos min() {
                    return min;
                }

                @Override
                public Vec3i size() {
                    return new Vec3i(3, 1, 3);
                }

                @Override
                public BlockState desiredAt(int x, int y, int z) {
                    return Blocks.COBBLESTONE.defaultBlockState();
                }
            };
            accepted = service.buildSchematic("W1 test pad", spec, false);
            log("buildSchematic -> " + accepted + " isBuilding=" + service.isBuilding() + " at " + min.toShortString());
        } else if (this.scenario.equals("timeline")) {
            accepted = true; // timelineSteps opens the chest, then starts the walk
        } else if (this.scenario.equals("cmd")) {
            // A job started outside goTo (D's .b): status() must still report it.
            String command = System.getenv("SIGMA_W1_TEST_CMD") != null ? System.getenv("SIGMA_W1_TEST_CMD") : "goto ~60 ~ ~";
            accepted = service.executeCommand(command);
            log("executeCommand '" + command + "' -> " + accepted);
        } else {
            GotoHandle handle = service.goTo(waypoint, GotoOptions.defaults(waypoint.name()));
            accepted = handle.accepted();
            log("goto accepted=" + handle.accepted() + " failure=" + handle.failureReason());
        }
        service.addListener((previous, current) -> {
            log("state " + previous.state() + " -> " + current.state() + (current.message() != null ? " (" + current.message() + ")" : ""));
            if (!previous.isActive() || current.isActive()) {
                return;
            }
            if (this.finalState == null) {
                this.finalState = previous.state() == PathStatus.State.ARRIVED || previous.state() == PathStatus.State.FAILED
                        || previous.state() == PathStatus.State.CANCELLED ? previous.state() : current.state();
            }
        });
        this.screenshot(mc, "start");
        this.next(accepted ? Phase.RUNNING : Phase.ENDING);
    }

    private void running(Minecraft mc) {
        if (mc.gui.screen() instanceof PauseScreen) {
            mc.gui.setScreen(null);
        }
        PathStatus status = PathingService.get().status();
        if (this.phaseTicks % 100 == 0 && mc.player != null) {
            log(String.format("t=%ds %s %s dist=%.0f progress=%.2f eta=%.0ft path=%d/%d pos=%s msg=%s", this.phaseTicks / 20,
                    status.state(), status.process(), status.distance(), status.progress(), status.etaTicks(), status.pathIndex(),
                    status.pathLength(), mc.player.blockPosition().toShortString(), status.message())
                    + (this.buildMin != null ? " building=" + PathingService.get().isBuilding() : "")
                    + " route=" + PathingService.get().currentPath().size() + " overlay=" + overlay());
        }
        if (this.phaseTicks % 1200 == 0) {
            this.screenshot(mc, "t" + this.phaseTicks / 20 + "s");
        }
        if (this.scenario.equals("render")) {
            this.renderChecks(mc);
        }
        if (this.scenario.equals("trail") && this.trailSteps(mc)) {
            return;
        }
        if (this.scenario.equals("timeline")) {
            this.timelineSteps(mc);
            return;
        }
        if (this.buildMin != null && this.phaseTicks == 100) {
            this.screenshot(mc, "building-5s");
        }
        if (this.buildMin != null && "1".equals(System.getenv("SIGMA_W1_TEST_PAUSE"))) {
            // W2: a paused build must stay in status() (PAUSED with its label), so the pill and Hub keep Resume.
            if (this.phaseTicks == 60) {
                PathingService.get().pause(this);
                log("build paused");
            } else if (this.phaseTicks == 160) {
                PathStatus paused = PathingService.get().status();
                log("after 5s paused: state=" + paused.state() + " process=" + paused.process() + " isBuilding="
                        + PathingService.get().isBuilding() + " isPaused=" + PathingService.get().isPaused());
                PathingService.get().resume(this);
                log("build resumed");
            }
        }
        boolean finished = this.finalState != null || (!status.isActive() && this.phaseTicks > 60);
        if (finished || this.phaseTicks > this.timeoutTicks) {
            if (this.buildMin != null && mc.level != null) {
                int placed = 0;
                for (BlockPos pos : BlockPos.betweenClosed(this.buildMin, this.buildMin.offset(2, 0, 2))) {
                    placed += mc.level.getBlockState(pos).is(Blocks.COBBLESTONE) ? 1 : 0;
                }
                log("build result: " + placed + "/9 cobblestone, isBuilding=" + PathingService.get().isBuilding());
            }
            log("finished: " + (this.finalState != null ? this.finalState : finished ? status.state() : "TIMEOUT")
                    + " after " + this.phaseTicks / 20 + "s at " + (mc.player != null ? mc.player.blockPosition().toShortString() : "?"));
            if (!finished) {
                PathingService.get().stop();
            }
            this.next(Phase.ENDING);
        }
    }

    private void ending(Minecraft mc) {
        if (this.phaseTicks == 20) {
            this.screenshot(mc, "end");
        }
        if (this.phaseTicks > 80) {
            this.next(Phase.DONE);
            if (this.quit) {
                log("quitting");
                mc.stop();
            }
        }
    }

    /**
     * Survival: Baritone needs the blocks in the inventory, and an earlier run may have left the player in a tunnel.
     * On the integrated server's thread: give 64 cobblestone and stand the player on the surface.
     */
    private static void prepareBuild(Minecraft mc) {
        IntegratedServer server = mc.getSingleplayerServer();
        UUID id = mc.player.getUUID();
        if (server == null) {
            return;
        }
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null) {
                return;
            }
            player.getInventory().add(new ItemStack(Items.COBBLESTONE, 64));
            BlockPos at = player.blockPosition();
            int surface = player.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
            player.teleportTo(at.getX() + 0.5, surface, at.getZ() + 0.5);
            log("gave 64 cobblestone, moved to surface y=" + surface);
        });
    }

    /** What lane UX's route overlay draws: planned (Baritone's path) or the straight-line guess, and its point count. */
    private static String overlay() {
        RouteOverlay.Route route = RouteOverlay.current();
        return route == null ? "none" : (route.planned() ? "planned/" : "straight/") + route.points().size();
    }

    /**
     * In Jello with lane UX's route installed, Baritone's own path and goal lines are hidden at runtime only: the
     * settings entries keep showing the user's values, and nothing saves the hidden values.
     */
    private void renderChecks(Minecraft mc) {
        PathingSettings settings = PathingService.get().settings();
        if (settings == null) {
            return;
        }
        PathingSettings.Entry renderPath = entry(settings, "renderPath");
        PathingSettings.Entry renderGoal = entry(settings, "renderGoal");
        switch (this.phaseTicks) {
            case 60 -> log("render: entries renderPath=" + renderPath.value() + " renderGoal=" + renderGoal.value()
                    + " modified=" + renderPath.isModified() + "/" + renderGoal.isModified() + " file=" + renderLines(mc));
            case 80 -> {
                renderGoal.set(false);
                settings.save();
                log("render: user sets renderGoal=false -> entry=" + renderGoal.value() + " modified=" + renderGoal.isModified()
                        + " file=" + renderLines(mc));
            }
            case 100 -> {
                renderGoal.reset();
                settings.save();
                log("render: reset renderGoal -> entry=" + renderGoal.value() + " file=" + renderLines(mc));
            }
            case 120 -> {
                boolean ran = PathingService.get().executeCommand("set renderPath true");
                log("render: .b set renderPath true -> " + ran + " entry=" + renderPath.value() + " file=" + renderLines(mc));
            }
            case 150, 290 -> {
                // freeLook: Baritone steers without turning the camera; face the goal (east) and look down at the route.
                mc.player.setYRot(-90.0F);
                mc.player.setXRot(35.0F);
            }
            case 160 -> this.screenshot(mc, "world-route-8s");
            case 300 -> this.screenshot(mc, "world-route-15s");
            default -> {
            }
        }
    }

    private static PathingSettings.Entry entry(PathingSettings settings, String name) {
        return settings.all().stream().filter(e -> e.name().equals(name)).findFirst().orElseThrow();
    }

    /** The render lines of Baritone's saved settings file (it saves only values that differ from its defaults). */
    private static List<String> renderLines(Minecraft mc) {
        Path file = mc.gameDirectory.toPath().resolve("baritone").resolve("settings.txt");
        try {
            return Files.exists(file) ? Files.readAllLines(file).stream().filter(l -> l.toLowerCase().startsWith("render")).toList() : List.of();
        } catch (java.io.IOException e) {
            return List.of("unreadable: " + e.getMessage());
        }
    }

    /**
     * Breadcrumbs and "Go back": after the walk arrives, look back along the trail, die there, press the death screen's
     * "Go back", and follow the goto back to the death spot. True while this scenario handles the tick.
     */
    private boolean trailSteps(Minecraft mc) {
        if (this.trailStep == 0) {
            if (this.finalState != PathStatus.State.ARRIVED) {
                return false; // still walking out (or failed: the normal end handles it)
            }
            this.trailStep = 1;
            this.stepTicks = 0;
        }
        this.stepTicks++;
        switch (this.trailStep) {
            case 1 -> {
                if (this.stepTicks == 10) {
                    mc.player.setYRot(90.0F); // west, back along the trail
                    mc.player.setXRot(30.0F);
                } else if (this.stepTicks == 20) {
                    log("trail: " + BreadcrumbTrail.points().size() + " points in " + mc.level.dimension().identifier());
                    this.screenshot(mc, "trail");
                } else if (this.stepTicks == 25) {
                    Client.getInstance().guiManager.handleScreen(new MapsScreen()); // the trail on Maps
                } else if (this.stepTicks == 65) {
                    this.screenshot(mc, "maps-trail");
                } else if (this.stepTicks == 75) {
                    mc.gui.setScreen(null);
                } else if (this.stepTicks == 90) {
                    this.deathPos = mc.player.blockPosition();
                    this.finalState = null;
                    mc.player.connection.sendCommand("kill @s");
                    log("killed at " + this.deathPos.toShortString());
                    this.next2(2);
                }
            }
            case 2 -> {
                if (mc.gui.screen() instanceof DeathScreen screen && this.stepTicks == 40) {
                    this.screenshot(mc, "death-screen");
                    Waypoint death = AutoWaypoints.latestDeath();
                    log("death waypoint: " + (death == null ? "none" : death.name() + " at " + death.pos().toShortString()));
                    for (AbstractWidget widget : Screens.getWidgets(screen)) {
                        if (widget instanceof Button button && button.getMessage().getString().equals("Go back")) {
                            button.onPress(new KeyEvent(257, 0, 0, false));
                            log("pressed Go back");
                            this.next2(3);
                            return true;
                        }
                    }
                    log("no Go back button on the death screen");
                    this.next(Phase.ENDING);
                } else if (this.stepTicks > 200) {
                    log("no death screen");
                    this.next(Phase.ENDING);
                }
            }
            case 3 -> {
                if (this.stepTicks % 100 == 0 && mc.player != null) {
                    PathStatus status = PathingService.get().status();
                    log(String.format("go back t=%ds %s %s pos=%s dist to death=%.0f", this.stepTicks / 20, status.state(),
                            status.process(), mc.player.blockPosition().toShortString(), Math.sqrt(mc.player.blockPosition().distSqr(this.deathPos))));
                }
                if (this.finalState != null || this.stepTicks > 20 * 120) {
                    log("go back finished: " + this.finalState + " at " + mc.player.blockPosition().toShortString() + ", "
                            + String.format("%.1f", Math.sqrt(mc.player.blockPosition().distSqr(this.deathPos))) + " blocks from the death spot");
                    this.next(Phase.ENDING);
                }
            }
            default -> {
            }
        }
        return true;
    }

    /**
     * Timeline scrubber shots: open a chest, walk to the waypoint, die there, respawn, then Maps with the scrubber held
     * at the death (its card), the chest's card, and a ×10 replay. The bar uses a 5-minute dev span (devSpan).
     */
    private void timelineSteps(Minecraft mc) {
        this.stepTicks++;
        switch (this.trailStep) {
            case 0 -> {
                if (this.stepTicks == 20) {
                    mc.player.setYRot(0.0F); // south, at the chest
                    mc.player.setXRot(25.0F);
                } else if (this.stepTicks == 30) {
                    if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
                        log("opening " + mc.level.getBlockState(hit.getBlockPos()).getBlock().getName().getString() + " at " + hit.getBlockPos().toShortString());
                    } else {
                        log("not looking at the chest");
                    }
                } else if (this.stepTicks == 60) {
                    log("screen: " + (mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName()));
                    mc.player.closeContainer();
                } else if (this.stepTicks == 80) {
                    GotoHandle handle = PathingService.get().goTo(this.timelineWaypoint, GotoOptions.defaults(this.timelineWaypoint.name()));
                    log("goto accepted=" + handle.accepted());
                    this.next2(1);
                }
            }
            case 1 -> {
                if (this.finalState != null || this.stepTicks > 20 * 120) {
                    log("walk finished: " + this.finalState + " at " + mc.player.blockPosition().toShortString());
                    mc.player.connection.sendCommand("kill @s");
                    this.next2(2);
                }
            }
            case 2 -> {
                if (this.stepTicks == 60 && mc.player.isDeadOrDying()) {
                    mc.player.respawn();
                    log("respawned");
                } else if (this.stepTicks > 60 && !mc.player.isDeadOrDying() && this.stepTicks > 140) {
                    log("timeline: " + TimelineRecorder.points().size() + " points, " + TimelineRecorder.events().size() + " events");
                    for (TimelineEvent event : TimelineRecorder.events()) {
                        log("  event " + event.kind() + " '" + event.label() + "' " + event.detail());
                    }
                    Client.getInstance().guiManager.handleScreen(new MapsScreen());
                    this.next2(3);
                }
            }
            case 3 -> {
                TimelineScrubber scrubber = TimelineScrubber.devLast();
                if (scrubber == null) {
                    if (this.stepTicks > 100) {
                        log("no scrubber");
                        this.next(Phase.ENDING);
                    }
                    return;
                }
                TimelineEvent death = null, chest = null;
                for (TimelineEvent event : TimelineRecorder.events()) {
                    if (event.kind() == TimelineEvent.Kind.DEATH) {
                        death = event;
                    } else if (event.kind() == TimelineEvent.Kind.CONTAINER) {
                        chest = event;
                    }
                }
                long first = chest != null ? chest.t() : System.currentTimeMillis() - 60_000; // this run's walk
                switch (this.stepTicks) {
                    case 20 -> scrubber.devSpan(5 * 60_000L);
                    case 30 -> {
                        if (death != null) {
                            scrubber.devSelect(death);
                        }
                    }
                    case 50 -> {
                        if (death != null) {
                            scrubber.devDrag(death.t() - 4_000);
                        }
                    }
                    case 70 -> this.screenshot(mc, "scrub-death-card");
                    case 80 -> {
                        if (chest != null) {
                            scrubber.devSelect(chest);
                        }
                    }
                    case 110 -> this.screenshot(mc, "chest-card");
                    case 120 -> scrubber.devPlay(first, 1);
                    case 170 -> this.screenshot(mc, "replay-x10");
                    case 200 -> this.next(Phase.ENDING);
                    default -> {
                    }
                }
            }
            default -> {
            }
        }
    }

    private void next2(int step) {
        this.trailStep = step;
        this.stepTicks = 0;
    }

    private void next(Phase phase) {
        this.phase = phase;
        this.phaseTicks = 0;
    }

    private void screenshot(Minecraft mc, String what) {
        String name = String.format("%02d-%s.png", ++this.shots, what);
        Path file = this.out.resolve(name);
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                Files.createDirectories(this.out);
                image.writeToFile(file);
                log("screenshot " + file.toAbsolutePath());
            } catch (Exception e) {
                Client.logger.warn("[W1 test] screenshot failed", e);
            }
        });
    }

    private static int intEnv(String name, int fallback) {
        try {
            String value = System.getenv(name);
            return value == null ? fallback : Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static void log(String message) {
        Client.logger.info("[W1 test] {}", message);
    }
}
