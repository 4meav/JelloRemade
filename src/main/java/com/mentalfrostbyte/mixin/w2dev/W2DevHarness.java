package com.mentalfrostbyte.mixin.w2dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.base.elements.impl.maps.MapFrame;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.MapsScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.MapsHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.W2Services;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainRunner;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainStep;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.ChainTrigger;
import com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain.Routines;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.RouteOverlay;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.UxMapFrame;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.build.SchematicBuilder;
import com.mentalfrostbyte.jello.schematic.dev.SchemDevHarness;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import com.mentalfrostbyte.compat.MouseCompat;

/**
 * TODO(release-remove): lane W2's dev harness (approved by the integrator for Phase 1, removed at the Phase 2 freeze).
 * <p>Does nothing unless {@code SIGMA_W2_TEST} is set. Then, from the client tick, it plays the Phase 1 card with real
 * mouse events through {@link net.minecraft.client.MouseHandler} (move, press, release next tick):
 * picks Jello, creates a flat peaceful world {@code w2dev-HHmmss} in the run directory (older {@code w2dev-} worlds
 * are deleted first), opens Maps, right-clicks the map to create a waypoint, clicks Add, clicks the new row, clicks
 * Goto, opens the Hub from the editor and watches the path, then visits the Goto, Mine and Settings screens and quits.
 * PNGs go to {@code SIGMA_W2_TEST_OUT} (default {@code jello-dev/w2}) as {@code HHmm-what.png}.
 */
public final class W2DevHarness {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_W2_TEST") != null;
    /** SIGMA_W2_TEST=screens plays the second scenario: Hub by its B key, then Goto's tabs, Mine and Settings edits. */
    private static final boolean SCREENS = "screens".equals(System.getenv("SIGMA_W2_TEST"));
    /** One shot of the Hub's "Go back" row for a death waypoint (W1's AutoWaypoints.latestDeath). */
    private static final boolean GOBACK = "goback".equals(System.getenv("SIGMA_W2_TEST"));
    /** Chains: the builder (coach mark, editing), a running chain in the pill and the Hub, the wait and the disconnect countdown. */
    private static final boolean CHAINS = "chains".equals(System.getenv("SIGMA_W2_TEST"));
    /** Chain triggers: the When menu, an armed routine, Inventory full firing Unload (go Home, deposit, go back). */
    private static final boolean TRIGGERS = "triggers".equals(System.getenv("SIGMA_W2_TEST"));
    /** Map polish: the mini-map with the route and an edge arrow, the full map's right-click menu, Layers and a hover card. */
    private static final boolean MAPS = "maps".equals(System.getenv("SIGMA_W2_TEST"));
    /** Frame-time profiling (W2Perf): join, fresh chunks, Jello Maps, the mini-map; without and with the render modules. */
    private static final boolean PERF = W2Perf.ENABLED;
    private static final Path PERF_OUT = Path.of(System.getenv().getOrDefault("SIGMA_W2_PERF_OUT", "run/w2dev-perf"));
    /** The main render, HUD and chunk-scanning modules, on for the second perf pass. */
    private static final String[] PERF_MODULES = {"ChestESP", "ItemESP", "HoleESP", "Tracers", "NameTags", "Search", "XRay", "Blur",
            "TunnelESP", "TrailFinder", "StashFinder", "NewChunks", "Breadcrumbs", "Waypoints", "ActiveMods", "TabGUI", "Coords",
            "Info HUD", "Compass", "KeyStrokes", "MiniMap"};
    private static int perfPass;
    private static String perfWorld = "";
    private static boolean perfDragging;
    private static boolean perfFinished;
    /** The PERF_MODULES (and MiniMap) states before the run, put back at the end: the dev profile is saved on quit. */
    private static final java.util.Map<String, Boolean> perfInitial = new java.util.LinkedHashMap<>();
    private static boolean depositShot;
    private static @Nullable BlockPos chestPos;
    private static boolean waitShot;
    private static final Path OUT = Path.of(System.getenv().getOrDefault("SIGMA_W2_TEST_OUT", "jello-dev/w2"));
    private static final String HUT = "w2dev/hut.schem";
    private static final int TIMEOUT_TICKS = 20 * 60 * (W2Perf.ENABLED ? 16 : 8);
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HHmm");
    /** Optional suffix for the PNG names, e.g. the window size of this run. */
    private static final String TAG = System.getenv().getOrDefault("SIGMA_W2_TEST_TAG", "");

    private static int step;
    private static int wait;
    private static int ticks;
    private static int stepTicks;
    private static @Nullable MouseButtonInfo pendingRelease;
    private static @Nullable KeyEvent pendingKeyRelease;
    /** Typed one char per tick: the verbatim TextField only moves endSelect on the next frame, so two chars in one frame replace each other. */
    private static final StringBuilder pendingText = new StringBuilder();
    private static @Nullable UUID created;
    private static String endState = "";
    private static final Set<UUID> before = new HashSet<>();

    private W2DevHarness() {
    }

    public static void tick(Minecraft mc) {
        if (!ENABLED) {
            return;
        }
        ticks++;
        stepTicks++;
        if (pendingRelease != null) {
            mc.mouseHandler.onButton(mc.getWindow().handle(), pendingRelease, 0);
            pendingRelease = null;
            return;
        }
        if (pendingKeyRelease != null) {
            mc.keyboardHandler.keyPress(mc.getWindow().handle(), 0, pendingKeyRelease);
            pendingKeyRelease = null;
            return;
        }
        if (!pendingText.isEmpty()) {
            mc.keyboardHandler.charTyped(mc.getWindow().handle(), new CharacterEvent(pendingText.charAt(0)));
            pendingText.deleteCharAt(0);
            return;
        }
        if (ticks > TIMEOUT_TICKS) {
            LOGGER.error("[W2 harness] timed out at step {}", step);
            shot(mc, "timeout");
            mc.stop();
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        try {
            run(mc);
        } catch (Throwable t) {
            LOGGER.error("[W2 harness] failed at step {}", step, t);
            shot(mc, "error-step" + step);
            step = 99;
            wait = 40;
        }
    }

    private static void next(int waitTicks) {
        step++;
        stepTicks = 0;
        wait = waitTicks;
        LOGGER.info("[W2 harness] step {}", step);
    }

    private static void run(Minecraft mc) throws IOException {
        switch (step) {
            case 0 -> {
                if (!mc.isGameLoadFinished() || mc.gui.overlay() != null || mc.gui.screen() == null) {
                    return;
                }
                mc.options.pauseOnLostFocus = false;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
                    Client.getInstance().setupClient(ClientMode.JELLO);
                }
                next(40);
            }
            case 1 -> {
                deleteOldWorlds(mc);
                String name = "w2dev-" + LocalTime.now().format(DateTimeFormatter.ofPattern("HHmmss"));
                perfWorld = name;
                LevelSettings settings = new LevelSettings(name, GameType.SURVIVAL,
                        new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(20261211L, false, false),
                        provider -> provider.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(PERF ? WorldPresets.NORMAL : WorldPresets.FLAT).value().createWorldDimensions(),
                        new TitleScreen());
                next(20);
            }
            case 2 -> {
                // In the world, no screen, chunks around and the pathing backend installed (first player tick).
                if (mc.player == null || mc.level == null || mc.gui.screen() != null || stepTicks < 100 || !PathingService.get().isAvailable()) {
                    return;
                }
                LOGGER.info("[W2 harness] pathing backend: {} (available {})", PathingService.get().backendName(), PathingService.get().isAvailable());
                for (Waypoint waypoint : WaypointStore.current().all()) {
                    before.add(waypoint.id());
                }
                if (PERF) {
                    step = 199;
                    next(0);
                    return;
                }
                if (MAPS) {
                    BlockPos me = mc.player.blockPosition();
                    var dim = mc.level.dimension();
                    WaypointStore.current().add(Waypoint.create("Home", me.offset(60, 0, 34), dim, -9240708, "pin", Waypoint.Type.MANUAL));
                    WaypointStore.current().add(Waypoint.create("Village", me.offset(-70, 0, 52), dim, 0xFFE8A33D, "pin", Waypoint.Type.MANUAL));
                    WaypointStore.current().add(Waypoint.create("Death", me.offset(-44, 0, -66), dim, -43691, "pin", Waypoint.Type.DEATH));
                    WaypointStore.current().add(Waypoint.create("Portal", me.offset(130, 0, -58), dim, 0xFF9B6BDB, "pin", Waypoint.Type.PORTAL));
                    var mini = Client.getInstance().moduleManager.getModuleByName("MiniMap");
                    mini.setEnabled(true);
                    var handle = PathingService.get().goTo(me.offset(420, 0, 160), dim, com.mentalfrostbyte.jello.pathing.GotoOptions.defaults("Far camp"));
                    LOGGER.info("[W2 harness] maps: goto accepted {} ({})", handle.accepted(), handle.failureReason());
                    step = 159;
                    next(120);
                    return;
                }
                if (TRIGGERS) {
                    BlockPos me = mc.player.blockPosition();
                    Waypoint home = Waypoint.create("Home", me.offset(12, 0, 6), mc.level.dimension(), -9240708, "pin", Waypoint.Type.MANUAL);
                    WaypointStore.current().add(home);
                    chestPos = home.pos().offset(2, 0, 1);
                    cmd(mc, "setblock " + chestPos.getX() + " " + chestPos.getY() + " " + chestPos.getZ() + " chest");
                    Client.getInstance().moduleManager.getKeyManager().bindScreen("key.keyboard.b", "Baritone Hub");
                    ChainStep goHome = ChainStep.create(ChainStep.Kind.GOTO_WAYPOINT, ChainStep.When.SUCCESS).withTarget(home.id().toString(), "Home");
                    List<ChainStep> unload = List.of(goHome, ChainStep.create(ChainStep.Kind.DEPOSIT, ChainStep.When.SUCCESS),
                            ChainStep.create(ChainStep.Kind.GO_BACK, ChainStep.When.ALWAYS));
                    ChainTrigger full = ChainTrigger.create(ChainTrigger.Kind.INVENTORY_FULL);
                    Routines.put("Unload", unload, full);
                    Routines.put("Low health", List.of(ChainStep.create(ChainStep.Kind.DISCONNECT, ChainStep.When.SUCCESS).withAmount(1)),
                            ChainTrigger.create(ChainTrigger.Kind.HEALTH_BELOW));
                    Routines.put("Diamond run", List.of(goHome, ChainStep.create(ChainStep.Kind.MINE, ChainStep.When.SUCCESS).withAmount(32),
                            ChainStep.create(ChainStep.Kind.GO_BACK, ChainStep.When.ALWAYS)));
                    Routines.setArmed("Unload", true);
                    ChainScreen.setDraft("Unload", full, unload);
                    ChainScreen.open(false);
                    step = 139;
                    next(60);
                    return;
                }
                if (CHAINS) {
                    BlockPos me = mc.player.blockPosition();
                    Waypoint home = Waypoint.create("Home", me.offset(26, 0, 12), mc.level.dimension(), -9240708, "pin", Waypoint.Type.MANUAL);
                    WaypointStore.current().add(home);
                    Client.getInstance().moduleManager.getKeyManager().bindScreen("key.keyboard.b", "Baritone Hub");
                    ChainStep goHome = ChainStep.create(ChainStep.Kind.GOTO_WAYPOINT, ChainStep.When.SUCCESS).withTarget(home.id().toString(), "Home");
                    Routines.put("Home, then log off", List.of(goHome, ChainStep.create(ChainStep.Kind.WAIT, ChainStep.When.SUCCESS).withAmount(5),
                            ChainStep.create(ChainStep.Kind.DISCONNECT, ChainStep.When.SUCCESS)));
                    Routines.put("Diamond run", List.of(goHome, ChainStep.create(ChainStep.Kind.MINE, ChainStep.When.SUCCESS).withAmount(32),
                            ChainStep.create(ChainStep.Kind.GO_BACK, ChainStep.When.ALWAYS)));
                    ChainScreen.setDraft(null, List.of(goHome, ChainStep.create(ChainStep.Kind.MINE, ChainStep.When.SUCCESS),
                            ChainStep.create(ChainStep.Kind.NOTIFY, ChainStep.When.FAILURE),
                            ChainStep.create(ChainStep.Kind.DISCONNECT, ChainStep.When.ALWAYS)));
                    ChainScreen.open(false);
                    step = 119;
                    next(60);
                    return;
                }
                if (GOBACK) {
                    WaypointStore.current().add(Waypoint.create("Death", mc.player.blockPosition().offset(-30, 0, 18), mc.level.dimension(),
                            -43691, "pin", Waypoint.Type.DEATH));
                    Client.getInstance().moduleManager.getKeyManager().bindScreen("key.keyboard.b", "Baritone Hub");
                    pressKey(mc, InputConstants.KEY_B);
                    step = 89;
                    next(40);
                    return;
                }
                if (SCREENS) {
                    // A waypoint for the Goto Waypoint tab; this scenario is about the other screens.
                    WaypointStore.current().add(Waypoint.create("Village", mc.player.blockPosition().offset(40, 0, 25), mc.level.dimension(),
                            -9240708, "pin", Waypoint.Type.MANUAL));
                    // W2-3 binds B only on a fresh config; this run dir's config is older, so bind it like the keybind screen does.
                    Client.getInstance().moduleManager.getKeyManager().bindScreen("key.keyboard.b", "Baritone Hub");
                    pressKey(mc, InputConstants.KEY_B);
                    step = 20;
                    next(40);
                    return;
                }
                // The Maps keybind's path: vanilla shows MapsHolder, Sigma swaps in a host that does not pause the game.
                mc.gui.setScreen(new MapsHolder(Component.literal("Jello Maps")));
                next(40);
            }
            case 3 -> {
                shot(mc, "maps-open");
                MapsScreen maps = (MapsScreen) root();
                MapFrame frame = maps.field21036.field20614;
                int cx = frame.method13271() + frame.getWidthA() / 2;
                int cy = frame.method13272() + frame.getHeightA() / 2;
                click(mc, cx + 150, cy - 60, InputConstants.MOUSE_BUTTON_RIGHT);
                next(20);
            }
            case 4 -> {
                float[] add = mapFrame() instanceof UxMapFrame ux ? ux.menuRowForHarness(1) : null;
                if (add != null) {
                    shot(mc, "map-menu");
                    click(mc, mapFrame().method13271() + add[0], mapFrame().method13272() + add[1], InputConstants.MOUSE_BUTTON_LEFT);
                    wait = 20;
                    return;
                }
                shot(mc, "create-popover");
                clickChild(mc, "addButton");
                next(20);
            }
            case 5 -> {
                for (Waypoint waypoint : WaypointStore.current().all()) {
                    if (!before.contains(waypoint.id())) {
                        created = waypoint.id();
                    }
                }
                if (created == null) {
                    throw new IllegalStateException("Add did not create a waypoint");
                }
                shot(mc, "waypoint-added");
                clickChild(mc, "waypoint " + created);
                next(30);
            }
            case 6 -> {
                shot(mc, "editor");
                clickChild(mc, "goto");
                next(60);
            }
            case 7 -> {
                shot(mc, "goto-started");
                LOGGER.info("[W2 harness] status after Goto: {}", PathingService.get().status());
                clickChild(mc, "hub");
                next(30);
            }
            case 8 -> {
                shot(mc, "hub-mid-path-1");
                next(80);
            }
            case 9 -> {
                shot(mc, "hub-mid-path-2");
                next(0);
            }
            case 10 -> {
                PathStatus status = PathingService.get().status();
                if (status.isActive() && stepTicks < 20 * 90) {
                    return;
                }
                endState = status.state().name().toLowerCase();
                LOGGER.info("[W2 harness] path ended: {}", status);
                next(10);
            }
            case 11 -> {
                shot(mc, "hub-" + endState);
                clickChild(mc, "gotoTile");
                next(40);
            }
            case 12 -> {
                shot(mc, "goto-screen");
                clickChild(mc, "back");
                next(30);
            }
            case 13 -> {
                clickChild(mc, "mineTile");
                next(40);
            }
            case 14 -> {
                shot(mc, "mine-screen");
                clickChild(mc, "back");
                next(30);
            }
            case 15 -> {
                clickChild(mc, "settingsTile");
                next(40);
            }
            case 16 -> {
                shot(mc, "settings-screen");
                next(20);
            }
            // ---- SIGMA_W2_TEST=screens ----
            case 21 -> {
                shot(mc, "s-hub-by-key-b");
                clickChild(mc, "gotoTile");
                next(30);
            }
            case 22 -> {
                clickChild(mc, "coordinates/here");
                next(10);
            }
            case 23 -> {
                shot(mc, "s-goto-use-my-position");
                clickChild(mc, "tabs/tab4");
                next(20);
            }
            case 24 -> {
                clickChild(mc, "direction/direction/chip2");
                next(10);
            }
            case 25 -> {
                shot(mc, "s-goto-direction-east");
                clickChild(mc, "tabs/tab3");
                next(20);
            }
            case 26 -> {
                clickChild(mc, "block/search");
                typeText(mc, "diamond");
                next(20);
            }
            case 27 -> {
                shot(mc, "s-goto-block-search");
                clickChild(mc, "tabs/tab2");
                next(20);
            }
            case 28 -> {
                shot(mc, "s-goto-player-tab");
                clickChild(mc, "tabs/tab1");
                next(20);
            }
            case 29 -> {
                clickChild(mc, "waypoint/list/row0");
                next(10);
            }
            case 30 -> {
                shot(mc, "s-goto-waypoint-picked");
                clickChild(mc, "go");
                next(60);
            }
            case 31 -> {
                shot(mc, "s-hub-going-to-village");
                clickChild(mc, "stop");
                next(10);
            }
            case 32 -> {
                shot(mc, "s-hub-after-stop");
                clickChild(mc, "mineTile");
                step = 49;
                next(30);
            }
            case 50 -> {
                shot(mc, "s-mine-picker-all");
                clickChild(mc, "blocks/textbox");
                next(10);
            }
            case 51 -> {
                typeText(mc, "diamond");
                next(20);
            }
            case 52 -> {
                shot(mc, "s-mine-picker-diamond");
                step = 32;
                next(5);
            }
            case 33 -> {
                clickChild(mc, "quickDiamonds");
                next(5);
            }
            case 34 -> {
                clickChild(mc, "plus");
                next(5);
            }
            case 35 -> {
                clickChild(mc, "plus");
                next(10);
            }
            case 36 -> {
                shot(mc, "s-mine-diamonds-x2");
                clickChild(mc, "mine");
                next(60);
            }
            case 37 -> {
                shot(mc, "s-hub-mining");
                LOGGER.info("[W2 harness] status while mining: {}", PathingService.get().status());
                if (PathingService.get().status().isActive()) {
                    clickChild(mc, "stop");
                }
                next(20);
            }
            case 38 -> {
                clickChild(mc, "settingsTile");
                next(30);
            }
            case 39 -> {
                clickChild(mc, "search");
                typeText(mc, "sprint");
                next(20);
            }
            case 40 -> {
                shot(mc, "s-settings-search-sprint");
                clickChild(mc, "rows/row0/value");
                next(10);
            }
            case 41 -> {
                shot(mc, "s-settings-toggled");
                clickChild(mc, "changedOnly");
                next(30);
            }
            case 42 -> {
                shot(mc, "s-settings-changed-only");
                clickChild(mc, "rows/row0/reset");
                next(30);
            }
            case 43 -> {
                shot(mc, "s-settings-reset");
                markVillage(mc);
                step = 56;
                next(10);
            }
            case 57 -> {
                // the marks went in after the chunks were sampled
                W2Services.refreshMap();
                LOGGER.info("[W2 harness] before Maps opens: in-world route registered {}", routeRegistered());
                next(20);
            }
            case 58 -> {
                mc.gui.setScreen(new MapsHolder(Component.literal("Jello Maps")));
                step = 59;
                next(40);
            }
            // ---- Maps with lane UX's UxMapFrame: pin card, More to the editor, list selection, right-click, zoom, route ----
            case 60 -> {
                shot(mc, "s-maps-ux-open");
                clickPin(mc, village());
                next(30);
            }
            case 61 -> {
                shot(mc, "s-maps-card");
                clickUxButton(mc, "more");
                next(40);
            }
            case 62 -> {
                shot(mc, "s-maps-editor-from-card");
                clickMapEmpty(mc);
                next(20);
            }
            case 63 -> {
                clickChild(mc, "waypoint " + village().id());
                next(40);
            }
            case 64 -> {
                shot(mc, "s-maps-list-select");
                clickMapEmpty(mc);
                next(20);
            }
            case 65 -> {
                MapFrame frame = mapFrame();
                click(mc, frame.method13271() + frame.getWidthA() / 2.0 + 150, frame.method13272() + frame.getHeightA() / 2.0 - 60, InputConstants.MOUSE_BUTTON_RIGHT);
                next(20);
            }
            case 66 -> {
                shot(mc, "s-maps-right-click");
                clickMapEmpty(mc);
                next(10);
            }
            case 67 -> {
                // zoom in around the player, where the Village pin stays in view
                clickUxButton(mc, "recenter");
                next(40);
            }
            case 68 -> {
                clickUxButton(mc, "in");
                next(10);
            }
            case 69 -> {
                clickUxButton(mc, "in");
                next(40);
            }
            case 70 -> {
                shot(mc, "s-maps-zoomed-in");
                clickPin(mc, village());
                next(30);
            }
            case 71 -> {
                clickUxButton(mc, "go");
                next(40);
            }
            case 72 -> {
                shot(mc, "s-maps-route");
                LOGGER.info("[W2 harness] status on the map: {}", PathingService.get().status());
                pressKey(mc, InputConstants.KEY_ESCAPE);
                next(15);
            }
            case 73 -> {
                shot(mc, "s-world-route");
                RouteOverlay.Route route = RouteOverlay.current();
                LOGGER.info("[W2 harness] status in the world: {}; route planned={} points={}", PathingService.get().status(),
                        route == null ? null : route.planned(), route == null ? 0 : route.points().size());
                next(0);
            }
            case 74 -> {
                // W1's end-state events: the goto ends ARRIVED (then IDLE) and the route must go with it
                PathStatus status = PathingService.get().status();
                if (status.isActive() && stepTicks < 20 * 60) {
                    return;
                }
                LOGGER.info("[W2 harness] goto ended: {} (W2Services shows {}); route {}", status, W2Services.displayStatus().state(), RouteOverlay.current());
                next(10);
            }
            case 75 -> {
                shot(mc, "s-world-arrived");
                pressKey(mc, InputConstants.KEY_B);
                next(30);
            }
            case 76 -> {
                shot(mc, "s-hub-arrived");
                pressKey(mc, InputConstants.KEY_ESCAPE);
                next(10);
            }
            // ---- a schematic build through lane SCHEM's builder: the pill and the Hub read it as a build ----
            case 77 -> {
                writeHut(SchematicManager.get().schematicsDir().resolve(HUT));
                cmd(mc, "clear @s", "give @s minecraft:stone_bricks 32", "give @s minecraft:oak_log 8", "give @s minecraft:oak_planks 128",
                        "give @s minecraft:glass 16", "give @s minecraft:dirt 64", "tp @s ~ ~ ~ 0 25");
                next(10);
            }
            case 78 -> {
                SchematicManager manager = SchematicManager.get();
                manager.refresh();
                manager.select(HUT, mc.player.blockPosition().offset(-2, 0, 6));
                manager.changed();
                next(0);
            }
            case 79 -> {
                PlacementView view = SchematicManager.get().activeView();
                if (view == null || view.schematic().blockCount() == 0) {
                    if (stepTicks < 100) {
                        return;
                    }
                    throw new IllegalStateException("The hut did not load");
                }
                if (!SchematicBuilder.get().start(view, false)) {
                    throw new IllegalStateException("Baritone refused the build");
                }
                next(120);
            }
            case 80 -> {
                shot(mc, "s-pill-building");
                PathStatus status = PathingService.get().status();
                LOGGER.info("[W2 harness] building: {}; job {}; progress {}; blur {}", status, W2Services.isJob(status),
                        W2Services.buildProgress(), com.mentalfrostbyte.jello.util.game.render.RenderUtil2.blurActive);
                pressKey(mc, InputConstants.KEY_B);
                next(30);
            }
            case 81 -> {
                shot(mc, "s-hub-building");
                pressKey(mc, InputConstants.KEY_ESCAPE);
                next(10);
            }
            case 82 -> {
                SchematicBuilder.get().pause();
                next(30);
            }
            case 83 -> {
                shot(mc, "s-pill-build-paused");
                LOGGER.info("[W2 harness] build paused: {}; paused {}; building {}; builder {}", PathingService.get().status(),
                        PathingService.get().isPaused(), PathingService.get().isBuilding(), SchematicBuilder.get().state());
                SchematicBuilder.get().stop();
                next(20);
            }
            case 84 -> {
                // leave nothing of the build behind in the shared run directory
                SchematicManager.get().removeActive();
                try {
                    Files.deleteIfExists(SchematicManager.get().schematicsDir().resolve(HUT));
                } catch (IOException e) {
                    LOGGER.warn("[W2 harness] could not delete the test hut", e);
                }
                // SchematicManager saves placements 20 ticks after a change
                next(40);
            }
            case 120 -> {
                shot(mc, "chain-builder-coach");
                ChainScreen screen = (ChainScreen) root();
                screen.dismissCoachForHarness();
                screen.selectIndex(1);
                next(40);
            }
            case 121 -> {
                shot(mc, "chain-builder-edit");
                UxScreens.close();
                Routines.Routine routine = Routines.find("Home, then log off");
                String problem = ChainRunner.get().run(routine.name(), routine.steps());
                LOGGER.info("[W2 harness] chain run: {}", problem == null ? "started" : problem);
                next(70);
            }
            case 122 -> {
                shot(mc, "chain-running-pill");
                pressKey(mc, InputConstants.KEY_B);
                next(40);
            }
            case 123 -> {
                shot(mc, "chain-running-hub");
                pressKey(mc, InputConstants.KEY_ESCAPE);
                next(10);
            }
            case 124 -> {
                // the 5 s wait after arriving, then the countdown
                ChainRunner chain = ChainRunner.get();
                if (!waitShot && chain.stepFraction() > 0.35F) {
                    waitShot = true;
                    shot(mc, "chain-wait");
                }
                if (chain.inCountdown()) {
                    next(30);
                } else if (!chain.isRunning()) {
                    throw new IllegalStateException("The chain ended before its countdown: " + chain.slots().stream().map(s -> s.phrase() + "=" + s.state + "/" + s.note).toList());
                }
            }
            case 125 -> {
                shot(mc, "chain-countdown");
                ChainRunner.get().cancelCountdown();
                LOGGER.info("[W2 harness] countdown cancelled: still in world {}", mc.level != null);
                next(30);
            }
            case 126 -> {
                shot(mc, "chain-cancelled");
                LOGGER.info("[W2 harness] chain slots {}", ChainRunner.get().slots().stream().map(s -> s.phrase() + "=" + s.state + "/" + s.note).toList());
                step = 98;
                next(5);
            }
            // ---- perf (TODO(release-remove)): each pass rejoins, flies into fresh chunks, uses Jello Maps, then the mini-map ----
            case 200 -> {
                if (perfPass == 0) {
                    // uncapped, so frame times show the cost (the dev options cap at 120 with vsync); not saved
                    mc.options.framerateLimit().set(260);
                    mc.options.enableVsync().set(false);
                    mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
                    LOGGER.info("[W2 perf] render distance {}, simulation distance {}, heap max {} MB", mc.options.getEffectiveRenderDistance(),
                            mc.options.simulationDistance().get(), Runtime.getRuntime().maxMemory() >> 20);
                    // the "off" pass: every measured module off, whatever the dev profile has on
                    for (String name : PERF_MODULES) {
                        var module = Client.getInstance().moduleManager.getModuleByName(name);
                        if (module != null) {
                            perfInitial.put(name, module.isEnabled());
                            module.setEnabled(false);
                        }
                    }
                    W2Perf.startRecording();
                    next(200); // warm-up: the spawn area, the JIT
                } else {
                    next(0);
                }
            }
            case 201 -> {
                mc.disconnectFromWorld(Component.literal("W2 perf"));
                next(20);
            }
            case 202 -> {
                if (mc.level != null || mc.getSingleplayerServer() != null) {
                    return;
                }
                LOGGER.info("[W2 perf] rejoining {}", perfWorld);
                mc.createWorldOpenFlows().openWorld(perfWorld, () -> {
                });
                next(0);
            }
            case 203 -> {
                if (mc.player == null || mc.level == null) {
                    return;
                }
                W2Perf.begin(perfLabel("join"));
                next(300);
            }
            case 204 -> {
                W2Perf.end();
                cmd(mc, "gamemode creative");
                W2Perf.begin(perfLabel("teleport+fly"));
                int far = perfPass == 0 ? 40000 : -40000;
                cmd(mc, "tp @s " + far + " 200 " + far);
                next(10);
            }
            case 205 -> {
                perfFly(mc, 1.6, 0.0);
                if (stepTicks >= 500) {
                    W2Perf.end();
                    mc.gui.setScreen(new MapsHolder(Component.literal("Jello Maps")));
                    W2Perf.begin(perfLabel("map"));
                    next(0);
                }
            }
            case 206 -> {
                // the player keeps flying (chunks stream in); every second: zoom out, jump far, zoom in, or a mouse drag
                perfFly(mc, 1.6, 0.0);
                perfMap(mc, stepTicks);
                if (stepTicks >= 480) {
                    W2Perf.end();
                    mc.gui.setScreen(null);
                    var mini = Client.getInstance().moduleManager.getModuleByName("MiniMap");
                    mini.setEnabled(true);
                    W2Perf.begin(perfLabel("minimap"));
                    next(0);
                }
            }
            case 207 -> {
                perfFly(mc, 0.0, 3.0);
                if (stepTicks >= 400) {
                    W2Perf.end();
                    if (perfPass == 0) {
                        Client.getInstance().moduleManager.getModuleByName("MiniMap").setEnabled(false);
                        StringBuilder on = new StringBuilder();
                        for (String name : PERF_MODULES) {
                            var module = Client.getInstance().moduleManager.getModuleByName(name);
                            if (module != null) {
                                module.setEnabled(true);
                                on.append(name).append(' ');
                            }
                        }
                        LOGGER.info("[W2 perf] modules on: {}", on.toString().trim());
                        perfPass = 1;
                        step = 199;
                        next(40);
                    } else {
                        W2Perf.finish(PERF_OUT, TAG.isEmpty() ? "run" : TAG.replace("-", ""));
                        perfFinished = true;
                        perfRestoreModules();
                        step = 98;
                        next(10);
                    }
                }
            }
            case 160 -> {
                LOGGER.info("[W2 harness] maps: route {} goal {}", RouteOverlay.current() == null ? "none"
                        : RouteOverlay.current().points().size() + " points, planned " + RouteOverlay.current().planned(), RouteOverlay.goal());
                shot(mc, "minimap-route");
                mc.gui.setScreen(new MapsHolder(Component.literal("Jello Maps")));
                next(40);
            }
            case 161 -> {
                // the whole route in view: zoomed out, centred between the player and the goal
                UxMapFrame ux = uxFrame();
                ux.view().zoomTo(17, 0, 0);
                ux.view().flyTo(mc.player.getX() + 170, mc.player.getZ() + 60);
                next(50);
            }
            case 162 -> {
                MapFrame frame = mapFrame();
                click(mc, frame.method13271() + frame.getWidthA() / 2.0 - 150, frame.method13272() + frame.getHeightA() / 2.0 + 40,
                        InputConstants.MOUSE_BUTTON_RIGHT);
                next(16);
            }
            case 163 -> {
                shot(mc, "fullmap-route-menu");
                clickMapEmpty(mc);
                next(10);
            }
            case 164 -> {
                UxMapFrame ux = uxFrame();
                ux.view().zoomTo(8, 0, 0);
                ux.recenter();
                next(40);
            }
            case 165 -> {
                clickUxButton(mc, "layers");
                next(12);
            }
            case 166 -> {
                // the first of the test waypoints that is on screen (the player walks while the map is open)
                UxMapFrame ux = uxFrame();
                float[] pin = null;
                for (String name : new String[]{"Home", "Village", "Portal", "Death"}) {
                    float[] at = ux.pinForHarness(named(name).id());
                    if (at != null && at[0] > 40 && at[0] < ux.getWidthA() - 280 && at[1] > 40 && at[1] < ux.getHeightA() - 80) {
                        pin = at;
                        break;
                    }
                }
                if (pin == null) {
                    throw new IllegalStateException("No test pin drawn clear of the controls");
                }
                hover(mc, ux.method13271() + pin[0], ux.method13272() + pin[1]);
                next(20);
            }
            case 167 -> {
                shot(mc, "fullmap-layers-hover");
                pressKey(mc, InputConstants.KEY_ESCAPE);
                next(20);
            }
            case 168 -> {
                var mini = Client.getInstance().moduleManager.getModuleByName("MiniMap");
                ((com.mentalfrostbyte.jello.module.settings.impl.ModeSetting) mini.getSettingMap().get("Shape")).setModeByIndex(1);
                for (String option : new String[]{"North", "Coordinates", "Waypoints"}) {
                    ((com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting) mini.getSettingMap().get(option)).setCurrentValue(true);
                }
                ((com.mentalfrostbyte.jello.module.settings.impl.NumberSetting<?>) mini.getSettingMap().get("Zoom")).setCurrentValue(1.5F);
                next(40);
            }
            case 169 -> {
                shot(mc, "minimap-round");
                PathingService.get().stop();
                step = 98;
                next(10);
            }
            case 140 -> {
                ChainScreen screen = (ChainScreen) root();
                screen.dismissCoachForHarness();
                screen.selectWhenForHarness();
                next(40);
            }
            case 141 -> {
                shot(mc, "trigger-when-menu");
                UxScreens.close();
                next(30);
            }
            case 142 -> {
                // fill the inventory: a pickaxe (kept by Deposit), then 35 stacks of blocks
                LOGGER.info("[W2 harness] backpack full before: {}", backpackFull(mc));
                String[] blocks = {"cobblestone", "dirt", "gravel", "andesite", "diorite", "granite", "cobbled_deepslate"};
                cmd(mc, "give @s diamond_pickaxe");
                for (int i = 0; i < 35; i++) {
                    cmd(mc, "give @s " + blocks[i % blocks.length] + " 64");
                }
                next(5);
            }
            case 143 -> {
                // wait for the trigger, then let the pill settle in
                if (ChainRunner.get().triggerReason() != null) {
                    LOGGER.info("[W2 harness] trigger fired: {} running {}", ChainRunner.get().triggerReason(), ChainRunner.get().name());
                    next(18);
                } else if (stepTicks > 200) {
                    throw new IllegalStateException("Inventory full did not fire (backpack full " + backpackFull(mc) + ")");
                }
            }
            case 144 -> {
                shot(mc, "trigger-fired-pill");
                next(5);
            }
            case 145 -> {
                // the chest open mid-deposit, then the chain to its end
                ChainRunner chain = ChainRunner.get();
                if (!depositShot && "Depositing".equals(chain.stepTitle()) && stepTicks > 0) {
                    depositShot = true;
                    wait = 8;
                    shot(mc, "trigger-deposit");
                    return;
                }
                if (!chain.isRunning()) {
                    LOGGER.info("[W2 harness] chain slots {}", chain.slots().stream().map(s -> s.phrase() + "=" + s.state + "/" + s.note).toList());
                    LOGGER.info("[W2 harness] backpack full after: {}; chest {}", backpackFull(mc), chestCount(mc));
                    next(20);
                } else if (stepTicks > 20 * 90) {
                    throw new IllegalStateException("Unload did not finish: " + chain.slots().stream().map(s -> s.phrase() + "=" + s.state + "/" + s.note).toList());
                }
            }
            case 146 -> {
                shot(mc, "trigger-finished");
                pressKey(mc, InputConstants.KEY_B);
                next(30);
            }
            case 147 -> {
                // the Hub's Routines tab, with Unload's switch on
                CustomGuiScreen recent = findDeep(root(), "recent");
                if (recent != null) {
                    try {
                        Field tab = recent.getClass().getDeclaredField("routines");
                        tab.setAccessible(true);
                        tab.setBoolean(recent, true);
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(e);
                    }
                }
                next(20);
            }
            case 148 -> {
                shot(mc, "trigger-hub-routines");
                pressKey(mc, InputConstants.KEY_ESCAPE);
                step = 98;
                next(10);
            }
            case 90 -> {
                shot(mc, "goback-hub");
                LOGGER.info("[W2 harness] latest death {}", com.mentalfrostbyte.jello.waypoint.impl.AutoWaypoints.latestDeath());
                step = 98;
                next(5);
            }
            default -> {
                if (PERF && step == 99 && !perfFinished) {
                    perfRestoreModules();
                    W2Perf.end();
                    W2Perf.finish(PERF_OUT, "failed");
                }
                LOGGER.info("[W2 harness] done, quitting");
                Routines.deleteDevFile();
                mc.stop();
                step = 100;
                wait = Integer.MAX_VALUE;
            }
        }
    }

    private static void perfRestoreModules() {
        perfInitial.forEach((name, enabled) -> {
            var module = Client.getInstance().moduleManager.getModuleByName(name);
            if (module != null && module.isEnabled() != enabled) {
                module.setEnabled(enabled);
            }
        });
    }

    private static String perfLabel(String what) {
        return (perfPass == 0 ? "off " : "on  ") + what;
    }

    /** Flies at a fixed speed in blocks per tick (creative, no collisions), at y 200. */
    private static void perfFly(Minecraft mc, double dx, double dz) {
        var player = mc.player;
        if (player == null) {
            return;
        }
        player.getAbilities().flying = true;
        player.setDeltaMovement(0.0, 0.0, 0.0);
        player.setPos(player.getX() + dx, 200.0, player.getZ() + dz);
    }

    /** One second of map use per phase: zoom out fully, jump 300 blocks away, zoom in, a mouse drag across the map. */
    private static void perfMap(Minecraft mc, int t) {
        if (!(mc.gui.screen() instanceof MapsHolder) || !(root() instanceof MapsScreen)) {
            return;
        }
        UxMapFrame ux = uxFrame();
        MapFrame frame = mapFrame();
        double cx = frame.method13271() + frame.getWidthA() / 2.0, cy = frame.method13272() + frame.getHeightA() / 2.0;
        int phase = t / 20 % 4, at = t % 20;
        long handle = mc.getWindow().handle();
        MouseButtonInfo left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
        switch (phase) {
            case 0 -> {
                if (at == 0) {
                    ux.view().zoomTo(33, 0, 0);
                }
            }
            case 1 -> {
                if (at == 0) {
                    double angle = t * 0.7;
                    ux.view().flyTo(mc.player.getX() + Math.cos(angle) * 300, mc.player.getZ() + Math.sin(angle) * 300);
                }
            }
            case 2 -> {
                if (at == 0) {
                    ux.view().zoomTo(8, 0, 0);
                }
            }
            default -> {
                if (at == 0) {
                    mc.mouseHandler.onMove(handle, cx, cy, 0.0, 0.0);
                    mc.mouseHandler.onButton(handle, left, 1);
                    perfDragging = true;
                } else if (at < 15 && perfDragging) {
                    double x = cx - at * 24, y = cy - at * 10;
                    mc.mouseHandler.onMove(handle, x, y, 0.0, 0.0);
                    if (MouseCompat.xpos(mc.mouseHandler) != x || MouseCompat.ypos(mc.mouseHandler) != y) {
                        setCursor(mc, x, y);
                    }
                } else if (perfDragging) {
                    mc.mouseHandler.onButton(handle, left, 0);
                    perfDragging = false;
                }
            }
        }
    }

    private static boolean backpackFull(Minecraft mc) {
        var inventory = mc.player.getInventory();
        for (int i = 9; i < 36; i++) {
            if (inventory.getNonEquipmentItems().get(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** Stacks in the test chest, read on the integrated server (dev harness only). */
    private static String chestCount(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        if (server == null || chestPos == null) {
            return "?";
        }
        var level = server.getLevel(mc.level.dimension());
        if (level == null || !(level.getBlockEntity(chestPos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest)) {
            return "no chest";
        }
        int stacks = 0;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            if (!chest.getItem(i).isEmpty()) {
                stacks++;
            }
        }
        return stacks + " stacks";
    }

    private static @Nullable CustomGuiScreen findDeep(CustomGuiScreen parent, String name) {
        for (CustomGuiScreen child : parent.getChildren()) {
            if (name.equals(child.getName())) {
                return child;
            }
            CustomGuiScreen found = findDeep(child, name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    // ---- input ----

    private static CustomGuiScreen root() {
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host == null || host.getRoot() == null) {
            throw new IllegalStateException("No Sigma screen is open");
        }
        return host.getRoot();
    }

    /** Clicks the centre of the first visible element at {@code path} ("tabs/tab1": "tab1" inside "tabs"). */
    private static void clickChild(Minecraft mc, String name) {
        CustomGuiScreen element = root();
        for (String part : name.split("/")) {
            element = element == null ? null : find(element, part);
        }
        if (element == null) {
            throw new IllegalStateException("No element named '" + name + "' on " + root().getClass().getSimpleName());
        }
        click(mc, element.method13271() + element.getWidthA() / 2.0, element.method13272() + element.getHeightA() / 2.0, InputConstants.MOUSE_BUTTON_LEFT);
    }

    private static @Nullable CustomGuiScreen find(CustomGuiScreen parent, String name) {
        for (CustomGuiScreen child : parent.getChildren()) {
            if (!child.isSelfVisible()) {
                continue;
            }
            if (name.equals(child.getName())) {
                return child;
            }
            CustomGuiScreen found = find(child, name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /** A real key press through vanilla's handler (Sigma's key dispatch hooks it); released on the next tick. */
    private static void pressKey(Minecraft mc, int key) {
        KeyEvent event = new KeyEvent(key, 0, 0, false);
        mc.keyboardHandler.keyPress(mc.getWindow().handle(), 1, event);
        pendingKeyRelease = event;
        LOGGER.info("[W2 harness] key {}", key);
    }

    private static void typeText(Minecraft mc, String text) {
        pendingText.append(text);
    }

    /** Moves the real cursor state, presses now, releases on the next tick. */
    private static void click(Minecraft mc, double x, double y, int button) {
        long handle = mc.getWindow().handle();
        mc.mouseHandler.onMove(handle, x, y, 0.0, 0.0);
        if (MouseCompat.xpos(mc.mouseHandler) != x || MouseCompat.ypos(mc.mouseHandler) != y) {
            setCursor(mc, x, y);
        }
        MouseButtonInfo info = new MouseButtonInfo(button, 0);
        mc.mouseHandler.onButton(handle, info, 1);
        pendingRelease = info;
        LOGGER.info("[W2 harness] click {} at {},{}", button, (int) x, (int) y);
    }

    // ---- lane UX's map (private members read by reflection: dev harness only) ----

    private static Waypoint village() {
        return WaypointStore.current().all().stream().filter(w -> w.name().equals("Village")).findFirst()
                .orElseThrow(() -> new IllegalStateException("No Village waypoint"));
    }

    private static MapFrame mapFrame() {
        return ((MapsScreen) root()).field21036.field20614;
    }

    private static UxMapFrame uxFrame() {
        if (mapFrame() instanceof UxMapFrame ux) {
            return ux;
        }
        throw new IllegalStateException("The map is not lane UX's UxMapFrame");
    }

    /** Left-clicks the frame's left edge, clear of pins, popovers and controls (closes the card and popovers). */
    private static void clickMapEmpty(Minecraft mc) {
        MapFrame frame = mapFrame();
        click(mc, frame.method13271() + 40, frame.method13272() + frame.getHeightA() / 2.0, InputConstants.MOUSE_BUTTON_LEFT);
    }

    private static void clickUxButton(Minecraft mc, String name) {
        UxMapFrame ux = uxFrame();
        float[] c = ux.buttonCentreForHarness(name);
        if (c == null) {
            throw new IllegalStateException("No map button '" + name + "'");
        }
        click(mc, ux.method13271() + c[0], ux.method13272() + c[1], InputConstants.MOUSE_BUTTON_LEFT);
    }

    private static void clickPin(Minecraft mc, Waypoint waypoint) {
        UxMapFrame ux = uxFrame();
        float[] c = ux.pinForHarness(waypoint.id());
        if (c == null) {
            throw new IllegalStateException("No pin drawn for " + waypoint.name());
        }
        click(mc, ux.method13271() + c[0], ux.method13272() + c[1], InputConstants.MOUSE_BUTTON_LEFT);
    }

    /** Moves the cursor without a click (hover states). */
    private static void hover(Minecraft mc, double x, double y) {
        mc.mouseHandler.onMove(mc.getWindow().handle(), x, y, 0.0, 0.0);
        if (MouseCompat.xpos(mc.mouseHandler) != x || MouseCompat.ypos(mc.mouseHandler) != y) {
            setCursor(mc, x, y);
        }
    }

    private static Waypoint named(String name) {
        return WaypointStore.current().all().stream().filter(w -> w.name().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalStateException("No " + name + " waypoint"));
    }

    /**
     * Marks the Village waypoint in the terrain so the map shows whether the tiles and the pins line up: a cobblestone
     * cross centred on it, and a water pool 12 blocks east, 8 blocks north. The world is a throwaway superflat one.
     */
    private static void markVillage(Minecraft mc) {
        var pos = village().pos();
        int x = pos.getX(), y = pos.getY() - 1, z = pos.getZ();
        cmd(mc,
                "fill " + (x - 7) + " " + y + " " + z + " " + (x + 7) + " " + y + " " + z + " cobblestone",
                "fill " + x + " " + y + " " + (z - 7) + " " + x + " " + y + " " + (z + 7) + " cobblestone",
                "fill " + (x + 12) + " " + y + " " + (z - 14) + " " + (x + 20) + " " + y + " " + (z - 8) + " water");
        LOGGER.info("[W2 harness] marked the Village at {} {} {}", x, y, z);
    }

    /** Runs commands as the player, on the integrated server's thread. */
    private static void cmd(Minecraft mc, String... commands) {
        var server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) {
            throw new IllegalStateException("No integrated server");
        }
        String player = mc.player.getGameProfile().name();
        for (String command : commands) {
            server.execute(() -> {
                var target = server.getPlayerList().getPlayerByName(player);
                var source = target != null ? target.createCommandSourceStack() : server.createCommandSourceStack();
                server.getCommands().performPrefixedCommand(source.withSuppressedOutput(), command);
            });
        }
    }

    /** Lane SCHEM's 5 x 4 x 5 "Test hut" (Sponge v3), written by its dev harness's own writer (dev harness only). */
    private static void writeHut(Path file) {
        try {
            Method write = SchemDevHarness.class.getDeclaredMethod("writeHut", Path.class);
            write.setAccessible(true);
            write.invoke(null, file);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot write the test hut", e);
        }
    }

    /** RouteOverlay's private registration flag (dev harness only). */
    private static boolean routeRegistered() {
        try {
            Field registered = RouteOverlay.class.getDeclaredField("worldRegistered");
            registered.setAccessible(true);
            return registered.getBoolean(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read RouteOverlay's registration", e);
        }
    }

    private static void setCursor(Minecraft mc, double x, double y) {
        try {
            Field xpos = mc.mouseHandler.getClass().getDeclaredField("xpos");
            Field ypos = mc.mouseHandler.getClass().getDeclaredField("ypos");
            xpos.setAccessible(true);
            ypos.setAccessible(true);
            xpos.setDouble(mc.mouseHandler, x);
            ypos.setDouble(mc.mouseHandler, y);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot move the cursor", e);
        }
    }

    // ---- output ----

    private static void shot(Minecraft mc, String what) {
        Path file = OUT.resolve(LocalTime.now().format(HHMM) + "-" + what + TAG + ".png");
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
    }

    private static void save(NativeImage image, Path file) {
        try (image) {
            Files.createDirectories(file.getParent());
            image.writeToFile(file);
            LOGGER.info("[W2 harness] saved {}", file);
        } catch (IOException e) {
            LOGGER.error("[W2 harness] could not save {}", file, e);
        }
    }

    private static void deleteOldWorlds(Minecraft mc) throws IOException {
        Path saves = mc.gameDirectory.toPath().resolve("saves");
        if (!Files.isDirectory(saves)) {
            return;
        }
        try (Stream<Path> worlds = Files.list(saves)) {
            for (Path world : worlds.filter(path -> path.getFileName().toString().startsWith("w2dev-")).toList()) {
                try (Stream<Path> files = Files.walk(world)) {
                    for (Path path : files.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(path);
                    }
                }
            }
        }
    }
}
