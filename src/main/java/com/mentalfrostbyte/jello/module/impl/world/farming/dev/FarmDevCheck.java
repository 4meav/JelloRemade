package com.mentalfrostbyte.jello.module.impl.world.farming.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.world.farming.AutoBreed;
import com.mentalfrostbyte.jello.module.impl.world.farming.AutoFarm;
import com.mentalfrostbyte.jello.module.impl.world.farming.AutoShear;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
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
import java.util.function.BooleanSupplier;

/**
 * TODO(release-remove): development-only in-game check of lane FARM's modules (pattern: lane M3's {@code M3DevCheck}).
 * <p>With the environment variable {@code SIGMA_FARM_TEST} set in a development launch, {@link AutoFarm}'s constructor
 * calls {@link #register()}, which hooks Fabric's client tick (no mixin). Modules are built when a client mode is
 * picked, so pick Jello on the mode screen, or launch with {@code -Dsigma.c2.shot=<tmp.png> -Dsigma.c2.shotMode=jello}
 * (lane C2's DevShot picks it). The check then creates a superflat survival world with cheats, builds a test farm with
 * commands (mature and immature crops, stems, cane, cactus, bamboo, kelp, wart, cocoa, berries, cows, sheep), runs each
 * module and logs {@code [FARMTEST] PASS/FAIL/SKIP <step>}. With {@code SIGMA_FARM_TEST_OUT} set to a directory it
 * saves a screenshot per reported step there ({@code HHMM-<step>.png}) and writes {@code farm-test-results.txt}. The
 * game closes when all steps ran. Inert in a normal launch.
 */
public final class FarmDevCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_FARM_TEST") != null;
    private static final @Nullable String OUT_DIR = System.getenv("SIGMA_FARM_TEST_OUT");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");

    private enum Phase { START, LOADING, SETTLE, RUN, DONE }

    /** One step: {@code action} once, then wait until {@code until} holds (PASS) or {@code ticks} ran out (FAIL). */
    private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
    }

    private static boolean registered;
    private static Phase phase = Phase.START;
    private static int phaseTicks;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();
    /** Feet position of the player when the farm was built; every build command is relative to it. */
    private static BlockPos origin = BlockPos.ZERO;
    private static int wheatBefore;

    private FarmDevCheck() {
    }

    /** From {@link AutoFarm}'s constructor; hooks the client tick once, only in a dev launch with SIGMA_FARM_TEST. */
    public static void register() {
        if (ENABLED && !registered && FabricLoader.getInstance().isDevelopmentEnvironment()) {
            registered = true;
            ClientTickEvents.END_CLIENT_TICK.register(FarmDevCheck::tick);
            LOGGER.info("[FARMTEST] harness armed");
        }
    }

    private static void tick(Minecraft mc) {
        if (phase == Phase.DONE) {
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
            LOGGER.error("[FARMTEST] harness error", throwable);
            finish(mc);
        }
    }

    private static void start(Minecraft mc) throws IOException {
        if (mc.gui.overlay() != null || mc.gui.screen() == null || Client.getInstance().moduleManager == null) {
            return;
        }
        mc.options.pauseOnLostFocus = false;
        LevelSettings settings = new LevelSettings("Farm test", GameType.SURVIVAL,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "Farm test", "");
        LOGGER.info("[FARMTEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("farm".hashCode(), false, false),
                WorldPresets::createTestWorldDimensions, new TitleScreen());
        phase = Phase.LOADING;
    }

    private static void run(Minecraft mc) {
        if (mc.gui.screen() instanceof PauseScreen) {
            mc.gui.setScreen(null);
        }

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
                record(mc, "FAIL", current.name() + " (action threw " + throwable + ")");
                current = null;
                return;
            }
            if (current == null) {
                return; // the action reported SKIP itself
            }
        }

        stepTicks++;
        Step step = current;
        if (step.until() == null) {
            if (stepTicks >= step.ticks()) {
                current = null;
            }
            return;
        }

        boolean done;
        try {
            done = stepTicks >= 2 && step.until().getAsBoolean();
        } catch (Throwable throwable) {
            done = false;
        }

        if (done) {
            if (step.report()) {
                record(mc, "PASS", step.name() + " (" + stepTicks + " ticks)");
            }
            current = null;
        } else if (stepTicks >= step.ticks()) {
            record(mc, "FAIL", step.name() + " (timed out after " + stepTicks + " ticks)");
            current = null;
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Scenarios

    private static void plan(Minecraft mc) {
        origin = mc.player.blockPosition();
        LOGGER.info("[FARMTEST] origin {}", origin);
        add("world rules", () -> cmd("gamerule random_tick_speed 0", "gamerule spawn_mobs false", "gamerule advance_time false",
                "gamerule advance_weather false", "time set day", "weather clear"), null, 10, false);

        planCrops();
        planSlowCrops();
        planBonemealAndTill();
        planCollect();
        planBaritone();
        planBreed();
        planShear();

        // Lets the last screenshot readback finish before the game stops.
        add("end", () -> {
        }, null, 40, false);
    }

    /** Age crops, wart, cocoa, torchflower, pitcher and berries: harvested at max age, replanted, young ones kept. */
    private static void planCrops() {
        add("crops: build", () -> {
            clearArea();
            cmd(set(2, -1, 0, "farmland[moisture=7]"), set(2, 0, 0, "wheat[age=7]"),
                    set(2, -1, 1, "farmland[moisture=7]"), set(2, 0, 1, "wheat[age=3]"),
                    set(2, -1, -1, "farmland[moisture=7]"), set(2, 0, -1, "carrots[age=7]"),
                    set(2, -1, -2, "farmland[moisture=7]"), set(2, 0, -2, "potatoes[age=7]"),
                    set(2, -1, 2, "farmland[moisture=7]"), set(2, 0, 2, "beetroots[age=3]"),
                    set(3, -1, 0, "farmland[moisture=7]"), set(3, 0, 0, "torchflower"),
                    set(3, -1, 1, "farmland[moisture=7]"), set(3, 0, 1, "pitcher_crop[age=4,half=lower]"),
                    set(3, 1, 1, "pitcher_crop[age=4,half=upper]"),
                    set(-2, -1, 0, "soul_sand"), set(-2, 0, 0, "nether_wart[age=3]"),
                    set(-2, -1, 1, "soul_sand"), set(-2, 0, 1, "nether_wart[age=1]"),
                    set(-3, 0, -1, "jungle_log"), set(-2, 0, -1, "cocoa[age=2,facing=west]"),
                    set(0, 0, 2, "sweet_berry_bush[age=3]"),
                    set(0, 0, -3, "pumpkin"),
                    "item replace entity @s hotbar.0 with wheat_seeds 4",
                    "item replace entity @s inventory.0 with carrot 2", "item replace entity @s inventory.1 with potato 2",
                    "item replace entity @s inventory.2 with beetroot_seeds 2", "item replace entity @s inventory.3 with torchflower_seeds 2",
                    "item replace entity @s inventory.4 with pitcher_pod 2", "item replace entity @s inventory.5 with nether_wart 2",
                    "item replace entity @s inventory.6 with cocoa_beans 2", "item replace entity @s inventory.7 with diamond_axe");
            look(-90.0F, 40.0F);
        }, null, 20, false);
        add("crops: setup", () -> shot("crops-setup"), null, 10, false);
        add("crops: enable AutoFarm", () -> enable(AutoFarm.class), () -> isEnabled(AutoFarm.class), 5, false);
        add("AutoFarm harvests and replants wheat, carrots, potatoes, beetroot", () -> {
        }, () -> young(2, 0, 0, Blocks.WHEAT) && young(2, 0, -1, Blocks.CARROTS) && young(2, 0, -2, Blocks.POTATOES)
                && young(2, 0, 2, Blocks.BEETROOTS), 100, true);
        add("AutoFarm keeps immature wheat and wart", () -> {
        }, () -> age(2, 0, 1, Blocks.WHEAT) == 3 && age(-2, 0, 1, Blocks.NETHER_WART) == 1, 5, true);
        add("AutoFarm harvests and replants torchflower and pitcher", () -> {
        }, () -> young(3, 0, 0, Blocks.TORCHFLOWER_CROP) && young(3, 0, 1, Blocks.PITCHER_CROP), 100, true);
        add("AutoFarm harvests and replants nether wart", () -> {
        }, () -> young(-2, 0, 0, Blocks.NETHER_WART), 100, true);
        add("AutoFarm harvests and replants cocoa on the log", () -> {
        }, () -> young(-2, 0, -1, Blocks.COCOA) && block(-2, 0, -1).getValue(BlockStateProperties.HORIZONTAL_FACING).getStepX() == -1, 100, true);
        add("AutoFarm picks sweet berries without breaking the bush", () -> {
        }, () -> age(0, 0, 2, Blocks.SWEET_BERRY_BUSH) == 1 && got(Items.SWEET_BERRIES), 100, true);
        add("AutoFarm leaves a pumpkin without a stem", () -> {
        }, () -> block(0, 0, -3).is(Blocks.PUMPKIN), 5, true);
        add("crops: off", () -> disable(AutoFarm.class), null, 5, false);
    }

    /** Melon and pumpkin (fruit only), sugar cane, cactus, bamboo and kelp (above the base). */
    private static void planSlowCrops() {
        add("slow crops: build", () -> {
            clearArea();
            cmd("clear @s",
                    set(0, -1, -2, "farmland[moisture=7]"), set(1, 0, -2, "melon"), set(0, 0, -2, "attached_melon_stem[facing=east]"),
                    set(-1, -1, -2, "farmland[moisture=7]"), set(-2, 0, -2, "pumpkin"), set(-1, 0, -2, "attached_pumpkin_stem[facing=west]"),
                    set(3, -1, -2, "water"), fill(2, 0, -2, 2, 2, -2, "sugar_cane"),
                    set(-2, -1, 2, "sand"), fill(-2, 0, 2, -2, 2, 2, "cactus"),
                    fill(2, 0, 2, 2, 2, 2, "bamboo"),
                    fill(-4, 0, 0, -4, 2, 0, "glass"), fill(-2, 0, 0, -2, 2, 0, "glass"),
                    fill(-3, 0, -1, -3, 2, -1, "glass"), fill(-3, 0, 1, -3, 2, 1, "glass"),
                    fill(-3, 0, 0, -3, 1, 0, "kelp_plant"), set(-3, 2, 0, "kelp"),
                    "item replace entity @s inventory.0 with diamond_axe", "item replace entity @s inventory.1 with iron_sword");
            look(180.0F, 30.0F);
        }, null, 20, false);
        add("slow crops: setup", () -> shot("slow-crops-setup"), null, 10, false);
        add("slow crops: enable AutoFarm", () -> enable(AutoFarm.class), () -> isEnabled(AutoFarm.class), 5, false);
        add("AutoFarm cuts sugar cane, bamboo and kelp above the base", () -> {
        }, () -> block(2, 0, -2).is(Blocks.SUGAR_CANE) && !block(2, 1, -2).is(Blocks.SUGAR_CANE)
                && block(2, 0, 2).is(Blocks.BAMBOO) && !block(2, 1, 2).is(Blocks.BAMBOO)
                && isKelp(block(-3, 0, 0)) && !isKelp(block(-3, 1, 0)), 120, true);
        add("AutoFarm breaks melon and pumpkin, keeps the stems", () -> {
        }, () -> block(1, 0, -2).isAir() && block(-2, 0, -2).isAir() && !block(0, 0, -2).isAir() && !block(-1, 0, -2).isAir()
                && got(Items.MELON_SLICE) && got(Items.PUMPKIN), 200, true); // drops: the server broke them, not just the prediction
        add("AutoFarm cuts cactus above the base (multi-tick by hand)", () -> {
        }, () -> block(-2, 0, 2).is(Blocks.CACTUS) && !block(-2, 1, 2).is(Blocks.CACTUS) && got(Items.CACTUS), 200, true);
        add("slow crops: off", () -> disable(AutoFarm.class), null, 5, false);
    }

    /** Bone meal grows a fresh crop to harvest; the hoe tills grass next to water, which then gets planted. */
    private static void planBonemealAndTill() {
        add("bonemeal: build", () -> {
            clearArea();
            cmd("clear @s", set(2, -1, 0, "farmland[moisture=7]"), set(2, 0, 0, "wheat[age=0]"),
                    "item replace entity @s inventory.0 with bone_meal 16", "item replace entity @s hotbar.1 with wheat_seeds 4");
            setting(AutoFarm.class, "Bonemeal", true);
            look(-90.0F, 40.0F);
        }, null, 20, false);
        add("bonemeal: enable AutoFarm", () -> enable(AutoFarm.class), () -> isEnabled(AutoFarm.class), 5, false);
        add("AutoFarm bonemeals, harvests and replants", () -> {
        }, () -> count(Items.BONE_MEAL) < 16 && got(Items.WHEAT) && young(2, 0, 0, Blocks.WHEAT), 160, true);
        add("till: set up", () -> {
            disable(AutoFarm.class);
            setting(AutoFarm.class, "Bonemeal", false);
            setting(AutoFarm.class, "Till", true);
            clearArea();
            cmd("clear @s", set(-2, -1, 0, "water"), "item replace entity @s inventory.0 with iron_hoe",
                    "item replace entity @s inventory.1 with wheat_seeds 64");
            look(90.0F, 40.0F);
        }, null, 20, false);
        add("till: enable AutoFarm", () -> enable(AutoFarm.class), () -> isEnabled(AutoFarm.class), 5, false);
        add("AutoFarm tills grass by water and plants it", () -> {
        }, () -> block(-1, -1, 0).is(Blocks.FARMLAND) && block(-1, 0, 0).is(Blocks.WHEAT)
                && block(-3, -1, 1).is(Blocks.FARMLAND), 160, true);
        add("till: off", () -> {
            disable(AutoFarm.class);
            setting(AutoFarm.class, "Till", false);
        }, null, 5, false);
    }

    /** "Collect items: Walk" walks to drops out of pickup range. */
    private static void planCollect() {
        add("collect: set up", () -> {
            clearArea();
            cmd("clear @s", home(),
                    "summon item " + rel(3, 0, 0) + " {Item:{id:\"minecraft:wheat\",count:5},PickupDelay:0s}",
                    "summon item " + rel(-1, 0, 3) + " {Item:{id:\"minecraft:carrot\",count:3},PickupDelay:0s}");
            setting(AutoFarm.class, "Collect items", "Walk");
            look(-90.0F, 30.0F);
        }, null, 10, false);
        add("collect: enable AutoFarm", () -> enable(AutoFarm.class), () -> isEnabled(AutoFarm.class), 5, false);
        add("AutoFarm walks to and picks up drops", () -> {
        }, () -> count(Items.WHEAT) == 5 && count(Items.CARROT) == 3, 200, true);
        add("collect: off", () -> {
            disable(AutoFarm.class);
            setting(AutoFarm.class, "Collect items", "Off");
            cmd(home());
        }, null, 10, false);
    }

    /** Mode "Baritone" starts Baritone's farm process and stops it again. */
    private static void planBaritone() {
        add("baritone: set up", () -> {
            clearArea();
            cmd("clear @s", set(7, -1, 0, "farmland[moisture=7]"), set(7, 0, 0, "wheat[age=7]"),
                    "item replace entity @s hotbar.0 with wheat_seeds 4");
            setting(AutoFarm.class, "Mode", "Baritone");
            setting(AutoFarm.class, "Baritone range", 16.0F);
        }, null, 20, false);
        add("baritone: enable AutoFarm", () -> enable(AutoFarm.class), () -> isEnabled(AutoFarm.class), 5, false);
        add("AutoFarm Baritone mode starts Baritone farm", () -> {
            if (!PathingService.get().isAvailable()) {
                record(Minecraft.getInstance(), "SKIP", "AutoFarm Baritone mode (" + PathingService.get().unavailableReason() + ")");
                current = null;
            }
        }, () -> PathingService.get().status().process().startsWith("Farm"), 40, true);
        add("AutoFarm Baritone farm harvests far wheat", () -> {
        }, () -> !PathingService.get().isAvailable() || age(7, 0, 0, Blocks.WHEAT) < 7, 400, true);
        add("AutoFarm off stops Baritone", () -> disable(AutoFarm.class),
                () -> PathingService.get().status().state() != PathStatus.State.PATHING
                        && PathingService.get().status().state() != PathStatus.State.PLANNING, 40, true);
        add("baritone: reset", () -> {
            setting(AutoFarm.class, "Mode", "Jello");
            cmd(home());
        }, null, 10, false);
    }

    /** Two adult cows get fed and breed; the baby is skipped and the parents are not fed again. */
    private static void planBreed() {
        add("breed: build", () -> {
            clearArea();
            cmd("clear @s", home(), fill(-3, 0, -3, 3, 0, 3, "oak_fence"), fill(-2, 0, -2, 2, 0, 2, "air"),
                    "summon cow " + rel(2, 0, 2), "summon cow " + rel(-2, 0, 2), "summon cow " + rel(0, 0, -2) + " {Age:-24000}",
                    "item replace entity @s inventory.0 with wheat 6", "item replace entity @s hotbar.0 with stick");
            look(0.0F, 30.0F);
        }, null, 20, false);
        add("breed: setup has two adults and one calf", () -> {
        }, () -> animals(false) == 2 && animals(true) == 1, 40, true);
        add("breed: enable AutoBreed", () -> {
            wheatBefore = count(Items.WHEAT);
            enable(AutoBreed.class);
        }, () -> isEnabled(AutoBreed.class), 5, false);
        add("AutoBreed feeds both adults, not the calf", () -> {
        }, () -> count(Items.WHEAT) == wheatBefore - 2, 100, true);
        add("AutoBreed pair breeds a calf", () -> {
        }, () -> animals(true) == 2, 600, true);
        add("AutoBreed respects the breeding cooldown", () -> {
        }, null, 100, false);
        add("AutoBreed did not feed again", () -> {
        }, () -> count(Items.WHEAT) == wheatBefore - 2, 5, true);
        add("breed: off", () -> {
            disable(AutoBreed.class);
            cmd("kill @e[type=cow]");
        }, null, 10, false);
    }

    /** Adult sheep get sheared with shears from the inventory; lambs are skipped; "Dye" colours one first. */
    private static void planShear() {
        add("shear: build", () -> {
            cmd("clear @s", "kill @e[type=item]", "summon sheep " + rel(2, 0, 1), "summon sheep " + rel(-2, 0, 1),
                    "summon sheep " + rel(0, 0, -2) + " {Age:-24000}",
                    "item replace entity @s inventory.0 with shears", "item replace entity @s hotbar.0 with stick");
            look(0.0F, 30.0F);
        }, null, 20, false);
        add("shear: enable AutoShear", () -> enable(AutoShear.class), () -> isEnabled(AutoShear.class), 5, false);
        add("AutoShear shears every adult sheep, not the lamb", () -> {
        }, () -> sheep(false, false) == 0 && sheep(false, true) == 2 && sheep(true, false) == 1, 100, true);
        add("shear: dye set up", () -> {
            setting(AutoShear.class, "Dye", "Red");
            cmd("summon sheep " + rel(1, 0, -1), "item replace entity @s inventory.1 with red_dye 2");
        }, null, 10, false);
        add("AutoShear dyes a sheep red, then shears it", () -> {
        }, () -> {
            List<Sheep> all = Minecraft.getInstance().level.getEntitiesOfClass(Sheep.class, area(), sheep -> !sheep.isBaby());
            return all.size() == 3 && all.stream().anyMatch(sheep -> sheep.getColor() == DyeColor.RED && sheep.isSheared())
                    && sheep(false, false) == 0 && count(Items.DYE.pick(DyeColor.RED)) == 1;
        }, 100, true);
        add("shear: off", () -> {
            disable(AutoShear.class);
            setting(AutoShear.class, "Dye", "Off");
        }, null, 10, false);
    }

    // -------------------------------------------------------------------------------------------------------------
    // Helpers

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
        steps.add(new Step(name, action, until, ticks, report));
    }

    private static void cmd(String... commands) {
        LocalPlayer player = Minecraft.getInstance().player;
        for (String command : commands) {
            player.connection.sendCommand(command);
        }
    }

    private static String rel(int dx, int dy, int dz) {
        return (origin.getX() + dx) + " " + (origin.getY() + dy) + " " + (origin.getZ() + dz);
    }

    /** Teleports the player back to the middle of the origin block. */
    private static String home() {
        return "tp @s " + (origin.getX() + 0.5) + " " + origin.getY() + " " + (origin.getZ() + 0.5);
    }

    private static String set(int dx, int dy, int dz, String block) {
        return "setblock " + rel(dx, dy, dz) + " " + block;
    }

    private static String fill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
        return "fill " + rel(x1, y1, z1) + " " + rel(x2, y2, z2) + " " + block;
    }

    /** Empties a 21x8x21 box around the origin down to a grass floor, removes items and animals, and goes home. */
    private static void clearArea() {
        cmd(fill(-10, 0, -10, 10, 7, 10, "air"), fill(-10, -1, -10, 10, -1, 10, "grass_block"),
                "kill @e[type=item]", "kill @e[type=!player]", home());
    }

    private static AABB area() {
        return new AABB(origin).inflate(12.0);
    }

    private static BlockState block(int dx, int dy, int dz) {
        return Minecraft.getInstance().level.getBlockState(origin.offset(dx, dy, dz));
    }

    /** Age of the crop at the offset, or -1 when another block is there. */
    private static int age(int dx, int dy, int dz, Block crop) {
        BlockState state = block(dx, dy, dz);
        if (!state.is(crop)) {
            return -1;
        }
        for (var property : state.getProperties()) {
            if (property.getName().equals("age")) {
                return (Integer) state.getValue(property);
            }
        }
        return 0;
    }

    /** A freshly planted crop (age 0) of that kind is at the offset. */
    private static boolean young(int dx, int dy, int dz, Block crop) {
        return age(dx, dy, dz, crop) == 0;
    }

    private static boolean isKelp(BlockState state) {
        return state.is(Blocks.KELP) || state.is(Blocks.KELP_PLANT);
    }

    private static int animals(boolean babies) {
        return Minecraft.getInstance().level.getEntitiesOfClass(Animal.class, area(), animal -> animal.isBaby() == babies).size();
    }

    private static int sheep(boolean baby, boolean sheared) {
        return Minecraft.getInstance().level.getEntitiesOfClass(Sheep.class, area(),
                sheep -> sheep.isBaby() == baby && sheep.isSheared() == sheared).size();
    }

    private static void look(float yaw, float pitch) {
        LocalPlayer player = Minecraft.getInstance().player;
        player.setYRot(yaw);
        player.setXRot(pitch);
    }

    private static void enable(Class<? extends Module> type) {
        Module module = Client.getInstance().getModule(type);
        module.setEnabled(true);
        if (!module.isEnabled()) {
            LOGGER.warn("[FARMTEST] {} could not be enabled (still @InDevelopment?)", module.getName());
        }
    }

    private static boolean isEnabled(Class<? extends Module> type) {
        return Client.getInstance().getModule(type).isEnabled();
    }

    private static void disable(Class<? extends Module> type) {
        Client.getInstance().getModule(type).setEnabled(false);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void setting(Class<? extends Module> type, String name, Object value) {
        Setting setting = Client.getInstance().getModule(type).getSettingMap().get(name);
        setting.setCurrentValue(value);
    }

    private static int count(Item item) {
        LocalPlayer player = Minecraft.getInstance().player;
        int total = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total + (player.getOffhandItem().is(item) ? player.getOffhandItem().getCount() : 0);
    }

    /** The item is in the inventory or lies on the ground near the farm. */
    private static boolean got(Item item) {
        return count(item) > 0 || !Minecraft.getInstance().level.getEntitiesOfClass(ItemEntity.class, area(),
                entity -> entity.getItem().is(item)).isEmpty();
    }

    private static void shot(String slug) {
        Minecraft mc = Minecraft.getInstance();
        if (OUT_DIR != null) {
            File file = new File(OUT_DIR, LocalTime.now().format(TIME) + "-" + slug + ".png");
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
        }
    }

    private static void record(Minecraft mc, String verdict, String what) {
        String line = verdict + " " + what;
        results.add(line);
        LOGGER.info("[FARMTEST] {}", line);
        String slug = what.replaceAll(" \\(.*", "").toLowerCase().replaceAll("[^a-z0-9]+", "-");
        shot(slug + ("PASS".equals(verdict) ? "" : "-" + verdict));
    }

    private static void save(NativeImage image, File file) {
        try (image) {
            Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
            image.writeToFile(file);
        } catch (IOException e) {
            LOGGER.error("[FARMTEST] could not save {}", file, e);
        }
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        long skipped = results.stream().filter(line -> line.startsWith("SKIP")).count();
        String summary = "FARM in-game check: " + passed + "/" + results.size() + " passed, " + skipped + " skipped";
        LOGGER.info("[FARMTEST] {}", summary);
        if (OUT_DIR != null) {
            try {
                List<String> lines = new ArrayList<>(results);
                lines.add(summary);
                Files.createDirectories(new File(OUT_DIR).toPath());
                Files.write(new File(OUT_DIR, "farm-test-results.txt").toPath(), lines);
            } catch (IOException e) {
                LOGGER.error("[FARMTEST] could not write results", e);
            }
        }
        mc.stop();
    }
}
