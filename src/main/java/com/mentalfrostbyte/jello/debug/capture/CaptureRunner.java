package com.mentalfrostbyte.jello.debug.capture;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.compat.gl.GL11;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.gui.combined.CustomGuiScreen;
import com.mentalfrostbyte.jello.gui.host.GLFW;
import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.host.SigmaScreenHost;
import com.mentalfrostbyte.jello.gui.combined.impl.SwitchScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.altmanager.AltManagerScreen;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.BirdHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.CreditsHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.JelloOptionsHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.KeyboardHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.MapsHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.SnakeHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.SpotlightHolder;
import com.mentalfrostbyte.jello.gui.impl.jello.mainmenu.MainMenuScreen;
import com.mentalfrostbyte.jello.managers.util.notifs.Notification;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.util.client.render.Resources;
import com.mentalfrostbyte.jello.util.game.render.RenderUtil;
import com.mentalfrostbyte.mixin.capture.DeltaTrackerTimerAccessor;
import com.mentalfrostbyte.mixin.menus.MouseHandlerAccessor;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.DeviceInfo;
import net.minecraft.util.Util;
import net.minecraft.client.CloudStatus;
import org.joml.Matrix4f;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.LinkedHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.mentalfrostbyte.compat.MouseCompat;

/**
 * Lane V capture mode for the new client: runs a {@code tests/visual/scenarios/*.txt} script and writes the frames the
 * comparator diffs against the old client's references.
 * <ul>
 *   <li>{@code SIGMA_CAPTURE_SCENARIO=<scenario.txt>} and {@code SIGMA_CAPTURE_OUT=<dir>} turn it on (same environment-variable
 *   pattern as lane F2's {@code CompatTestScreen}).</li>
 *   <li>Output, as in the old client's capture fork: {@code <dir>/<name>.png} (RGB), {@code manifest.jsonl} (name, file,
 *   sha256 of the RGB bytes, size, GUI scale, frame) and {@code env.json}.</li>
 *   <li>A frame is read back after {@code GameRenderer.render} and before the swapchain blit
 *   ({@code mixin.capture.MinecraftCaptureMixin}).</li>
 * </ul>
 * <p>The clock is the fork's: {@link SigmaClock} gets a virtual source that starts at {@link #EPOCH} when the scenario starts
 * and advances 16 ms per rendered frame unless pinned ({@code open} pins t0, {@code at ms} pins t0 + ms, {@code run ms}
 * lets it run for about ms). Input is injected into the {@link SigmaScreenHost} queues, as the fork injects into
 * {@code GuiManager}.
 * <p>Supported so far: {@code mode}, {@code world}, {@code cmd}, {@code clear-chat}, {@code hide-gui}, {@code backdrop},
 * {@code open none|clickgui|keyboard|maps|snake|bird|spotlight|options|credits|mainmenu|changelog|switch|altmanager|gallery <page>|gallery-blur <radius>}, {@code mark}, {@code at}, {@code run}, {@code unpin},
 * {@code frames}, {@code capture}, {@code mouse}, {@code point}, {@code tree}, {@code click [right]}, {@code key},
 * {@code type}, {@code scroll}, {@code clear-frames}, {@code capture-in}, {@code capture-on}, {@code connect}, {@code loading-proxy}, {@code pause}, {@code quit-world},
 * {@code screen-key}, {@code screen-click}, {@code screen-button}, {@code enable}, {@code disable}, {@code notify}, {@code loading}, {@code setting}, {@code seed}, {@code ticks}, {@code tick-clock}, {@code sleep-real}, {@code fakeplayer}, {@code log},
 * {@code quit}. Any other command stops the run with exit status 3, so missing coverage is never silent; with
 * {@code SIGMA_CAPTURE_LENIENT=1} it is logged as {@code [capture] SKIPPED} and the run goes on (the shots it affects
 * then fail the diff).
 * Development tool; remove before release with the rest of {@code jello/debug/capture}.
 */
public final class CaptureRunner {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Capture");
    private static final String SCENARIO = System.getenv("SIGMA_CAPTURE_SCENARIO");
    private static final String OUT = System.getenv("SIGMA_CAPTURE_OUT");
    public static final boolean ENABLED = SCENARIO != null && OUT != null;
    /** {@code SIGMA_CAPTURE_LENIENT=1}: log and skip a command the new client cannot do yet instead of failing the run. */
    private static final boolean LENIENT = "1".equals(System.getenv("SIGMA_CAPTURE_LENIENT"));
    public static final long EPOCH = 1_600_000_000_000L;
    private static final long FRAME_STEP_MS = 16L;

    private static List<String> lines;
    private static int pc;
    private static boolean started;
    private static boolean ending;
    private static boolean done;
    private static int waitFrames;
    private static int frame;
    private static int pendingWrites;
    private static String pendingCapture;
    private static double[] mouse;
    private static GalleryScreen gallery;
    private static volatile long now = EPOCH;
    private static boolean pinned;
    private static boolean repin;
    private static long t0 = EPOCH;
    private static int pendingRelease = -1;
    /** Client ticks so far ({@code Minecraft.tick}); {@code ticks N} waits for N of them. */
    private static int ticks;
    private static int waitTicksUntil = -1;
    private static long waitRealUntil;
    /** The Jello AI stage or phase {@code ai-until} waits for, at most until {@link #waitRealUntil}; null for a plain sleep. */
    private static String waitAi;
    /** {@code sleep-job}: the wait ends with Jello AI's job. */
    private static boolean waitJob;
    private static int waitRound;
    /** {@code fakeplayer}: a fixed UUID (an even hash, Steve in 1.16) and negative ids no server entity uses. */
    private static final UUID FAKE_PLAYER_UUID = new UUID(0L, 2L);
    /** 26.x picks the default skin by {@code floorMod(uuid.hashCode(), 18)}: 15 is the wide Steve. */
    private static final UUID WIDE_STEVE = new UUID(0L, 15L);
    private static int fakePlayers;
    /** {@code tick-clock true}: game ticks follow the capture clock (frozen while it is pinned), not real time. */
    private static boolean tickClock;
    private static long tickClockOffset;
    /** The old fork's {@code CaptureClock} random stream: same seed, reseeded by {@code seed n}. */
    private static Random randomStream = new Random(0x51634AL);
    /** Names of the ClickGUI / TabGUI rows to show ({@code module-rows}); null shows every module. */
    private static Set<String> moduleRows;
    /** {@code mouse}/{@code point} moved the pointer in this command run; no frame has seen it there yet. */
    private static boolean moved;
    private static String pendingChars = "";
    private static boolean waitWorld;
    /** A command is running; world loading renders nested frames, which must not run further commands. */
    private static boolean executing;
    /** {@code capture-in}: captures due at a frame number, taken even in the frames a command renders itself. */
    private static final List<Object[]> timedCaptures = new ArrayList<>();
    /** {@code capture-on}: captures that start counting frames when a screen of a class opens, in order. */
    private static final List<Object[]> armedCaptures = new ArrayList<>();
    /** {@code backdrop true}: the fixed photo over the world, as the old fork draws it before the blur pass. */
    private static boolean backdrop;
    private static final int BACKDROP_W = 3840;
    private static final int BACKDROP_H = 1080;
    /** The old fork's capture world: void superflat, seed 20201216, spectator, peaceful, cheats on. */
    private static final long WORLD_SEED = 20201216L;
    private static final String[] WORLD_RULES = {"advance_time false", "advance_weather false", "spawn_mobs false",
            "send_command_feedback false", "spawn_phantoms false", "spawn_patrols false", "spawn_wandering_traders false"};

    private CaptureRunner() {
    }

    /** {@code Minecraft.renderFrame} HEAD: runs scenario commands between frames. */
    public static void beforeFrame(Minecraft mc) {
        if (!ENABLED || done) {
            return;
        }

        frame++;
        if (frame == 1) {
            // virtual from launch, pinned at EPOCH until the scenario starts (the old fork's CaptureClock): screens
            // built before the scenario (SwitchScreen's static fade) see no jump from wall time to EPOCH
            SigmaClock.setSource(() -> now);
        }
        if (started && !pinned) {
            now += FRAME_STEP_MS;
        }
        if (mouse != null) {
            ((MouseHandlerAccessor) mc.mouseHandler).sigma$setXpos(mouse[0]);
            ((MouseHandlerAccessor) mc.mouseHandler).sigma$setYpos(mouse[1]);
        }
        // vanilla toasts (recipes, advancements) slide on real time and are not Sigma UI: never in a capture
        mc.gui.toastManager().clear();
        while (!armedCaptures.isEmpty() && mc.gui.screen() != null
                && mc.gui.screen().getClass().getSimpleName().equals(armedCaptures.getFirst()[0])) {
            Object[] armed = armedCaptures.removeFirst();
            int due = frame + (int) armed[1];
            int at = 0;
            while (at < timedCaptures.size() && (int) timedCaptures.get(at)[0] <= due) {
                at++;
            }
            timedCaptures.add(at, new Object[]{due, armed[2]});
        }
        if (pendingCapture == null && !timedCaptures.isEmpty() && frame >= (int) timedCaptures.getFirst()[0]) {
            pendingCapture = (String) timedCaptures.removeFirst()[1];
        }
        if (executing) {
            return; // a nested frame (world loading): the clock runs, as in the old fork, but no commands
        }

        if (!started) {
            if (mc.gui.overlay() != null || mc.gui.screen() == null) {
                return;
            }
            started = true;
            start(mc);
        }

        if (ending) {
            if (pendingWrites == 0) {
                done = true;
                LOGGER.info("[capture] scenario finished");
                exitSoon(0);
                mc.stop();
            }
            return;
        }

        if (pendingRelease >= 0) {
            SigmaScreenHost host = SigmaScreenHost.current();
            if (host != null) {
                host.enqueueMouseButton(pendingRelease, 0);
            }
            pendingRelease = -1;
        }
        if (pendingCapture != null) {
            return;
        }
        if (!pendingChars.isEmpty()) {
            SigmaScreenHost host = SigmaScreenHost.current();
            if (host != null) {
                host.enqueueChar(pendingChars.codePointAt(0));
            }
            pendingChars = pendingChars.substring(Character.charCount(pendingChars.codePointAt(0)));
            return;
        }
        if (waitFrames > 0) {
            waitFrames--;
            return;
        }
        if (waitRealUntil > 0) {
            boolean late = System.currentTimeMillis() >= waitRealUntil;
            boolean there = waitAi != null && com.mentalfrostbyte.jello.ai.dev.AiDevHarness.at(waitAi);
            boolean over = waitAi != null && !com.mentalfrostbyte.jello.ai.api.JelloAi.get().status().active();
            if (!late && !there && !over && !(waitJob && jobOver())) {
                return;
            }
            if (waitAi != null) {
                LOGGER.info("[capture] ai-until {}: {}", waitAi, there ? "reached" : over ? "THE JOB ENDED FIRST" : "TIMED OUT");
                waitAi = null;
            }
            waitRealUntil = 0;
        }
        if (waitTicksUntil >= 0) {
            if (ticks < waitTicksUntil) {
                return;
            }
            waitTicksUntil = -1;
        }
        if (waitWorld) {
            if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || mc.gui.screen() != null
                    || mc.gui.overlay() != null) {
                return;
            }
            waitWorld = false;
            for (String rule : WORLD_RULES) {
                serverCommand(mc, "gamerule " + rule);
            }
            LOGGER.info("[capture] world ready");
        }
        if (repin) {
            pinned = true;
            repin = false;
        }

        moved = false;
        while (pc < lines.size()) {
            String line = lines.get(pc++).trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            executing = true;
            try {
                if (execute(mc, line)) {
                    return;
                }
            } catch (RuntimeException e) {
                if (LENIENT) {
                    LOGGER.warn("[capture] SKIPPED line {}: {} ({})", pc, line, e.toString());
                    continue;
                }
                LOGGER.error("[capture] FAILED at line {}: {}", pc, line, e);
                done = true;
                exitSoon(3);
                mc.stop();
                return;
            } finally {
                executing = false;
            }
        }
        ending = true;
    }

    /** After {@code GameRenderer.render}, before the swapchain blit: reads back the frame a {@code capture} asked for. */
    public static void afterRender(Minecraft mc) {
        if (!ENABLED || pendingCapture == null) {
            return;
        }

        String name = pendingCapture;
        pendingCapture = null;
        pendingWrites++;
        int captureFrame = frame;
        double guiScale = mc.getWindow().getGuiScale();
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            try (image) {
                write(name, image, captureFrame, guiScale);
            } catch (IOException e) {
                LOGGER.error("[capture] could not write {}", name, e);
            } finally {
                pendingWrites--;
            }
        });
    }

    private static void start(Minecraft mc) {
        try {
            lines = Files.readAllLines(Path.of(SCENARIO), StandardCharsets.UTF_8);
            Files.createDirectories(Path.of(OUT));
            Files.deleteIfExists(Path.of(OUT, "manifest.jsonl"));
            writeEnv();
            // no vignette (the old fork turns OptiFine's off); 26.3 re-applies the graphics preset (FANCY: vignette on)
            // at startup, after options.txt is read, so it is switched off here; the preset's other values stay
            mc.options.vignette().set(false);
            mc.options.cloudStatus().set(CloudStatus.OFF); // the old fixture has renderClouds:false (preset: fancy clouds)
        } catch (IOException e) {
            throw new IllegalStateException("capture: cannot read " + SCENARIO + " or write " + OUT, e);
        }
        LOGGER.info("[capture] scenario {} starts; out {}", SCENARIO, OUT);
    }

    /** @return true when the runner must wait for frames before the next command */
    private static boolean execute(Minecraft mc, String line) {
        String[] parts = line.split("\\s+", 2);
        String cmd = parts[0];
        String arg = parts.length > 1 ? parts[1].trim() : "";
        switch (cmd) {
            case "mode" -> {
                Client.getInstance().setupClient(ClientMode.valueOf(arg.toUpperCase(Locale.ROOT)));
                gallery = null;
                mc.gui.setScreen(new TitleScreen());
                return true;
            }
            case "open" -> {
                pinned = true;
                t0 = now;
                String[] a = arg.split("\\s+");
                switch (a[0]) {
                    case "none" -> {
                        gallery = null;
                        mc.gui.setScreen(null);
                    }
                    case "gallery" -> {
                        if (gallery == null || SigmaScreenHost.current() == null || SigmaScreenHost.current().getRoot() != gallery) {
                            gallery = new GalleryScreen();
                            SigmaScreenHost.open(gallery);
                        }
                        gallery.showPage(a[1]);
                    }
                    case "gallery-blur" -> {
                        if (gallery == null || SigmaScreenHost.current() == null || SigmaScreenHost.current().getRoot() != gallery) {
                            gallery = new GalleryScreen();
                            SigmaScreenHost.open(gallery);
                        }
                        backdrop = true;
                        gallery.showBlur(Integer.parseInt(a[1]));
                    }
                    case "clickgui" -> {
                        gallery = null;
                        mc.gui.setScreen(new ClickGuiHolder(Component.literal("Click GUI")));
                    }
                    // the same holders and titles as the old fork; GuiManager swaps each for its Sigma screen
                    case "keyboard" -> holder(mc, new KeyboardHolder(Component.literal("Keybind Manager")));
                    case "maps" -> holder(mc, new MapsHolder(Component.literal("Jello Maps")));
                    case "snake" -> holder(mc, new SnakeHolder(Component.literal("Snake")));
                    case "bird" -> holder(mc, new BirdHolder(Component.literal("Bird")));
                    case "spotlight" -> holder(mc, new SpotlightHolder(Component.literal("Spotlight")));
                    case "options" -> holder(mc, new JelloOptionsHolder());
                    case "credits" -> holder(mc, new CreditsHolder(Component.literal("Credits")));
                    case "mainmenu" -> holder(mc, new TitleScreen());
                    case "changelog" -> {
                        holder(mc, new TitleScreen());
                        ((MainMenuScreen) host(mc).getRoot()).animateIn();
                    }
                    case "switch" -> {
                        gallery = null;
                        SigmaScreenHost.open(new SwitchScreen());
                    }
                    case "altmanager" -> {
                        gallery = null;
                        SigmaScreenHost.open(new AltManagerScreen());
                    }
                    // vanilla container screens over the HUD (a furnace with an empty client-side menu)
                    case "inventory" -> {
                        gallery = null;
                        mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
                    }
                    case "furnace" -> {
                        gallery = null;
                        mc.gui.setScreen(new net.minecraft.client.gui.screens.inventory.FurnaceScreen(
                                new net.minecraft.world.inventory.FurnaceMenu(0, mc.player.getInventory()), mc.player.getInventory(),
                                Component.translatable("container.furnace")));
                    }
                    default -> {
                        gallery = null;
                        mc.gui.setScreen(null); // lenient runs capture the bare frame rather than the previous screen
                        throw new UnsupportedOperationException("open " + a[0] + " is not supported in the new client yet");
                    }
                }
                return false;
            }
            case "world" -> {
                waitWorld = true;
                enterWorld(mc, arg);
                return true;
            }
            case "capture-in" -> {
                // capture-in <frames> <name>: a capture that many frames from now, also inside the frames a command
                // renders itself (a world loading, a world saving); queue them in order
                String[] c = arg.split("\\s+", 2);
                timedCaptures.add(new Object[]{frame + Integer.parseInt(c[0]), c[1]});
                return false;
            }
            case "capture-on" -> {
                // capture-on <ScreenClass> <frames> <name>: a capture that many frames after a screen of that class
                // (simple name) opens, also inside frames a command renders itself; armed in order
                String[] c = arg.split("\\s+", 3);
                armedCaptures.add(new Object[]{c[0], Integer.parseInt(c[1]), c[2]});
                return false;
            }
            case "connect" -> {
                // connect <address>: join a server, as the server list does (b5-splash loading screens)
                net.minecraft.client.multiplayer.ServerData data = new net.minecraft.client.multiplayer.ServerData(
                        "Capture server", arg, net.minecraft.client.multiplayer.ServerData.Type.OTHER);
                net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new TitleScreen(), mc,
                        net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(arg), data, false, null);
                return false;
            }
            case "screen-button" -> {
                // screen-button <label>: press a vanilla screen's button by its own label, such as the server pack
                // question's Yes (b5-splash loading screens)
                net.minecraft.client.gui.screens.Screen screen = mc.gui.screen();
                if (screen == null) {
                    throw new IllegalStateException(cmd + ": no screen");
                }
                net.minecraft.client.gui.components.AbstractButton found = null;
                for (net.minecraft.client.gui.components.events.GuiEventListener child : screen.children()) {
                    if (child instanceof net.minecraft.client.gui.components.AbstractButton button
                            && button.getMessage().getString().equalsIgnoreCase(arg.trim())) {
                        found = button;
                        break;
                    }
                }
                if (found == null) {
                    throw new IllegalStateException(cmd + ": no button " + arg + " on " + screen.getClass().getSimpleName());
                }
                found.onPress(new net.minecraft.client.input.KeyEvent(GLFW.GLFW_KEY_ENTER, 0, 0, false));
                return false;
            }
            case "screen-key", "screen-click" -> {
                // a vanilla screen's own input (key and click reach only Jello's screens): screen-key escape|<glfw>,
                // screen-click <x> <y> in window pixels (b5-splash loading screens)
                net.minecraft.client.gui.screens.Screen screen = mc.gui.screen();
                if (screen == null) {
                    throw new IllegalStateException(cmd + ": no screen");
                }
                if (cmd.equals("screen-key")) {
                    int code = arg.equals("escape") ? GLFW.GLFW_KEY_ESCAPE : Integer.parseInt(arg);
                    screen.keyPressed(new net.minecraft.client.input.KeyEvent(code, 0, 0, false));
                } else {
                    String[] xy = arg.split("\\s+");
                    double scale = mc.getWindow().getGuiScale();
                    // as a real click: 26.4 widgets take clicks only after mouse input
                    mc.setLastInputType(net.minecraft.client.InputType.MOUSE);
                    net.minecraft.client.input.MouseButtonEvent click = new net.minecraft.client.input.MouseButtonEvent(
                            coord(mc, xy[0]) / scale, coord(mc, xy[1]) / scale, new net.minecraft.client.input.MouseButtonInfo(
                            com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0));
                    screen.mouseClicked(click, false);
                    screen.mouseReleased(click);
                }
                return false;
            }
            case "loading-proxy" -> {
                // loading-proxy sample|off: b5-proxy's board sample on L1 and L6 (a proxy named Home SOCKS that turned
                // the login down), until b5-proxy's API is on main (b5-splash loading screens)
                com.mentalfrostbyte.jello.gui.loading.LoadingProxy.sample = arg.equals("off") ? null
                        : new com.mentalfrostbyte.jello.gui.loading.LoadingProxy.Failure("Home SOCKS", "SOCKS5",
                        "127.0.0.1:1080", "server's choice", "Wrong username or password", "the proxy said no to the login",
                        true, true);
                return false;
            }
            case "pause" -> {
                // the pause menu, as Esc in a world opens it (b5-splash loading screens)
                mc.pauseGame(false);
                return false;
            }
            case "quit-world" -> {
                // Save and Quit, as the pause menu does (b5-splash loading screens)
                mc.disconnectFromWorld(Component.translatable("menu.savingLevel"));
                return false;
            }
            case "cmd" -> {
                // as the player, without chat feedback (the old fork's world has send_command_feedback false)
                serverCommand(mc, "execute as @p at @p run " + (arg.startsWith("/") ? arg.substring(1) : arg));
                return false;
            }
            case "clear-chat" -> {
                mc.gui.hud.getChat().clearMessages(false);
                return false;
            }
            case "hide-gui" -> {
                if (mc.gui.hud.isHidden() != Boolean.parseBoolean(arg)) {
                    mc.gui.hud.toggle();
                }
                return false;
            }
            case "debug" -> {
                // debug on|off: the F3 overlay
                mc.debugEntries.setOverlayVisible(arg.equals("on"));
                return false;
            }
            case "backdrop", "blur-source" -> {
                backdrop = Boolean.parseBoolean(arg);
                return false;
            }
            case "loading" -> {
                mc.gui.setOverlay(arg.equals("off") ? null : new CaptureLoadingOverlay(Float.parseFloat(arg)));
                return false;
            }
            case "enable", "disable" -> {
                module(arg).setState(cmd.equals("enable"));
                return false;
            }
            case "setting" -> {
                // setting <module>|<setting>|<value>, the value parsed as the setting's type
                String[] p = arg.split("\\s*\\|\\s*");
                setting(module(p[0]), p[1], p[2]);
                return false;
            }
            case "module-rows" -> {
                // module-rows <file>|all: show only the old client's ClickGUI / TabGUI rows (file: category<TAB>name
                // per line, relative to the scenario), so both clients have the same rows; the new client's extra rows
                // and any old rows it lacks are listed in <out>/module-rows.txt
                if (arg.equals("all")) {
                    moduleRows = null;
                    return false;
                }
                Set<String> names = new LinkedHashSet<>();
                try {
                    for (String row : Files.readAllLines(Path.of(SCENARIO).getParent().resolve(arg), StandardCharsets.UTF_8)) {
                        if (!row.isBlank() && !row.startsWith("#")) {
                            String[] cols = row.split("\t");
                            names.add(cols[cols.length - 1].trim());
                        }
                    }
                } catch (IOException e) {
                    throw new IllegalArgumentException("module-rows: cannot read " + arg, e);
                }
                moduleRows = names;
                writeModuleRows(names);
                return false;
            }
            case "seed" -> {
                // seed <n>: reseed the capture random stream (the old fork's CaptureClock.reseed)
                randomStream = new Random(Long.parseLong(arg));
                return false;
            }
            case "rerender" -> {
                // the old fork's F3+A rebuild (1.16 doesn't re-mesh a section changed by a setblock while the clock
                // is pinned). 26.3 re-meshes changed sections itself, and allChanged() would restart the chunk
                // fade-in, so this is a no-op here.
                return false;
            }
            case "clock" -> {
                // clock <ms>: pin the capture clock at EPOCH + ms, so animations on absolute time (Bird's ground
                // stripe) don't depend on how many frames the world took to load. Not under tick-clock (ticks jump).
                now = EPOCH + Long.parseLong(arg);
                pinned = true;
                return false;
            }
            case "ticks" -> {
                // ticks <n>: wait for n client ticks. Under tick-clock they follow the capture clock: run n * 50 ms.
                if (tickClock) {
                    pinned = false;
                    waitFrames = (int) ((Long.parseLong(arg) * 50L + 15) / 16);
                    repin = true;
                } else {
                    waitTicksUntil = ticks + Integer.parseInt(arg);
                }
                return true;
            }
            case "tick-clock" -> {
                // tick-clock true|false: game ticks (entity animation, partial ticks) follow the capture clock
                tickClock = Boolean.parseBoolean(arg);
                tickClockOffset = Util.getMillis() - now;
                if (tickClock) {
                    // restart the timer at partial tick 0, so every run has the same tick phase
                    DeltaTrackerTimerAccessor timer = (DeltaTrackerTimerAccessor) mc.getDeltaTracker();
                    timer.sigma$setLastMs(now + tickClockOffset);
                    timer.sigma$setDeltaTickResidual(0.0F);
                }
                return false;
            }
            case "sleep-real" -> {
                // sleep-real <ms>: keep rendering for ms of real time (server work, packets); the capture clock is unchanged
                waitRealUntil = System.currentTimeMillis() + Long.parseLong(arg);
                waitJob = false;
                return true;
            }
            case "sleep-job" -> {
                // sleep-job <ms> [round]: like sleep-real, but only until Jello AI's job has ended or asks something, or a
                // keep-farming job waits for regrowth after that round; <ms> is the most
                String[] a = arg.trim().split("\\s+");
                waitRealUntil = System.currentTimeMillis() + Long.parseLong(a[0]);
                waitRound = a.length > 1 ? Integer.parseInt(a[1]) : 0;
                waitJob = true;
                return true;
            }
            case "fakeplayer" -> {
                // fakeplayer <name> <x> <y> <z> <yaw>: a client-side remote player with the wide Steve skin
                String[] f = arg.split("\\s+");
                float yaw = Float.parseFloat(f[4]);
                RemotePlayer player = new RemotePlayer(mc.level, new GameProfile(FAKE_PLAYER_UUID, f[0])) {
                    @Override
                    public PlayerSkin getSkin() {
                        return DefaultPlayerSkin.get(WIDE_STEVE);
                    }
                };
                player.setId(-4242 - fakePlayers++);
                player.snapTo(Double.parseDouble(f[1]), Double.parseDouble(f[2]), Double.parseDouble(f[3]), yaw, 0.0F);
                player.setYHeadRot(yaw);
                player.yHeadRotO = yaw;
                player.setYBodyRot(yaw);
                player.yBodyRotO = yaw;
                mc.level.addEntity(player);
                return false;
            }
            case "combat" -> {
                CombatCapture.run(mc, arg);
                return false;
            }
            case "pieces" -> {
                HudPiecesCapture.run(mc, arg);
                return false;
            }
            case "net" -> {
                com.mentalfrostbyte.jello.network.dev.NetworkCapture.run(mc, arg);
                return false;
            }
            case "notify" -> {
                String[] n = arg.split("\\s*\\|\\s*");
                Client.getInstance().notificationManager.send(new Notification(n[0], n.length > 1 ? n[1] : ""));
                return false;
            }
            case "clear-frames" -> {
                // the old fork clears its framebuffer each frame without a world; 26.x always does
                return false;
            }
            case "mark" -> {
                t0 = now;
                return false;
            }
            case "at" -> {
                now = t0 + Long.parseLong(arg);
                pinned = true;
                return false;
            }
            case "run" -> {
                // let the clock run 16 ms per frame for ~ms, then pin it again (chained animations)
                pinned = false;
                waitFrames = (int) ((Long.parseLong(arg) + 15) / 16);
                repin = true;
                return true;
            }
            case "unpin" -> {
                pinned = false;
                return false;
            }
            case "frames" -> {
                waitFrames = Integer.parseInt(arg) - 1;
                return true;
            }
            case "capture" -> {
                pendingCapture = arg;
                return true;
            }
            case "mouse" -> {
                String[] xy = arg.split("\\s+");
                mouse = new double[]{coord(mc, xy[0]), coord(mc, xy[1])};
                moved = true;
                return false;
            }
            case "point" -> {
                // point <element text or name> [| fx fy]: mouse to that fraction of the element box
                String[] p = arg.split("\\s*\\|\\s*");
                CustomGuiScreen e = find(host(mc).getRoot(), p[0]);
                if (e == null) {
                    throw new IllegalArgumentException("no visible element " + p[0]);
                }
                float fx = 0.5F;
                float fy = 0.5F;
                if (p.length > 1) {
                    String[] f = p[1].split("\\s+");
                    fx = Float.parseFloat(f[0]);
                    fy = Float.parseFloat(f[1]);
                }
                mouse = new double[]{e.method13271() + (int) (e.getWidthA() * fx), e.method13272() + (int) (e.getHeightA() * fy)};
                moved = true;
                return false;
            }
            case "tree" -> {
                dump(host(mc).getRoot(), "");
                return false;
            }
            case "click" -> {
                if (moved) {
                    // Sigma components hit-test a press with the hover state of the last updatePanelDimensions, so the
                    // pointer is drawn over its target for one frame first, as a real pointer always is. (The old fork
                    // gets that frame from 1.16's GuiManager, which drained input on the next game tick.)
                    pc--;
                    return true;
                }
                int button = arg.equals("right") ? 1 : 0;
                host(mc).enqueueMouseButton(button, 1);
                pendingRelease = button;
                return true;
            }
            case "key" -> {
                host(mc).enqueueKey(switch (arg) {
                    case "escape" -> GLFW.GLFW_KEY_ESCAPE;
                    case "enter" -> GLFW.GLFW_KEY_ENTER;
                    default -> Integer.parseInt(arg);
                }, 1);
                return false;
            }
            case "type" -> {
                pendingChars = arg; // one character per frame, like a real user
                return true;
            }
            case "scroll" -> {
                host(mc).enqueueScroll(Double.parseDouble(arg));
                return false;
            }
            case "bindscreen" -> {
                // bindscreen <key name> <screen name>: as if picked in the Keybind Manager, for this run
                String[] bind = arg.split("\\s+", 2);
                com.mentalfrostbyte.Client.getInstance().moduleManager.getKeyManager().bindScreen(bind[0], bind[1]);
                return false;
            }
            case "press" -> {
                // press <key name>: a key press as the input hook reports it, for binds
                com.mentalfrostbyte.jello.gui.impl.jello.KeyManager.dispatchPress(arg);
                return false;
            }
            case "log" -> {
                LOGGER.info("[capture] {}", arg);
                return false;
            }
            case "language" -> {
                // language <tag>|same|settings <Category>|list|cuts <shot>: translation overflow checks (LanguageCapture)
                LanguageCapture.run(arg);
                return false;
            }
            case "ui6" -> {
                // ui6 hud on|off | ui6 sample open|close | ui6 scale <units per px, 0 = follow GUI scale> (Jello UI 6 proof)
                // ui6 style 5|6 (the player's choice, saved) | ui6 glass clear|tinted | ui6 editor (the HUD editor)
                // ui6 gallery open|dialog|sheet|menu|toast|dark|close (the widget gallery)
                // ui6 click [right] | down | up | wheel <n> | type <text> | key <code>: real input into a UI 6 screen
                // ui6 chat (open chat) | ui6 osclick (left click through the mouse handler, for vanilla screens)
                String[] u = arg.split("\\s+");
                switch (u[0]) {
                    case "style", "ui" -> com.mentalfrostbyte.jello.ui6.JelloUi.setStyle(u[1].equals("5")
                            ? com.mentalfrostbyte.jello.ui6.JelloUi.Style.JELLO5 : com.mentalfrostbyte.jello.ui6.JelloUi.Style.JELLO6);
                    case "glass" -> com.mentalfrostbyte.jello.ui6.JelloUi.setGlassTinted(u[1].equals("tinted"));
                    case "hud" -> com.mentalfrostbyte.jello.ui6.hud.Ui6Hud.setEnabled(u[1].equals("on"));
                    case "editor" -> com.mentalfrostbyte.jello.hud.editor.Ui6HudEditorScreen.open();
                    case "chat" -> mc.gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen("", false));
                    case "osclick" -> { // through the mouse handler, so Fabric's screen mouse events fire
                        var button = new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0);
                        mc.mouseHandler.onButton(mc.getWindow().handle(), button, 1);
                        mc.mouseHandler.onButton(mc.getWindow().handle(), button, 0);
                    }
                    case "oskey" -> { // ui6 oskey <key code>: through the keyboard handler, so key binds and Fabric's key events fire
                        var key = new net.minecraft.client.input.KeyEvent(Integer.parseInt(u[1]), 0, 0, false);
                        mc.keyboardHandler.keyPress(mc.getWindow().handle(), 1, key);
                        mc.keyboardHandler.keyPress(mc.getWindow().handle(), 0, key);
                    }
                    case "sample" -> {
                        gallery = null;
                        mc.gui.setScreen(u[1].equals("open") ? new com.mentalfrostbyte.jello.ui6.dev.Ui6SampleScreen() : null);
                    }
                    case "scale" -> com.mentalfrostbyte.jello.ui6.Ui6Scale.setOverride(Float.parseFloat(u[1]));
                    case "minimap" -> com.mentalfrostbyte.jello.atlas.hud.AtlasHudPanelScreen.open(null);
                    case "atlas-go" -> com.mentalfrostbyte.jello.atlas.hud.AtlasHudEntry.devGo(u[1]);
                    case "gallery" -> {
                        gallery = null;
                        if (u[1].equals("close")) {
                            mc.gui.setScreen(null);
                        } else {
                            if (!(mc.gui.screen() instanceof com.mentalfrostbyte.jello.ui6.dev.Ui6GalleryScreen)) {
                                mc.gui.setScreen(new com.mentalfrostbyte.jello.ui6.dev.Ui6GalleryScreen());
                            }

                            ((com.mentalfrostbyte.jello.ui6.dev.Ui6GalleryScreen) mc.gui.screen()).show(u[1]);
                        }
                    }
                    case "click", "down", "up" -> {
                        LOGGER.info("[capture] ui6 {} at logical {},{} (window {} x {})", u[0],
                                com.mentalfrostbyte.jello.ui6.Ui6Scale.mouseX(), com.mentalfrostbyte.jello.ui6.Ui6Scale.mouseY(),
                                mc.getWindow().getScreenWidth(), mc.getWindow().getScreenHeight());
                        var event = new net.minecraft.client.input.MouseButtonEvent(MouseCompat.xpos(mc.mouseHandler), MouseCompat.ypos(mc.mouseHandler),
                                new net.minecraft.client.input.MouseButtonInfo(u.length > 1 && u[1].equals("right")
                                        ? com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT
                                        : com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0));
                        if (!u[0].equals("up")) {
                            mc.gui.screen().mouseClicked(event, false);
                        }

                        if (!u[0].equals("down")) {
                            mc.gui.screen().mouseReleased(event);
                        }
                    }
                    case "wheel" -> mc.gui.screen().mouseScrolled(0.0, 0.0, 0.0, Double.parseDouble(u[1]));
                    case "type" -> arg.substring(5).codePoints().forEach(
                            code -> mc.gui.screen().charTyped(new net.minecraft.client.input.CharacterEvent(code)));
                    case "key" -> mc.gui.screen().keyPressed(new net.minecraft.client.input.KeyEvent(Integer.parseInt(u[1]), 0, 0, false));
                    default -> throw new UnsupportedOperationException("ui6 " + u[0]);
                }
                return false;
            }
            case "atlas" -> {
                if (!com.mentalfrostbyte.jello.atlas.ui.AtlasDev.run(mc, arg)) {
                    pc--;
                    return true;
                }
                return false;
            }
            case "studio" -> {
                pc -= com.mentalfrostbyte.jello.studio.screen.StudioCapture.run(mc, arg) ? 0 : 1; // false: ask again next frame
                return true;
            }
            case "welcome" -> {
                com.mentalfrostbyte.jello.welcome.WelcomeCapture.run(mc, arg);
                return true;
            }
            case "ai" -> { // B5-AI-UX: Jello AI dev harness (fake engine states, open screens)
                com.mentalfrostbyte.jello.ai.dev.AiDevHarness.run(mc, arg);
                return true;
            }
            case "ai-until" -> { // ai-until <stage or phase> <max ms>: waits until Jello AI's job is there (farm: harvesting, storing…) or over
                String[] u = arg.split("\\s+");
                waitAi = u[0];
                waitRealUntil = System.currentTimeMillis() + Long.parseLong(u[1]);
                return true;
            }
            case "elytra" -> { // B5-ELYTRA: Fly there's take-off choice and preview, as Go to calls them
                com.mentalfrostbyte.jello.module.impl.movement.elytra.ElytraCaptureDev.run(mc, arg);
                return true;
            }
            case "tell" -> { // B5-TELL: Tell Jello's canned model, the box's words
                com.mentalfrostbyte.jello.ai.tell.ui.TellDev.run(mc, arg);
                return true;
            }
            case "changelog" -> {
                com.mentalfrostbyte.jello.changelog.ChangelogCapture.run(mc, arg);
                return true;
            }
            case "quit" -> {
                pc = lines.size();
                return false;
            }
            default -> {
                if (!PortCommands.execute(cmd, arg)) {
                    throw new UnsupportedOperationException(cmd + " is not supported in the new client yet");
                }
                return false;
            }
        }
    }

    /**
     * End of {@code GameRenderer.renderLevel} (GameRendererCaptureMixin): the backdrop photo at 1:1 from the top-left
     * corner in framebuffer pixels, where the old fork draws it ({@code CaptureMode.beforeBlurPass}, after
     * {@code renderWorld}). Sigma's world pass and the HQ blur's capture of the world (1.16 EventRender3D) come before
     * it, so the HUD's blurred backdrops see the world; the screen blur ({@code applyPostEffects}, 1.16's post shader)
     * and the GUI come after it, so screens blur the photo.
     */
    public static void drawBackdropAfterWorld() {
        if (!ENABLED || !started || !backdrop || SigmaFrame.isWorldActive()) {
            return;
        }
        SigmaFrame.beginWorld(new Matrix4f(), new Matrix4f(), 1.0F);
        try {
            drawBackdrop();
        } finally {
            SigmaFrame.endWorld();
        }
    }

    private static void drawBackdrop() {
        if (!backdrop) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int fw = mc.getWindow().getWidth();
        int fh = mc.getWindow().getHeight();
        float w = Math.min(fw, BACKDROP_W);
        float h = Math.min(fh, BACKDROP_H);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glOrtho(0.0, fw, fh, 0.0, -1.0, 1.0);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        RenderUtil.drawImage(0.0F, 0.0F, w, h, Resources.backgroundPNG, -1, 0.0F, 0.0F, w, h, false);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
    }

    /** Opens saves/<name>, or creates the old fork's capture world there. */
    private static void enterWorld(Minecraft mc, String spec) {
        // world <name> [normal [structures]] [seed=<n>] [creative]: "normal" is the default overworld generator instead of the void
        String[] w = spec.split("\\s+");
        String name = w[0];
        boolean normal = false;
        boolean creative = false;
        boolean structures = false;
        long seed = WORLD_SEED;
        for (int i = 1; i < w.length; i++) {
            if (w[i].equals("normal")) {
                normal = true;
            } else if (w[i].equals("creative")) {
                creative = true;
            } else if (w[i].equals("structures")) {
                structures = true;
            } else if (w[i].startsWith("seed=")) {
                seed = Long.parseLong(w[i].substring(5));
            }
        }
        if (Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(name).resolve("level.dat"))) {
            mc.createWorldOpenFlows().openWorld(name, () -> mc.gui.setScreen(new TitleScreen()));
            return;
        }
        LevelSettings settings = new LevelSettings(name, creative ? GameType.CREATIVE : GameType.SPECTATOR,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        if (normal) {
            mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(seed, structures, false),
                    WorldPresets::createNormalWorldDimensions, new TitleScreen());
            return;
        }
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(seed, false, false), registries -> {
            Holder<Biome> theVoid = registries.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.THE_VOID);
            // 1.16 "minecraft:air;minecraft:the_void": one air layer, no features, no structures
            FlatLevelGeneratorSettings flat = new FlatLevelGeneratorSettings(Optional.empty(), theVoid, List.of())
                    .withBiomeAndLayers(List.of(new FlatLayerInfo(1, Blocks.AIR)), Optional.empty(), theVoid);
            return WorldPresets.createNormalWorldDimensions(registries).replaceOverworldGenerator(registries, new FlatLevelSource(flat));
        }, new TitleScreen());
    }

    private static boolean jobOver() {
        var status = com.mentalfrostbyte.jello.ai.api.JelloAi.get().status();
        var farm = status.farming();
        return !status.active() || status.asking() || waitRound > 0 && farm != null && farm.round() >= waitRound
                && farm.stage() == com.mentalfrostbyte.jello.ai.api.AiStatus.Farming.Stage.WAITING;
    }

    /** Runs a command on the integrated server's thread, with its output suppressed. */
    private static void serverCommand(Minecraft mc, String command) {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null) {
            throw new IllegalStateException("no integrated server for " + command);
        }
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command));
    }

    private static void holder(Minecraft mc, net.minecraft.client.gui.screens.Screen screen) {
        gallery = null;
        mc.gui.setScreen(screen);
    }

    /** A module by name, or by a 1.16 name it was renamed from (scenarios are shared with the old fork). */
    private static Module module(String name) {
        for (Module m : Client.getInstance().moduleManager.getModuleMap().values()) {
            if (m.getName().equalsIgnoreCase(name)) {
                return m;
            }
        }
        for (Module m : Client.getInstance().moduleManager.getModuleMap().values()) {
            for (String legacy : m.getLegacyNames()) {
                if (legacy.equalsIgnoreCase(name)) {
                    return m;
                }
            }
        }
        throw new IllegalArgumentException("no module " + name);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void setting(Module module, String name, String value) {
        for (Setting setting : module.getSettingMap().values()) {
            if (setting.getName().equalsIgnoreCase(name)) {
                Object current = setting.getCurrentValue();
                if (current instanceof java.util.List) {
                    // a list setting (block ids etc.): "a,b,c", loaded through the setting's own JSON form, which both
                    // clients share ({"value": ["minecraft:obsidian", ...]})
                    com.google.gson.JsonArray ids = new com.google.gson.JsonArray();
                    for (String id : value.split("\\s*,\\s*")) {
                        if (!id.isEmpty()) {
                            ids.add(id);
                        }
                    }
                    com.google.gson.JsonObject json = new com.google.gson.JsonObject();
                    json.addProperty("name", setting.getName());
                    json.add("value", ids);
                    setting.loadCurrentValueFromJSONObject(json);
                    return;
                }
                setting.setCurrentValue(current instanceof Boolean ? Boolean.valueOf(value)
                        : current instanceof Float ? Float.valueOf(value)
                        : current instanceof Double ? Double.valueOf(value)
                        : current instanceof Integer ? Integer.valueOf(value)
                        : value);
                return;
            }
        }
        throw new IllegalArgumentException("no setting " + name + " in " + module.getName());
    }

    /** The old fork's {@code CaptureClock.random()}: the capture stream's next double in capture mode, else {@link Math#random()}. */
    public static double random() {
        return ENABLED ? randomStream.nextDouble() : Math.random();
    }

    /** The old fork's {@code CaptureClock.newRandom()}: a generator seeded from the capture stream in capture mode. */
    /** True while {@code module-rows} limits the ClickGUI / TabGUI rows (ModuleManagerCaptureMixin). */
    public static boolean filtersModuleRows() {
        return ENABLED && moduleRows != null;
    }

    /** The rows of {@code modules} that the old client has too, in the same order. */
    public static List<Module> filterModuleRows(List<Module> modules) {
        List<Module> rows = new ArrayList<>();
        for (Module m : modules) {
            if (isModuleRow(m, moduleRows)) {
                rows.add(m);
            }
        }
        return rows;
    }

    private static boolean isModuleRow(Module m, Set<String> names) {
        if (names.contains(m.getName())) {
            return true;
        }
        for (String legacy : m.getLegacyNames()) {
            if (names.contains(legacy)) {
                return true;
            }
        }
        return false;
    }

    /** Writes the new client's extra rows (hidden by module-rows) and the old rows it lacks to module-rows.txt. */
    private static void writeModuleRows(Set<String> names) {
        List<String> out = new ArrayList<>();
        Set<String> found = new LinkedHashSet<>();
        for (Module m : Client.getInstance().moduleManager.getModuleMap().values()) {
            if (isModuleRow(m, names)) {
                found.add(m.getName());
                found.addAll(m.getLegacyNames());
            } else {
                out.add("extra\t" + m.getCategoryBasedOnMode() + "\t" + m.getName());
            }
        }
        for (String name : names) {
            if (!found.contains(name)) {
                out.add("missing\t" + name);
            }
        }
        out.sort(null);
        try {
            Files.write(Path.of(OUT, "module-rows.txt"), out, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("capture: cannot write module-rows.txt", e);
        }
        LOGGER.info("[capture] module-rows: {} rows kept, {} extra rows hidden, {} old rows missing",
                names.size() - out.stream().filter(l -> l.startsWith("missing")).count(),
                out.stream().filter(l -> l.startsWith("extra")).count(),
                out.stream().filter(l -> l.startsWith("missing")).count());
    }

    public static Random newRandom() {
        return ENABLED ? new Random(randomStream.nextLong()) : new Random();
    }

    /** The time {@code Minecraft.runTick} advances game ticks by: the capture clock under {@code tick-clock true}. */
    public static long gameTimeMillis(long realMillis) {
        return ENABLED && tickClock ? now + tickClockOffset : realMillis;
    }

    /** {@code Minecraft.tick} HEAD. */
    public static void onTick() {
        ticks++;
    }

    private static SigmaScreenHost host(Minecraft mc) {
        SigmaScreenHost host = SigmaScreenHost.current();
        if (host == null) {
            throw new IllegalStateException("no Sigma screen is open (" + mc.gui.screen() + ")");
        }
        return host;
    }

    /** Integers, or w/h/cx/cy with an optional +-offset; window pixels = Sigma coordinates. */
    private static int coord(Minecraft mc, String s) {
        int w = mc.getWindow().getScreenWidth();
        int h = mc.getWindow().getScreenHeight();
        Matcher m = Pattern.compile("(w|h|cx|cy)?([+-]?\\d+)?").matcher(s);
        if (!m.matches() || (m.group(1) == null && m.group(2) == null)) {
            throw new IllegalArgumentException("bad coordinate " + s);
        }
        int base = m.group(1) == null ? 0 : switch (m.group(1)) {
            case "w" -> w;
            case "h" -> h;
            case "cx" -> w / 2;
            default -> h / 2;
        };
        return base + (m.group(2) == null ? 0 : Integer.parseInt(m.group(2)));
    }

    /** Depth-first, visible elements only; matches text first, then name. */
    private static CustomGuiScreen find(CustomGuiScreen e, String what) {
        if (e == null || !e.isSelfVisible()) {
            return null;
        }
        if (what.equals(e.getText()) || what.equals(e.getName())) {
            return e;
        }
        for (CustomGuiScreen c : e.getChildren()) {
            CustomGuiScreen r = find(c, what);
            if (r != null) {
                return r;
            }
        }
        return null;
    }

    private static void dump(CustomGuiScreen e, String indent) {
        LOGGER.info("[capture] tree {}{} name={} text={} box={},{},{}x{}{}", indent, e.getClass().getSimpleName(), e.getName(),
                e.getText(), e.method13271(), e.method13272(), e.getWidthA(), e.getHeightA(), e.isSelfVisible() ? "" : " hidden");
        for (CustomGuiScreen c : e.getChildren()) {
            dump(c, indent + "  ");
        }
    }

    private static void write(String name, NativeImage image, int captureFrame, double guiScale) throws IOException {
        int w = image.getWidth();
        int h = image.getHeight();
        BufferedImage rgbImage = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        byte[] rgb = new byte[w * h * 3];
        int i = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = image.getPixel(x, y);
                rgbImage.setRGB(x, y, argb & 0xFFFFFF);
                rgb[i++] = (byte) (argb >> 16);
                rgb[i++] = (byte) (argb >> 8);
                rgb[i++] = (byte) argb;
            }
        }

        Path file = Path.of(OUT, name + ".png");
        Files.createDirectories(file.getParent());
        ImageIO.write(rgbImage, "png", file.toFile());

        JsonObject m = new JsonObject();
        m.addProperty("name", name);
        m.addProperty("file", name + ".png");
        m.addProperty("sha256", sha256(rgb));
        m.addProperty("width", w);
        m.addProperty("height", h);
        m.addProperty("guiScale", guiScale);
        m.addProperty("frame", captureFrame);
        Files.writeString(Path.of(OUT, "manifest.jsonl"), m + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        LOGGER.info("[capture] captured {}", name);
    }

    private static void writeEnv() throws IOException {
        DeviceInfo info = RenderSystem.getDevice().getDeviceInfo();
        JsonObject env = new JsonObject();
        env.addProperty("glVendor", info.vendorName());
        env.addProperty("glRenderer", info.name());
        env.addProperty("glVersion", info.driverInfo());
        env.addProperty("backend", info.backendName());
        env.addProperty("javaVersion", System.getProperty("java.version"));
        env.addProperty("javaVendor", System.getProperty("java.vendor"));
        env.addProperty("os", System.getProperty("os.name") + " " + System.getProperty("os.version"));
        try (Writer out = Files.newBufferedWriter(Path.of(OUT, "env.json"), StandardCharsets.UTF_8)) {
            out.write(env.toString());
        }
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The JVM can linger after {@code Minecraft.stop}; a capture run must end. */
    private static void exitSoon(int code) {
        Thread t = new Thread(() -> {
            try {
                Thread.sleep(15000L);
            } catch (InterruptedException ignored) {
            }
            Runtime.getRuntime().halt(code);
        }, "capture-exit");
        t.setDaemon(true);
        t.start();
    }
}
