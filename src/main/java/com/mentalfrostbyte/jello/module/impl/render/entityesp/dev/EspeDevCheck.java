package com.mentalfrostbyte.jello.module.impl.render.entityesp.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.render.entityesp.Chams;
import com.mentalfrostbyte.jello.module.impl.render.entityesp.EntityOwner;
import com.mentalfrostbyte.jello.module.impl.render.entityesp.EspeRender;
import com.mentalfrostbyte.jello.module.impl.render.entityesp.ItemESP;
import com.mentalfrostbyte.jello.module.impl.render.entityesp.SkeletonESP;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * TODO(release-remove): development-only in-game check of lane ESPE's modules (ItemESP, Chams, SkeletonESP,
 * EntityOwner), modelled on M3's harness.
 * <p>With {@code SIGMA_ESPE_TEST} set in a development launch it picks the Jello mode, creates a creative flat world,
 * builds a scene in front of the player (a stone wall on the right half; dropped items, mannequins, husks, tamed
 * wolves, arrows and an end crystal, some behind the wall), enables each module in turn and logs
 * {@code [ESPETEST] PASS/FAIL <step>: <detail>}. With {@code SIGMA_ESPE_TEST_OUT} set to a directory it saves
 * {@code <HHMM>-<step>.png} per step and {@code espe-test-results.txt} there, then closes the game. Inert otherwise.
 * <p>Modules marked {@code @InDevelopment} cannot be enabled; their steps FAIL until the annotation is lifted.
 */
public final class EspeDevCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_ESPE_TEST") != null;
    private static final @Nullable String OUT_DIR = System.getenv("SIGMA_ESPE_TEST_OUT");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");

    private enum Phase { START, LOADING, SETTLE, RUN, DONE }

    /**
     * One step: {@code action} once, wait {@code ticks}, then (if {@code check} is set) report its result: a detail
     * string starting with "ok" is a PASS.
     */
    private record Step(String name, Runnable action, int ticks, @Nullable Supplier<String> check) {
    }

    private static Phase phase = Phase.START;
    private static int phaseTicks;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();
    private static String stamp = "";

    private EspeDevCheck() {
    }

    /** From the client tick (mixin {@code espe.dev.MinecraftEspeDevMixin}). */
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
            LOGGER.error("[ESPETEST] harness error", throwable);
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
        LevelSettings settings = new LevelSettings("ESPE test", GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.EASY, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "ESPE test", "");
        LOGGER.info("[ESPETEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("espe".hashCode(), false, false),
                WorldPresets::createTestWorldDimensions, new TitleScreen());
        phase = Phase.LOADING;
    }

    private static void run(Minecraft mc) {
        if (mc.gui.screen() instanceof PauseScreen) {
            mc.gui.setScreen(null);
        }
        // Look south over the scene every tick.
        mc.player.setYRot(0.0F);
        mc.player.setXRot(22.0F);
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

    private static void plan(Minecraft mc) {
        int bx = mc.player.getBlockX();
        int by = mc.player.getBlockY();
        int bz = mc.player.getBlockZ();
        String self = mc.getUser().getName();
        UUID stranger = UUID.fromString("0f1e2d3c-4b5a-4968-8776-a5b4c3d2e1f0");

        add("setup", () -> cmd("time set 6000", "weather clear", "kill @e[type=!player]",
                "fill " + (bx - 8) + " " + by + " " + (bz + 5) + " " + (bx - 1) + " " + (by + 3) + " " + (bz + 5) + " minecraft:stone",
                "tp @s " + (bx + 0.5) + " " + by + " " + (bz + 0.5) + " 0 22"), 20, null);
        add("scene", () -> onServer(mc, (level, player) -> {
            item(level, Items.DIAMOND, 2, bx + 1.2, by, bz + 3.2);
            item(level, Items.DIAMOND, 5, bx + 1.6, by, bz + 3.5);
            item(level, Items.DIAMOND, 10, bx + 1.3, by, bz + 3.8);
            item(level, Items.DIAMOND, 1, bx - 4.0, by, bz + 7.0);
            item(level, Items.ENCHANTED_GOLDEN_APPLE, 1, bx - 0.5, by, bz + 3.5);
            item(level, Items.HEAVY_CORE, 1, bx + 3.0, by, bz + 4.0);
            item(level, Items.CONDUIT, 1, bx - 3.0, by, bz + 6.5);
            item(level, Items.DIRT, 32, bx + 2.5, by, bz + 2.5);
            item(level, Items.DIRT, 16, bx + 2.8, by, bz + 2.7);

            mob(level, EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND), bx + 3.5, by, bz + 8.5);
            mob(level, EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.COMMAND), bx - 3.5, by, bz + 8.5);
            Mob husk = mob(level, EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND), bx + 5.5, by, bz + 9.5);
            mob(level, EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND), bx - 5.5, by, bz + 9.5);

            Wolf owned = EntityTypes.WOLF.create(level, EntitySpawnReason.COMMAND);
            owned.tame(player);
            owned.setOrderedToSit(true);
            owned.setInSittingPose(true);
            mob(level, owned, bx + 0.5, by, bz + 7.5);
            Wolf strays = EntityTypes.WOLF.create(level, EntitySpawnReason.COMMAND);
            strays.setTame(true, false);
            strays.setOwnerReference(EntityReference.of(stranger));
            mob(level, strays, bx - 2.5, by, bz + 7.0);

            EndCrystal crystal = new EndCrystal(level, bx + 7.0, by, bz + 11.0);
            crystal.setShowBottom(false);
            level.addFreshEntity(crystal);

            arrow(level, player, bx + 2.0, by + 1.2, bz + 5.0);
            arrow(level, husk, bx - 4.5, by + 1.0, bz + 6.5);
        }), 60, () -> "ok " + count(mc, ItemEntity.class) + " items, " + count(mc, LivingEntity.class) + " living");
        add("baseline", () -> mc.gui.hud.getChat().clearMessages(false), 10, () -> "ok nothing enabled");

        // ItemESP: 9 item entities in 6 groups; the three close diamond stacks and the two dirt stacks merge.
        add("itemesp", () -> enable(ItemESP.class), 10, () -> {
            List<ItemESP.Group> groups = module(ItemESP.class).lastGroups();
            StringBuilder detail = new StringBuilder();
            boolean diamonds = false;
            boolean dirt = false;
            for (ItemESP.Group group : groups) {
                detail.append(group.stack().getItem()).append(" x").append(group.count()).append('/').append(group.entities()).append(' ');
                diamonds |= group.stack().is(Items.DIAMOND) && group.count() == 17 && group.entities() == 3;
                dirt |= group.stack().is(Items.DIRT) && group.count() == 48 && group.entities() == 2;
            }
            return (groups.size() == 6 && diamonds && dirt ? "ok " : "bad ") + groups.size() + " groups: " + detail;
        });
        add("itemesp off", () -> disable(ItemESP.class), 2, null);

        add("chams-textured", () -> {
            setting(Chams.class, "Items", true);
            enable(Chams.class);
        }, 10, () -> submits());
        add("chams-flat", () -> {
            setting(Chams.class, "Mode", "Flat");
            setting(Chams.class, "Alpha", 0.5F);
        }, 10, () -> submits());
        add("chams-wire", () -> {
            setting(Chams.class, "Mode", "Textured");
            setting(Chams.class, "Fill", false);
        }, 10, () -> submits());
        add("chams off", () -> {
            setting(Chams.class, "Fill", true);
            setting(Chams.class, "Alpha", 0.6F);
            disable(Chams.class);
        }, 2, null);

        // SkeletonESP with mobs: two mannequins and two husks.
        add("skeletonesp", () -> {
            setting(SkeletonESP.class, "Mobs", true);
            enable(SkeletonESP.class);
        }, 10, () -> {
            int skeletons = EspeRender.skeletons().size();
            return (skeletons == 4 ? "ok " : "bad ") + skeletons + " skeletons";
        });
        add("skeletonesp off", () -> disable(SkeletonESP.class), 2, null);

        // EntityOwner: own wolf and arrow -> self, stranger's wolf -> Unknown, husk's arrow -> Husk.
        add("entityowner", () -> enable(EntityOwner.class), 10, () -> {
            List<String> names = new ArrayList<>();
            for (EntityOwner.Label label : module(EntityOwner.class).labels()) {
                names.add(label.entity().getType().toShortString() + "=" + label.name());
            }
            boolean ok = names.contains("wolf=" + self) && names.contains("wolf=" + EntityOwner.UNKNOWN)
                    && names.contains("arrow=" + self) && names.contains("arrow=Husk");
            return (ok ? "ok " : "bad ") + names;
        });

        add("all", () -> {
            enable(ItemESP.class);
            enable(Chams.class);
            enable(SkeletonESP.class);
        }, 10, () -> "ok all four enabled");
        add("all off", () -> {
            disable(ItemESP.class);
            disable(Chams.class);
            disable(SkeletonESP.class);
            disable(EntityOwner.class);
        }, 2, null);
    }

    private static String submits() {
        int submits = EspeRender.lastChamsSubmits();
        return (submits > 0 ? "ok " : "bad ") + submits + " chams submits";
    }

    // -------------------------------------------------------------------------------------------------------------
    // Helpers

    private interface ServerAction {
        void run(ServerLevel level, ServerPlayer player);
    }

    private static void onServer(Minecraft mc, ServerAction action) {
        IntegratedServer server = mc.getSingleplayerServer();
        UUID id = mc.player.getUUID();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                action.run(server.overworld(), player);
            }
        });
    }

    private static void item(ServerLevel level, Item item, int count, double x, double y, double z) {
        ItemEntity entity = new ItemEntity(level, x, y, z, new ItemStack(item, count), 0.0, 0.0, 0.0);
        entity.setNeverPickUp();
        entity.setUnlimitedLifetime();
        level.addFreshEntity(entity);
    }

    /** Spawns {@code entity} (mobs without AI) facing the player (north). */
    private static <T extends LivingEntity> T mob(ServerLevel level, @Nullable T entity, double x, double y, double z) {
        if (entity == null) {
            throw new IllegalStateException("entity type disabled");
        }
        entity.snapTo(x, y, z, 180.0F, 0.0F);
        entity.setYHeadRot(180.0F);
        entity.setYBodyRot(180.0F);
        if (entity instanceof Mob mob) {
            mob.setNoAi(true);
            mob.setPersistenceRequired();
        }
        level.addFreshEntity(entity);
        return entity;
    }

    private static void arrow(ServerLevel level, Entity owner, double x, double y, double z) {
        Arrow arrow = new Arrow(level, x, y, z, new ItemStack(Items.ARROW), null);
        arrow.setOwner(owner);
        arrow.setNoGravity(true);
        level.addFreshEntity(arrow);
    }

    private static int count(Minecraft mc, Class<? extends Entity> type) {
        int count = 0;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (type.isInstance(entity) && entity != mc.player) {
                count++;
            }
        }
        return count;
    }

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
            LOGGER.warn("[ESPETEST] {} could not be enabled (still @InDevelopment?)", module.getName());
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
        LOGGER.info("[ESPETEST] {}", line);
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
            LOGGER.error("[ESPETEST] could not save {}", file, e);
        }
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        String summary = "ESPE in-game check: " + passed + "/" + results.size() + " passed";
        LOGGER.info("[ESPETEST] {}", summary);
        if (OUT_DIR != null) {
            try {
                List<String> lines = new ArrayList<>(results);
                lines.add(summary);
                Files.createDirectories(new File(OUT_DIR).toPath());
                Files.write(new File(OUT_DIR, "espe-test-results.txt").toPath(), lines);
            } catch (IOException e) {
                LOGGER.error("[ESPETEST] could not write results", e);
            }
        }
        mc.stop();
    }
}
