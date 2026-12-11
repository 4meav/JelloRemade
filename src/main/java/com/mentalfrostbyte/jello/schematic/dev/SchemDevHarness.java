package com.mentalfrostbyte.jello.schematic.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.schematic.SchematicsScreen;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.world.Printer;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.schematic.BlockMatch;
import com.mentalfrostbyte.jello.schematic.Materials;
import com.mentalfrostbyte.jello.schematic.Placement;
import com.mentalfrostbyte.jello.schematic.PlacementView;
import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicManager;
import com.mentalfrostbyte.jello.schematic.build.SchematicBuilder;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/**
 * TODO(release-remove): development-only in-game check of lane SCHEM. With {@code SIGMA_SCHEM_TEST} set in a
 * development launch it creates a superflat survival world with cheats, builds a test structure on the integrated
 * server, exports it with {@link StructureTemplate} to {@code schematics/schemtest/printer_test.nbt}, loads it,
 * places it rotated and mirrored, gives the blocks (half in the hotbar, half in the inventory), runs the Printer and
 * checks every cell; then writes a Sponge v3 hut, shows its ghost preview and builds it with Baritone (through
 * {@code PathingService.buildSchematic}), pausing, resuming, stopping and restarting the build on the way. It logs
 * {@code [SCHEMTEST] PASS/FAIL <step>}, saves screenshots to {@code SIGMA_SCHEM_TEST_OUT} (default
 * D:/Projects/SigmaRemade-progress/schem) and closes the game. Registered through Fabric's client tick (no mixin)
 * from the {@code .schematic} command's constructor, which runs at startup before a mode is picked (the harness picks
 * Jello), and from the Printer's. Inert otherwise.
 */
public final class SchemDevHarness {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final boolean ENABLED = System.getenv("SIGMA_SCHEM_TEST") != null;
    private static final Path OUT = Path.of(System.getenv().getOrDefault("SIGMA_SCHEM_TEST_OUT", "D:/Projects/SigmaRemade-progress/schem"));
    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HHmm");
    private static final String PRINT_FILE = "schemtest/printer_test.nbt";
    private static final String HUT_FILE = "schemtest/hut.schem";

    private enum Phase { START, LOADING, SETTLE, RUN, DONE }

    private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
    }

    private static boolean installed;
    private static Phase phase = Phase.START;
    private static int phaseTicks;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();
    private static BlockPos spawn = BlockPos.ZERO;

    private SchemDevHarness() {
    }

    public static void installIfRequested() {
        if (ENABLED && !installed && FabricLoader.getInstance().isDevelopmentEnvironment()) {
            installed = true;
            ClientTickEvents.END_CLIENT_TICK.register(SchemDevHarness::tick);
            LOGGER.info("[SCHEMTEST] harness installed");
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
                    if (++phaseTicks >= 100) {
                        spawn = mc.player.blockPosition();
                        plan();
                        phase = Phase.RUN;
                    }
                }
                case RUN -> run(mc);
                default -> {
                }
            }
        } catch (Throwable throwable) {
            LOGGER.error("[SCHEMTEST] harness error", throwable);
            record(mc, false, "harness (" + throwable + ")");
            finish(mc);
        }
    }

    private static void start(Minecraft mc) {
        if (!mc.isGameLoadFinished() || mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }
        mc.options.pauseOnLostFocus = false;
        mc.getWindow().setWindowed(1280, 800);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.JELLO);
        }
        LevelSettings settings = new LevelSettings("Schem test", GameType.SURVIVAL,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder;
        try {
            folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "Schem test", "");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        LOGGER.info("[SCHEMTEST] creating world {}", folder);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions(20261211L, false, false),
                provider -> provider.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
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
            LOGGER.info("[SCHEMTEST] step {}", current.name());
            try {
                current.action().run();
            } catch (Throwable throwable) {
                LOGGER.error("[SCHEMTEST] step {} threw", current.name(), throwable);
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
        boolean done = step.until().getAsBoolean();
        if (done || stepTicks >= step.ticks()) {
            if (step.report()) {
                record(mc, done, step.name() + (done ? "" : " (timed out after " + stepTicks + " ticks)"));
            }
            current = null;
        }
    }

    // ---- scenario ----

    /** The printer test structure, local coordinates (4 x 3 x 3); cells not listed stay air. */
    private static Map<BlockPos, BlockState> testStructure() {
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        blocks.put(new BlockPos(0, 0, 0), Blocks.STONE.defaultBlockState());
        blocks.put(new BlockPos(1, 0, 0), Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        blocks.put(new BlockPos(2, 0, 0), Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
        blocks.put(new BlockPos(3, 0, 0), Blocks.OAK_LOG.defaultBlockState());
        blocks.put(new BlockPos(0, 0, 1), Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        blocks.put(new BlockPos(1, 0, 1), Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        blocks.put(new BlockPos(2, 0, 1), Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
        blocks.put(new BlockPos(3, 0, 1), Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE));
        blocks.put(new BlockPos(0, 0, 2), Blocks.OAK_PLANKS.defaultBlockState());
        blocks.put(new BlockPos(1, 0, 2), Blocks.DISPENSER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH));
        blocks.put(new BlockPos(2, 0, 2), Blocks.STONE_BRICKS.defaultBlockState());
        blocks.put(new BlockPos(3, 0, 2), Blocks.QUARTZ_PILLAR.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
        blocks.put(new BlockPos(0, 1, 0), Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST)
                .setValue(BlockStateProperties.HALF, Half.TOP));
        blocks.put(new BlockPos(1, 1, 0), Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP));
        blocks.put(new BlockPos(2, 1, 0), Blocks.STONE_SLAB.defaultBlockState());
        blocks.put(new BlockPos(3, 1, 0), Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(BlockStateProperties.HALF, Half.TOP));
        blocks.put(new BlockPos(0, 1, 1), Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
        blocks.put(new BlockPos(1, 1, 1), Blocks.HOPPER.defaultBlockState().setValue(BlockStateProperties.FACING_HOPPER, Direction.NORTH));
        blocks.put(new BlockPos(3, 1, 1), Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
        blocks.put(new BlockPos(0, 1, 2), Blocks.COBBLESTONE.defaultBlockState());
        blocks.put(new BlockPos(1, 1, 2), Blocks.BIRCH_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        blocks.put(new BlockPos(3, 1, 2), Blocks.SMOOTH_STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP));
        blocks.put(new BlockPos(0, 2, 0), Blocks.OAK_PLANKS.defaultBlockState());
        blocks.put(new BlockPos(1, 2, 0), Blocks.STONE_SLAB.defaultBlockState());
        blocks.put(new BlockPos(0, 2, 2), Blocks.GLASS.defaultBlockState());
        blocks.put(new BlockPos(3, 2, 1), Blocks.OAK_FENCE.defaultBlockState());
        return blocks;
    }

    private static void plan() {
        Minecraft mc = Minecraft.getInstance();
        SchematicManager manager = SchematicManager.get();
        BlockPos source = spawn.offset(-12, 0, -12);
        Map<BlockPos, BlockState> structure = testStructure();

        add("setup", () -> cmd("time set noon", "weather clear"), null, 20, false);
        add("build source", () -> onServer(level -> {
            for (Map.Entry<BlockPos, BlockState> e : structure.entrySet()) {
                level.setBlock(source.offset(e.getKey()), e.getValue(), Block.UPDATE_CLIENTS);
            }
        }), null, 20, false);
        add("export structure (StructureTemplate)", () -> onServer(level -> {
            StructureTemplate template = new StructureTemplate();
            template.fillFromWorld(level, source, new Vec3i(4, 3, 3), false, List.of());
            Path file = manager.schematicsDir().resolve(PRINT_FILE);
            try {
                Files.createDirectories(file.getParent());
                NbtIo.writeCompressed(template.save(new CompoundTag()), file);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }), () -> Files.isRegularFile(manager.schematicsDir().resolve(PRINT_FILE)), 40, true);

        add("parse exported structure", () -> {
            manager.refresh();
            try {
                Schematic schematic = manager.loadNow(PRINT_FILE);
                LOGGER.info("[SCHEMTEST] loaded {}", schematic);
                List<String> problems = new ArrayList<>();
                if (schematic.sizeX() != 4 || schematic.sizeY() != 3 || schematic.sizeZ() != 3) {
                    problems.add("size " + schematic.sizeX() + "x" + schematic.sizeY() + "x" + schematic.sizeZ());
                }
                if (schematic.blockCount() != structure.size()) {
                    problems.add("blockCount " + schematic.blockCount() + " != " + structure.size());
                }
                for (Map.Entry<BlockPos, BlockState> e : structure.entrySet()) {
                    BlockPos p = e.getKey();
                    BlockState got = schematic.get(p.getX(), p.getY(), p.getZ());
                    if (!BlockMatch.matches(got, e.getValue())) {
                        problems.add(p.toShortString() + " " + got + " != " + e.getValue());
                    }
                }
                parseOk = problems.isEmpty();
                if (!parseOk) {
                    LOGGER.warn("[SCHEMTEST] parse problems: {}", problems);
                }
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }, () -> parseOk, 5, true);

        // Rotated and mirrored, east of spawn; the player stands next to it.
        BlockPos printOrigin = spawn.offset(6, 0, 0);
        add("place rotated+mirrored", () -> {
            Placement placement = manager.select(PRINT_FILE, printOrigin);
            placement.setRotation(Rotation.CLOCKWISE_90);
            placement.setMirror(Mirror.LEFT_RIGHT);
            manager.changed();
        }, () -> manager.activeView() != null, 40, false);
        add("give materials", () -> {
            PlacementView view = manager.activeView();
            List<String> commands = new ArrayList<>();
            commands.add("clear @s");
            for (Materials.Entry entry : Materials.compute(view, null, null)) {
                commands.add("give @s " + BuiltInRegistries.ITEM.getKey(entry.item()) + " " + (entry.total() + 2));
            }
            cmd(commands.toArray(new String[0]));
            BlockPos min = view.min();
            BlockPos max = view.max();
            // West of the box, centred on it, looking east at it.
            cmd(String.format("tp @s %d %d %.1f -90 20", min.getX() - 1, spawn.getY(), (min.getZ() + max.getZ() + 1) / 2.0));
        }, null, 30, false);
        add("printer setup", () -> {
            Printer printer = Client.getInstance().moduleManager.getModuleByClass(Printer.class);
            forceEnable(printer);
        }, null, 40, false);
        add("print screenshot", () -> shot(mc, "printing"), null, 5, false);
        add("printer builds the rotated+mirrored structure", () -> {
        }, () -> manager.progress().done() && verify(manager.activeView()), 900, true);
        add("print done screenshot", () -> {
            Client.getInstance().moduleManager.getModuleByClass(Printer.class).setState(false);
            dumpMismatches(manager.activeView());
            BlockPos min = manager.activeView().min();
            BlockPos max = manager.activeView().max();
            cmd(String.format("tp @s %.1f %d %.1f -45 30", min.getX() - 3.5, spawn.getY() + 1, min.getZ() - 2.5));
        }, null, 30, false);
        add("print done shot", () -> shot(mc, "print-done"), null, 10, false);
        add("schematics screen", () -> Client.getInstance().guiManager.handleScreen(new SchematicsScreen()), null, 40, false);
        add("schematics screen screenshot", () -> shot(mc, "screen"), null, 10, false);
        add("close screen", () -> mc.gui.setScreen(null), null, 20, false);

        // Sponge v3 hut: ghost preview, then Baritone.
        BlockPos hutOrigin = spawn.offset(0, 0, 10);
        add("write sponge v3 hut", () -> writeHut(manager.schematicsDir().resolve(HUT_FILE)), null, 5, false);
        add("load sponge hut", () -> {
            manager.refresh();
            Placement placement = manager.select(HUT_FILE, hutOrigin);
            placement.setRotation(Rotation.CLOCKWISE_180);
            manager.changed();
        }, () -> manager.activeView() != null && manager.activeView().schematic().blockCount() > 0, 60, true);
        add("ghost preview", () -> {
            manager.setPreviewEnabled(true);
            manager.setGhostsEnabled(true);
            BlockPos min = manager.activeView().min();
            BlockPos max = manager.activeView().max();
            cmd(String.format("tp @s %.1f %d %d 180 25", (min.getX() + max.getX() + 1) / 2.0, spawn.getY(), max.getZ() + 7));
        }, null, 40, false);
        add("ghost preview screenshot", () -> shot(mc, "ghost-preview"), null, 10, false);
        add("baritone available", () -> {
        }, () -> SchematicBuilder.get().isAvailable(), 5, true);
        add("baritone build start", () -> {
            if (!SchematicBuilder.get().isAvailable()) {
                return;
            }
            PlacementView view = manager.activeView();
            List<String> commands = new ArrayList<>();
            commands.add("clear @s");
            for (Materials.Entry entry : Materials.compute(view, null, null)) {
                commands.add("give @s " + BuiltInRegistries.ITEM.getKey(entry.item()) + " " + (entry.total() + 8));
            }
            // Baritone pillars up with throwaway blocks (dirt is in its default list).
            commands.add("give @s minecraft:dirt 64");
            cmd(commands.toArray(new String[0]));
        }, null, 20, false);
        add("baritone build started", () -> {
            if (SchematicBuilder.get().isAvailable()) {
                SchematicBuilder.get().start(manager.activeView(), false);
            }
        }, () -> SchematicBuilder.get().isRunning(), 20, true);
        add("baritone building screenshot", () -> {
        }, null, 200, false);
        add("baritone mid screenshot", () -> shot(mc, "baritone-building"), null, 5, false);
        // CR-SCHEM-1: pause is the builder's own PathingService pause; Baritone holds still until resumed.
        add("baritone pause", () -> SchematicBuilder.get().pause(), () -> SchematicBuilder.get().state() == SchematicBuilder.State.PAUSED
                && PathingService.get().isPaused() && PathingService.get().isBuilding(), 5, true);
        add("baritone pause settles", () -> {
        }, null, 20, false);
        add("baritone holds while paused", () -> {
            pausedCorrect = manager.progress().correct();
            pauseTicks = 0;
        }, () -> {
            if (++pauseTicks < 100) {
                return false;
            }
            LOGGER.info("[SCHEMTEST] paused at {} correct, now {}; builder {}", pausedCorrect, manager.progress().correct(), SchematicBuilder.get().state());
            return manager.progress().correct() == pausedCorrect && SchematicBuilder.get().state() == SchematicBuilder.State.PAUSED
                    && PathingService.get().isBuilding();
        }, 100, true);
        add("baritone resume", () -> SchematicBuilder.get().resume(), () -> SchematicBuilder.get().state() == SchematicBuilder.State.BUILDING
                && !PathingService.get().isPaused() && (manager.progress().correct() > pausedCorrect || manager.progress().done()), 600, true);
        add("baritone stop", () -> SchematicBuilder.get().stop(), () -> SchematicBuilder.get().state() == SchematicBuilder.State.STOPPED
                && !PathingService.get().isBuilding(), 20, true);
        add("baritone restart", () -> SchematicBuilder.get().start(manager.activeView(), false),
                () -> SchematicBuilder.get().isRunning() && PathingService.get().isBuilding(), 20, true);
        add("baritone builds the hut", () -> {
        }, () -> {
            if (++watchTicks % 400 == 0 && mc.player != null) {
                LOGGER.info("[SCHEMTEST] baritone t={} at {} progress {} builder {}", watchTicks, mc.player.blockPosition().toShortString(),
                        manager.progress(), SchematicBuilder.get().state());
            }
            return manager.progress().done() && verify(manager.activeView());
        }, 4800, true);
        add("baritone done screenshot", () -> {
            SchematicBuilder.get().stop();
            BlockPos min = manager.activeView().min();
            BlockPos max = manager.activeView().max();
            cmd(String.format("tp @s %.1f %d %d 180 25", (min.getX() + max.getX() + 1) / 2.0, spawn.getY(), max.getZ() + 7));
        }, null, 40, false);
        add("baritone done shot", () -> {
            dumpMismatches(manager.activeView());
            shot(mc, "baritone-done");
        }, null, 5, false);
        add("placements saved", manager::changed, () -> Files.isRegularFile(FabricLoader.getInstance().getGameDir()
                .resolve("sigma5").resolve("schematics").resolve("placements.json")), 60, true);
        add("end", () -> {
        }, null, 40, false);
    }

    private static boolean parseOk;

    private static int watchTicks;
    private static long pausedCorrect;
    private static int pauseTicks;

    private static void dumpMismatches(@Nullable PlacementView view) {
        Minecraft mc = Minecraft.getInstance();
        if (view == null || mc.level == null) {
            return;
        }
        for (BlockPos pos : BlockPos.betweenClosed(view.min(), view.max())) {
            BlockState desired = view.desiredAt(pos);
            if (desired != null && !desired.isAir() && !BlockMatch.matches(mc.level.getBlockState(pos), desired)) {
                LOGGER.info("[SCHEMTEST] mismatch {} has {} want {}", pos.toShortString(), mc.level.getBlockState(pos), desired);
            }
        }
    }

    /** Every cell of the view matches the world. Logs the first mismatches. */
    private static boolean verify(@Nullable PlacementView view) {
        Minecraft mc = Minecraft.getInstance();
        if (view == null || mc.level == null) {
            return false;
        }
        int bad = 0;
        for (BlockPos pos : BlockPos.betweenClosed(view.min(), view.max())) {
            BlockState desired = view.desiredAt(pos);
            if (desired == null || desired.isAir()) {
                continue;
            }
            BlockState world = mc.level.getBlockState(pos);
            if (!BlockMatch.matches(world, desired)) {
                if (bad++ < 5 && stepTicks % 100 == 0) {
                    LOGGER.info("[SCHEMTEST] {} has {} want {}", pos.toShortString(), world, desired);
                }
            }
        }
        return bad == 0;
    }

    /**
     * A 5 x 4 x 5 hut as Sponge v3 (WorldEdit 7.3 layout): stone brick floor, oak plank walls with a doorway, glass
     * windows, oak log corner posts and a plank roof. Four kinds of item, so Baritone finds all in the hotbar. (Baritone
     * 1.20.0 stalled, in runs 3 and 4, on a stair roof ring and on a log stacked on a log from outside. That is Baritone's
     * placement planner, not the schematic it is given, so the hut sticks to what Baritone places.)
     */
    private static void writeHut(Path file) {
        int w = 5;
        int h = 4;
        int l = 5;
        BlockState[] cells = new BlockState[w * h * l];
        for (int y = 0; y < h; y++) {
            for (int z = 0; z < l; z++) {
                for (int x = 0; x < w; x++) {
                    boolean edgeX = x == 0 || x == w - 1;
                    boolean edgeZ = z == 0 || z == l - 1;
                    BlockState state = Blocks.AIR.defaultBlockState();
                    if (y == 0) {
                        state = Blocks.STONE_BRICKS.defaultBlockState();
                    } else if (y == 1 && edgeX && edgeZ) {
                        state = Blocks.OAK_LOG.defaultBlockState();
                    } else if (y < 3 && (edgeX || edgeZ)) {
                        boolean door = z == 0 && x == 2;
                        boolean window = y == 2 && (x == 2 || z == 2);
                        state = door ? Blocks.AIR.defaultBlockState() : window ? Blocks.GLASS.defaultBlockState() : Blocks.OAK_PLANKS.defaultBlockState();
                    } else if (y == 3) {
                        state = Blocks.OAK_PLANKS.defaultBlockState();
                    }
                    cells[x + z * w + y * w * l] = state;
                }
            }
        }
        CompoundTag palette = new CompoundTag();
        Map<BlockState, Integer> ids = new LinkedHashMap<>();
        java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
        for (BlockState state : cells) {
            int id = ids.computeIfAbsent(state, s -> {
                int next = ids.size();
                palette.putInt(BlockStateParser.serialize(s), next);
                return next;
            });
            while ((id & ~0x7F) != 0) {
                data.write(id & 0x7F | 0x80);
                id >>>= 7;
            }
            data.write(id);
        }
        CompoundTag blocks = new CompoundTag();
        blocks.put("Palette", palette);
        blocks.putByteArray("Data", data.toByteArray());
        CompoundTag schematic = new CompoundTag();
        schematic.putInt("Version", 3);
        schematic.putInt("DataVersion", net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version());
        schematic.putShort("Width", (short) w);
        schematic.putShort("Height", (short) h);
        schematic.putShort("Length", (short) l);
        schematic.put("Blocks", blocks);
        CompoundTag metadata = new CompoundTag();
        metadata.putString("Name", "Test hut");
        metadata.putString("Author", "SCHEMTEST");
        schematic.put("Metadata", metadata);
        CompoundTag root = new CompoundTag();
        root.put("Schematic", schematic);
        try {
            Files.createDirectories(file.getParent());
            NbtIo.writeCompressed(root, file);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- helpers ----

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
        steps.add(new Step(name, action, until, ticks, report));
    }

    private static void cmd(String... commands) {
        LocalPlayer player = Minecraft.getInstance().player;
        for (String command : commands) {
            player.connection.sendCommand(command);
        }
    }

    /** Runs on the integrated server thread and waits for it (the world edits must land before the next step). */
    private static void onServer(java.util.function.Consumer<ServerLevel> action) {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        CompletableFuture<Void> done = new CompletableFuture<>();
        server.execute(() -> {
            try {
                action.accept(server.overworld());
                done.complete(null);
            } catch (Throwable t) {
                done.completeExceptionally(t);
            }
        });
        done.join();
    }

    /** As HudCapture: modules still {@code @InDevelopment} cannot be enabled through the API. */
    private static void forceEnable(Module module) {
        module.setEnabled(true);
        if (!module.isEnabled()) {
            LOGGER.info("[SCHEMTEST] {} is @InDevelopment; forcing it on", module.getName());
            module.enabled = true;
            team.sdhq.eventBus.EventBus.register(module);
            module.onEnable();
        }
    }

    private static void record(Minecraft mc, boolean pass, String what) {
        String line = (pass ? "PASS " : "FAIL ") + what;
        results.add(line);
        LOGGER.info("[SCHEMTEST] {}", line);
    }

    private static void shot(Minecraft mc, String what) {
        Path file = OUT.resolve(LocalTime.now().format(HHMM) + "-" + what + ".png");
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), image -> save(image, file));
    }

    private static void save(NativeImage image, Path file) {
        try (image) {
            Files.createDirectories(file.getParent());
            image.writeToFile(file);
            LOGGER.info("[SCHEMTEST] saved {}", file);
        } catch (IOException e) {
            LOGGER.error("[SCHEMTEST] could not save {}", file, e);
        }
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        LOGGER.info("[SCHEMTEST] {}/{} passed", passed, results.size());
        for (String line : results) {
            LOGGER.info("[SCHEMTEST] result: {}", line);
        }
        try {
            Files.createDirectories(OUT);
            List<String> lines = new ArrayList<>(results);
            lines.add(passed + "/" + results.size() + " passed");
            Files.write(OUT.resolve("schem-test-results.txt"), lines);
        } catch (IOException e) {
            LOGGER.error("[SCHEMTEST] could not write results", e);
        }
        mc.stop();
    }
}
