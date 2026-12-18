package com.mentalfrostbyte.jello.module.impl.render.visx.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.render.tweaks.BossBarTweaks;
import com.mentalfrostbyte.jello.module.impl.render.visx.CustomFOV;
import com.mentalfrostbyte.jello.module.impl.render.visx.TimeChanger;
import com.mentalfrostbyte.jello.module.impl.render.visx.TotemPopGhosts;
import com.mentalfrostbyte.jello.module.impl.render.visx.TotemPopNotify;
import com.mentalfrostbyte.jello.module.impl.render.visx.TotemPops;
import com.mentalfrostbyte.jello.module.impl.render.visx.VisualRange;
import com.mentalfrostbyte.jello.module.impl.render.visx.VisxHooks;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.visuals.VisualsHooks;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * TODO(release-remove): development-only in-game check of lane VISX's modules, modelled on ESPE's harness.
 * <p>With {@code SIGMA_VISX_TEST} set in a development launch it picks the Jello mode, creates a creative flat world
 * and runs: totem pops on server-side mannequins holding totems (real event 35 packets) and on a client-side fake
 * player in a walking/sneaking pose, a death reset, VisualRange with client-side fake players and the friend filter,
 * five boss bars (four identical) stacked/scaled/hidden, CustomFOV values and TimeChanger with a locked moon phase.
 * Logs {@code [VISXTEST] PASS/FAIL <step>: <detail>}. With {@code SIGMA_VISX_TEST_OUT} set to a directory it saves
 * {@code <HHMM>-<step>.png} per step and {@code visx-test-results.txt} there, then closes the game. Inert otherwise.
 */
public final class VisxDevCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_VISX_TEST") != null;
    private static final @Nullable String OUT_DIR = System.getenv("SIGMA_VISX_TEST_OUT");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");

    private enum Phase { START, LOADING, SETTLE, RUN, DONE }

    private record Step(String name, Runnable action, int ticks, @Nullable Supplier<String> check) {
    }

    private static Phase phase = Phase.START;
    private static int phaseTicks;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();
    private static String stamp = "";
    private static float lookPitch = 18.0F;

    private static final UUID MANNEQUIN_A = UUID.fromString("7a11ce00-0000-4000-8000-00000000000a");
    private static final UUID MANNEQUIN_B = UUID.fromString("7a11ce00-0000-4000-8000-00000000000b");
    private static final List<RemotePlayer> fakes = new ArrayList<>();
    private static int nextFakeId = -4200;

    private VisxDevCheck() {
    }

    /** From the client tick (mixin {@code visx.dev.MinecraftVisxDevMixin}). */
    public static void tick(Minecraft mc) {
        if (!ENABLED || phase == Phase.DONE || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }
        try {
            switch (phase) {
                case START -> start(mc);
                case LOADING -> {
                    if (mc.player != null && mc.level != null && mc.gui.screen() == null) {
                        phase = Phase.SETTLE;
                        phaseTicks = 0;
                    }
                }
                case SETTLE -> {
                    if (++phaseTicks >= 60) {
                        plan(mc);
                        phase = Phase.RUN;
                    }
                }
                case RUN -> run(mc);
                default -> {
                }
            }
        } catch (Throwable throwable) {
            LOGGER.error("[VISXTEST] harness error", throwable);
            finish(mc);
        }
    }

    private static void start(Minecraft mc) throws IOException {
        if (mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }
        mc.options.pauseOnLostFocus = false;
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.JELLO);
        }
        stamp = LocalTime.now().format(TIME);
        LevelSettings settings = new LevelSettings("VISX test", GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.EASY, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "VISX test", "");
        LOGGER.info("[VISXTEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("visx".hashCode(), false, false),
                WorldPresets::createTestWorldDimensions, new TitleScreen());
        phase = Phase.LOADING;
    }

    private static void run(Minecraft mc) {
        if (mc.gui.screen() instanceof PauseScreen) {
            mc.gui.setScreen(null);
        }
        mc.player.setYRot(0.0F);
        mc.player.setXRot(lookPitch);
        mc.player.setYHeadRot(0.0F);

        if (current == null) {
            current = steps.poll();
            if (current == null) {
                finish(mc);
                return;
            }
            stepTicks = 0;
            try {
                current.action().run();
            } catch (Throwable throwable) {
                record(mc, false, current.name(), "action threw " + throwable);
                LOGGER.error("[VISXTEST] action", throwable);
                current = null;
                return;
            }
        }
        if (++stepTicks < current.ticks()) {
            return;
        }
        Step step = current;
        current = null;
        if (step.check() != null) {
            String detail;
            try {
                detail = step.check().get();
            } catch (Throwable throwable) {
                detail = "check threw " + throwable;
            }
            record(mc, detail.startsWith("ok"), step.name(), detail);
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Scenario

    /**
     * Until the integrator adds the VISX lines to ModuleRegistry, put the modules into the manager's class map so
     * {@code Client.getModule(Class)} finds them (dev check only; not in the GUI or configs).
     */
    private static void ensureModules() {
        var map = Client.getInstance().moduleManager.getModuleMap();
        List<Module> wanted = List.of(new TotemPopNotify(), new TotemPopGhosts(), new VisualRange(), new BossBarTweaks(),
                new CustomFOV(), new TimeChanger());
        for (Module module : wanted) {
            if (map.putIfAbsent(module.getClass(), module) == null) {
                LOGGER.info("[VISXTEST] {} was not registered; added for the check", module.getName());
            }
        }
    }

    private static void plan(Minecraft mc) {
        ensureModules();
        int bx = mc.player.getBlockX();
        int by = mc.player.getBlockY();
        int bz = mc.player.getBlockZ();

        add("setup", () -> cmd("time set 6000", "weather clear", "kill @e[type=!player]",
                "tp @s " + (bx + 0.5) + " " + by + " " + (bz + 0.5) + " 0 18"), 20, null);
        add("scene", () -> onServer(mc, level -> {
            mannequin(level, MANNEQUIN_A, bx - 1.0, by, bz + 5.0);
            mannequin(level, MANNEQUIN_B, bx + 2.0, by, bz + 5.0);
        }), 40, () -> {
            Entity a = clientEntity(mc, MANNEQUIN_A);
            return (a != null ? "ok " : "bad ") + "mannequin on client: " + a;
        });

        // ---- TotemPopNotify + TotemPopGhosts ----
        add("enable pops", () -> {
            mc.gui.hud.getChat().clearMessages(false);
            enable(TotemPopNotify.class);
            enable(TotemPopGhosts.class);
        }, 5, null);
        add("pop a1", () -> pop(mc, MANNEQUIN_A, true), 5, () -> pops(MANNEQUIN_A, 1, 1));
        add("pop a2", () -> pop(mc, MANNEQUIN_A, true), 6, () -> pops(MANNEQUIN_A, 2, 1));
        add("pop b1", () -> pop(mc, MANNEQUIN_B, true), 6, () -> pops(MANNEQUIN_B, 1, 1));
        add("ghost pose", () -> fakePop(mc, bx + 0.5, by, bz + 3.0), 4, () -> {
            List<TotemPopGhosts.Ghost> ghosts = module(TotemPopGhosts.class).ghosts();
            TotemPopGhosts.Ghost last = ghosts.isEmpty() ? null : ghosts.getLast();
            boolean ok = last != null && last.crouching() && last.limbSpeed() > 0.5F && Math.abs(last.bodyYaw() - 40.0F) < 0.01F;
            return (ok ? "ok " : "bad ") + ghosts.size() + " ghosts, last " + last;
        });
        add("ghosts fade", () -> removeFakes(mc), 40, () -> {
            int left = module(TotemPopGhosts.class).ghosts().size();
            return (left == 0 ? "ok " : "bad ") + left + " ghosts left after 2 s";
        });
        add("death resets", () -> pop(mc, MANNEQUIN_A, false), 10, () -> {
            int a = TotemPops.getPops(MANNEQUIN_A);
            int b = TotemPops.getPops(MANNEQUIN_B);
            return (a == 0 && b == 1 ? "ok " : "bad ") + "a=" + a + " b=" + b + " chat=" + lastChat(mc);
        });
        add("pops off", () -> {
            disable(TotemPopNotify.class);
            disable(TotemPopGhosts.class);
            cmd("kill @e[type=!player]");
        }, 60, null);

        // ---- VisualRange ----
        add("visual range on", () -> {
            mc.gui.hud.getChat().clearMessages(false);
            setting(VisualRange.class, "Sound", true);
            enable(VisualRange.class);
        }, 30, null);
        add("vr enter", () -> fake(mc, "Alice", bx + 3.5, by, bz + 7.0, 200.0F), 5, () -> {
            boolean in = module(VisualRange.class).inRange().containsValue("Alice");
            return (in ? "ok " : "bad ") + "inRange=" + module(VisualRange.class).inRange().values() + " chat=" + lastChat(mc);
        });
        add("vr leave", () -> removeFakes(mc), 5, () -> {
            boolean gone = module(VisualRange.class).inRange().isEmpty();
            return (gone ? "ok " : "bad ") + "inRange=" + module(VisualRange.class).inRange().values() + " chat=" + lastChat(mc);
        });
        add("vr no friends", () -> {
            Client.getInstance().friendManager.addFriend("Bob");
            setting(VisualRange.class, "Players", "No friends");
            fake(mc, "Bob", bx - 2.5, by, bz + 6.0, 160.0F);
            fake(mc, "Carol", bx + 1.5, by, bz + 8.0, 180.0F);
        }, 5, () -> {
            var names = module(VisualRange.class).inRange().values();
            return (names.contains("Carol") && !names.contains("Bob") ? "ok " : "bad ") + names;
        });
        add("vr friends only", () -> setting(VisualRange.class, "Players", "Friends only"), 5, () -> {
            var names = module(VisualRange.class).inRange().values();
            return (names.contains("Bob") && !names.contains("Carol") ? "ok " : "bad ") + names;
        });
        add("vr off", () -> {
            removeFakes(mc);
            Client.getInstance().friendManager.removeFriend("Bob");
            setting(VisualRange.class, "Players", "All");
            disable(VisualRange.class);
        }, 5, null);

        // ---- BossBar, Stacked style (was BossBarStack) ----
        add("bossbars vanilla", () -> {
            List<String> commands = new ArrayList<>();
            for (int i = 1; i <= 4; i++) {
                commands.add("bossbar add visx:w" + i + " \"Wither\"");
                commands.add("bossbar set visx:w" + i + " color purple");
                commands.add("bossbar set visx:w" + i + " value " + (100 - i * 15));
                commands.add("bossbar set visx:w" + i + " players @a");
            }
            commands.add("bossbar add visx:dragon \"Ender Dragon\"");
            commands.add("bossbar set visx:dragon color pink");
            commands.add("bossbar set visx:dragon players @a");
            cmd(commands.toArray(String[]::new));
        }, 20, () -> {
            int events = bossEvents(mc);
            return (events == 5 ? "ok " : "bad ") + events + " boss events";
        });
        add("bossbars stacked", () -> {
            setting(BossBarTweaks.class, "Style", "Stacked");
            enable(BossBarTweaks.class);
        }, 5, () -> VisxHooks.bossBars && VisxHooks.bossStack ? "ok stacking on" : "bad hooks off");
        add("bossbars scaled", () -> setting(BossBarTweaks.class, "Scale", 0.6F), 5,
                () -> Math.abs(module(BossBarTweaks.class).getNumberValueBySettingName("Scale") - 0.6F) < 0.001F && VisxHooks.bossScale == 1.0F
                        ? "ok scale 0.6 around the stack" : "bad scale " + VisxHooks.bossScale);
        add("bossbars unstacked", () -> {
            setting(BossBarTweaks.class, "Style", "Vanilla");
            setting(BossBarTweaks.class, "Scale", 0.8F);
        }, 5, () -> !VisxHooks.bossBars ? "ok five vanilla bars at 0.8" : "bad");
        add("bossbars hidden", () -> setting(BossBarTweaks.class, "Hide", true), 5,
                () -> module(BossBarTweaks.class).getBooleanValueFromSettingName("Hide") ? "ok hidden" : "bad");
        add("bossbars off", () -> {
            setting(BossBarTweaks.class, "Hide", false);
            setting(BossBarTweaks.class, "Scale", 1.0F);
            disable(BossBarTweaks.class);
            List<String> commands = new ArrayList<>();
            for (int i = 1; i <= 4; i++) {
                commands.add("bossbar remove visx:w" + i);
            }
            commands.add("bossbar remove visx:dragon");
            cmd(commands.toArray(String[]::new));
        }, 10, () -> !VisxHooks.bossBars && bossEvents(mc) == 0 ? "ok removed" : "bad " + bossEvents(mc));

        // ---- CustomFOV ----
        add("fov 30", () -> {
            setting(CustomFOV.class, "FOV", 30.0F);
            enable(CustomFOV.class);
        }, 10, () -> fov(mc, 30.0F));
        add("fov 150", () -> setting(CustomFOV.class, "FOV", 150.0F), 10, () -> fov(mc, 150.0F));
        add("fov off", () -> disable(CustomFOV.class), 10,
                () -> VisualsHooks.baseFov < 0.0F ? fov(mc, mc.options.fov().get()) : "bad baseFov " + VisualsHooks.baseFov);

        // ---- TimeChanger ----
        add("time midnight full moon", () -> {
            lookPitch = -75.0F;
            setting(TimeChanger.class, "Time", 18000.0F);
            setting(TimeChanger.class, "Lock moon phase", true);
            setting(TimeChanger.class, "Moon phase", "Full moon");
            enable(TimeChanger.class);
        }, 10, () -> time(mc, 18000L, MoonPhase.FULL_MOON));
        add("time third quarter", () -> setting(TimeChanger.class, "Moon phase", "Third quarter"), 10,
                () -> time(mc, 18000L, MoonPhase.THIRD_QUARTER));
        add("time sunset", () -> {
            lookPitch = 0.0F;
            mc.player.setYRot(-90.0F);
            setting(TimeChanger.class, "Time", 12600.0F);
        }, 10, () -> time(mc, 12600L, MoonPhase.THIRD_QUARTER));
        add("time off", () -> {
            lookPitch = 18.0F;
            disable(TimeChanger.class);
        }, 10, () -> VisualsHooks.customTime < 0L && VisxHooks.moonPhase < 0 ? "ok reset" : "bad "
                + VisualsHooks.customTime + "/" + VisxHooks.moonPhase);
    }

    // -------------------------------------------------------------------------------------------------------------
    // Actions

    private interface ServerAction {
        void run(ServerLevel level);
    }

    private static void onServer(Minecraft mc, ServerAction action) {
        IntegratedServer server = mc.getSingleplayerServer();
        server.execute(() -> action.run(server.overworld()));
    }

    private static void mannequin(ServerLevel level, UUID id, double x, double y, double z) {
        Mannequin mannequin = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
        if (mannequin == null) {
            throw new IllegalStateException("mannequin disabled");
        }
        mannequin.setUUID(id);
        mannequin.snapTo(x, y, z, 180.0F, 0.0F);
        mannequin.setYHeadRot(180.0F);
        mannequin.setYBodyRot(180.0F);
        level.addFreshEntity(mannequin);
    }

    /** Server side: give a totem (or not) and deal a lethal hit. */
    private static void pop(Minecraft mc, UUID id, boolean totem) {
        onServer(mc, level -> {
            if (level.getEntity(id) instanceof Mannequin mannequin) {
                mannequin.setItemInHand(InteractionHand.MAIN_HAND, totem ? new ItemStack(Items.TOTEM_OF_UNDYING) : ItemStack.EMPTY);
                mannequin.damageCooldownTime = 0;
                mannequin.hurtServer(level, level.damageSources().generic(), 1000.0F);
            } else {
                LOGGER.warn("[VISXTEST] mannequin {} missing on the server", id);
            }
        });
    }

    /** Client side: a fake player sneaking mid-stride, turned 40 degrees, pops (the real packet handler). */
    private static void fakePop(Minecraft mc, double x, double y, double z) {
        RemotePlayer bob = fake(mc, "Ghosty", x, y, z, 40.0F);
        bob.setYHeadRot(75.0F);
        bob.setXRot(25.0F);
        bob.setPose(Pose.CROUCHING);
        for (int i = 0; i < 6; i++) {
            bob.walkAnimation.update(1.0F, 1.0F, 1.0F);
        }
        bob.walkAnimation.setSpeed(0.9F);
        mc.getConnection().handleEntityEvent(new ClientboundEntityEventPacket(bob, EntityEvent.PROTECTED_FROM_DEATH));
    }

    private static RemotePlayer fake(Minecraft mc, String name, double x, double y, double z, float yaw) {
        RemotePlayer player = new RemotePlayer(mc.level, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
        player.setId(nextFakeId--);
        player.snapTo(x, y, z, yaw, 0.0F);
        player.setYBodyRot(yaw);
        player.setYHeadRot(yaw);
        mc.level.addEntity(player);
        fakes.add(player);
        return player;
    }

    private static void removeFakes(Minecraft mc) {
        for (RemotePlayer player : fakes) {
            mc.level.removeEntity(player.getId(), Entity.RemovalReason.DISCARDED);
        }
        fakes.clear();
    }

    // -------------------------------------------------------------------------------------------------------------
    // Checks

    private static String pops(UUID id, int expected, int minGhosts) {
        int count = TotemPops.getPops(id);
        int ghosts = module(TotemPopGhosts.class).ghosts().size();
        return (count == expected && ghosts >= minGhosts ? "ok " : "bad ") + "pops=" + count + " ghosts=" + ghosts
                + " chat=" + lastChat(Minecraft.getInstance());
    }

    private static @Nullable Entity clientEntity(Minecraft mc, UUID id) {
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity.getUUID().equals(id)) {
                return entity;
            }
        }
        return null;
    }

    private static String lastChat(Minecraft mc) {
        try {
            Field field = ChatComponent.class.getDeclaredField("allMessages");
            field.setAccessible(true);
            List<?> messages = (List<?>) field.get(mc.gui.hud.getChat());
            return messages.isEmpty() ? "-" : "\"" + ((GuiMessage) messages.getFirst()).content().getString() + "\"";
        } catch (ReflectiveOperationException e) {
            return "?";
        }
    }

    private static int bossEvents(Minecraft mc) {
        try {
            Field field = BossHealthOverlay.class.getDeclaredField("events");
            field.setAccessible(true);
            return ((Map<?, ?>) field.get(mc.gui.hud.getBossOverlay())).size();
        } catch (ReflectiveOperationException e) {
            return -1;
        }
    }

    private static String fov(Minecraft mc, float expected) {
        try {
            Camera camera = mc.gameRenderer.mainCamera();
            Field field = Camera.class.getDeclaredField("fov");
            field.setAccessible(true);
            float fov = field.getFloat(camera);
            return (Math.abs(fov - expected) < 1.0F ? "ok " : "bad ") + "fov=" + fov + " expected " + expected;
        } catch (ReflectiveOperationException e) {
            return "bad " + e;
        }
    }

    private static String time(Minecraft mc, long expected, MoonPhase phase) {
        MoonPhase now = mc.level.environmentAttributes().getValue(EnvironmentAttributes.MOON_PHASE, mc.player.position());
        boolean ok = VisualsHooks.customTime == expected && now == phase;
        return (ok ? "ok " : "bad ") + "customTime=" + VisualsHooks.customTime + " moon=" + now + " lock=" + VisxHooks.moonPhase;
    }

    // -------------------------------------------------------------------------------------------------------------
    // Helpers

    private static void add(String name, Runnable action, int ticks, @Nullable Supplier<String> check) {
        steps.add(new Step(name, action, ticks, check));
    }

    private static void cmd(String... commands) {
        for (String command : commands) {
            Minecraft.getInstance().player.connection.sendCommand(command);
        }
    }

    private static <T extends Module> T module(Class<T> type) {
        T module = Client.getInstance().getModule(type);
        if (module == null) {
            throw new IllegalStateException(type.getSimpleName() + " is not registered (ModuleRegistry)");
        }
        return module;
    }

    private static void enable(Class<? extends Module> type) {
        Module module = module(type);
        module.setEnabled(true);
        if (!module.isEnabled()) {
            LOGGER.warn("[VISXTEST] {} could not be enabled", module.getName());
        }
    }

    private static void disable(Class<? extends Module> type) {
        module(type).setEnabled(false);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void setting(Class<? extends Module> type, String name, Object value) {
        Setting setting = module(type).getSettingMap().get(name);
        setting.setCurrentValue(value);
    }

    private static void record(Minecraft mc, boolean pass, String step, String detail) {
        String line = (pass ? "PASS " : "FAIL ") + step + ": " + detail;
        results.add(line);
        LOGGER.info("[VISXTEST] {}", line);
        if (OUT_DIR != null) {
            String slug = step.toLowerCase().replaceAll("[^a-z0-9]+", "-");
            File file = new File(OUT_DIR, stamp + "-" + slug + (pass ? "" : "-FAIL") + ".png");
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
        }
    }

    private static void save(NativeImage image, File file) {
        try (image) {
            Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
            image.writeToFile(file);
        } catch (IOException e) {
            LOGGER.error("[VISXTEST] could not save {}", file, e);
        }
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        String summary = "VISX in-game check: " + passed + "/" + results.size() + " passed";
        LOGGER.info("[VISXTEST] {}", summary);
        if (OUT_DIR != null) {
            try {
                List<String> lines = new ArrayList<>(results);
                lines.add(summary);
                Files.createDirectories(new File(OUT_DIR).toPath());
                Files.write(new File(OUT_DIR, "visx-test-results.txt").toPath(), lines);
            } catch (IOException e) {
                LOGGER.error("[VISXTEST] could not write results", e);
            }
        }
        mc.stop();
    }
}
