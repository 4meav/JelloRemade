package com.mentalfrostbyte.jello.module.impl.render.worldrender.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.render.jello.ESP;
import com.mentalfrostbyte.jello.module.impl.render.worldrender.EntityGlow;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Dev-only in-world check of lane M4's modules. Run with {@code SIGMA_M4_TEST_OUT=<folder>} and
 * {@code ./gradlew runClient --args="--quickPlaySingleplayer <world>"}. In the world it spawns still targets in
 * front of the player, toggles modules through the normal {@code setState} path, saves a screenshot per step, writes
 * PASS/FAIL lines to {@code results.txt} and closes the game. Without the variable, or outside a development
 * environment, it does nothing.
 */
public final class WorldRenderSelfTest {
    private static final @Nullable String OUT = System.getenv("SIGMA_M4_TEST_OUT");
    public static final boolean ENABLED = OUT != null && FabricLoader.getInstance().isDevelopmentEnvironment();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int WARMUP_TICKS = 100;

    private static final List<Step> STEPS = new ArrayList<>();
    private static final List<String> RESULTS = new ArrayList<>();
    private static int inWorldTicks;
    private static int stepIndex;
    private static int waited;

    private record Step(int delay, Consumer<Minecraft> action) {
    }

    private WorldRenderSelfTest() {
    }

    static {
        if (ENABLED) {
            buildSteps();
        }
    }

    /** End of every client tick. */
    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || stepIndex >= STEPS.size() || ++inWorldTicks < WARMUP_TICKS) {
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
            LOGGER.error("[M4 self-test] step {} failed", stepIndex, exception);
        }
    }

    private static void buildSteps() {
        then(0, mc -> {
            if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
                Client.getInstance().setupClient(ClientMode.JELLO);
            }
            mc.options.pauseOnLostFocus = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            command(mc, "gamemode creative @a");
            command(mc, "time set noon");
            command(mc, "weather clear");
            command(mc, "kill @e[type=!player]");
            command(mc, "tp @a ~ ~ ~ 0 0");
        });
        // Targets: a creeper (monster) and a cow (passive) in the open, a husk behind a stone wall.
        then(10, mc -> {
            command(mc, "execute as @p at @p run fill ^-4 ^-1 ^2 ^4 ^-1 ^10 grass_block");
            command(mc, "execute as @p at @p run fill ^-4 ^ ^2 ^4 ^3 ^10 air");
            command(mc, "execute as @p at @p run fill ^-1 ^ ^7 ^1 ^2 ^7 stone");
            command(mc, "execute as @p at @p run summon creeper ^2 ^ ^5 {NoAI:1b,Silent:1b}");
            command(mc, "execute as @p at @p run summon cow ^-2 ^ ^5 {NoAI:1b,Silent:1b}");
            command(mc, "execute as @p at @p run summon husk ^ ^ ^9 {NoAI:1b,Silent:1b}");
            mc.player.setXRot(10.0F);
        });
        then(40, mc -> {
            check(find(mc, EntityTypes.CREEPER) != null && find(mc, EntityTypes.COW) != null && find(mc, EntityTypes.HUSK) != null,
                    "targets spawned");
            check(!EntityGlow.isGlowing(find(mc, EntityTypes.CREEPER), false), "no glow before ESP");
            shot("01-baseline");
        });

        // Jello ESP, Vanilla mode, mobs and passives.
        then(1, mc -> {
            setValue(ESP.class, "Type", "Vanilla");
            setValue(ESP.class, "Show Mobs", true);
            setValue(ESP.class, "Show Passives", true);
            module(ESP.class).setState(true);
        });
        then(20, mc -> {
            check(module(ESP.class).isEnabled(), "ESP enabled");
            check(EntityGlow.isGlowing(find(mc, EntityTypes.CREEPER), false), "creeper glows (Show Mobs)");
            check(EntityGlow.isGlowing(find(mc, EntityTypes.COW), false), "cow glows (Show Passives)");
            check(EntityGlow.isGlowing(find(mc, EntityTypes.HUSK), false), "husk behind the wall glows");
            check(!EntityGlow.isGlowing(mc.player, false), "own player does not glow");
            shot("02-vanilla-esp-mobs-passives");
        });
        then(1, mc -> setValue(ESP.class, "Show Passives", false));
        then(10, mc -> {
            check(!EntityGlow.isGlowing(find(mc, EntityTypes.COW), false), "cow stops glowing without Show Passives");
            check(EntityGlow.isGlowing(find(mc, EntityTypes.CREEPER), false), "creeper still glows");
            shot("03-vanilla-esp-mobs-only");
        });
        then(1, mc -> module(ESP.class).setState(false));
        then(10, mc -> {
            check(!EntityGlow.isGlowing(find(mc, EntityTypes.CREEPER), false), "glow cleared when ESP is disabled");
            shot("04-esp-off");
        });

        then(20, mc -> {
            long failed = RESULTS.stream().filter(line -> line.startsWith("FAIL")).count();
            RESULTS.add((failed == 0 ? "ALL PASSED" : failed + " FAILED") + " (" + RESULTS.size() + " checks)");
            try {
                Files.write(new File(OUT, "results.txt").toPath(), RESULTS);
            } catch (IOException exception) {
                LOGGER.error("[M4 self-test] could not write results", exception);
            }
            LOGGER.info("[M4 self-test] done: {}", RESULTS.getLast());
            mc.stop();
        });
    }

    private static void then(int delay, Consumer<Minecraft> action) {
        STEPS.add(new Step(delay, action));
    }

    private static @Nullable Entity find(Minecraft mc, EntityType<?> type) {
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity.getType() == type) {
                return entity;
            }
        }
        return null;
    }

    private static Module module(Class<? extends Module> type) {
        Module module = Client.getInstance().getModule(type);
        if (module == null) {
            throw new IllegalStateException(type.getSimpleName() + " is not registered");
        }
        return module;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void setValue(Class<? extends Module> type, String setting, Object value) {
        Setting raw = module(type).getSettingMap().get(setting);
        if (raw == null) {
            throw new IllegalStateException(type.getSimpleName() + " has no setting " + setting);
        }
        raw.setCurrentValue(value);
    }

    private static void command(Minecraft mc, String command) {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null) {
            server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
        }
    }

    private static void check(boolean passed, String what) {
        record(passed, what);
    }

    private static void record(boolean passed, String what) {
        String line = (passed ? "PASS " : "FAIL ") + what;
        RESULTS.add(line);
        LOGGER.info("[M4 self-test] {}", line);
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
            LOGGER.info("[M4 self-test] saved {}", file.getAbsolutePath());
        } catch (IOException exception) {
            LOGGER.error("[M4 self-test] could not save {}", name, exception);
        }
    }
}
