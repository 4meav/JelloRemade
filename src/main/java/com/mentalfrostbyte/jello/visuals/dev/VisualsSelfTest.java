package com.mentalfrostbyte.jello.visuals.dev;

import com.google.gson.JsonParser;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.ModuleManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.module.impl.gui.jello.RearView;
import com.mentalfrostbyte.jello.module.impl.gui.ContainerSearch;
import com.mentalfrostbyte.jello.module.impl.gui.ChestContents;
import com.mentalfrostbyte.jello.containersearch.ChestCard;
import net.minecraft.world.item.Item;
import com.mentalfrostbyte.jello.containersearch.ContainerCache;
import com.mentalfrostbyte.jello.containersearch.ContainerFinder;
import com.mentalfrostbyte.jello.containersearch.SearchBar;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.BlockHitResult;
import com.mentalfrostbyte.jello.module.impl.gui.jello.ShulkerInfo;
import com.mentalfrostbyte.jello.module.impl.player.OldHitting;
import com.mentalfrostbyte.jello.module.impl.render.BetterTab;
import com.mentalfrostbyte.jello.module.impl.render.Blur;
import com.mentalfrostbyte.jello.module.impl.render.CameraNoClip;
import com.mentalfrostbyte.jello.module.impl.render.Cape;
import com.mentalfrostbyte.jello.module.impl.render.FreeLook;
import com.mentalfrostbyte.jello.module.impl.render.Freecam;
import com.mentalfrostbyte.jello.module.impl.render.Fullbright;
import com.mentalfrostbyte.jello.module.impl.render.NoRender;
import com.mentalfrostbyte.jello.module.impl.render.ItemPhysics;
import com.mentalfrostbyte.jello.module.impl.render.NameProtect;
import com.mentalfrostbyte.jello.module.impl.render.Streaming;
import com.mentalfrostbyte.jello.module.impl.render.AntiBlind;
import com.mentalfrostbyte.jello.module.impl.render.LowFire;
import com.mentalfrostbyte.jello.module.impl.render.NoHurtCam;
import com.mentalfrostbyte.jello.module.impl.render.NoServerInfo;
import com.mentalfrostbyte.jello.module.impl.render.Zoom;
import com.mentalfrostbyte.jello.module.impl.render.visx.TimeChanger;
import com.mentalfrostbyte.jello.module.impl.world.Weather;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.module.settings.impl.BooleanSetting;
import com.mentalfrostbyte.jello.module.settings.impl.ModeSetting;
import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.jello.visuals.CameraController;
import com.mentalfrostbyte.jello.visuals.RearViewRenderer;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Dev-only in-world check of lane M5's modules, for runClient with {@code SIGMA_M5_TEST_OUT=<folder>}. It opens the
 * world {@code SIGMA_M5_TEST_WORLD} (default {@code m5-test}, under run/saves) from the first menu, picking the Jello
 * mode if none is set. Once the player is in the world it enables each module through the
 * normal {@code setState} path, drives inputs (keys, mouse turns) and the integrated server (commands, effects),
 * saves a screenshot per step into the folder, logs PASS/FAIL checks to {@code results.txt}, and closes the game.
 * Without the variable, or outside a development environment, it does nothing.
 */
public final class VisualsSelfTest {
    private static final @Nullable String OUT = System.getenv("SIGMA_M5_TEST_OUT");
    public static final boolean ENABLED = OUT != null && FabricLoader.getInstance().isDevelopmentEnvironment();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String WORLD = System.getenv().getOrDefault("SIGMA_M5_TEST_WORLD", "m5-test");
    private static final int WARMUP_TICKS = 100;
    private static int menuTicks;
    private static final List<Class<? extends Module>> TESTED = List.of(
            Zoom.class, Freecam.class, FreeLook.class, CameraNoClip.class, Cape.class, Fullbright.class,
            Weather.class, TimeChanger.class, NoRender.class, NoHurtCam.class, AntiBlind.class, LowFire.class,
            NoServerInfo.class, OldHitting.class, ShulkerInfo.class, RearView.class, ItemPhysics.class, NameProtect.class,
            Streaming.class, BetterTab.class, Blur.class);

    /** Every M5 module, for the title-screen toggle check (the in-development ones refuse to turn on). */
    private static final List<Class<? extends Module>> ALL_M5 = List.of(
            Zoom.class, Freecam.class, FreeLook.class, CameraNoClip.class, Cape.class, Fullbright.class, Weather.class,
            NoRender.class, NoHurtCam.class, AntiBlind.class, LowFire.class, NoServerInfo.class, OldHitting.class,
            ShulkerInfo.class, NameProtect.class, Streaming.class, ItemPhysics.class, RearView.class, BetterTab.class, Blur.class);

    /** {@code SIGMA_M5_TEST_MODE=classic}: only the title-screen checks, in the Classic mode, then quit. */
    private static final boolean CLASSIC = "classic".equalsIgnoreCase(System.getenv("SIGMA_M5_TEST_MODE"));
    /** {@code SIGMA_M5_TEST_MODE=quick}: straight into the world, one RearView (Mirror) shot with the new modules on, quit. */
    private static final boolean SEARCH = "search".equalsIgnoreCase(System.getenv("SIGMA_M5_TEST_MODE"));
    /** {@code SIGMA_M5_TEST_MODE=search}: straight into the world, the ContainerSearch shots (chest search, menu, .find), quit. */
    /** {@code SIGMA_M5_TEST_MODE=chest}: straight into the world, the ChestContents shot (card and two tags), quit. */
    private static final boolean CHEST = "chest".equalsIgnoreCase(System.getenv("SIGMA_M5_TEST_MODE"));
    /** {@code SIGMA_M5_TEST_MODE=shots}: straight into the world, F2 shots, the toast, the Screenshots manager and a mock upload, quit. */
    private static final boolean SHOTS = "shots".equalsIgnoreCase(System.getenv("SIGMA_M5_TEST_MODE"));
    /** {@code SIGMA_M5_TEST_MODE=freecam-pathing}: straight into the world, Baritone walks while Freecam flies, quit. */
    private static final boolean FREECAM_PATHING = "freecam-pathing".equalsIgnoreCase(System.getenv("SIGMA_M5_TEST_MODE"));
    private static final boolean QUICK = SEARCH || CHEST || SHOTS || FREECAM_PATHING || "quick".equalsIgnoreCase(System.getenv("SIGMA_M5_TEST_MODE"));
    /** How long the title-screen check keeps every M5 module on (per-frame hooks run with no world meanwhile). */
    private static final int TITLE_HOLD_TICKS = 60;
    private static final List<Module> titleHeld = new ArrayList<>();
    private static boolean finished;

    private static boolean worldRequested;
    private static boolean backupSkipped;

    private static final List<Step> STEPS = new ArrayList<>();
    private static final List<String> RESULTS = new ArrayList<>();
    private static int inWorldTicks;
    private static int stepIndex;
    private static int waited;
    private static Vec3 playerStart = Vec3.ZERO;
    private static float fovVanilla;
    private static float playerYaw;
    /** Easing samples: {ms since the change, progress 0..1}. */
    private static final List<double[]> samples = new ArrayList<>();
    private static long sampleStart;
    private static double sampleFrom;
    private static Vec3 rearStart = Vec3.ZERO;
    private static int[] windowBefore = new int[3];
    private static int framesAt;
    private static int passesAt;
    private static int fpsBefore;

    private record Step(int delay, Consumer<Minecraft> action) {
    }

    private VisualsSelfTest() {
    }

    static {
        if (ENABLED) {
            buildSteps();
        }
    }

    /** End of every client tick. */
    public static void tick(Minecraft mc) {
        if (finished) {
            return;
        }

        if (mc.player == null || mc.level == null) {
            menuTick(mc);
            return;
        }

        if (stepIndex >= STEPS.size()) {
            return;
        }

        if (++inWorldTicks < WARMUP_TICKS) {
            return;
        }

        Step step = STEPS.get(stepIndex);
        if (waited++ < step.delay()) {
            return;
        }

        waited = 0;
        stepIndex++;
        try {
            step.action().accept(mc);
        } catch (RuntimeException exception) {
            record(false, "step " + stepIndex + " threw " + exception);
            LOGGER.error("[M5 self-test] step {} failed", stepIndex, exception);
        }
    }

    /** Before the world: once loading is done and a menu shows, pick the Jello mode and open the test world. */
    private static void menuTick(Minecraft mc) {
        if (worldRequested) {
            // A test world saved by an older build asks for a backup first: join without one (dev runs, Mojang names).
            if (mc.gui.screen() instanceof BackupConfirmScreen backup) {
                if (backupSkipped) {
                    return;
                }
                backupSkipped = true;
                try {
                    Field listener = BackupConfirmScreen.class.getDeclaredField("onProceed");
                    listener.setAccessible(true);
                    LOGGER.info("[M5 self-test] skipping the backup prompt");
                    ((BackupConfirmScreen.Listener) listener.get(backup)).proceed(false, false);
                } catch (ReflectiveOperationException exception) {
                    LOGGER.error("[M5 self-test] could not skip the backup prompt", exception);
                }
                return;
            }

            // Report whatever stands between the request and the world (a confirmation screen, a loading screen).
            if (++menuTicks % 100 == 0) {
                Screen screen = mc.gui.screen();
                LOGGER.info("[M5 self-test] waiting for the world, screen: {}", screen == null ? "none" : screen.getClass().getName());
                if (menuTicks == 200) {
                    shot("00b-waiting-for-world");
                }
            }
            return;
        }

        if (mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }

        if (++menuTicks % 20 == 1) {
            LOGGER.info("[M5 self-test] menu: {}", mc.gui.screen().getClass().getName());
        }

        if (menuTicks == 40) {
            shot("00-menu");
        } else if (menuTicks == 50 && QUICK) {
            worldRequested = true;
            Client.getInstance().setupClient(ClientMode.JELLO);
            watchListenerErrors();
            mc.createWorldOpenFlows().openWorld(WORLD, () -> LOGGER.error("[M5 self-test] opening {} was cancelled", WORLD));
        } else if (menuTicks == 50) {
            ClientMode mode = CLASSIC ? ClientMode.CLASSIC : ClientMode.JELLO;
            if (Client.getInstance().clientMode != mode) {
                Client.getInstance().setupClient(mode);
            }
            watchListenerErrors();
            noWorldCheck();
            holdOnTitleScreen();
        } else if (menuTicks == 50 + TITLE_HOLD_TICKS / 2) {
            shot(CLASSIC ? "00c-classic-title-hold" : "00a-title-hold");
        } else if (menuTicks == 50 + TITLE_HOLD_TICKS) {
            releaseTitleHold();
            if (CLASSIC) {
                finish(mc);
            }
        } else if (menuTicks == 60 + TITLE_HOLD_TICKS) {
            worldRequested = true;
            if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
                Client.getInstance().setupClient(ClientMode.JELLO);
            }
            LOGGER.info("[M5 self-test] opening world {}", WORLD);
            mc.createWorldOpenFlows().openWorld(WORLD, () -> LOGGER.error("[M5 self-test] opening {} was cancelled", WORLD));
        }
    }

    private static void buildSteps() {
        then(0, mc -> {
            if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
                Client.getInstance().setupClient(ClientMode.JELLO);
            }
            checkWeatherMigration();

            // The profile keeps whatever the last run left behind: start every module under test off and at defaults.
            for (Class<? extends Module> type : TESTED) {
                Module module = module(type);
                module.setState(false);
                module.getSettingMap().values().forEach(Setting::resetToDefault);
            }
            mc.options.pauseOnLostFocus = false;
            mc.options.chatVisibility().set(ChatVisiblity.HIDDEN);
            mc.getTutorial().setStep(TutorialSteps.NONE);
            mc.gui.toastManager().clear();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            command(mc, "gamemode survival @a");
            // The saved world keeps the mobs earlier runs' night spawned; they push the player around.
            command(mc, "difficulty peaceful");
            command(mc, "kill @e[type=!minecraft:player]");
            command(mc, "effect clear @a");
            command(mc, "effect give @a resistance 600 4 true");
            command(mc, "time set noon");
            command(mc, "weather clear");
            command(mc, "item replace entity @a weapon.mainhand with air");
            mc.player.setXRot(0.0F);
        });
        if (SHOTS) {
            ScreenshotsSelfTest.build(VisualsSelfTest::then, VisualsSelfTest::check, VisualsSelfTest::shot);
            then(20, VisualsSelfTest::finish);
            return;
        }
        if (CHEST) {
            buildChestShot();
            then(20, VisualsSelfTest::finish);
            return;
        }
        if (SEARCH) {
            buildSearchShots();
            then(20, VisualsSelfTest::finish);
            return;
        }
        if (FREECAM_PATHING) {
            buildFreecamPathing();
            then(20, VisualsSelfTest::finish);
            return;
        }
        if (QUICK) {
            buildMirrorShot();
            then(20, VisualsSelfTest::finish);
            return;
        }
        then(40, mc -> shot("01-baseline"));

        // Base FOV (for the custom-FOV module) replaces the FOV option; Zoom divides the result.
        then(1, mc -> {
            fovVanilla = mc.gameRenderer.mainCamera().getFov();
            VisualsHooks.baseFov = 100.0F;
        });
        then(5, mc -> {
            float expected = fovVanilla * 100.0F / mc.options.fov().get();
            float fov = mc.gameRenderer.mainCamera().getFov();
            check(Math.abs(fov - expected) < 0.5F, "base FOV 100: camera FOV " + fov + " (expected " + expected + ")");
            shot("02a-basefov-100");
        });

        // Zoom: FOV and mouse sensitivity follow a critically damped spring (about 200 ms), in and out.
        then(1, mc -> {
            module(Zoom.class).setState(true);
            startSamples();
        });
        sampleEachTick(8, mc -> Math.log(VisualsHooks.zoom()) / Math.log(4.0));
        then(0, mc -> {
            checkEasing("zoom in", 120.0, 300.0);
            float expected = fovVanilla * 100.0F / mc.options.fov().get();
            check(Math.abs(VisualsHooks.zoom() * mc.gameRenderer.mainCamera().getFov() / expected - 1.0F) < 0.01F,
                    "mouse sensitivity divisor (" + VisualsHooks.zoom() + ") is the camera's current zoom");
        });
        then(10, mc -> {
            check(VisualsHooks.zoom() > 3.5F, "zoom eased to " + VisualsHooks.zoom() + " (setting 4)");
            float expected = fovVanilla * 100.0F / mc.options.fov().get() / VisualsHooks.zoom();
            float fov = mc.gameRenderer.mainCamera().getFov();
            check(Math.abs(fov - expected) < 0.5F, "zoom divides the base FOV: " + fov + " (expected " + expected + ")");
            shot("02-zoom");
        });
        then(1, mc -> {
            module(Zoom.class).setState(false);
            check(VisualsHooks.zoomTarget == 1.0F, "zoom target reset to 1 on disable");
            startSamples();
        });
        sampleEachTick(8, mc -> 1.0 - Math.log(VisualsHooks.zoom()) / Math.log(4.0));
        then(0, mc -> checkEasing("zoom out", 120.0, 300.0));
        then(1, mc -> {
            setValue(Zoom.class, "Smooth", false);
            module(Zoom.class).setState(true);
        });
        then(0, mc -> {
            check(Math.abs(VisualsHooks.zoom() - 4.0F) < 0.001F, "Zoom with Smooth off snaps to 4 in one tick (" + VisualsHooks.zoom() + ")");
            module(Zoom.class).setState(false);
            setValue(Zoom.class, "Smooth", true);
            VisualsHooks.baseFov = -1.0F;
        });
        then(30, mc -> {
            float fov = mc.gameRenderer.mainCamera().getFov();
            check(Math.abs(fov - fovVanilla) < 0.5F, "FOV back to the option: " + fov + " (was " + fovVanilla + ")");
        });

        // Freecam: the jump key moves the camera up through KeyboardInputMixin, the player stays put.
        then(20, mc -> {
            playerStart = mc.player.position();
            module(Freecam.class).setState(true);
            check(VisualsHooks.camera != null && VisualsHooks.camera.kind() == CameraController.Kind.FREECAM, "freecam installs a camera");
            mc.options.keyJump.setDown(true);
            startSamples();
        });
        // Smooth flight: the speed eases up while the key is held, then glides down once it is let go.
        sampleEachTick(6, mc -> VisualsHooks.camera == null ? 0.0 : VisualsHooks.camera.velocity() / VisualsHooks.camera.speed());
        then(0, mc -> {
            mc.options.keyJump.setDown(false);
            checkRamp("freecam speeds up", false);
            startSamples();
        });
        sampleEachTick(6, mc -> VisualsHooks.camera == null ? 0.0 : VisualsHooks.camera.velocity() / VisualsHooks.camera.speed());
        then(0, mc -> {
            checkRamp("freecam glides to a stop", true);
            CameraController camera = VisualsHooks.camera;
            double rise = camera == null ? 0.0 : camera.position(1.0F).y - mc.player.getEyeY();
            check(rise > 3.0, "freecam camera rose " + String.format("%.1f", rise) + " blocks above the eyes");
            Vec3 moved = mc.player.position().subtract(playerStart);
            check(moved.length() < 0.1, "player did not move while in freecam (moved " + moved + ")");
            if (camera != null) {
                camera.setRotation(camera.yaw(), 90.0F);
            }
        });
        then(10, mc -> shot("03-freecam"));
        then(1, mc -> {
            module(Freecam.class).setState(false);
            CameraController camera = VisualsHooks.camera;
            check(camera != null && camera.isReturning() && !camera.capturesMovement() && !camera.capturesLook(),
                    "freecam off: the camera glides back while the player already has the keys and mouse");
            sampleFrom = mc.gameRenderer.mainCamera().position().distanceTo(mc.player.getEyePosition());
            startSamples();
        });
        sampleEachTick(8, mc -> 1.0 - mc.gameRenderer.mainCamera().position().distanceTo(mc.player.getEyePosition()) / sampleFrom);
        then(0, mc -> {
            checkEasing("freecam returns to the player's eyes from " + String.format("%.1f", sampleFrom) + " blocks", 80.0, 300.0);
            check(VisualsHooks.camera == null, "freecam removes the camera once it is back");
            check(mc.gameRenderer.mainCamera().position().distanceTo(mc.player.getEyePosition()) < 0.01,
                    "the view ends exactly at the eyes");
        });
        then(1, mc -> {
            setValue(Freecam.class, "Smooth", false);
            module(Freecam.class).setState(true);
            mc.options.keyJump.setDown(true);
        });
        then(0, mc -> {
            mc.options.keyJump.setDown(false);
            CameraController camera = VisualsHooks.camera;
            check(camera != null && Math.abs(camera.velocity() / camera.speed() - 1.0) < 0.001,
                    "Freecam with Smooth off flies at full speed from the first tick");
            module(Freecam.class).setState(false);
            check(VisualsHooks.camera == null, "Freecam with Smooth off drops the camera at once (1.16)");
            setValue(Freecam.class, "Smooth", true);
        });

        // FreeLook: a mouse turn moves the camera, not the player.
        then(20, mc -> {
            playerYaw = mc.player.getYRot();
            module(FreeLook.class).setState(true);
            check(mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK, "freelook switches to third person");
            if (VisualsHooks.camera != null) {
                VisualsHooks.camera.turn(600.0, 0.0);
            }
        });
        then(20, mc -> {
            check(Math.abs(mc.player.getYRot() - playerYaw) < 0.01F, "player yaw unchanged by a freelook turn");
            shot("04-freelook");
        });
        then(1, mc -> {
            module(FreeLook.class).setState(false);
            check(mc.options.getCameraType() == CameraType.FIRST_PERSON, "freelook restores the camera type");
        });

        // CameraNoClip at distance 10.
        then(10, mc -> {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            setValue(CameraNoClip.class, "Distance", 10.0F);
            module(CameraNoClip.class).setState(true);
        });
        then(20, mc -> {
            check(VisualsHooks.cameraDistance == 10.0F && VisualsHooks.cameraNoClip, "cameranoclip flags set");
            shot("05-cameranoclip");
        });
        then(1, mc -> {
            module(CameraNoClip.class).setState(false);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        });

        // Cape on the local player, seen from behind.
        then(10, mc -> {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            setValue(Cape.class, "Cape", "Monkey");
            module(Cape.class).setState(true);
        });
        then(20, mc -> {
            check(VisualsHooks.capeTexture != null && mc.player.getSkin().cape() != null
                    && mc.player.getSkin().cape().texturePath().equals(VisualsHooks.capeTexture), "cape: texture on the local player's skin");
            shot("05b-cape");
        });
        then(1, mc -> {
            module(Cape.class).setState(false);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        });

        // Night, Fullbright, Weather's custom time.
        then(10, mc -> command(mc, "time set midnight"));
        then(40, mc -> shot("06-night"));
        then(1, mc -> module(Fullbright.class).setState(true));
        then(20, mc -> shot("07-fullbright"));
        then(1, mc -> {
            module(Fullbright.class).setState(false);
            module(Weather.class).setState(true);
            check(VisualsHooks.customTime < 0L, "Weather leaves the time alone (TimeChanger owns it)");
            setValue(TimeChanger.class, "Time", 6000.0F);
            module(TimeChanger.class).setState(true);
        });
        then(40, mc -> shot("08-weather-noon-at-server-midnight"));
        then(1, mc -> command(mc, "weather rain"));
        then(100, mc -> {
            check(mc.level.getRainLevel(1.0F) == 0.0F, "weather Clear: no rain while it rains on the server");
            shot("09-weather-clear-while-server-rains");
        });
        then(1, mc -> {
            command(mc, "weather clear");
            setValue(Weather.class, "Weather", "Rain");
            setValue(Weather.class, "Strength", 0.5F);
        });
        then(60, mc -> {
            check(mc.level.getRainLevel(1.0F) == 0.5F && mc.level.getThunderLevel(1.0F) == 0.0F,
                    "weather Rain 0.5 while the server is clear (rain " + mc.level.getRainLevel(1.0F) + ")");
            shot("09b-weather-rain-half");
        });
        then(1, mc -> {
            setValue(Weather.class, "Weather", "Thunder");
            setValue(Weather.class, "Strength", 1.0F);
        });
        then(40, mc -> {
            check(mc.level.getRainLevel(1.0F) == 1.0F && mc.level.getThunderLevel(1.0F) == 1.0F && mc.level.isThundering(),
                    "weather Thunder 1.0: full rain and thunder on the client");
            shot("09c-weather-thunder");
        });
        then(1, mc -> {
            command(mc, "weather rain");
            command(mc, "time set noon");
            module(Weather.class).setState(false);
            module(TimeChanger.class).setState(false);
        });
        then(60, mc -> {
            check(mc.level.getRainLevel(1.0F) > 0.0F && mc.level.getThunderLevel(1.0F) == 0.0F,
                    "server weather (rain, no thunder) back after Weather is disabled");
            shot("10-rain");
            command(mc, "weather clear");
        });

        // NoRender: blindness and fire.
        then(40, mc -> {
            command(mc, "effect give @a blindness 60 0 true");
            server(mc, player -> player.igniteForSeconds(30.0F));
        });
        then(40, mc -> shot("11-norender-off"));
        then(1, mc -> module(NoRender.class).setState(true));
        then(20, mc -> {
            check(VisualsHooks.noBlindness && VisualsHooks.fireOverlayAlpha > 0.0F, "norender flags set");
            shot("12-norender-on");
        });
        then(1, mc -> {
            module(NoRender.class).setState(false);
            check(!VisualsHooks.noBlindness && VisualsHooks.fireOverlayAlpha < 0.0F, "norender flags cleared");
            module(AntiBlind.class).setState(true);
            module(LowFire.class).setState(true);
        });
        then(20, mc -> {
            check(VisualsHooks.noBlindness && VisualsHooks.noNausea && VisualsHooks.fireOverlayAlpha > 0.0F && !VisualsHooks.noHurtCam,
                    "1.16 AntiBlind + LowFire on their own: blindness/nausea hidden, low fire");
            shot("12b-antiblind-lowfire");
            module(AntiBlind.class).setState(false);
            module(LowFire.class).setState(false);
            check(!VisualsHooks.noBlindness && VisualsHooks.fireOverlayAlpha < 0.0F, "AntiBlind + LowFire off: flags cleared");

            module(NoHurtCam.class).setState(true);
            module(NoServerInfo.class).setState(true);
            check(VisualsHooks.noHurtCam && VisualsHooks.noBossBar && VisualsHooks.noScoreboard && !VisualsHooks.noBlindness,
                    "1.16 NoHurtCam + NoServerInfo on their own");
            // Combined with NoRender: a flag stays on while either asks for it; "Fire overlay: None" beats LowFire.
            setValue(NoRender.class, "Hurt camera", false);
            setValue(NoRender.class, "Fire overlay", "None");
            module(NoRender.class).setState(true);
            module(LowFire.class).setState(true);
            module(NoHurtCam.class).setState(false);
            check(!VisualsHooks.noHurtCam && VisualsHooks.noFireOverlay && VisualsHooks.fireOverlayAlpha < 0.0F && VisualsHooks.noBossBar,
                    "NoRender + 1.16 modules combine (hurt cam off, fire None over LowFire, boss bar from NoServerInfo)");
            module(NoRender.class).setState(false);
            check(VisualsHooks.fireOverlayAlpha > 0.0F && !VisualsHooks.noFireOverlay, "LowFire alone again after NoRender is off");
            module(LowFire.class).setState(false);
            module(NoServerInfo.class).setState(false);
            check(!VisualsHooks.noBossBar && !VisualsHooks.noScoreboard && VisualsHooks.fireOverlayAlpha < 0.0F, "all off: flags cleared");

            ModuleManager manager = Client.getInstance().moduleManager;
            check(manager.getModuleByName("CameraTweaks") == module(CameraNoClip.class) && "CameraNoClip".equals(module(CameraNoClip.class).getName())
                            && manager.getModuleByName("BetterTooltips") == module(ShulkerInfo.class) && "ShulkerInfo".equals(module(ShulkerInfo.class).getName()),
                    "1.16 names CameraNoClip and ShulkerInfo, with the Phase 1 names as aliases");
        });
        then(1, mc -> {
            command(mc, "effect clear @a blindness");
            server(mc, player -> player.setRemainingFireTicks(0));
            mc.player.clearFire();
        });

        // OldHitting: block with a sword.
        then(40, mc -> {
            check(!mc.player.isOnFire(), "fire is out before the sword shots");
            command(mc, "item replace entity @a weapon.mainhand with diamond_sword");
        });
        then(20, mc -> mc.options.keyUse.setDown(true));
        then(10, mc -> shot("13a-sword-use-vanilla"));
        then(1, mc -> module(OldHitting.class).setState(true));
        then(10, mc -> {
            check(VisualsHooks.handAnimation != null && VisualsHooks.handAnimation.blocking.getAsBoolean(), "oldhitting: blocking while use is held");
            shot("13b-oldhitting-block");
        });
        then(1, mc -> {
            mc.options.keyUse.setDown(false);
            module(OldHitting.class).setState(false);
        });

        // ShulkerInfo: tooltip previews.
        then(10, mc -> {
            module(ShulkerInfo.class).setState(true);
            ItemStack box = new ItemStack(Items.DYED_SHULKER_BOX.purple());
            box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(
                    new ItemStack(Items.DIAMOND, 64), new ItemStack(Items.GOLDEN_APPLE, 3), ItemStack.EMPTY,
                    new ItemStack(Items.ENDER_PEARL, 16), new ItemStack(Items.TOTEM_OF_UNDYING),
                    new ItemStack(Items.NETHERITE_SWORD), ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.OAK_LOG, 32),
                    new ItemStack(Items.COOKED_BEEF, 20))));
            mc.gui.setScreen(new TooltipScreen(box));
        });
        then(20, mc -> shot("14-tooltip-shulker"));
        then(1, mc -> mc.gui.setScreen(new TooltipScreen(new ItemStack(Items.COOKED_BEEF, 5))));
        then(20, mc -> shot("15-tooltip-food"));
        then(1, mc -> {
            mc.gui.setScreen(null);
            module(ShulkerInfo.class).setState(false);
        });

        buildRearViewSteps();
        then(20, VisualsSelfTest::finish);
    }

    /**
     * RearView: a red wall behind the player and a blue one in front, on a platform at y 200 (away from the other
     * steps), checked from the pixels at 720p and 1080p, GUI scale 2 and 4: the frame shows what is behind (red), with no
     * hand or HUD in it, at 1.16's place and size with the window's aspect ratio, re-rendered every frame, hidden under
     * screens unless "Show in GUI", from the eyes in third person too, and gone once off.
     */
    private static void buildRearViewSteps() {
        then(1, mc -> {
            rearStart = mc.player.position();
            windowBefore = new int[]{mc.getWindow().getWidth(), mc.getWindow().getHeight(), mc.options.guiScale().get()};
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            command(mc, "tp @p ~ 200 ~ 0 0");
        });
        then(10, mc -> {
            command(mc, "execute at @p run fill ~-2 ~-1 ~-2 ~2 ~-1 ~2 minecraft:stone");
            command(mc, "execute at @p run fill ~-12 ~-6 ~-3 ~12 ~8 ~-3 minecraft:red_concrete");
            command(mc, "execute at @p run fill ~-12 ~-6 ~4 ~12 ~8 ~4 minecraft:blue_concrete");
            command(mc, "tp @p ~ ~ ~ 0 0");
            resize(mc, 1280, 720, 2);
        });
        then(40, mc -> {
            fpsBefore = mc.getFps();
            module(RearView.class).setState(true);
            check(module(RearView.class).isEnabled(), "RearView turns on");
        });
        then(20, mc -> {
            framesAt = RearViewRenderer.frames;
            passesAt = RearViewRenderer.passes;
        });
        then(20, mc -> {
            int frames = RearViewRenderer.frames - framesAt;
            int passes = RearViewRenderer.passes - passesAt;
            check(frames > 0 && passes >= frames * 0.95, "rear view re-rendered every frame: " + passes + " passes in " + frames + " frames");
            record(true, "FPS " + fpsBefore + " before RearView, " + mc.getFps() + " with it (1.16 also drew the world twice)");
            rearShot("16-rearview-1280x720-s2", true, false);
        });
        then(1, mc -> resize(mc, 1920, 1080, 2));
        then(20, mc -> rearShot("16b-rearview-1920x1080-s2", true, false));
        then(1, mc -> resize(mc, 1920, 1080, 4));
        then(20, mc -> rearShot("16c-rearview-1920x1080-s4", true, false));
        then(1, mc -> resize(mc, 1280, 720, 4));
        then(20, mc -> rearShot("16d-rearview-1280x720-s4", true, false));
        then(1, mc -> {
            resize(mc, 1280, 720, 2);
            setValue(RearView.class, "Size", 600);
        });
        then(20, mc -> rearShot("16e-rearview-size600", true, false));
        then(1, mc -> {
            setValue(RearView.class, "Size", 400);
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        });
        then(20, mc -> rearShot("16f-rearview-third-person", true, false));
        then(1, mc -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.gui.setScreen(new TooltipScreen(new ItemStack(Items.COOKED_BEEF)));
        });
        then(20, mc -> rearShot("16g-rearview-screen-open", false, false));
        then(1, mc -> setValue(RearView.class, "Show in GUI", true));
        then(20, mc -> rearShot("16h-rearview-show-in-gui", true, true));
        then(1, mc -> {
            mc.gui.setScreen(null);
            setValue(RearView.class, "Show in GUI", false);
            module(RearView.class).setState(false);
        });
        then(10, mc -> rearShot("16i-rearview-off", false, false));
        then(1, mc -> {
            command(mc, "execute at @p run fill ~-12 ~-6 ~-3 ~12 ~8 ~4 minecraft:air");
            command(mc, "tp @p " + rearStart.x + " " + rearStart.y + " " + rearStart.z);
            resize(mc, windowBefore[0], windowBefore[1], windowBefore[2]);
        });
    }

    /**
     * One shot for the hand-in: RearView with Mirror on over a scene that is different left and right (red behind on the
     * left, green behind on the right, so the mirrored frame shows red on its left like a car mirror), with dropped
     * items in front (ItemPhysics lies them flat) and the other new modules on, so their mixins load and run.
     */
    private static void buildMirrorShot() {
        then(1, mc -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            command(mc, "tp @p ~ 200 ~ 0 0");
        });
        then(10, mc -> {
            int x = (int) Math.floor(mc.player.getX());
            int y = (int) Math.floor(mc.player.getY());
            int z = (int) Math.floor(mc.player.getZ());
            // Facing south (+Z): behind is -Z, the player's left is +X.
            command(mc, "fill " + (x - 6) + " " + (y - 1) + " " + (z - 6) + " " + (x + 6) + " " + (y - 1) + " " + (z + 6) + " minecraft:stone");
            command(mc, "fill " + x + " " + (y - 4) + " " + (z - 4) + " " + (x + 14) + " " + (y + 8) + " " + (z - 4) + " minecraft:red_concrete");
            command(mc, "fill " + (x - 14) + " " + (y - 4) + " " + (z - 4) + " " + (x - 1) + " " + (y + 8) + " " + (z - 4) + " minecraft:lime_concrete");
            for (int i = -2; i <= 2; i++) {
                command(mc, "summon item " + (x + 0.5 + i) + " " + y + " " + (z + 3.5) + " {Item:{id:\"minecraft:"
                        + (i % 2 == 0 ? "diamond_sword" : "oak_planks") + "\",count:1},PickupDelay:32767}");
            }
            command(mc, "tp @p " + (x + 0.5) + " " + y + " " + (z + 0.5) + " 0 0");
            resize(mc, 1280, 720, 2);
            for (Class<? extends Module> type : List.of(ItemPhysics.class, NameProtect.class, Streaming.class,
                    BetterTab.class, Blur.class)) {
                module(type).setState(true);
                check(module(type).isEnabled(), type.getSimpleName() + " turns on");
            }
            setValue(RearView.class, "Mirror", true);
            module(RearView.class).setState(true);
            check(module(RearView.class).isEnabled(), "RearView turns on, Mirror on");
        });
        then(40, mc -> shot("17-rearview-mirror"));
        then(1, mc -> {
            setValue(RearView.class, "Mirror", false);
            setValue(RearView.class, "Position", "Top Left");
        });
        then(30, mc -> shot("17b-rearview-top-left"));
        then(1, mc -> {
            setValue(RearView.class, "Position", "Bottom Right");
            for (Class<? extends Module> type : List.of(RearView.class, ItemPhysics.class, NameProtect.class, Streaming.class,
                    BetterTab.class, Blur.class)) {
                module(type).setState(false);
            }
            command(mc, "kill @e[type=minecraft:item]");
        });
    }

    private static BlockPos searchOrigin = BlockPos.ZERO;

    /**
     * ContainerSearch: a chest with diamonds, a sharpness sword, a shulker box with diamonds inside, a paper whose lore
     * says diamonds and some junk; searched for "diamond" (shot 18), the bar's menu (18b). Two more containers are
     * opened to be remembered, then {@code .find diamond} from chat lists them and outlines them in the world (19).
     */
    private static void buildSearchShots() {
        then(1, mc -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.chatVisibility().set(ChatVisiblity.FULL);
            command(mc, "tp @p ~ 200 ~ 0 0");
        });
        then(10, mc -> {
            int x = (int) Math.floor(mc.player.getX());
            int y = (int) Math.floor(mc.player.getY());
            int z = (int) Math.floor(mc.player.getZ());
            searchOrigin = new BlockPos(x, y, z);
            command(mc, "fill " + (x - 8) + " " + (y - 1) + " " + (z - 10) + " " + (x + 8) + " " + (y - 1) + " " + (z + 8) + " minecraft:stone");
            // Wide enough to also clear what the chest mode leaves in the same world.
            command(mc, "fill " + (x - 14) + " " + y + " " + (z - 10) + " " + (x + 14) + " " + (y + 6) + " " + (z + 26) + " minecraft:air");
            command(mc, "setblock " + x + " " + y + " " + (z + 2) + " minecraft:chest[facing=north]");
            command(mc, "setblock " + (x - 3) + " " + y + " " + (z + 2) + " minecraft:chest[facing=north]");
            command(mc, "setblock " + (x + 3) + " " + y + " " + (z + 2) + " minecraft:barrel[facing=north]");
            command(mc, "tp @p " + (x + 0.5) + " " + y + " " + (z + 0.5) + " 0 0");
            resize(mc, 1280, 720, 2);
            module(ContainerSearch.class).setState(true);
            check(module(ContainerSearch.class).isEnabled(), "ContainerSearch turns on");
        });
        then(5, mc -> server(mc, player -> {
            ServerLevel level = (ServerLevel) player.level();
            BlockPos o = searchOrigin;
            ItemStack sword = new ItemStack(Items.IRON_SWORD);
            sword.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 5);
            ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
            shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 16), new ItemStack(Items.GOLD_INGOT, 8))));
            ItemStack paper = new ItemStack(Items.PAPER);
            paper.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Spare diamonds are in the barrel"))));
            fillContainer(level, o.offset(0, 0, 2), new ItemStack(Items.DIAMOND, 5), new ItemStack(Items.DIRT, 64), new ItemStack(Items.COBBLESTONE, 64),
                    shulker, new ItemStack(Items.OAK_LOG, 32), new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.IRON_INGOT, 20),
                    paper, new ItemStack(Items.BREAD, 12), sword, new ItemStack(Items.TORCH, 48), new ItemStack(Items.DIAMOND_PICKAXE));
            ItemStack shulker2 = new ItemStack(Items.DYED_SHULKER_BOX.blue());
            shulker2.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 3))));
            fillContainer(level, o.offset(-3, 0, 2), new ItemStack(Items.STONE, 64), shulker2, new ItemStack(Items.COAL, 30));
            fillContainer(level, o.offset(3, 0, 2), new ItemStack(Items.DIAMOND_BLOCK, 2), new ItemStack(Items.SAND, 64));
        }));
        then(5, mc -> openContainer(mc, searchOrigin.offset(0, 0, 2)));
        then(20, mc -> {
            SearchBar bar = searchBar(mc);
            check(bar != null, "the search bar shows on the chest");
            check(mc.gui.screen() instanceof AbstractContainerScreen<?> screen
                    && screen.getMenu().slots.stream().filter(slot -> !slot.getItem().isEmpty()).count() >= 12, "the chest holds the test items");
            if (bar != null) {
                mc.gui.screen().setFocused(bar);
                bar.setValue("diamond");
            }
        });
        then(10, mc -> shot("18-search-chest"));
        then(1, mc -> {
            SearchBar bar = searchBar(mc);
            if (bar != null) {
                mc.gui.screen().setFocused(null);
                bar.menuOpen = true;
            }
        });
        then(5, mc -> shot("18b-search-menu"));
        then(1, mc -> mc.player.closeContainer());
        then(5, mc -> openContainer(mc, searchOrigin.offset(-3, 0, 2)));
        then(15, mc -> mc.player.closeContainer());
        then(5, mc -> openContainer(mc, searchOrigin.offset(3, 0, 2)));
        then(15, mc -> mc.player.closeContainer());
        then(5, mc -> {
            check(ContainerCache.all().size() >= 3, "three containers remembered (" + ContainerCache.all().size() + ")");
            BlockPos o = searchOrigin;
            command(mc, "tp @p " + (o.getX() + 0.5) + " " + o.getY() + " " + (o.getZ() - 6.5) + " 0 20");
        });
        then(10, mc -> {
            mc.player.connection.sendChat(".find diamond");
            check(ContainerFinder.find("diamond").size() == 3, "find lists the three containers (" + ContainerFinder.find("diamond").size() + ")");
            check(ContainerFinder.alpha() > 0.0F, "the world outline is on");
        });
        then(20, mc -> shot("19-find-result"));
        then(1, mc -> {
            module(ContainerSearch.class).setState(false);
            mc.options.chatVisibility().set(ChatVisiblity.HIDDEN);
        });
    }

    /**
     * ChestContents: a chest with more kinds than the card shows, opened and closed (so remembered), then looked at
     * from 3 blocks (card, leader, outline); a chest and a barrel farther away get tags (shot 20).
     */
    private static void buildChestShot() {
        then(1, mc -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            command(mc, "tp @p ~ 200 ~ 0 0");
        });
        then(10, mc -> {
            int x = (int) Math.floor(mc.player.getX());
            int y = (int) Math.floor(mc.player.getY());
            int z = (int) Math.floor(mc.player.getZ());
            searchOrigin = new BlockPos(x, y, z);
            command(mc, "fill " + (x - 12) + " " + (y - 1) + " " + (z - 4) + " " + (x + 12) + " " + (y - 1) + " " + (z + 24) + " minecraft:grass_block");
            command(mc, "fill " + (x - 12) + " " + y + " " + (z - 4) + " " + (x + 12) + " " + (y + 8) + " " + (z + 24) + " minecraft:air");
            command(mc, "setblock " + x + " " + y + " " + (z + 3) + " minecraft:chest[facing=north]");
            command(mc, "setblock " + (x - 5) + " " + y + " " + (z + 12) + " minecraft:chest[facing=north]");
            command(mc, "setblock " + (x + 6) + " " + y + " " + (z + 16) + " minecraft:barrel[facing=north]");
            command(mc, "tp @p " + (x + 0.5) + " " + y + " " + (z + 0.5) + " 0 0");
            resize(mc, 1280, 720, 2);
            module(ChestContents.class).setState(true);
            check(module(ChestContents.class).isEnabled(), "ChestContents turns on");
        });
        then(5, mc -> server(mc, player -> {
            ServerLevel level = (ServerLevel) player.level();
            BlockPos o = searchOrigin;
            fillContainer(level, o.offset(0, 0, 3), new ItemStack(Items.DIAMOND, 5), new ItemStack(Items.IRON_INGOT, 32),
                    new ItemStack(Items.GOLD_INGOT, 12), new ItemStack(Items.EMERALD, 9), new ItemStack(Items.REDSTONE, 48),
                    new ItemStack(Items.COAL, 64), new ItemStack(Items.LEATHER, 21), new ItemStack(Items.BOOK, 3),
                    new ItemStack(Items.EXPERIENCE_BOTTLE, 16), new ItemStack(Items.GOLDEN_APPLE, 4), new ItemStack(Items.ENDER_PEARL, 12),
                    new ItemStack(Items.COOKED_BEEF, 40), new ItemStack(Items.ARROW, 64));
            if (level.getBlockEntity(o.offset(0, 0, 3)) instanceof Container chest) {
                Item[] extra = {Items.OAK_LOG, Items.COBBLESTONE, Items.TORCH, Items.STRING, Items.BONE, Items.WHEAT, Items.FEATHER,
                        Items.GUNPOWDER, Items.SLIME_BALL, Items.FLINT};
                for (int i = 0; i < extra.length; i++) {
                    chest.setItem(1 + i * 2, new ItemStack(extra[i], 8 + i));
                }
            }
            fillContainer(level, o.offset(-5, 0, 12), new ItemStack(Items.DIRT, 64), new ItemStack(Items.DIAMOND, 5), new ItemStack(Items.IRON_INGOT, 9));
            fillContainer(level, o.offset(6, 0, 16), new ItemStack(Items.WHEAT, 40), new ItemStack(Items.GOLD_INGOT, 14));
        }));
        then(5, mc -> openContainer(mc, searchOrigin.offset(0, 0, 3)));
        then(15, mc -> mc.player.closeContainer());
        then(2, mc -> command(mc, "tp @p " + (searchOrigin.getX() - 4.5) + " " + searchOrigin.getY() + " " + (searchOrigin.getZ() + 10.5) + " 0 0"));
        then(8, mc -> openContainer(mc, searchOrigin.offset(-5, 0, 12)));
        then(15, mc -> mc.player.closeContainer());
        then(2, mc -> command(mc, "tp @p " + (searchOrigin.getX() + 6.5) + " " + searchOrigin.getY() + " " + (searchOrigin.getZ() + 14.5) + " 0 0"));
        then(8, mc -> openContainer(mc, searchOrigin.offset(6, 0, 16)));
        then(15, mc -> mc.player.closeContainer());
        then(2, mc -> {
            check(ContainerCache.all().size() >= 3, "three containers remembered (" + ContainerCache.all().size() + ")");
            command(mc, "tp @p " + (searchOrigin.getX() + 0.5) + " " + searchOrigin.getY() + " " + (searchOrigin.getZ() + 0.5) + " 0 22");
            ChestCard.cardsDrawn = 0;
            ChestCard.tagsDrawn = 0;
        });
        then(30, mc -> {
            check(ChestCard.cardsDrawn > 0, "the card shows on the looked-at chest");
            check(ChestCard.tagsDrawn > 0, "tags show on the farther containers");
            shot("20-chest-card");
        });
        then(1, mc -> module(ChestContents.class).setState(false));
    }

    private static void fillContainer(ServerLevel level, BlockPos pos, ItemStack... stacks) {
        if (level.getBlockEntity(pos) instanceof Container container) {
            for (int i = 0; i < stacks.length; i++) {
                container.setItem(i * 2 % container.getContainerSize(), stacks[i]);
            }
        } else {
            record(false, "no container at " + pos);
        }
    }

    private static void openContainer(Minecraft mc, BlockPos pos) {
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
    }

    private static @Nullable SearchBar searchBar(Minecraft mc) {
        Screen screen = mc.gui.screen();
        if (screen == null) {
            return null;
        }
        return screen.children().stream().filter(SearchBar.class::isInstance).map(SearchBar.class::cast).findFirst().orElse(null);
    }

    private static void resize(Minecraft mc, int width, int height, int guiScale) {
        mc.getWindow().setWindowed(width, height);
        mc.options.guiScale().set(guiScale);
        mc.resizeGui();
    }

    /**
     * Screenshot plus pixel checks of the rear-view frame. {@code shown}: the frame is up, at 1.16's place and size,
     * and shows the red wall behind (strictly red inside, so a hand or HUD in it fails; {@code dimmed} allows a
     * screen's darkened background over it). Not shown: no red where the frame would be.
     */
    private static void rearShot(String name, boolean shown, boolean dimmed) {
        Minecraft mc = Minecraft.getInstance();
        int size = (int) module(RearView.class).getNumberValueBySettingName("Size");
        float scale = SigmaFrame.scaleFactor;
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> {
            int width = image.getWidth();
            int height = image.getHeight();
            int sigmaHeight = (int) ((float) size / ((float) width / (float) height));
            int x0 = Math.round(width - (10 + size) * scale);
            int y0 = Math.round(height - (10 + sigmaHeight) * scale);
            int x1 = Math.round(width - 10 * scale);
            int y1 = Math.round(height - 10 * scale);
            double inside = share(image, x0 + 6, y0 + 6, x1 - 6, y1 - 6, dimmed ? 1 : 0);
            String where = name + " (" + width + "x" + height + ", GUI " + mc.options.guiScale().get() + ")";
            if (shown) {
                check(inside >= (dimmed ? 0.8 : 0.98), where + ": the frame shows the wall behind, "
                        + String.format("%.1f%%", inside * 100.0) + " red" + (dimmed ? " (under the screen's dimming)" : ", nothing else in it"));
                int[] box = redBox(image, width / 2, height / 2, width, height);
                int slack = dimmed ? 8 : 3;
                boolean placed = box != null && Math.abs(box[0] - x0) <= slack && Math.abs(box[1] - y0) <= slack
                        && Math.abs(box[2] - x1) <= slack && Math.abs(box[3] - y1) <= slack;
                check(placed, where + ": frame at " + (box == null ? "nowhere" : box[0] + "," + box[1] + " to " + box[2] + "," + box[3])
                        + ", expected " + x0 + "," + y0 + " to " + x1 + "," + y1 + " (Size " + size + ", window aspect)");
                if (!dimmed) {
                    double front = share(image, x0 - 40, y0 + 10, x0 - 12, y1 - 10, 2);
                    check(front >= 0.95, where + ": the main view beside it still shows the wall in front, "
                            + String.format("%.1f%%", front * 100.0) + " blue");
                }
            } else {
                check(inside < 0.02, where + ": no rear view (" + String.format("%.1f%%", inside * 100.0) + " red where it would be)");
            }
            save(name, image);
        });
    }

    /** Share of pixels in the rectangle that are red (kind 0), dimmed red (1) or blue (2). ARGB pixels. */
    private static double share(NativeImage image, int x0, int y0, int x1, int y1, int kind) {
        int hits = 0;
        int total = 0;
        for (int y = Math.max(0, y0); y < Math.min(image.getHeight(), y1); y++) {
            for (int x = Math.max(0, x0); x < Math.min(image.getWidth(), x1); x++) {
                int argb = image.getPixel(x, y);
                int r = argb >> 16 & 0xFF;
                int g = argb >> 8 & 0xFF;
                int b = argb & 0xFF;
                boolean hit = switch (kind) {
                    case 0 -> r > 90 && r > g + 50 && r > b + 50;
                    case 1 -> r > 25 && r > g + 15 && r > b + 15;
                    default -> b > 80 && b > r + 40 && b > g + 30;
                };
                hits += hit ? 1 : 0;
                total++;
            }
        }
        return total == 0 ? 0.0 : (double) hits / total;
    }

    /** Bounding box {x0, y0, x1, y1} (exclusive end) of strictly red pixels in the given part of the image. */
    private static int @Nullable [] redBox(NativeImage image, int fromX, int fromY, int toX, int toY) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = -1;
        int maxY = -1;
        for (int y = fromY; y < toY; y++) {
            for (int x = fromX; x < toX; x++) {
                int argb = image.getPixel(x, y);
                int r = argb >> 16 & 0xFF;
                int g = argb >> 8 & 0xFF;
                int b = argb & 0xFF;
                if (r > 90 && r > g + 50 && r > b + 50) {
                    minX = Math.min(minX, x);
                    minY = Math.min(minY, y);
                    maxX = Math.max(maxX, x);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        return maxX < 0 ? null : new int[]{minX, minY, maxX + 1, maxY + 1};
    }

    private static void startSamples() {
        samples.clear();
        sampleStart = System.nanoTime();
    }

    /** One sample per tick for {@code ticks} ticks: {ms since {@link #startSamples}, value}. */
    private static void sampleEachTick(int ticks, java.util.function.ToDoubleFunction<Minecraft> value) {
        for (int i = 0; i < ticks; i++) {
            then(0, mc -> samples.add(new double[]{(System.nanoTime() - sampleStart) / 1.0E6, value.applyAsDouble(mc)}));
        }
    }

    /**
     * Progress samples (0 = start, 1 = there) of an eased change: not a jump (the first sample, a tick in, is part of the
     * way), never past the end or backwards, 95% reached between {@code min95} and {@code max95} ms, done by the last.
     */
    private static void checkEasing(String what, double min95, double max95) {
        double previous = 0.0;
        boolean monotonic = true;
        double max = 0.0;
        double at95 = Double.NaN;
        double previousMs = 0.0;
        StringBuilder trace = new StringBuilder();
        for (double[] sample : samples) {
            double p = sample[1];
            monotonic &= p >= previous - 0.002;
            max = Math.max(max, p);
            if (Double.isNaN(at95) && p >= 0.95) {
                at95 = previous >= 0.95 ? sample[0] : previousMs + (sample[0] - previousMs) * (0.95 - previous) / Math.max(1.0E-6, p - previous);
            }
            trace.append(String.format(" %.0fms:%.2f", sample[0], p));
            previous = p;
            previousMs = sample[0];
        }
        double first = samples.isEmpty() ? 1.0 : samples.getFirst()[1];
        double last = samples.isEmpty() ? 0.0 : samples.getLast()[1];
        check(first > 0.02 && first < 0.8 && monotonic && max <= 1.002 && last >= 0.99 && at95 >= min95 && at95 <= max95,
                what + ": eased, 95% at " + String.format("%.0f", at95) + " ms (" + (int) min95 + "-" + (int) max95 + "), no overshoot;" + trace);
    }

    /** Freecam speed samples (share of full speed): speeding up, or gliding down after the key is let go. */
    private static void checkRamp(String what, boolean down) {
        StringBuilder trace = new StringBuilder();
        for (double[] sample : samples) {
            trace.append(String.format(" %.0fms:%.2f", sample[0], sample[1]));
        }
        double first = samples.isEmpty() ? 0.0 : samples.getFirst()[1];
        double last = samples.isEmpty() ? 0.0 : samples.getLast()[1];
        boolean eased = down ? first > 0.2 && first < 0.8 && last < 0.05 : first > 0.2 && first < 0.8 && last > 0.95;
        check(eased, what + " over ~200 ms;" + trace);
    }

    private static void finish(Minecraft mc) {
        finished = true;
        check(errorWatchWorks && listenerErrors.isEmpty(), "0 M5 listener errors during the whole run" + listenerErrorText());
        long failed = RESULTS.stream().filter(line -> line.startsWith("FAIL")).count();
        RESULTS.add((failed == 0 ? "ALL PASSED" : failed + " FAILED") + " (" + RESULTS.size() + " checks)");
        try {
            Files.write(new File(OUT, "results.txt").toPath(), RESULTS);
        } catch (IOException exception) {
            LOGGER.error("[M5 self-test] could not write results", exception);
        }
        LOGGER.info("[M5 self-test] done: {}", RESULTS.getLast());
        mc.stop();
    }

    private static void then(int delay, Consumer<Minecraft> action) {
        STEPS.add(new Step(delay, action));
    }

    private static Module module(Class<? extends Module> type) {
        Module module = Client.getInstance().getModule(type);
        if (module == null) {
            throw new IllegalStateException(type.getSimpleName() + " is not registered");
        }
        return module;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    /**
     * On the title screen, before any world (the ClickGUI can toggle modules there): every M5 module goes on, has each
     * mode and on/off option changed while on, goes off, and then goes on and off once per mode. Nothing may throw.
     */
    private static void noWorldCheck() {
        List<String> failures = new ArrayList<>();
        int steps = 0;
        List<String> unregistered = new ArrayList<>();
        for (Class<? extends Module> type : ALL_M5) {
            Module module = Client.getInstance().getModule(type);
            if (module == null) {
                unregistered.add(type.getSimpleName());
                continue;
            }
            try {
                module.setEnabled(true);
                for (Setting<?> setting : module.getSettingMap().values()) {
                    if (setting instanceof ModeSetting mode) {
                        int original = mode.getModeIndex();
                        for (int i = 0; i < mode.getAvailableModes().size(); i++, steps++) {
                            mode.setModeByIndex(i);
                        }
                        mode.setModeByIndex(original);
                    } else if (setting instanceof BooleanSetting flag) {
                        boolean original = flag.getCurrentValue();
                        flag.setCurrentValue(!original);
                        flag.setCurrentValue(original);
                        steps++;
                    }
                }
                module.setEnabled(false);
                steps++;

                for (Setting<?> setting : module.getSettingMap().values()) {
                    if (setting instanceof ModeSetting mode) {
                        int original = mode.getModeIndex();
                        for (int i = 0; i < mode.getAvailableModes().size(); i++, steps++) {
                            mode.setModeByIndex(i);
                            module.setEnabled(true);
                            module.setEnabled(false);
                        }
                        mode.setModeByIndex(original);
                    }
                }
            } catch (Throwable throwable) {
                failures.add(module.getName() + " " + throwable.getClass().getSimpleName());
                LOGGER.error("[M5 self-test] {} threw with no world", module.getName(), throwable);
                try {
                    module.setEnabled(false);
                } catch (Throwable ignored) {
                    // Already reported.
                }
            }
        }
        check(failures.isEmpty(), "No world: every M5 module, mode and option toggles on the title screen ("
                + Client.getInstance().clientMode + ", " + steps + " steps"
                + (unregistered.isEmpty() ? "" : ", not in this mode: " + String.join(", ", unregistered))
                + (failures.isEmpty() ? ")" : ", threw: " + String.join("; ", failures) + ")"));
    }

    /** Exceptions the event bus logged (and swallowed) from M5 listeners: lane M1's watch, filtered to M5's modules. */
    private static final List<String> listenerErrors = new CopyOnWriteArrayList<>();
    private static boolean errorWatchWorks;

    private static void watchListenerErrors() {
        if (errorWatchWorks) {
            return;
        }

        List<String> listeners = ALL_M5.stream().map(type -> type.getName() + "#").toList();
        LoggerContext context = (LoggerContext) LogManager.getContext(false);
        AbstractAppender appender = new AbstractAppender("M5ListenerErrors", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                String message = event.getMessage().getFormattedMessage();
                if ("Sigma/EventBus".equals(event.getLoggerName()) && listeners.stream().anyMatch(message::contains)) {
                    listenerErrors.add(message.substring(message.lastIndexOf('.') + 1) + " "
                            + (event.getThrown() == null ? "" : event.getThrown().getClass().getSimpleName()));
                }
            }
        };
        appender.start();
        context.getConfiguration().getRootLogger().addAppender(appender, Level.ERROR, null);
        context.updateLoggers();

        // Probe, so a check that sees no errors means something.
        org.slf4j.LoggerFactory.getLogger("Sigma/EventBus").error("Exception from listener: "
                + Zoom.class.getName() + "#appenderProbe (M5 self-test probe, not an error)");
        errorWatchWorks = listenerErrors.size() == 1;
        listenerErrors.clear();
    }

    private static String listenerErrorText() {
        return listenerErrors.isEmpty() ? "" : " (listeners threw: " + String.join("; ", listenerErrors) + ")";
    }

    /** Turns every M5 module that can be on (in this mode) on, and leaves it on for {@link #TITLE_HOLD_TICKS}. */
    private static void holdOnTitleScreen() {
        for (Class<? extends Module> type : ALL_M5) {
            Module module = Client.getInstance().getModule(type);
            if (module != null && !module.isEnabled()) {
                module.setEnabled(true);
                if (module.isEnabled()) {
                    titleHeld.add(module);
                }
            }
        }
        LOGGER.info("[M5 self-test] title screen: {} modules on for {} ticks", titleHeld.size(), TITLE_HOLD_TICKS);
    }

    private static void releaseTitleHold() {
        List<String> failures = new ArrayList<>();
        for (Module module : titleHeld) {
            try {
                module.setEnabled(false);
            } catch (Throwable throwable) {
                failures.add(module.getName() + " " + throwable.getClass().getSimpleName());
                LOGGER.error("[M5 self-test] {} threw turning off after the title-screen hold", module.getName(), throwable);
            }
        }
        check(failures.isEmpty() && !titleHeld.isEmpty(), "No world: " + titleHeld.size() + " M5 modules stayed on " + TITLE_HOLD_TICKS
                + " ticks on the title screen (" + Client.getInstance().clientMode + ")"
                + (failures.isEmpty() ? "" : ", threw: " + String.join("; ", failures)));
        check(errorWatchWorks && listenerErrors.isEmpty(), "No world: 0 M5 listener errors on the title screen"
                + (errorWatchWorks ? "" : " (the error watch did not see its probe)") + listenerErrorText());
        titleHeld.clear();
    }

    /** Old Weather entries (built-in "Old Hypixel" profile, and one that only changed the time) load into Weather + TimeChanger. */
    private static void checkWeatherMigration() {
        Weather weather = (Weather) module(Weather.class);
        TimeChanger timeChanger = (TimeChanger) module(TimeChanger.class);

        weather.resetModuleState();
        timeChanger.resetModuleState();
        weather.initialize(JsonParser.parseString("""
                {"name": "Weather", "enabled": true, "allowed": true, "options": [
                  {"name": "Custom time", "value": true}, {"name": "Time", "value": 19059}, {"name": "Disable rain", "value": true}]}
                """).getAsJsonObject());
        check(weather.isEnabled() && "Clear".equals(weather.getStringSettingValueByName("Weather"))
                        && timeChanger.isEnabled() && timeChanger.getNumberValueBySettingName("Time") == 19059.0F,
                "old Weather entry (Old Hypixel): Weather on and Clear, TimeChanger on at 19059");

        weather.resetModuleState();
        timeChanger.resetModuleState();
        weather.initialize(JsonParser.parseString("""
                {"name": "Weather", "enabled": true, "options": [
                  {"name": "Custom time", "value": true}, {"name": "Time", "value": 1000}, {"name": "Disable rain", "value": false}]}
                """).getAsJsonObject());
        check(!weather.isEnabled() && timeChanger.isEnabled() && timeChanger.getNumberValueBySettingName("Time") == 1000.0F,
                "old time-only Weather entry: Weather off, TimeChanger on at 1000");

        weather.resetModuleState();
        timeChanger.resetModuleState();
        timeChanger.initialize(JsonParser.parseString("""
                {"name": "TimeChanger", "enabled": true, "options": [{"name": "Time", "value": 3000}]}
                """).getAsJsonObject());
        weather.initialize(JsonParser.parseString("""
                {"name": "Weather", "enabled": true, "options": [{"name": "Custom time", "value": true}, {"name": "Time", "value": 1000}]}
                """).getAsJsonObject());
        check(timeChanger.getNumberValueBySettingName("Time") == 3000.0F,
                "TimeChanger's own entry wins over an old Weather time");
    }

    private static void setValue(Class<? extends Module> type, String setting, Object value) {
        Setting raw = module(type).getSettingMap().get(setting);
        raw.setCurrentValue(value);
    }

    private static Vec3 cameraMark = Vec3.ZERO;

    /** Freecam while Baritone paths: Baritone swaps the player's input, so LocalPlayerFreecamMixin flies the camera. */
    private static void buildFreecamPathing() {
        then(20, mc -> {
            BlockPos at = mc.player.blockPosition();
            int x = at.getX(), y = at.getY(), z = at.getZ();
            command(mc, "fill " + (x - 3) + " " + (y - 1) + " " + (z - 3) + " " + (x + 34) + " " + (y - 1) + " " + (z + 3) + " minecraft:stone");
            command(mc, "fill " + (x - 3) + " " + y + " " + (z - 3) + " " + (x + 34) + " " + (y + 4) + " " + (z + 3) + " minecraft:air");
        });
        then(20, mc -> {
            playerStart = mc.player.position();
            BlockPos target = mc.player.blockPosition().offset(30, 0, 0);
            var handle = com.mentalfrostbyte.jello.pathing.PathingService.get()
                    .goTo(target, mc.level.dimension(), com.mentalfrostbyte.jello.pathing.GotoOptions.defaults("freecam-test"));
            check(handle.accepted(), "Baritone accepted a goto 30 blocks east (" + handle.failureReason() + ")");
            module(Freecam.class).setState(true);
            check(VisualsHooks.camera != null && VisualsHooks.camera.kind() == CameraController.Kind.FREECAM, "freecam installs a camera while pathing");
        });
        then(20, mc -> {
            check(!(mc.player.input instanceof net.minecraft.client.player.KeyboardInput),
                    "Baritone drives the player (input is " + mc.player.input.getClass().getName() + ")");
            CameraController camera = VisualsHooks.camera;
            cameraMark = camera == null ? Vec3.ZERO : camera.position(1.0F);
            mc.options.keyJump.setDown(true);
            mc.options.keyLeft.setDown(true);
        });
        then(30, mc -> {
            mc.options.keyJump.setDown(false);
            mc.options.keyLeft.setDown(false);
            CameraController camera = VisualsHooks.camera;
            Vec3 flown = camera == null ? Vec3.ZERO : camera.position(1.0F).subtract(cameraMark);
            check(flown.length() > 3.0, "freecam flew " + String.format("%.1f", flown.length()) + " blocks with the keys while Baritone paths");
            Vec3 walked = mc.player.position().subtract(playerStart);
            check(walked.length() > 2.0, "Baritone kept walking the player (" + String.format("%.1f", walked.length()) + " blocks)");
            shot("fp-01-freecam-while-pathing");
        });
        then(10, mc -> {
            com.mentalfrostbyte.jello.pathing.PathingService.get().forceStop();
            module(Freecam.class).setState(false);
        });
    }

    private static void command(Minecraft mc, String command) {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null) {
            server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
        }
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null) {
            server.execute(() -> server.getPlayerList().getPlayers().forEach(action));
        }
    }

    private static void check(boolean passed, String what) {
        record(passed, what);
    }

    private static void record(boolean passed, String what) {
        String line = (passed ? "PASS " : "FAIL ") + what;
        RESULTS.add(line);
        LOGGER.info("[M5 self-test] {}", line);
    }

    private static void shot(String name) {
        Minecraft mc = Minecraft.getInstance();
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(name, image));
    }

    private static void save(String name, NativeImage image) {
        try (image) {
            File file = new File(OUT, name + ".png");
            Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
            image.writeToFile(file);
            LOGGER.info("[M5 self-test] saved {}", file.getAbsolutePath());
        } catch (IOException exception) {
            LOGGER.error("[M5 self-test] could not save {}", name, exception);
        }
    }

    /** Draws one item's tooltip in the middle of the screen. */
    private static final class TooltipScreen extends Screen {
        private final ItemStack stack;

        TooltipScreen(ItemStack stack) {
            super(Component.literal("M5 tooltip test"));
            this.stack = stack;
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics) {
            int mouseX = graphics.mouseX(); int mouseY = graphics.mouseY(); float a = graphics.partialTicks();
            super.extractRenderState(graphics);
            graphics.setTooltipForNextFrame(this.font, this.stack, this.width / 2 - 80, this.height / 2 - 40);
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }
    }
}
