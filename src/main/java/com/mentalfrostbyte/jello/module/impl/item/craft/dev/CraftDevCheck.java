package com.mentalfrostbyte.jello.module.impl.item.craft.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.item.craft.AutoBrew;
import com.mentalfrostbyte.jello.module.impl.item.craft.AutoCraft;
import com.mentalfrostbyte.jello.module.impl.item.craft.AutoSmelt;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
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
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * TODO(release-remove): development-only in-game check of agent CRAFT's modules (pattern: lane M3's {@code M3DevCheck},
 * lane FARM's {@code FarmDevCheck}).
 * <p>With the environment variable {@code SIGMA_CRAFT_TEST} set in a development launch, {@link AutoCraft}'s
 * constructor calls {@link #register()}, which hooks Fabric's client tick (no mixin). Before the modules are in
 * {@code ModuleRegistry}, {@link CraftDevBoot} arms it instead: launch with {@code -Dfabric.addMods=<jar>} where the jar
 * holds only a {@code fabric.mod.json} naming {@code CraftDevBoot} as a client entrypoint; the harness then picks
 * Jello and uses its own module instances. The check creates a superflat survival world with cheats, places a crafting table, furnaces and a brewing
 * stand with commands, opens them programmatically, enables each module and asserts the resulting inventory; it logs
 * {@code [CRAFTTEST] PASS/FAIL <step>}. With {@code SIGMA_CRAFT_TEST_OUT} set to a directory it saves a screenshot per
 * reported step ({@code HHMM-<step>.png}) and writes {@code craft-test-results.txt}. The game closes when all steps
 * ran. Inert in a normal launch.
 */
public final class CraftDevCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_CRAFT_TEST") != null;
    private static final @Nullable String OUT_DIR = System.getenv("SIGMA_CRAFT_TEST_OUT");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");

    private enum Phase { START, LOADING, SETTLE, RUN, DONE }

    private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
    }

    private static boolean registered;
    private static Phase phase = Phase.START;
    private static int phaseTicks;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();
    private static BlockPos origin = BlockPos.ZERO;
    private static final Map<Class<? extends Module>, Module> OWNED = new HashMap<>();

    private CraftDevCheck() {
    }

    /** From {@link AutoCraft}'s constructor; hooks the client tick once, only in a dev launch with SIGMA_CRAFT_TEST. */
    public static void register() {
        if (ENABLED && !registered && FabricLoader.getInstance().isDevelopmentEnvironment()) {
            registered = true;
            ClientTickEvents.END_CLIENT_TICK.register(CraftDevCheck::tick);
            LOGGER.info("[CRAFTTEST] harness armed");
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
            LOGGER.error("[CRAFTTEST] harness error", throwable);
            finish(mc);
        }
    }

    private static void start(Minecraft mc) throws IOException {
        if (mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.JELLO);
        }
        if (Client.getInstance().moduleManager == null) {
            return;
        }
        mc.options.pauseOnLostFocus = false;
        LevelSettings settings = new LevelSettings("Craft test", GameType.SURVIVAL,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "Craft test", "");
        LOGGER.info("[CRAFTTEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions("craft".hashCode(), false, false),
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
                LOGGER.error("[CRAFTTEST] action threw", throwable);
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
            record(mc, false, step.name() + " (timed out after " + stepTicks + " ticks; "
                    + "craft=" + status(AutoCraft.class) + ", smelt=" + status(AutoSmelt.class) + ", brew=" + status(AutoBrew.class)
                    + ", inventory=" + inventory() + ")");
            current = null;
        }
    }

    // -------------------------------------------------------------------------------------------------------------
    // Scenarios

    private static void plan(Minecraft mc) {
        origin = mc.player.blockPosition();
        LOGGER.info("[CRAFTTEST] origin {}", origin);
        add("setup", () -> cmd("gamerule spawn_mobs false", "gamerule advance_time false", "gamerule advance_weather false",
                "time set day", "weather clear", "kill @e[type=!player]", "clear @s", "recipe give @s *"), null, 20, false);

        planCraft(mc);
        planSmelt(mc);
        planBrew(mc);

        add("end", () -> {
        }, null, 40, false);
    }

    private static void planCraft(Minecraft mc) {
        // 2x2 grid: 8 logs, keep 16 planks -> exactly 4 logs are used.
        add("AutoCraft 2x2 setup", () -> {
            cmd("clear @s", "give @s oak_log 8");
            setting(AutoCraft.class, "Items", new ArrayList<>(List.of(Items.OAK_PLANKS)));
            setting(AutoCraft.class, "Amount", 16.0F);
            setting(AutoCraft.class, "Amounts", new ArrayList<String>());
            enable(AutoCraft.class);
            mc.gui.setScreen(new InventoryScreen(mc.player));
        }, () -> mc.gui.screen() instanceof InventoryScreen && count(Items.OAK_LOG) == 8, 200, false);
        add("AutoCraft 2x2 grid crafts 16 planks from 4 of 8 logs", () -> {
        }, () -> count(Items.OAK_PLANKS) == 16 && count(Items.OAK_LOG) == 4 && status(AutoCraft.class).startsWith("Done"), 200, true);
        add("AutoCraft 2x2 close", () -> mc.player.closeContainer(), () -> mc.gui.screen() == null, 10, false);

        // 64 crafts or more use the "max" placement: 70 logs, keep 256 planks -> one full grid of 64 logs.
        add("AutoCraft max setup", () -> {
            cmd("clear @s", "give @s oak_log 70");
            setting(AutoCraft.class, "Amount", 256.0F);
        }, () -> count(Items.OAK_LOG) == 70, 200, false);
        add("AutoCraft max placement crafts 256 planks from 64 of 70 logs", () -> mc.gui.setScreen(new InventoryScreen(mc.player)),
                () -> count(Items.OAK_PLANKS) == 256 && count(Items.OAK_LOG) == 6 && status(AutoCraft.class).startsWith("Done"), 200, true);
        add("AutoCraft max close", () -> mc.player.closeContainer(), () -> mc.gui.screen() == null, 10, false);

        // Crafting table: a 3x3 recipe (chest) and per-item amounts (stick=8 -> two crafts).
        add("AutoCraft table setup", () -> {
            cmd("clear @s", "give @s oak_planks 12", "setblock " + pos(at(2, 0, 0)) + " crafting_table");
            setting(AutoCraft.class, "Items", new ArrayList<>(List.of(Items.CHEST, Items.STICK)));
            setting(AutoCraft.class, "Amounts", new ArrayList<>(List.of("chest=1", "minecraft:stick=8")));
        }, () -> count(Items.OAK_PLANKS) == 12, 200, false);
        add("AutoCraft table crafts 1 chest and 8 sticks", () -> use(at(2, 0, 0)),
                () -> mc.player.containerMenu instanceof CraftingMenu && count(Items.CHEST) == 1 && count(Items.STICK) == 8
                        && count(Items.OAK_PLANKS) == 0, 200, true);
        add("AutoCraft reports missing ingredients", () -> setting(AutoCraft.class, "Items", new ArrayList<>(List.of(Items.DIAMOND_BLOCK))),
                () -> status(AutoCraft.class).startsWith("Missing ingredients for"), 60, true);
        add("AutoCraft off", () -> {
            mc.player.closeContainer();
            disable(AutoCraft.class);
            cmd("clear @s", "setblock " + pos(at(2, 0, 0)) + " air");
        }, null, 10, false);
    }

    private static void planSmelt(Minecraft mc) {
        // Furnace, "All smeltables": raw iron and sand go in, the iron sword (damageable) and the fuel stay out.
        add("AutoSmelt furnace setup", () -> {
            cmd("clear @s", "give @s raw_iron 6", "give @s sand 2", "give @s coal 2", "give @s iron_sword",
                    "setblock " + pos(at(-2, 0, 0)) + " furnace", "tick rate 100");
            setting(AutoSmelt.class, "Smelt", "All smeltables");
            setting(AutoSmelt.class, "Close", true);
            enable(AutoSmelt.class);
        }, () -> count(Items.RAW_IRON) == 6 && count(Items.COAL) == 2, 200, false);
        add("AutoSmelt furnace smelts iron and sand, keeps sword, closes", () -> use(at(-2, 0, 0)),
                () -> count(Items.IRON_INGOT) == 6 && count(Items.GLASS) == 2 && count(Items.IRON_SWORD) == 1
                        && count(Items.RAW_IRON) == 0 && count(Items.SAND) == 0 && mc.gui.screen() == null, 6000, true);

        // Blast furnace, "List" mode: only raw gold is smelted, raw iron stays.
        add("AutoSmelt blast furnace setup", () -> {
            cmd("clear @s", "give @s raw_gold 2", "give @s raw_iron 2", "give @s coal 1",
                    "setblock " + pos(at(-2, 0, 2)) + " blast_furnace");
            setting(AutoSmelt.class, "Smelt", "List");
            setting(AutoSmelt.class, "Items", new ArrayList<>(List.of(Items.RAW_GOLD)));
            setting(AutoSmelt.class, "Close", false);
        }, () -> count(Items.RAW_GOLD) == 2, 200, false);
        add("AutoSmelt List mode smelts only the listed raw gold", () -> use(at(-2, 0, 2)),
                () -> mc.player.containerMenu instanceof AbstractFurnaceMenu && count(Items.GOLD_INGOT) == 2 && count(Items.RAW_IRON) == 2
                        && status(AutoSmelt.class).equals("Done"), 4000, true);
        // Commands sent in the tick a screen closes (at tick rate 100) arrive late, so the close is its own step.
        add("AutoSmelt close blast furnace", () -> mc.player.closeContainer(), null, 20, false);
        add("AutoSmelt no-fuel setup", () -> {
            // A fresh block: replacing the used blast furnace would drop its leftovers into the inventory.
            cmd("clear @s", "give @s raw_gold 1", "setblock " + pos(at(-2, 0, -2)) + " blast_furnace");
        }, () -> count(Items.RAW_GOLD) == 1 && count(Items.COAL) == 0, 200, false);
        add("AutoSmelt reports no fuel", () -> use(at(-2, 0, -2)), () -> status(AutoSmelt.class).equals("No fuel"), 100, true);
        add("AutoSmelt off", () -> {
            mc.player.closeContainer();
            disable(AutoSmelt.class);
            setting(AutoSmelt.class, "Smelt", "All smeltables");
            setting(AutoSmelt.class, "Items", new ArrayList<Item>());
            cmd("clear @s", "tick rate 20", "setblock " + pos(at(-2, 0, 0)) + " air",
                    "setblock " + pos(at(-2, 0, 2)) + " air", "setblock " + pos(at(-2, 0, -2)) + " air", "kill @e[type=item]");
        }, null, 10, false);
    }

    private static void planBrew(Minecraft mc) {
        // Splash Strength II: wart, blaze powder, glowstone, gunpowder; three water bottles; one blaze powder as fuel.
        add("AutoBrew setup", () -> {
            cmd("clear @s", "give @s potion[potion_contents={potion:\"minecraft:water\"}] 3", "give @s nether_wart",
                    "give @s blaze_powder 2", "give @s glowstone_dust", "give @s gunpowder",
                    "setblock " + pos(at(0, 0, 2)) + " brewing_stand", "tick rate 100");
            setting(AutoBrew.class, "Potion", "Strength II");
            setting(AutoBrew.class, "Type", "Splash");
            setting(AutoBrew.class, "Close", false);
            enable(AutoBrew.class);
        }, () -> count(Items.POTION) == 3 && count(Items.GUNPOWDER) == 1, 200, false);
        add("AutoBrew fills bottles, fuel and wart and starts brewing", () -> use(at(0, 0, 2)),
                () -> mc.player.containerMenu instanceof BrewingStandMenu menu && menu.getBrewingTicks() > 0
                        && menu.getSlot(0).hasItem() && menu.getSlot(1).hasItem() && menu.getSlot(2).hasItem(), 200, true);
        add("AutoBrew interrupted by closing the stand", () -> mc.player.closeContainer(),
                () -> mc.gui.screen() == null && status(AutoBrew.class).startsWith("Interrupted"), 40, true);
        add("AutoBrew resumes and brews 3 Splash Strength II", () -> use(at(0, 0, 2)),
                () -> countPotion(Items.SPLASH_POTION, Potions.STRONG_STRENGTH) == 3 && count(Items.NETHER_WART) == 0
                        && count(Items.GLOWSTONE_DUST) == 0 && count(Items.GUNPOWDER) == 0
                        && status(AutoBrew.class).startsWith("Done"), 8000, true);
        add("AutoBrew normal tick rate", () -> {
            mc.player.closeContainer();
            cmd("tick rate 20");
        }, null, 40, false);
        add("AutoBrew missing-reagent setup", () -> {
            mc.player.closeContainer();
            cmd("clear @s", "give @s potion[potion_contents={potion:\"minecraft:water\"}] 1", "give @s blaze_powder 1",
                    "setblock " + pos(at(2, 0, 2)) + " brewing_stand");
            setting(AutoBrew.class, "Potion", "Fire Resistance");
            setting(AutoBrew.class, "Type", "Drinkable");
        }, () -> count(Items.POTION) == 1, 600, false);
        add("AutoBrew reports missing nether wart", () -> use(at(2, 0, 2)),
                () -> status(AutoBrew.class).startsWith("Missing"), 200, true);
        add("AutoBrew off", () -> {
            mc.player.closeContainer();
            disable(AutoBrew.class);
            cmd("clear @s", "tick rate 20", "setblock " + pos(at(0, 0, 2)) + " air", "setblock " + pos(at(2, 0, 2)) + " air",
                    "kill @e[type=item]");
        }, null, 10, false);
    }

    // -------------------------------------------------------------------------------------------------------------
    // Helpers

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
        steps.add(new Step(name, action, until, ticks, report));
    }

    private static BlockPos at(int dx, int dy, int dz) {
        return origin.offset(dx, dy, dz);
    }

    private static String pos(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static void cmd(String... commands) {
        LocalPlayer player = Minecraft.getInstance().player;
        for (String command : commands) {
            player.connection.sendCommand(command);
        }
    }

    /** Right-clicks the block at {@code pos} (opens its screen). */
    private static void use(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
    }

    /**
     * The registered module, or a harness-owned instance while the integrator has not added the module to
     * {@code ModuleRegistry} yet (enabling it registers it on the event bus all the same).
     */
    private static Module module(Class<? extends Module> type) {
        Module registered = Client.getInstance().getModule(type);
        if (registered != null) {
            return registered;
        }
        return OWNED.computeIfAbsent(type, key -> {
            LOGGER.info("[CRAFTTEST] {} is not registered; using a harness-owned instance", key.getSimpleName());
            if (key == AutoCraft.class) {
                return new AutoCraft();
            }
            return key == AutoSmelt.class ? new AutoSmelt() : new AutoBrew();
        });
    }

    private static void enable(Class<? extends Module> type) {
        Module module = module(type);
        module.setEnabled(true);
        if (!module.isEnabled()) {
            LOGGER.warn("[CRAFTTEST] {} could not be enabled", module.getName());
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

    private static String status(Class<? extends Module> type) {
        Module module = module(type);
        if (module instanceof AutoCraft craft) {
            return craft.getStatus();
        } else if (module instanceof AutoSmelt smelt) {
            return smelt.getStatus();
        }
        return module instanceof AutoBrew brew ? brew.getStatus() : "?";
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

    private static String inventory() {
        LocalPlayer player = Minecraft.getInstance().player;
        List<String> stacks = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty()) {
                stacks.add(i + ":" + stack.getCount() + "x" + stack.getItem());
            }
        }
        return stacks + " carried=" + player.containerMenu.getCarried() + " menu=" + player.containerMenu.getClass().getSimpleName();
    }

    private static int countPotion(Item item, Holder<Potion> potion) {
        LocalPlayer player = Minecraft.getInstance().player;
        int total = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
            if (stack.is(item) && contents != null && contents.is(potion)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static void record(Minecraft mc, boolean pass, String what) {
        String line = (pass ? "PASS " : "FAIL ") + what;
        results.add(line);
        LOGGER.info("[CRAFTTEST] {}", line);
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
            LOGGER.error("[CRAFTTEST] could not save {}", file, e);
        }
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        String summary = "CRAFT in-game check: " + passed + "/" + results.size() + " passed";
        LOGGER.info("[CRAFTTEST] {}", summary);
        if (OUT_DIR != null) {
            try {
                List<String> lines = new ArrayList<>(results);
                lines.add(summary);
                Files.createDirectories(new File(OUT_DIR).toPath());
                Files.write(new File(OUT_DIR, "craft-test-results.txt").toPath(), lines);
            } catch (IOException e) {
                LOGGER.error("[CRAFTTEST] could not write results", e);
            }
        }
        mc.stop();
    }
}
