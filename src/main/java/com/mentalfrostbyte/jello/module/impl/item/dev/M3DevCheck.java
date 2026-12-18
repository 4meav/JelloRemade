package com.mentalfrostbyte.jello.module.impl.item.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleWithModuleSettings;
import com.mentalfrostbyte.jello.module.impl.item.AutoArmor;
import com.mentalfrostbyte.jello.module.impl.item.AutoEXP;
import com.mentalfrostbyte.jello.module.impl.item.AutoEat;
import com.mentalfrostbyte.jello.module.impl.item.AutoGapple;
import com.mentalfrostbyte.jello.module.impl.item.AutoPotion;
import com.mentalfrostbyte.jello.module.impl.item.AutoReplenish;
import com.mentalfrostbyte.jello.module.impl.item.AutoSoup;
import com.mentalfrostbyte.jello.module.impl.item.AutoTools;
import com.mentalfrostbyte.jello.module.impl.item.AutoTotem;
import com.mentalfrostbyte.jello.module.impl.item.ChestStealer;
import com.mentalfrostbyte.jello.module.impl.item.ChestSwap;
import com.mentalfrostbyte.jello.module.impl.item.InvManager;
import com.mentalfrostbyte.jello.module.impl.item.Offhand;
import com.mentalfrostbyte.jello.module.impl.item.util.ItemModuleUtil;
import com.mentalfrostbyte.jello.module.impl.player.AutoRespawn;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import com.mentalfrostbyte.jello.module.impl.player.FastEat;
import com.mentalfrostbyte.jello.util.game.GameTimer;
import com.mentalfrostbyte.mixin.player.MinecraftRightClickDelayAccessor;
import net.minecraft.world.phys.HitResult;
import com.mentalfrostbyte.jello.module.impl.misc.AntiLevitation;
import com.mentalfrostbyte.jello.module.impl.misc.PortalGui;
import com.mentalfrostbyte.jello.module.impl.player.NoViewReset;
import com.mentalfrostbyte.jello.module.impl.player.XCarry;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.block.Blocks;
import com.mentalfrostbyte.jello.module.impl.player.Derp;
import com.mentalfrostbyte.jello.module.impl.player.FlagDetector;
import net.minecraft.util.Mth;
import com.mentalfrostbyte.jello.module.impl.player.AntiAFK;
import com.mentalfrostbyte.jello.module.impl.player.AutoFish;
import com.mentalfrostbyte.jello.module.impl.player.MiddleClickExtra;
import com.mentalfrostbyte.jello.event.impl.game.action.EventKeyPress;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import team.sdhq.eventBus.EventBus;
import com.mentalfrostbyte.jello.module.impl.player.GhostHand;
import com.mentalfrostbyte.jello.module.impl.player.NoInteract;
import com.mentalfrostbyte.jello.module.impl.player.AntiHunger;
import com.mentalfrostbyte.jello.module.impl.player.AutoMend;
import com.mentalfrostbyte.jello.module.impl.player.FakePlayer;
import com.mentalfrostbyte.jello.module.impl.player.FakePlayerEntity;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.food.FoodData;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.ExperienceOrb;
import java.lang.reflect.Field;
import net.minecraft.world.item.component.SwingAnimation;

/**
 * Development-only in-game check of lane M3's modules (temporary, like F2's compat test screen).
 * <p>With the environment variable {@code SIGMA_M3_TEST} set in a development launch, it picks the Jello mode,
 * creates a superflat survival world with cheats, and runs one scenario per module: it sets up items with commands,
 * enables the module, waits for the expected inventory state and logs {@code [M3TEST] PASS/FAIL <step>}. With
 * {@code SIGMA_M3_TEST_OUT} set to a directory it saves a screenshot per reported step there and writes
 * {@code m3-test-results.txt}. The game closes when all steps ran. Inert in a normal launch.
 * <p>{@code SIGMA_M3_TEST_MODE} ({@code legit}, default {@code jello}) picks the mode; {@code SIGMA_M3_TEST_ONLY}
 * (comma-separated step-name prefixes, as M2's) runs only those scenarios, and the no-world check only if named.
 * <p>Modules marked {@code @InDevelopment} cannot be enabled, so their steps fail until the annotation is lifted.
 */
public final class M3DevCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_M3_TEST") != null;
    private static final @Nullable String OUT_DIR = System.getenv("SIGMA_M3_TEST_OUT");
    private static final ClientMode MODE = "legit".equalsIgnoreCase(System.getenv("SIGMA_M3_TEST_MODE")) ? ClientMode.LEGIT : ClientMode.JELLO;
    private static final @Nullable List<String> ONLY = System.getenv("SIGMA_M3_TEST_ONLY") == null ? null
            : Arrays.asList(System.getenv("SIGMA_M3_TEST_ONLY").split(","));
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");

    private enum Phase { START, NO_WORLD, LOADING, SETTLE, RUN, DONE }

    /** One step: {@code action} once, then wait until {@code until} holds (PASS) or {@code ticks} ran out (FAIL). */
    private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
    }

    private static Phase phase = Phase.START;
    private static int phaseTicks;

    /** Lane M3's modules (docs/MODULE_OWNERSHIP.md), for the title-screen check. */
    private static final List<Class<? extends Module>> M3_MODULES = List.of(
            AutoArmor.class, AutoEXP.class, AutoEat.class, AutoGapple.class, AutoPotion.class, AutoReplenish.class,
            AutoSoup.class, AutoTools.class, AutoTotem.class, ChestStealer.class, ChestSwap.class, InvManager.class,
            Offhand.class, AntiLevitation.class, PortalGui.class, AntiHunger.class, AntiAFK.class, AutoFish.class,
            AutoMend.class, AutoRespawn.class, Derp.class, FakePlayer.class, FastEat.class, FlagDetector.class,
            GhostHand.class, MiddleClickExtra.class, NoInteract.class, NoViewReset.class, XCarry.class,
            com.mentalfrostbyte.jello.module.impl.world.FastPlace.class,
            com.mentalfrostbyte.jello.module.impl.render.beacons.Beacons.class,
            com.mentalfrostbyte.jello.module.impl.world.seed.OreSim.class,
            com.mentalfrostbyte.jello.module.impl.world.seed.SlimeChunks.class);
    /** Title-screen ticks every M3 module stays on, per container mode. */
    private static final int NO_WORLD_HOLD_TICKS = 20;
    private static final List<String> noWorldFailures = new ArrayList<>();
    /** "owner#method Exception" from the event bus while the modules were held on, with counts. */
    private static final Map<String, Integer> listenerErrors = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>());
    private static int noWorldToggles;
    private static int noWorldVariant;
    private static int noWorldVariants;
    private static org.apache.logging.log4j.core.@Nullable Appender listenerWatch;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static boolean sawTimer;
    private static int waitTicks;
    private static double startPos;
    private static boolean sawShift;
    private static boolean sawNoShift;
    private static boolean sawServerYaw;
    private static int waypointCount;
    private static BlockPos base = BlockPos.ZERO;
    private static int statBefore;
    private static boolean sawFlag;
    private static final List<String> results = new ArrayList<>();
    /** The mode line for the results file (not a step, so not counted). */
    private static @Nullable String runMode;
    private static @Nullable LocalPlayer deathWitness;

    private M3DevCheck() {
    }

    /** From the client tick (mixin {@code player.dev.MinecraftM3DevMixin}). */
    public static void tick(Minecraft mc) {
        if (M3SeedCheck.ACTIVE) {
            M3SeedCheck.tick(mc);
            return;
        }
        if (M3BeaconsCheck.ACTIVE) {
            M3BeaconsCheck.tick(mc);
            return;
        }
        if (M3VisualsCheck.ACTIVE) {
            M3VisualsCheck.tick(mc);
            return;
        }
        if (!ENABLED || phase == Phase.DONE || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return;
        }

        try {
            switch (phase) {
                case START -> start(mc);
                case NO_WORLD -> {
                    if (++phaseTicks >= NO_WORLD_HOLD_TICKS) {
                        setAllNoWorld(false, "off");
                        if (++noWorldVariant < noWorldVariants) {
                            holdNoWorld(noWorldVariant);
                            phaseTicks = 0;
                        } else {
                            finishNoWorld(mc);
                            createWorld(mc);
                        }
                    }
                }
                case LOADING -> {
                    if (mc.player != null && mc.level != null && mc.gui.screen() == null) {
                        phase = Phase.SETTLE;
                        phaseTicks = 0;
                    }
                }
                case SETTLE -> {
                    if (++phaseTicks >= 60) {
                        plan();
                        phase = Phase.RUN;
                    }
                }
                case RUN -> run(mc);
                default -> {
                }
            }
        } catch (Throwable throwable) {
            LOGGER.error("[M3TEST] harness error", throwable);
            finish(mc);
        }
    }

    private static void start(Minecraft mc) throws IOException {
        if (mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }

        mc.options.pauseOnLostFocus = false;
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(MODE);
        }
        if (ONLY != null && ONLY.stream().noneMatch("No world"::startsWith)) {
            createWorld(mc);
            return;
        }

        noWorldToggles(mc);
        watchListenerErrors(true);
        // positive control: the watch must see a listener exception the event bus swallows
        WatchControl control = new WatchControl();
        team.sdhq.eventBus.EventBus.register(control);
        team.sdhq.eventBus.EventBus.call(new WatchControlEvent());
        team.sdhq.eventBus.EventBus.unregister(control);
        noWorldVariants = 1;
        for (Class<? extends Module> type : M3_MODULES) {
            if (Client.getInstance().getModule(type) instanceof ModuleWithModuleSettings container) {
                noWorldVariants = Math.max(noWorldVariants, container.modeSetting.getAvailableModes().size());
            }
        }
        noWorldVariant = 0;
        holdNoWorld(0);
        phase = Phase.NO_WORLD;
        phaseTicks = 0;
    }

    private static void createWorld(Minecraft mc) throws IOException {
        LevelSettings settings = new LevelSettings("M3 test", GameType.SURVIVAL,
                new LevelSettings.DifficultySettings(Difficulty.EASY, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "M3 test", "");
        LOGGER.info("[M3TEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("m3".hashCode(), false, false),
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
                record(mc, false, current.name() + " (action threw " + throwable + ")");
                current = null;
                return;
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
                record(mc, true, step.name() + " (" + stepTicks + " ticks)");
            }
            current = null;
        } else if (stepTicks >= step.ticks()) {
            record(mc, false, step.name() + " (timed out after " + stepTicks + " ticks)");
            current = null;
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Scenarios

    private static void plan() {
        Minecraft mc = Minecraft.getInstance();
        // The mode the run is in; AutoArmor is Jello-only, so it is missing in a Legit run.
        runMode = "Mode " + Client.getInstance().clientMode + " (AutoArmor registered: "
                + (Client.getInstance().getModule(AutoArmor.class) != null) + ")";
        LOGGER.info("[M3TEST] {}", runMode);
        add("setup", () -> cmd("time set day", "weather clear", "kill @e[type=!player]", "clear @s"), null, 20, false);

        // AutoRespawn: dies, and a new player entity is alive without the death screen.
        add("AutoRespawn enable", () -> enable(AutoRespawn.class), () -> isEnabled(AutoRespawn.class), 5, false);
        add("AutoRespawn respawns", () -> {
            deathWitness = mc.player;
            cmd("kill @s");
        }, () -> mc.player != null && mc.player != deathWitness && mc.player.isAlive() && !(mc.gui.screen() instanceof DeathScreen), 120, true);
        add("AutoRespawn off", () -> disable(AutoRespawn.class), null, 20, false);

        // AutoTotem (Strict): a totem in the main inventory moves to the offhand.
        add("AutoTotem enable", () -> {
            cmd("clear @s", "item replace entity @s inventory.4 with totem_of_undying");
            enable(AutoTotem.class);
        }, () -> isEnabled(AutoTotem.class), 5, false);
        add("AutoTotem equips offhand", () -> {
        }, () -> mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING) && count(Items.TOTEM_OF_UNDYING) == 0, 60, true);
        add("AutoTotem off", () -> {
            disable(AutoTotem.class);
            cmd("clear @s");
        }, null, 10, false);

        // AutoArmor: equips four pieces from the inventory, then upgrades the chestplate.
        add("AutoArmor enable", () -> {
            cmd("clear @s", "item replace entity @s inventory.0 with iron_helmet",
                    "item replace entity @s inventory.1 with diamond_chestplate",
                    "item replace entity @s inventory.2 with leather_leggings",
                    "item replace entity @s inventory.3 with golden_boots");
            enable(AutoArmor.class);
        }, () -> isEnabled(AutoArmor.class), 5, false);
        add("AutoArmor equips all four", () -> {
        }, () -> worn(EquipmentSlot.HEAD, Items.IRON_HELMET) && worn(EquipmentSlot.CHEST, Items.DIAMOND_CHESTPLATE)
                && worn(EquipmentSlot.LEGS, Items.LEATHER_LEGGINGS) && worn(EquipmentSlot.FEET, Items.GOLDEN_BOOTS), 160, true);
        add("AutoArmor upgrades chestplate", () -> cmd("item replace entity @s inventory.5 with netherite_chestplate"),
                () -> worn(EquipmentSlot.CHEST, Items.NETHERITE_CHESTPLATE) && count(Items.DIAMOND_CHESTPLATE) == 1, 100, true);
        add("AutoArmor off", () -> {
            disable(AutoArmor.class);
            cmd("clear @s");
        }, null, 10, false);

        // AutoReplenish: tops up a low hotbar stack, then refills an emptied slot.
        add("AutoReplenish enable", () -> {
            cmd("clear @s", "item replace entity @s hotbar.0 with cobblestone 64", "item replace entity @s inventory.0 with cobblestone 64");
            mc.player.getInventory().setSelectedSlot(0);
            enable(AutoReplenish.class);
        }, null, 20, false);
        add("AutoReplenish tops up low stack", () -> cmd("item replace entity @s hotbar.0 with cobblestone 3"),
                () -> hotbar(0).is(Items.COBBLESTONE) && hotbar(0).getCount() == 64, 80, true);
        add("AutoReplenish refills empty slot", () -> cmd("item replace entity @s hotbar.0 with air"),
                () -> hotbar(0).is(Items.COBBLESTONE), 80, true);
        add("AutoReplenish off", () -> {
            disable(AutoReplenish.class);
            cmd("clear @s");
        }, null, 10, false);

        // ChestStealer: takes the good items from an opened chest, leaves the junk, closes it; then Aura opens one.
        add("ChestStealer place", () -> {
            cmd("clear @s", "setblock ~2 ~ ~ chest{Items:[{Slot:0b,id:\"minecraft:diamond\",count:5},"
                    + "{Slot:1b,id:\"minecraft:iron_ingot\",count:7},{Slot:2b,id:\"minecraft:stick\",count:3}]}");
            enable(ChestStealer.class);
        }, null, 20, false);
        add("ChestStealer loots and closes", () -> openChest(mc.player.blockPosition().east(2)),
                () -> count(Items.DIAMOND) == 5 && count(Items.IRON_INGOT) == 7 && count(Items.STICK) == 0 && mc.gui.screen() == null, 120, true);
        add("ChestStealer Aura opens and loots", () -> {
            cmd("setblock ~-2 ~ ~ chest{Items:[{Slot:0b,id:\"minecraft:gold_ingot\",count:4}]}");
            setting(ChestStealer.class, "Aura", true);
        }, () -> count(Items.GOLD_INGOT) == 4 && mc.gui.screen() == null, 200, true);
        add("ChestStealer off", () -> {
            setting(ChestStealer.class, "Aura", false);
            disable(ChestStealer.class);
            cmd("clear @s", "setblock ~2 ~ ~ air", "setblock ~-2 ~ ~ air");
        }, null, 10, false);

        // AutoTools: swaps a pickaxe in from the inventory, selects one in the hotbar, switches back on release.
        add("AutoTools place", () -> {
            cmd("clear @s", "setblock ~2 ~1 ~ stone", "item replace entity @s inventory.0 with diamond_pickaxe");
            mc.player.getInventory().setSelectedSlot(0);
            enable(AutoTools.class);
        }, null, 20, false);
        add("AutoTools swaps pickaxe in from inventory", () -> aimAndAttack(mc.player.blockPosition().east(2).above()),
                () -> mc.player.getMainHandItem().is(Items.DIAMOND_PICKAXE), 40, true);
        add("AutoTools hotbar place", () -> {
            mc.options.keyAttack.setDown(false);
            cmd("clear @s", "setblock ~2 ~1 ~ stone", "item replace entity @s hotbar.4 with diamond_pickaxe");
            mc.player.getInventory().setSelectedSlot(0);
        }, null, 20, false);
        add("AutoTools selects hotbar pickaxe", () -> aimAndAttack(mc.player.blockPosition().east(2).above()),
                () -> mc.player.getInventory().getSelectedSlot() == 4, 40, true);
        add("AutoTools switches back", () -> mc.options.keyAttack.setDown(false),
                () -> mc.player.getInventory().getSelectedSlot() == 0, 40, true);
        add("AutoTools off", () -> {
            disable(AutoTools.class);
            cmd("clear @s", "setblock ~2 ~1 ~ air");
        }, null, 10, false);

        // AutoEat: below the hunger threshold it eats bread from the hotbar and selects the old slot again.
        add("AutoEat enable", () -> {
            cmd("clear @s", "item replace entity @s hotbar.3 with bread 8");
            mc.player.getInventory().setSelectedSlot(0);
            enable(AutoEat.class);
        }, null, 20, false);
        add("AutoEat eats and swaps back", () -> setFood(10),
                () -> mc.player.getFoodData().getFoodLevel() >= 16 && !mc.player.isUsingItem()
                        && mc.player.getInventory().getSelectedSlot() == 0 && count(Items.BREAD) <= 6, 300, true);
        add("AutoEat off", () -> {
            disable(AutoEat.class);
            cmd("clear @s");
        }, null, 10, false);

        // InvManager: best sword into hotbar slot 1, worse sword and junk thrown, best tools and blocks kept,
        // a shield into the offhand. Thrown items are removed so they are not picked up again.
        add("InvManager enable", () -> {
            cmd("clear @s", "item replace entity @s inventory.5 with diamond_sword", "item replace entity @s inventory.6 with wooden_sword",
                    "item replace entity @s inventory.7 with stick 16", "item replace entity @s inventory.8 with diamond_pickaxe",
                    "item replace entity @s inventory.9 with wooden_pickaxe", "item replace entity @s inventory.10 with cobblestone 32");
            enable(InvManager.class);
        }, () -> isEnabled(InvManager.class), 5, false);
        add("InvManager moves best sword to slot 1", () -> {
        }, () -> hotbar(0).is(Items.DIAMOND_SWORD), 100, true);
        add("InvManager throws junk, keeps best tools and blocks", () -> {
        }, () -> count(Items.WOODEN_SWORD) == 0 && count(Items.STICK) == 0 && count(Items.WOODEN_PICKAXE) == 0
                && count(Items.DIAMOND_PICKAXE) == 1 && count(Items.COBBLESTONE) == 32 && count(Items.DIAMOND_SWORD) == 1, 200, true);
        add("InvManager Auto Shield", () -> {
            cmd("kill @e[type=item]", "item replace entity @s inventory.12 with shield");
            setting(InvManager.class, "Auto Shield", true);
        }, () -> mc.player.getOffhandItem().is(Items.SHIELD), 100, true);
        add("InvManager off", () -> {
            setting(InvManager.class, "Auto Shield", false);
            disable(InvManager.class);
            cmd("clear @s", "kill @e[type=item]");
        }, null, 10, false);

        // AutoGapple (Basic): at low health a golden apple from the main inventory goes to the hotbar and is eaten.
        add("AutoGapple enable", () -> {
            cmd("clear @s", "effect clear @s", "item replace entity @s inventory.3 with golden_apple");
            mc.player.getInventory().setSelectedSlot(0);
            enable(AutoGapple.class);
        }, () -> isEnabled(AutoGapple.class), 5, false);
        add("AutoGapple eats at low health", () -> setHealth(6.0F),
                () -> count(Items.GOLDEN_APPLE) == 0 && mc.player.getAbsorptionAmount() > 0.0F && !mc.player.isUsingItem()
                        && mc.player.getInventory().getSelectedSlot() == 0, 200, true);
        add("AutoGapple off", () -> {
            disable(AutoGapple.class);
            cmd("clear @s", "effect clear @s");
        }, null, 10, false);

        // Offhand: keeps end crystals in the offhand and refills it when it empties.
        add("Offhand enable", () -> {
            cmd("clear @s", "item replace entity @s inventory.2 with end_crystal 16", "item replace entity @s inventory.4 with end_crystal 16");
            setting(Offhand.class, "Item", "Crystal");
            enable(Offhand.class);
        }, () -> isEnabled(Offhand.class), 5, false);
        add("Offhand puts crystal in offhand", () -> {
        }, () -> mc.player.getOffhandItem().is(Items.END_CRYSTAL), 60, true);
        add("Offhand refills emptied offhand", () -> cmd("item replace entity @s weapon.offhand with air"),
                () -> mc.player.getOffhandItem().is(Items.END_CRYSTAL) && count(Items.END_CRYSTAL) == 0, 60, true);
        add("Offhand off", () -> {
            disable(Offhand.class);
            setting(Offhand.class, "Item", "Totem");
            cmd("clear @s");
        }, null, 10, false);

        // AutoEXP: a worn Mending chestplate at 24% is mended to full with bottles from the main inventory.
        add("AutoEXP enable", () -> {
            cmd("clear @s", "item replace entity @s armor.chest with diamond_chestplate[damage=400,enchantments={\"minecraft:mending\":1}]",
                    "item replace entity @s inventory.0 with experience_bottle 64");
            mc.player.getInventory().setSelectedSlot(0);
            enable(AutoEXP.class);
        }, () -> isEnabled(AutoEXP.class), 5, false);
        add("AutoEXP mends chestplate and swaps back", () -> {
        }, () -> worn(EquipmentSlot.CHEST, Items.DIAMOND_CHESTPLATE) && !mc.player.getItemBySlot(EquipmentSlot.CHEST).isDamaged()
                && mc.player.getInventory().getSelectedSlot() == 0, 600, true);
        add("AutoEXP off", () -> {
            disable(AutoEXP.class);
            cmd("clear @s", "kill @e[type=!player]");
        }, null, 10, false);

        // AutoPotion: a healing potion from the main inventory goes to the hotbar and is thrown at the feet; then a
        // swiftness potion in the hotbar is thrown once the throw interval has passed.
        add("AutoPotion enable", () -> {
            cmd("clear @s", "effect clear @s",
                    "item replace entity @s inventory.5 with splash_potion[potion_contents={potion:\"minecraft:strong_healing\"}]");
            mc.player.getInventory().setSelectedSlot(0);
            setting(AutoPotion.class, "Speed", false);
            enable(AutoPotion.class);
        }, () -> isEnabled(AutoPotion.class), 5, false);
        add("AutoPotion heals at low health", () -> setHealth(5.0F),
                () -> count(Items.SPLASH_POTION) == 0 && mc.player.getHealth() > 10.0F
                        && mc.player.getInventory().getSelectedSlot() == 0, 200, true);
        add("AutoPotion throws swiftness", () -> {
            cmd("item replace entity @s hotbar.3 with splash_potion[potion_contents={potion:\"minecraft:swiftness\"}]");
            setting(AutoPotion.class, "Speed", true);
        }, () -> mc.player.hasEffect(MobEffects.SPEED) && count(Items.SPLASH_POTION) == 0
                && mc.player.getInventory().getSelectedSlot() == 0, 200, true);
        add("AutoPotion off", () -> {
            disable(AutoPotion.class);
            cmd("clear @s", "effect clear @s");
        }, null, 10, false);

        // ChestSwap: one-shot swap between the worn chestplate and an elytra, from the hotbar (SWAP) and from the main
        // inventory (three PICKUPs); it turns itself off each time.
        // ChestSwap gives up when there is nothing to swap, so the items must have arrived before it is turned on.
        add("ChestSwap setup elytra", () -> cmd("clear @s", "item replace entity @s armor.chest with diamond_chestplate",
                "item replace entity @s hotbar.2 with elytra"),
                () -> worn(EquipmentSlot.CHEST, Items.DIAMOND_CHESTPLATE) && hotbarCount(Items.ELYTRA) == 1, 20, false);
        add("ChestSwap equips elytra from hotbar", () -> enable(ChestSwap.class),
                () -> worn(EquipmentSlot.CHEST, Items.ELYTRA) && count(Items.DIAMOND_CHESTPLATE) == 1
                && !isEnabled(ChestSwap.class), 40, true);
        add("ChestSwap setup chestplates", () -> cmd("item replace entity @s hotbar.2 with air",
                "item replace entity @s inventory.6 with netherite_chestplate", "item replace entity @s inventory.7 with iron_chestplate"),
                () -> count(Items.NETHERITE_CHESTPLATE) == 1 && count(Items.IRON_CHESTPLATE) == 1 && count(Items.DIAMOND_CHESTPLATE) == 0, 20, false);
        add("ChestSwap equips best chestplate from inventory", () -> enable(ChestSwap.class), () -> worn(EquipmentSlot.CHEST, Items.NETHERITE_CHESTPLATE) && count(Items.ELYTRA) == 1
                && mc.player.inventoryMenu.getCarried().isEmpty() && !isEnabled(ChestSwap.class), 40, true);
        add("ChestSwap off", () -> cmd("clear @s"), null, 10, false);

        // AutoSoup: Legit eats a hotbar stew (vanilla eats it over 32 ticks), drops the bowl and swaps back; then with
        // "Bowls" on Stack a refill moves the hotbar bowl into the main inventory and shift-clicks stews into the hotbar.
        add("AutoSoup enable", () -> {
            cmd("clear @s", "effect clear @s", "kill @e[type=item]", "item replace entity @s hotbar.4 with mushroom_stew");
            mc.player.getInventory().setSelectedSlot(0);
            setting(AutoSoup.class, "Soup mode", "Legit");
            setting(AutoSoup.class, "Bowls", "Drop");
            setFood(10);
            enable(AutoSoup.class);
        }, () -> isEnabled(AutoSoup.class), 5, false);
        add("AutoSoup Legit eats, drops bowl, swaps back", () -> setHealth(10.0F),
                () -> count(Items.MUSHROOM_STEW) == 0 && count(Items.BOWL) == 0 && !mc.player.isUsingItem()
                        && mc.player.getInventory().getSelectedSlot() == 0, 200, true);
        add("AutoSoup refills hotbar, stacks bowls", () -> {
            setting(AutoSoup.class, "Bowls", "Stack");
            setHealth(20.0F);
            cmd("item replace entity @s hotbar.1 with bowl", "item replace entity @s inventory.3 with mushroom_stew",
                    "item replace entity @s inventory.4 with mushroom_stew");
        }, () -> hotbarCount(Items.MUSHROOM_STEW) == 2 && hotbarCount(Items.BOWL) == 0 && count(Items.BOWL) == 1, 100, true);
        add("AutoSoup off", () -> {
            disable(AutoSoup.class);
            setting(AutoSoup.class, "Soup mode", "Instant");
            setting(AutoSoup.class, "Bowls", "Drop");
            cmd("clear @s");
        }, null, 10, false);

        // FastEat: Fast Place (looking down at the ground with stone in hand) takes one tick off the right-click delay
        // per tick with "Reduce Delay" (4 -> 2 after one tick) and clears it without; Timer mode runs the client timer
        // while the last ticks of eating remain, and resets it afterwards.
        add("FastEat enable", () -> {
            cmd("clear @s", "item replace entity @s hotbar.0 with stone 64", "item replace entity @s hotbar.1 with bread");
            mc.player.getInventory().setSelectedSlot(0);
            mc.player.setXRot(90.0F);
            setting(FastEat.class, "Fast Place", true);
            setting(FastEat.class, "Reduce Delay", true);
            enable(FastEat.class);
        }, () -> isEnabled(FastEat.class) && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK, 10, false);
        add("FastEat Reduce Delay halves place delay",
                () -> ((MinecraftRightClickDelayAccessor) mc).sigmaPlayer$setRightClickDelay(4),
                () -> ((MinecraftRightClickDelayAccessor) mc).sigmaPlayer$getRightClickDelay() == 2, 2, true);
        add("FastEat clears place delay without Reduce Delay", () -> {
            setting(FastEat.class, "Reduce Delay", false);
            ((MinecraftRightClickDelayAccessor) mc).sigmaPlayer$setRightClickDelay(4);
        }, () -> ((MinecraftRightClickDelayAccessor) mc).sigmaPlayer$getRightClickDelay() == 0, 2, true);
        add("FastEat Timer mode while eating", () -> {
            setting(FastEat.class, "Fast Place", false);
            setting(FastEat.class, "Mode", "Timer");
            mc.player.setXRot(0.0F);
            mc.player.getInventory().setSelectedSlot(1);
            setFood(10);
            sawTimer = false;
            mc.options.keyUse.setDown(true);
        }, () -> {
            sawTimer |= GameTimer.isModified();
            return sawTimer && count(Items.BREAD) == 0 && !mc.player.isUsingItem() && !GameTimer.isModified();
        }, 120, true);
        add("FastEat off", () -> {
            mc.options.keyUse.setDown(false);
            disable(FastEat.class);
            setting(FastEat.class, "Mode", "Basic");
            setting(FastEat.class, "Fast Place", false);
            setting(FastEat.class, "Reduce Delay", true);
            mc.player.getInventory().setSelectedSlot(0);
            cmd("clear @s");
        }, null, 10, false);

        // NoStatusEffects: levitation and blindness given by the server are removed on the client; the player does not rise.
        add("NoStatusEffects removes levitation and blindness", () -> {
            cmd("effect clear @s");
            setting(AntiLevitation.class, "Blindness", true);
            enable(AntiLevitation.class);
            startPos = mc.player.getY();
            waitTicks = 0;
            cmd("effect give @s levitation 10 2", "effect give @s blindness 10");
        }, () -> ++waitTicks >= 20 && serverPlayer().hasEffect(MobEffects.LEVITATION)
                && !mc.player.hasEffect(MobEffects.LEVITATION) && !mc.player.hasEffect(MobEffects.BLINDNESS)
                && Math.abs(mc.player.getY() - startPos) < 0.2, 60, true);
        add("NoStatusEffects off", () -> {
            disable(AntiLevitation.class);
            setting(AntiLevitation.class, "Blindness", false);
            cmd("effect clear @s");
        }, null, 10, false);

        // Portals: the inventory stays open for 30 ticks while standing in a nether portal; with Portals off (control)
        // vanilla closes it. Kept under the 80 ticks that would take the player to the Nether.
        add("Portals enable", () -> {
            cmd("setblock ~ ~ ~ nether_portal");
            enable(PortalGui.class);
        }, () -> isEnabled(PortalGui.class) && mc.level.getBlockState(mc.player.blockPosition()).is(Blocks.NETHER_PORTAL), 10, false);
        add("Portals keeps inventory open in a portal", () -> {
            mc.gui.setScreen(new InventoryScreen(mc.player));
            waitTicks = 0;
        }, () -> mc.gui.screen() instanceof InventoryScreen && ++waitTicks >= 30, 40, true);
        add("Portals off: vanilla closes the inventory (control)", () -> disable(PortalGui.class),
                () -> mc.gui.screen() == null, 10, true);
        add("Portals cleanup", () -> cmd("setblock ~ ~ ~ air"), null, 40, false);

        // NoViewReset: a teleport with a rotation moves the player but keeps the client's yaw/pitch; with NoViewReset off
        // (control) the teleport sets them.
        add("NoViewReset keeps rotation on teleport", () -> {
            mc.player.setYRot(0.0F);
            mc.player.setXRot(0.0F);
            startPos = mc.player.getZ();
            enable(NoViewReset.class);
            cmd("tp @s ~ ~ ~2 90 45");
        }, () -> Math.abs(mc.player.getZ() - startPos - 2.0) < 0.1 && Math.abs(mc.player.getYRot()) < 0.01F
                && Math.abs(mc.player.getXRot()) < 0.01F, 40, true);
        add("NoViewReset off: teleport sets rotation (control)", () -> {
            disable(NoViewReset.class);
            cmd("tp @s ~ ~ ~-2 90 45");
        }, () -> Math.abs(mc.player.getYRot() - 90.0F) < 0.01F && Math.abs(mc.player.getXRot() - 45.0F) < 0.01F, 40, true);
        add("NoViewReset cleanup", () -> {
            mc.player.setYRot(0.0F);
            mc.player.setXRot(0.0F);
        }, null, 5, false);

        // XCarry: diamonds put in the 2x2 crafting grid stay there on the server after closing the inventory; with
        // XCarry off (control) closing moves them back into the inventory.
        add("XCarry enable", () -> {
            cmd("clear @s", "item replace entity @s inventory.0 with diamond 5");
            enable(XCarry.class);
            mc.gui.setScreen(new InventoryScreen(mc.player));
        }, () -> mc.gui.screen() instanceof InventoryScreen && count(Items.DIAMOND) == 5, 20, false);
        add("XCarry keeps crafting grid on close", () -> {
            ItemModuleUtil.clickInventory(9, 0, ContainerInput.PICKUP);
            ItemModuleUtil.clickInventory(1, 0, ContainerInput.PICKUP);
            mc.player.closeContainer();
            waitTicks = 0;
        }, () -> ++waitTicks >= 10 && mc.gui.screen() == null && serverPlayer().inventoryMenu.getSlot(1).getItem().is(Items.DIAMOND), 30, true);
        add("XCarry off: closing returns the grid (control)", () -> {
            disable(XCarry.class);
            mc.gui.setScreen(new InventoryScreen(mc.player));
        }, () -> mc.gui.screen() instanceof InventoryScreen, 10, false);
        add("XCarry off: grid back in inventory", () -> mc.player.closeContainer(),
                () -> serverPlayer().inventoryMenu.getSlot(1).getItem().isEmpty() && count(Items.DIAMOND) == 5, 30, true);
        add("XCarry cleanup", () -> cmd("clear @s"), null, 5, false);

        // Derp: the server sees a spinning yaw and sneaking toggled every tick while the client's view stays still;
        // turning it off sends the real (unsneaking) input again.
        add("Derp spins and sneaks for the server", () -> {
            mc.player.setYRot(0.0F);
            mc.player.setXRot(0.0F);
            setting(Derp.class, "Rotation Mode", "Spin");
            setting(Derp.class, "Hit", false);
            enable(Derp.class);
            sawShift = false;
            sawNoShift = false;
            sawServerYaw = false;
            waitTicks = 0;
        }, () -> {
            ServerPlayer server = serverPlayer();
            sawShift |= server.isShiftKeyDown();
            sawNoShift |= !server.isShiftKeyDown();
            sawServerYaw |= Math.abs(Mth.wrapDegrees(server.getYRot() - mc.player.getYRot())) > 10.0F;
            return ++waitTicks >= 10 && sawShift && sawNoShift && sawServerYaw && Math.abs(mc.player.getYRot()) < 0.01F;
        }, 40, true);
        add("Derp off restores input", () -> {
            disable(Derp.class);
            setting(Derp.class, "Rotation Mode", "Random");
            setting(Derp.class, "Hit", true);
        }, () -> !serverPlayer().isShiftKeyDown() && !mc.player.isShiftKeyDown(), 20, true);

        // FlagDetector: a server teleport counts as a flag.
        add("FlagDetector counts a teleport", () -> {
            enable(FlagDetector.class);
            cmd("tp @s ~ ~ ~");
        }, () -> ((FlagDetector) Client.getInstance().getModule(FlagDetector.class)).getFlagCount() >= 1, 40, true);
        add("FlagDetector off", () -> disable(FlagDetector.class), null, 5, false);

        // AntiAFK: with a 1 s delay and the player idle it turns (and jumps), which the server counts as activity.
        // The setup step settles first so its own rotation change is not mistaken for AntiAFK's.
        add("AntiAFK setup", () -> {
            mc.player.setYRot(0.0F);
            mc.player.setXRot(0.0F);
            setting(AntiAFK.class, "Delay", 1.0F);
        }, null, 10, false);
        add("AntiAFK acts when idle", () -> {
            startPos = serverPlayer().getLastActionTime();
            waitTicks = 0;
            enable(AntiAFK.class);
        }, () -> ++waitTicks >= 25 && serverPlayer().getLastActionTime() > (long) startPos
                && Math.abs(mc.player.getYRot()) > 1.0F, 80, true);
        add("AntiAFK off", () -> {
            disable(AntiAFK.class);
            setting(AntiAFK.class, "Delay", 30.0F);
            mc.player.setYRot(0.0F);
        }, null, 10, false);

        // AutoFish: cast a Lure III rod into a pool (rain for faster bites); AutoFish reels in on the bite and casts
        // again. Passes once something was caught and a new hook is out.
        add("AutoFish setup", () -> {
            cmd("clear @s", "kill @e[type=!player]", "weather rain", "fill ~2 ~-3 ~-3 ~10 ~-1 ~3 water",
                    "item replace entity @s hotbar.0 with fishing_rod[enchantments={\"minecraft:lure\":3}]");
            mc.player.getInventory().setSelectedSlot(0);
            mc.player.setYRot(-90.0F);
            mc.player.setXRot(10.0F);
            enable(AutoFish.class);
        }, null, 20, false);
        add("AutoFish cast", () -> mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND),
                () -> mc.player.fishing != null && mc.player.fishing.isInWater(), 60, false);
        add("AutoFish reels in a catch and recasts", () -> {
        }, () -> caughtItems() > 0 && mc.player.fishing != null, 1200, true);
        add("AutoFish off", () -> {
            disable(AutoFish.class);
            cmd("clear @s", "kill @e[type=!player]", "weather clear", "fill ~2 ~-3 ~-3 ~10 ~-1 ~3 dirt");
            mc.player.setYRot(0.0F);
            mc.player.setXRot(0.0F);
        }, null, 20, false);

        // MiddleClickExtra: a synthetic middle-click press (mouse button 2, the default pick-block key) aimed at the sky
        // throws a pearl from the main inventory and selects slot 1 again; aimed at the ground it adds a waypoint on
        // top of that block. The pearl is killed before it lands.
        add("MiddleClickExtra setup", () -> {
            cmd("clear @s", "kill @e[type=!player]", "item replace entity @s inventory.4 with ender_pearl 2");
            mc.player.getInventory().setSelectedSlot(0);
            mc.player.setXRot(-60.0F);
            setting(MiddleClickExtra.class, "Action", "Pearl");
            enable(MiddleClickExtra.class);
        }, () -> count(Items.ENDER_PEARL) == 2 && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS, 20, false);
        add("MiddleClickExtra throws a pearl", () -> EventBus.call(new EventKeyPress(2, false, null)),
                () -> count(Items.ENDER_PEARL) == 1 && mc.player.getInventory().getSelectedSlot() == 0
                        && !mc.level.getEntitiesOfClass(ThrownEnderpearl.class, mc.player.getBoundingBox().inflate(64.0)).isEmpty(), 20, true);
        add("MiddleClickExtra waypoint setup", () -> {
            cmd("kill @e[type=ender_pearl]");
            mc.player.setXRot(90.0F);
            setting(MiddleClickExtra.class, "Action", "Waypoint");
            waypointCount = WaypointStore.current().all().size();
        }, () -> mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK, 20, false);
        add("MiddleClickExtra adds a waypoint", () -> EventBus.call(new EventKeyPress(2, false, null)),
                () -> WaypointStore.current().all().size() == waypointCount + 1 && WaypointStore.current().all().stream()
                        .anyMatch(waypoint -> waypoint.pos().equals(((BlockHitResult) mc.hitResult).getBlockPos().above())), 20, true);
        add("MiddleClickExtra off", () -> {
            WaypointStore.current().all().stream().filter(waypoint -> waypoint.type() == Waypoint.Type.MANUAL)
                    .filter(waypoint -> mc.hitResult instanceof BlockHitResult hit && waypoint.pos().equals(hit.getBlockPos().above()))
                    .toList().forEach(waypoint -> WaypointStore.current().remove(waypoint.id()));
            disable(MiddleClickExtra.class);
            setting(MiddleClickExtra.class, "Action", "Pearl");
            mc.player.setXRot(0.0F);
            cmd("clear @s", "kill @e[type=ender_pearl]");
        }, null, 10, false);

        // GhostHand: a chest two blocks behind a stone wall (and then behind an armor stand), at eye height to the east.
        // A real use click (the use key) opens nothing without the module and the chest with it.
        add("GhostHand setup", () -> {
            base = mc.player.blockPosition();
            cmd("clear @s", "kill @e[type=!player]", "tp @s " + (base.getX() + 0.5) + " " + base.getY() + " " + (base.getZ() + 0.5) + " -90 0",
                    "fill " + (base.getX() + 1) + " " + (base.getY() + 1) + " " + base.getZ() + " " + (base.getX() + 2) + " " + (base.getY() + 1) + " " + base.getZ() + " stone",
                    "setblock " + (base.getX() + 3) + " " + (base.getY() + 1) + " " + base.getZ() + " chest[facing=west]");
        }, () -> mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().equals(base.offset(1, 1, 0)) && mc.level.getBlockState(base.offset(3, 1, 0)).is(Blocks.CHEST), 40, false);
        add("GhostHand control: the wall blocks use", () -> {
            waitTicks = 0;
            clickUse();
        }, () -> ++waitTicks >= 8 && mc.player.containerMenu == mc.player.inventoryMenu && mc.gui.screen() == null, 20, true);
        add("GhostHand opens a chest through a wall", () -> {
            enable(GhostHand.class);
            clickUse();
        }, () -> mc.player.containerMenu instanceof ChestMenu, 20, true);
        add("GhostHand entity setup", () -> {
            mc.player.closeContainer();
            cmd("fill " + (base.getX() + 1) + " " + (base.getY() + 1) + " " + base.getZ() + " " + (base.getX() + 2) + " " + (base.getY() + 1) + " " + base.getZ() + " air",
                    "summon armor_stand " + (base.getX() + 2.5) + " " + base.getY() + " " + (base.getZ() + 0.5) + " {NoGravity:1b}");
        }, () -> mc.gui.screen() == null && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof ArmorStand, 40, false);
        add("GhostHand opens a chest through an entity", () -> clickUse(), () -> mc.player.containerMenu instanceof ChestMenu, 20, true);
        add("GhostHand off", () -> {
            mc.player.closeContainer();
            disable(GhostHand.class);
            cmd("kill @e[type=armor_stand]");
        }, null, 10, false);

        // NoInteract: the same chest, now in plain view; a use click with cobblestone in hand opens it without the module
        // and places the cobblestone against it with the module (a sneaking click, sent only around that click).
        add("NoInteract setup", () -> {
            cmd("item replace entity @s hotbar.0 with cobblestone 16");
            mc.player.getInventory().setSelectedSlot(0);
        }, () -> hotbar(0).is(Items.COBBLESTONE) && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().equals(base.offset(3, 1, 0)), 40, false);
        add("NoInteract control: use opens the chest", () -> clickUse(), () -> mc.player.containerMenu instanceof ChestMenu, 20, true);
        add("NoInteract places on a chest without opening it", () -> {
            mc.player.closeContainer();
            enable(NoInteract.class);
            waitTicks = 0;
            clickUse();
        }, () -> ++waitTicks >= 4 && mc.player.containerMenu == mc.player.inventoryMenu && mc.gui.screen() == null
                && serverPlayer().level().getBlockState(base.offset(2, 1, 0)).is(Blocks.COBBLESTONE)
                && !serverPlayer().isShiftKeyDown(), 30, true);
        add("NoInteract villager setup", () -> {
            disable(NoInteract.class);
            cmd("clear @s", "setblock " + (base.getX() + 2) + " " + (base.getY() + 1) + " " + base.getZ() + " air",
                    "setblock " + (base.getX() + 3) + " " + (base.getY() + 1) + " " + base.getZ() + " air",
                    "summon villager " + (base.getX() + 2.5) + " " + base.getY() + " " + (base.getZ() + 0.5) + " {NoAI:1b,Rotation:[90f,0f]}");
        }, () -> mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Villager, 40, false);
        add("NoInteract control: use talks to the villager", () -> {
            statBefore = talkedToVillager();
            clickUse();
        }, () -> talkedToVillager() == statBefore + 1, 20, true);
        add("NoInteract skips the villager", () -> {
            enable(NoInteract.class);
            statBefore = talkedToVillager();
            waitTicks = 0;
            clickUse();
        }, () -> ++waitTicks >= 10 && talkedToVillager() == statBefore, 20, true);
        add("NoInteract off", () -> {
            disable(NoInteract.class);
            cmd("kill @e[type=villager]");
        }, null, 10, false);

        // AntiHunger: 40 ticks of sprint-jumping east on a stone runway 30 blocks up, measured with the integrated
        // server's food exhaustion: vanilla first (sprint 0.1/m on the ground, 0.2 per sprint jump), then the module.
        add("AntiHunger setup", () -> {
            cmd("fill " + (base.getX() - 2) + " " + (base.getY() + 30) + " " + (base.getZ() - 2) + " " + (base.getX() + 45) + " " + (base.getY() + 30) + " " + (base.getZ() + 2) + " stone",
                    "effect clear @s");
            runwayStart();
            setHealth(20.0F);
            setFood(20);
        }, () -> mc.player.onGround() && mc.player.getY() > base.getY() + 30, 60, false);
        add("AntiHunger control: sprint-jumping costs hunger", () -> {
            setExhaustion(0.0F);
            waitTicks = 0;
            pressRunKeys(true);
        }, () -> ++waitTicks >= 40 && exhaustion() > 0.3F, 80, true);
        add("AntiHunger reset", () -> {
            pressRunKeys(false);
            runwayStart();
        }, () -> mc.player.onGround() && Math.abs(mc.player.getX() - (base.getX() + 0.5)) < 0.01 && !mc.player.isSprinting(), 40, false);
        add("AntiHunger: sprint-jumping costs nothing", () -> {
            enable(AntiHunger.class);
            setExhaustion(0.0F);
            waitTicks = 0;
            sawFlag = false;
            pressRunKeys(true);
        }, () -> {
            sawFlag |= mc.player.isSprinting() && !mc.player.onGround();
            return ++waitTicks >= 40 && sawFlag && mc.player.getX() > base.getX() + 8 && exhaustion() < 0.001F;
        }, 50, true);
        add("AntiHunger off", () -> {
            pressRunKeys(false);
            disable(AntiHunger.class);
            cmd("tp @s " + (base.getX() + 0.5) + " " + base.getY() + " " + (base.getZ() + 0.5) + " -90 0",
                    "fill " + (base.getX() - 2) + " " + (base.getY() + 30) + " " + (base.getZ() - 2) + " " + (base.getX() + 45) + " " + (base.getY() + 30) + " " + (base.getZ() + 2) + " air");
        }, () -> mc.player.onGround() && mc.player.getY() < base.getY() + 1, 40, false);

        // AutoMend: a totem in the offhand, an iron chestplate worn, and a damaged Mending pickaxe and diamond chestplate
        // in the main inventory. Vanilla gives the orbs' XP to you; with the module both get mended, then the totem and
        // the iron chestplate go back.
        add("AutoMend setup", () -> cmd("clear @s", "xp set @s 0 levels", "xp set @s 0 points",
                "item replace entity @s weapon.offhand with totem_of_undying", "item replace entity @s armor.chest with iron_chestplate",
                "item replace entity @s inventory.5 with diamond_pickaxe[enchantments={mending:1},damage=200]",
                "item replace entity @s inventory.6 with diamond_chestplate[enchantments={mending:1},damage=200]"),
                () -> damageOf(Items.DIAMOND_PICKAXE) == 200 && damageOf(Items.DIAMOND_CHESTPLATE) == 200 && worn(EquipmentSlot.CHEST, Items.IRON_CHESTPLATE)
                        && mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING), 40, false);
        add("AutoMend control: orbs give XP, mend nothing", () -> {
            summonOrbs(3, 20);
            waitTicks = 0;
        }, () -> ++waitTicks >= 5 && orbsNear() == 0 && mc.player.experienceLevel > 0
                && damageOf(Items.DIAMOND_PICKAXE) == 200 && damageOf(Items.DIAMOND_CHESTPLATE) == 200, 200, true);
        add("AutoMend mends offhand and armor, then puts things back", () -> {
            cmd("xp set @s 0 levels", "xp set @s 0 points");
            enable(AutoMend.class);
            summonOrbs(5, 60);
            sawFlag = false;
        }, () -> {
            sawFlag |= mc.player.getOffhandItem().is(Items.DIAMOND_PICKAXE) && worn(EquipmentSlot.CHEST, Items.DIAMOND_CHESTPLATE);
            return sawFlag && orbsNear() == 0 && damageOf(Items.DIAMOND_PICKAXE) == 0 && damageOf(Items.DIAMOND_CHESTPLATE) == 0
                    && mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING) && worn(EquipmentSlot.CHEST, Items.IRON_CHESTPLATE)
                    && mc.player.inventoryMenu.getCarried().isEmpty();
        }, 300, true);
        add("AutoMend off", () -> {
            disable(AutoMend.class);
            cmd("clear @s", "xp set @s 0 levels", "xp set @s 0 points", "kill @e[type=experience_orb]");
        }, null, 10, false);

        // FakePlayer: spawned where you stand, wearing your iron chestplate; you step back three blocks and hit it with
        // a diamond sword: 7 damage less 10% for 6 armor = 6.3. Then it dies, plays the death animation and is back
        // at full health. Turning the module off removes it.
        add("FakePlayer setup", () -> cmd("clear @s", "item replace entity @s armor.chest with iron_chestplate",
                "item replace entity @s hotbar.0 with diamond_sword"), () -> worn(EquipmentSlot.CHEST, Items.IRON_CHESTPLATE)
                && hotbar(0).is(Items.DIAMOND_SWORD), 20, false);
        add("FakePlayer spawns a copy of you", () -> {
            mc.player.getInventory().setSelectedSlot(0);
            enable(FakePlayer.class);
            cmd("tp @s " + (base.getX() - 2.5) + " " + base.getY() + " " + (base.getZ() + 0.5) + " -90 0");
        }, () -> fake() != null && fake().getHealth() == 20.0F && fake().getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE)
                && fake().getArmorValue() == 6 && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == fake()
                && mc.player.getAttackStrengthScale(0.5F) >= 1.0F, 60, true);
        add("FakePlayer takes your hit's damage", () -> {
            mc.gameMode.attack(mc.player, fake());
            mc.player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        }, () -> fake().hurtTime > 0 && Math.abs(fake().getHealth() - 13.7F) < 0.05F && mc.getConnection() != null, 10, true);
        add("FakePlayer dies and comes back", () -> {
            fake().setHealth(1.0F);
            sawFlag = false;
            waitTicks = 0;
        }, () -> {
            if (++waitTicks == 15) {
                mc.gameMode.attack(mc.player, fake());
            }
            sawFlag |= fake().deathTime > 5;
            return sawFlag && fake().deathTime == 0 && fake().getHealth() == 20.0F;
        }, 80, true);
        add("FakePlayer off removes it", () -> disable(FakePlayer.class), () -> fake() == null && mc.level.getEntity(FakePlayer.ENTITY_ID) == null, 10, true);
        add("FakePlayer cleanup", () -> cmd("clear @s", "tp @s " + (base.getX() + 0.5) + " " + base.getY() + " " + (base.getZ() + 0.5) + " 0 0"), null, 10, false);

        // Parity: the ClickGUI's Item and Player panels have the 1.16 rows and not the newer names; the panels are
        // scrolled to them for the screenshot.
        add("ClickGUI open", () -> mc.gui.setScreen(
                        new com.mentalfrostbyte.jello.gui.impl.jello.ingame.holders.ClickGuiHolder(net.minecraft.network.chat.Component.literal("Click GUI"))),
                () -> stepTicks > 40 && !clickGuiRows(com.mentalfrostbyte.jello.module.data.ModuleCategory.ITEM).isEmpty(), 120, false);
        add("ClickGUI shows the 1.16 rows", () -> {
            scrollClickGuiTo(com.mentalfrostbyte.jello.module.data.ModuleCategory.ITEM, "AutoTools");
            scrollClickGuiTo(com.mentalfrostbyte.jello.module.data.ModuleCategory.PLAYER, "FastEat");
        }, () -> {
            List<String> item = clickGuiRows(com.mentalfrostbyte.jello.module.data.ModuleCategory.ITEM);
            List<String> player = clickGuiRows(com.mentalfrostbyte.jello.module.data.ModuleCategory.PLAYER);
            return stepTicks > 40 && item.containsAll(List.of("AutoTools", "ChestStealer", "InvManager"))
                    && player.containsAll(List.of("FastEat", "NoViewReset"))
                    && java.util.Collections.disjoint(item, List.of("AutoTool", "InventoryTweaks"))
                    && java.util.Collections.disjoint(player, List.of("FastUse", "NoRotate"));
        }, 60, true);
        add("ClickGUI close", () -> mc.gui.setScreen(null), null, 10, false);

        // Lets the last screenshot readback finish before the game stops.
        add("end", () -> {
        }, null, 40, false);
    }

    // -------------------------------------------------------------------------------------------------------------
    // Helpers

    /** The ClickGUI panel of {@code category} (dev only: the panel map is private), or null when it is not open. */
    private static com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.@Nullable PanelGroup clickGuiPanel(
            com.mentalfrostbyte.jello.module.data.ModuleCategory category) {
        if (!(Client.getInstance().guiManager.getScreen() instanceof com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen screen)) {
            return null;
        }
        try {
            Field field = com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.ClickGuiScreen.class.getDeclaredField("categoryPanels");
            field.setAccessible(true);
            return (com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.groups.PanelGroup) ((Map<?, ?>) field.get(screen)).get(category);
        } catch (ReflectiveOperationException exception) {
            LOGGER.warn("[M3TEST] no ClickGUI panel map", exception);
            return null;
        }
    }

    /** The module rows of a ClickGUI panel, by name, top to bottom (each row is a child named "<module>Button"). */
    private static List<String> clickGuiRows(com.mentalfrostbyte.jello.module.data.ModuleCategory category) {
        var panel = clickGuiPanel(category);
        List<String> rows = new ArrayList<>();
        if (panel != null && panel.modListView != null) {
            for (var row : panel.modListView.getButton().getChildren()) {
                if (row.getName().endsWith("Button")) {
                    rows.add(row.getName().substring(0, row.getName().length() - "Button".length()));
                }
            }
        }
        return rows;
    }

    /** Scrolls a ClickGUI panel so {@code module}'s row is at the top. */
    private static void scrollClickGuiTo(com.mentalfrostbyte.jello.module.data.ModuleCategory category, String module) {
        var panel = clickGuiPanel(category);
        if (panel != null && panel.modListView != null) {
            for (var row : panel.modListView.getButton().getChildren()) {
                if (row.getName().equals(module + "Button")) {
                    panel.modListView.method13512(row.getYA());
                }
            }
        }
    }

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
        if (ONLY != null && !name.equals("setup") && ONLY.stream().noneMatch(name::startsWith)) {
            return;
        }
        steps.add(new Step(name, action, until, ticks, report));
    }

    private static void cmd(String... commands) {
        LocalPlayer player = Minecraft.getInstance().player;
        for (String command : commands) {
            player.connection.sendCommand(command);
        }
    }

    private static void enable(Class<? extends Module> type) {
        Module module = Client.getInstance().getModule(type);
        module.setEnabled(true);
        if (!module.isEnabled()) {
            LOGGER.warn("[M3TEST] {} could not be enabled (still @InDevelopment?)", module.getName());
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
        return total;
    }

    private static ItemStack hotbar(int slot) {
        return Minecraft.getInstance().player.getInventory().getItem(slot);
    }

    /** The integrated server's copy of the player (read across threads; test only). */
    private static ServerPlayer serverPlayer() {
        Minecraft mc = Minecraft.getInstance();
        return mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
    }

    /** Inventory stacks other than fishing rods. */
    private static int caughtItems() {
        LocalPlayer player = Minecraft.getInstance().player;
        int total = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && !stack.is(Items.FISHING_ROD)) {
                total++;
            }
        }
        return total;
    }

    private static int hotbarCount(Item item) {
        LocalPlayer player = Minecraft.getInstance().player;
        int total = 0;
        for (int i = 0; i < 9; i++) {
            if (player.getInventory().getItem(i).is(item)) {
                total++;
            }
        }
        return total;
    }

    /** A real use click: what pressing the use key does (Minecraft#startUseItem on the next tick). */
    private static void clickUse() {
        KeyMapping.click(InputConstants.getKey(Minecraft.getInstance().options.keyUse.saveString()));
    }

    private static void pressRunKeys(boolean down) {
        Options options = Minecraft.getInstance().options;
        options.keyUp.setDown(down);
        options.keySprint.setDown(down);
        options.keyJump.setDown(down);
    }

    private static void runwayStart() {
        cmd("tp @s " + (base.getX() + 0.5) + " " + (base.getY() + 31) + " " + (base.getZ() + 0.5) + " -90 0");
    }

    /** The integrated server's food exhaustion (FoodData has no getter; test only). */
    private static float exhaustion() {
        try {
            Field field = FoodData.class.getDeclaredField("exhaustionLevel");
            field.setAccessible(true);
            return field.getFloat(serverPlayer().getFoodData());
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static void setExhaustion(float value) {
        Minecraft mc = Minecraft.getInstance();
        mc.getSingleplayerServer().execute(() -> {
            try {
                Field field = FoodData.class.getDeclaredField("exhaustionLevel");
                field.setAccessible(true);
                field.setFloat(serverPlayer().getFoodData(), value);
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException(exception);
            }
        });
    }

    private static int talkedToVillager() {
        return serverPlayer().getStats().getValue(Stats.CUSTOM.get(Stats.TALKED_TO_VILLAGER));
    }

    /** Damage of the first {@code item} anywhere in the inventory (worn and offhand too); -1 if none. */
    private static int damageOf(Item item) {
        LocalPlayer player = Minecraft.getInstance().player;
        for (EquipmentSlot slot : EquipmentSlot.VALUES) {
            if (player.getItemBySlot(slot).is(item)) {
                return player.getItemBySlot(slot).getDamageValue();
            }
        }
        for (int i = 0; i < 36; i++) {
            if (player.getInventory().getItem(i).is(item)) {
                return player.getInventory().getItem(i).getDamageValue();
            }
        }
        return -1;
    }

    /** {@code count} orbs worth {@code value} XP each, six blocks above you (they fall onto you). */
    private static void summonOrbs(int count, int value) {
        LocalPlayer player = Minecraft.getInstance().player;
        for (int i = 0; i < count; i++) {
            cmd("summon experience_orb " + player.getX() + " " + (player.getY() + 6) + " " + player.getZ() + " {Value:" + value + "s}");
        }
    }

    private static int orbsNear() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player.level().getEntitiesOfClass(ExperienceOrb.class, player.getBoundingBox().inflate(16.0)).size();
    }

    private static @Nullable FakePlayerEntity fake() {
        return Client.getInstance().getModule(FakePlayer.class) instanceof FakePlayer module ? module.getFake() : null;
    }

    private static boolean worn(EquipmentSlot slot, Item item) {
        return Minecraft.getInstance().player.getItemBySlot(slot).is(item);
    }

    private static void openChest(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.WEST, pos, false);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
    }

    private static void aimAndAttack(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        float[] rotation = ItemModuleUtil.rotationTo(Vec3.atCenterOf(pos));
        mc.player.setYRot(rotation[0]);
        mc.player.setXRot(rotation[1]);
        mc.options.keyAttack.setDown(true);
    }

    /** Sets the health on the integrated server. */
    private static void setHealth(float health) {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        UUID id = mc.player.getUUID();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                player.setHealth(health);
            }
        });
    }

    /** Sets the food level on the integrated server; the client learns it from the next health packet. */
    private static void setFood(int food) {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getSingleplayerServer();
        UUID id = mc.player.getUUID();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                player.getFoodData().setFoodLevel(food);
                player.getFoodData().setSaturation(0.0F);
            }
        });
    }

    // -------------------------------------------------------------------------------------------------------------
    // No world: the ClickGUI can toggle modules on the main menu, before any world exists

    /** Every M3 module, and each mode of a container, on and off on the title screen. Nothing may throw. */
    private static void noWorldToggles(Minecraft mc) {
        List<String> failures = new ArrayList<>();
        int toggles = 0;
        for (Class<? extends Module> type : M3_MODULES) {
            Module module = Client.getInstance().getModule(type);
            if (module == null) {
                failures.add(type.getSimpleName() + " not registered");
            } else if (module instanceof ModuleWithModuleSettings container) {
                int original = container.modeSetting.getModeIndex();
                for (int i = 0; i < container.modeSetting.getAvailableModes().size(); i++) {
                    container.modeSetting.setModeByIndex(i);
                    toggleNoWorld(module, module.getName() + " " + container.modeSetting.getCurrentValue(), failures);
                    toggles++;
                }
                container.modeSetting.setModeByIndex(original);
            } else {
                toggleNoWorld(module, module.getName(), failures);
                toggles++;
            }
        }
        noWorldToggles = toggles;
        record(mc, failures.isEmpty(), "No world: every M3 module and mode toggles on the title screen (" + toggles + " toggles"
                + (failures.isEmpty() ? ")" : ", threw: " + String.join("; ", failures) + ")"));
    }

    private static void toggleNoWorld(Module module, String name, List<String> failures) {
        try {
            module.setEnabled(true);
            module.setEnabled(false);
        } catch (Throwable throwable) {
            failures.add(name + " " + throwable.getClass().getSimpleName());
            LOGGER.error("[M3TEST] {} threw with no world", name, throwable);
            try {
                module.setEnabled(false);
            } catch (Throwable ignored) {
                // Already reported.
            }
        }
    }

    /** Containers to mode {@code variant} (or their last), then every M3 module on, kept on while the title screen ticks. */
    private static void holdNoWorld(int variant) {
        for (Class<? extends Module> type : M3_MODULES) {
            if (Client.getInstance().getModule(type) instanceof ModuleWithModuleSettings container) {
                container.modeSetting.setModeByIndex(Math.min(variant, container.modeSetting.getAvailableModes().size() - 1));
            }
        }
        setAllNoWorld(true, "on");
    }

    private static void setAllNoWorld(boolean enabled, String what) {
        for (Class<? extends Module> type : M3_MODULES) {
            Module module = Client.getInstance().getModule(type);
            if (module == null) {
                continue;
            }
            try {
                module.setEnabled(enabled);
            } catch (Throwable throwable) {
                noWorldFailures.add(module.getName() + " " + what + " " + throwable.getClass().getSimpleName());
                LOGGER.error("[M3TEST] {} {} threw with no world", module.getName(), what, throwable);
            }
        }
    }

    private static void finishNoWorld(Minecraft mc) {
        watchListenerErrors(false);
        for (Class<? extends Module> type : M3_MODULES) {
            if (Client.getInstance().getModule(type) instanceof ModuleWithModuleSettings container) {
                container.modeSetting.setModeByIndex(0);
            }
        }
        List<String> ours = new ArrayList<>();
        List<String> others = new ArrayList<>();
        boolean controlSeen = false;
        synchronized (listenerErrors) {
            for (Map.Entry<String, Integer> entry : listenerErrors.entrySet()) {
                if (entry.getKey().startsWith(WatchControl.class.getName() + "#")) {
                    controlSeen = true;
                } else {
                    (isM3Listener(entry.getKey()) ? ours : others).add(entry.getKey() + " x" + entry.getValue());
                }
            }
        }
        if (!controlSeen) {
            ours.add("listener watch control not seen (the check is blind)");
        }
        if (!others.isEmpty()) {
            LOGGER.info("[M3TEST] INFO No world: other lanes' listeners threw on the title screen: {}", String.join("; ", others));
        }
        List<String> failures = new ArrayList<>(noWorldFailures);
        failures.addAll(ours);
        record(mc, failures.isEmpty(), "No world: every M3 module and mode stays on " + NO_WORLD_HOLD_TICKS
                + " title-screen ticks (" + noWorldVariants + " mode passes, " + M3_MODULES.size() + " modules"
                + (failures.isEmpty() ? ", no listener errors; watch control seen)" : ", threw: " + String.join("; ", failures) + ")"));
    }

    /** Fired only by the no-world check's control. */
    public static final class WatchControlEvent extends team.sdhq.eventBus.Event {
    }

    /** Throws from a listener once, so the no-world check proves it sees what the event bus logs and swallows. */
    public static final class WatchControl {
        @team.sdhq.eventBus.annotations.EventTarget
        public void onControl(WatchControlEvent event) {
            throw new IllegalStateException("M3 no-world check: listener-watch control (expected)");
        }
    }

    /** A listener of an M3 module (or of one of its mode modules) by its owner class name. */
    private static boolean isM3Listener(String what) {
        String owner = what.substring(0, Math.max(0, what.indexOf('#')));
        if (owner.startsWith("com.mentalfrostbyte.jello.module.impl.item.autogapple.")) {
            return true;
        }
        for (Class<? extends Module> type : M3_MODULES) {
            if (owner.equals(type.getName()) || owner.startsWith(type.getName() + "$")) {
                return true;
            }
        }
        return false;
    }

    /** Counts the event bus's "Exception from listener" errors (it logs and swallows them) while on. */
    private static void watchListenerErrors(boolean on) {
        org.apache.logging.log4j.core.LoggerContext context =
                (org.apache.logging.log4j.core.LoggerContext) org.apache.logging.log4j.LogManager.getContext(false);
        org.apache.logging.log4j.core.config.LoggerConfig root = context.getConfiguration().getRootLogger();
        if (on) {
            listenerWatch = new org.apache.logging.log4j.core.appender.AbstractAppender("M3NoWorldWatch", null, null, true,
                    org.apache.logging.log4j.core.config.Property.EMPTY_ARRAY) {
                @Override
                public void append(org.apache.logging.log4j.core.LogEvent event) {
                    String message = event.getMessage().getFormattedMessage();
                    if (message.startsWith("Exception from listener: ")) {
                        Throwable thrown = event.getThrown();
                        String what = message.substring("Exception from listener: ".length())
                                + (thrown == null ? "" : " " + thrown.getClass().getSimpleName());
                        listenerErrors.merge(what, 1, Integer::sum);
                    }
                }
            };
            listenerWatch.start();
            root.addAppender(listenerWatch, org.apache.logging.log4j.Level.ERROR, null);
        } else if (listenerWatch != null) {
            root.removeAppender(listenerWatch.getName());
            listenerWatch.stop();
            listenerWatch = null;
        }
        context.updateLoggers();
    }

    private static void record(Minecraft mc, boolean pass, String what) {
        String line = (pass ? "PASS " : "FAIL ") + what;
        results.add(line);
        LOGGER.info("[M3TEST] {}", line);
        if (OUT_DIR != null) {
            String slug = what.replaceAll(" \\(.*", "").toLowerCase().replaceAll("[^a-z0-9]+", "-");
            File file = new File(OUT_DIR, LocalTime.now().format(TIME) + "-" + slug + (pass ? "" : "-FAIL") + ".png");
            Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
        }
    }

    private static void save(NativeImage image, File file) {
        try (image) {
            Files.createDirectories(file.getAbsoluteFile().getParentFile().toPath());
            image.writeToFile(file);
        } catch (IOException e) {
            LOGGER.error("[M3TEST] could not save {}", file, e);
        }
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        mc.options.keyAttack.setDown(false);
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        String summary = "M3 in-game check: " + passed + "/" + results.size() + " passed";
        LOGGER.info("[M3TEST] {}", summary);
        if (OUT_DIR != null) {
            try {
                List<String> lines = new ArrayList<>(results);
                if (runMode != null) {
                    lines.add(0, runMode);
                }
                lines.add(summary);
                Files.createDirectories(new File(OUT_DIR).toPath());
                Files.write(new File(OUT_DIR, "m3-test-results.txt").toPath(), lines);
            } catch (IOException e) {
                LOGGER.error("[M3TEST] could not write results", e);
            }
        }
        mc.stop();
    }
}
