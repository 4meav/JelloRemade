package com.mentalfrostbyte.jello.module.impl.item.dev;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.impl.Locate;
import com.mentalfrostbyte.jello.command.impl.Seed;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.impl.world.seed.OreSim;
import com.mentalfrostbyte.jello.module.impl.world.seed.OreSimulator.Hit;
import com.mentalfrostbyte.jello.module.impl.world.seed.OreSimulator.Ore;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedStore;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedWorld;
import com.mentalfrostbyte.jello.module.impl.world.seed.SlimeChunks;
import com.mentalfrostbyte.jello.module.impl.world.seed.StructureLocator;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.mixin.player.dev.ChatScreenClickInvoker;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.FileUtil;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.Structure;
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
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/**
 * Development-only in-game check of the seed tools (temporary, lane M3). With {@code SIGMA_M3_TEST=seed} it creates a
 * default-preset world with a fixed seed and checks each tool against the integrated server's real world:
 * OreSim's predicted blocks against the blocks there (precision and recall per ore, overworld and nether), SlimeChunks
 * against vanilla's slime chunk rule on the server's seed, and {@code .locate} against vanilla's own
 * {@code findNearestMapStructure} on the server, plus its waypoint button through a real chat click.
 * Screenshots and {@code m3-test-results.txt} go to {@code SIGMA_M3_TEST_OUT} as for {@link M3DevCheck}.
 */
public final class M3SeedCheck {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final boolean ACTIVE = "seed".equalsIgnoreCase(System.getenv("SIGMA_M3_TEST"));
    private static final @Nullable String OUT_DIR = System.getenv("SIGMA_M3_TEST_OUT");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");
    private static final long SEED = 20261211L;
    private static final double MIN_PRECISION = 0.9;

    private enum Phase { START, LOADING, SETTLE, RUN, DONE }

    private record Step(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
    }

    private static Phase phase = Phase.START;
    private static int phaseTicks;
    private static final Deque<Step> steps = new ArrayDeque<>();
    private static @Nullable Step current;
    private static int stepTicks;
    private static final List<String> results = new ArrayList<>();
    private static boolean verdict;
    private static @Nullable CompletableFuture<List<StructureLocator.Found>> ours;
    private static @Nullable CompletableFuture<BlockPos> vanilla;
    private static @Nullable List<StructureLocator.Found> oursDone;
    private static int waypointsBefore;

    private M3SeedCheck() {
    }

    public static void tick(Minecraft mc) {
        if (phase == Phase.DONE || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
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

    private static void start(Minecraft mc) {
        if (mc.gui.overlay() != null || mc.gui.screen() == null) {
            return;
        }
        mc.options.pauseOnLostFocus = false;
        if (Client.getInstance().clientMode == ClientMode.INDETERMINATE) {
            Client.getInstance().setupClient(ClientMode.JELLO);
        }
        LevelSettings settings = new LevelSettings("M3 seed test", GameType.CREATIVE,
                new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
        String folder;
        try {
            folder = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "M3 seed test", "");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        LOGGER.info("[M3TEST] creating world {} with seed {}", folder, SEED);
        mc.createWorldOpenFlows().createFreshLevel(folder, settings, new WorldOptions(SEED, true, false),
                WorldPresets::createNormalWorldDimensions, new TitleScreen());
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
                LOGGER.error("[M3TEST] action threw", throwable);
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
            LOGGER.error("[M3TEST] until threw", throwable);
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

    private static void plan() {
        Minecraft mc = Minecraft.getInstance();
        CommandManager commands = Client.getInstance().commandManager;
        if (commands.getCommandByName("seed") == null) {
            commands.register(new Seed());
        }
        if (commands.getCommandByName("locate") == null) {
            commands.register(new Locate());
        }

        add("setup", () -> cmd("time set day", "weather clear", "tp @s 8 200 8"), null, 40, false);
        add("Seed singleplayer", () -> chat(".seed"), () -> SeedStore.current().orElse(0L) == SEED
                && SeedStore.current().getAsLong() == server().getWorldGenSettings().options().seed(), 20, true);
        add("Seed worldgen loaded", SeedWorld::preload,
                () -> SeedWorld.dimension(SEED, Level.OVERWORLD).isPresent() && SeedWorld.dimension(SEED, Level.NETHER).isPresent(), 2400, true);

        // OreSim, overworld: every ore on, 7x7 chunks; precision over all predictions, recall over the inner 5x5
        add("OreSim overworld setup", () -> {
            for (Ore ore : Ore.values()) {
                setting(OreSim.class, ore.displayName, true);
            }
            setting(OreSim.class, "Range", 3.0F);
            enable(OreSim.class);
            mc.player.setXRot(70.0F);
        }, () -> complete(3), 2400, false);
        add("OreSim overworld matches the world", () -> verdict = verify(mc, 3, 2, Set.of(Ore.values())), () -> verdict, 5, true);
        // a clean view for the screenshot: diamonds only, from inside the stone (spectator sees through it)
        add("OreSim diamonds view setup", () -> {
            only(Ore.DIAMOND);
            cmd("gamemode spectator", "tp @s 8 4 8 30 35");
        }, () -> mc.player.getY() < 10 && complete(3), 2400, false);
        add("OreSim diamonds only", () -> { }, () -> stepTicks > 30, 40, true);

        // OreSim, nether: ancient debris, nether gold, quartz
        add("OreSim nether setup", () -> {
            only(Ore.values());
            cmd("execute in minecraft:the_nether run tp @s 8 70 8");
        },
                () -> mc.level.dimension() == Level.NETHER && mc.gui.screen() == null && complete(3), 2400, false);
        add("OreSim nether matches the world", () -> verdict = verify(mc, 3, 2, Set.of(Ore.ANCIENT_DEBRIS, Ore.GOLD, Ore.QUARTZ)), () -> verdict, 5, true);
        add("OreSim debris view setup", () -> {
            only(Ore.ANCIENT_DEBRIS);
            cmd("tp @s 8 14 8 30 25");
        }, () -> mc.player.getY() < 20 && complete(3), 2400, false);
        add("OreSim ancient debris only", () -> { }, () -> stepTicks > 30, 40, true);
        add("OreSim off", () -> {
            disable(OreSim.class);
            cmd("gamemode creative");
        }, null, 5, false);

        // SlimeChunks: the module's rule against vanilla's on the server's seed, around the player
        add("SlimeChunks setup", () -> {
            cmd("execute in minecraft:overworld run tp @s 8 200 8");
            enable(SlimeChunks.class);
            setting(SlimeChunks.class, "Range", 6.0F);
        }, () -> mc.level.dimension() == Level.OVERWORLD, 400, false);
        add("SlimeChunks matches vanilla", () -> mc.player.setXRot(55.0F), () -> {
            long serverSeed = server().overworld().getSeed();
            int slime = 0;
            for (int x = -6; x <= 6; x++) {
                for (int z = -6; z <= 6; z++) {
                    boolean vanillaRule = net.minecraft.world.level.levelgen.WorldgenRandom.seedSlimeChunk(x, z, serverSeed, 987234911L).nextInt(10) == 0;
                    if (vanillaRule != SlimeChunks.isSlimeChunk(SeedStore.current().getAsLong(), x, z)) {
                        return false;
                    }
                    slime += vanillaRule ? 1 : 0;
                }
            }
            if (stepTicks == 21) {
                info("SlimeChunks: " + slime + " of 169 chunks around 0,0 are slime chunks, all match vanilla's rule");
            }
            return stepTicks > 20;
        }, 60, true);
        add("SlimeChunks off", () -> {
            disable(SlimeChunks.class);
            mc.player.setXRot(0.0F);
        }, null, 5, false);

        // .locate against vanilla findNearestMapStructure
        locateStep("village", Level.OVERWORLD);
        locateStep("stronghold", Level.OVERWORLD);
        locateStep("monument", Level.OVERWORLD);
        locateStep("outpost", Level.OVERWORLD);
        locateStep("mansion", Level.OVERWORLD);
        locateStep("fortress", Level.NETHER);
        locateStep("bastion", Level.NETHER);
        locateStep("end_city", Level.END);

        // the real command, then its waypoint button through ChatScreen's click handling
        add("Locate command", () -> {
            chat(".locate village 2");
            oursDone = null;
            Locate.locate(SEED, Level.OVERWORLD, "village", mc.player.blockPosition(), 2, found -> oursDone = found);
        }, () -> oursDone != null, 2400, false);
        add("Locate waypoint button", () -> {
            waypointsBefore = WaypointStore.current().all().size();
            StructureLocator.Found found = oursDone.getFirst();
            Component line = StructureLocator.describe(found, Level.OVERWORLD);
            Style button = line.getSiblings().getLast().getStyle();
            ChatScreen screen = new ChatScreen("", false);
            mc.gui.setScreen(screen);
            ((ChatScreenClickInvoker) screen).sigma$click(button, false);
        }, () -> {
            List<Waypoint> all = WaypointStore.current().all();
            StructureLocator.Found found = oursDone.getFirst();
            return all.size() == waypointsBefore + 1 && all.stream().anyMatch(waypoint -> waypoint.pos().getX() == found.pos().getX()
                    && waypoint.pos().getZ() == found.pos().getZ() && !waypoint.yKnown());
        }, 40, true);
        add("close chat", () -> mc.gui.setScreen(null), null, 5, false);
    }

    private static void locateStep(String query, ResourceKey<Level> level) {
        Minecraft mc = Minecraft.getInstance();
        add("Locate " + query, () -> {
            BlockPos from = mc.player.blockPosition();
            oursDone = null;
            Locate.locate(SEED, level, query, from, 3, found -> oursDone = found);
            vanilla = vanillaLocate(level, query, from);
        }, () -> oursDone != null && vanilla != null && vanilla.isDone(), 6000, false);
        add("Locate " + query + " matches vanilla /locate", () -> {
            BlockPos expected = vanilla.isCompletedExceptionally() ? null : vanilla.join();
            verdict = expected != null && oursDone.stream().anyMatch(found -> found.pos().getX() == expected.getX() && found.pos().getZ() == expected.getZ());
            info("Locate " + query + " (" + level.identifier().getPath() + "): vanilla " + (expected == null ? "none" : expected.getX() + " " + expected.getZ())
                    + ", ours " + oursDone.stream().map(found -> found.name() + " " + found.pos().getX() + " " + found.pos().getZ()
                    + " (" + Math.round(found.distance()) + ")").toList());
        }, () -> verdict, 5, true);
    }

    /** Vanilla {@code /locate}'s search on the integrated server, for the structures {@code query} resolves to. */
    private static CompletableFuture<BlockPos> vanillaLocate(ResourceKey<Level> dimension, String query, BlockPos from) {
        SeedWorld.Dimension seedDimension = SeedWorld.dimension(SEED, dimension).orElseThrow();
        List<ResourceKey<Structure>> keys = StructureLocator.resolve(seedDimension, query).stream().map(holder -> holder.unwrapKey().orElseThrow()).toList();
        IntegratedServer server = server();
        return CompletableFuture.supplyAsync(() -> {
            ServerLevel level = server.getLevel(dimension);
            Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
            HolderSet<Structure> set = HolderSet.direct(keys.stream().<Holder<Structure>>map(registry::getOrThrow).toList());
            Pair<BlockPos, Holder<Structure>> nearest = level.getChunkSource().getGenerator().findNearestMapStructure(level, set, from, 100, false);
            return nearest == null ? null : nearest.getFirst();
        }, server);
    }

    /** OreSim has predictions for every chunk within {@code range} of the player. */
    private static boolean complete(int range) {
        OreSim oreSim = Client.getInstance().getModule(OreSim.class);
        ChunkPos center = Minecraft.getInstance().player.chunkPosition();
        if (oreSim.simulatedLevel() != Minecraft.getInstance().level.dimension()) {
            return false;
        }
        Long2ObjectMap<List<Hit>> predictions = oreSim.predictions();
        for (int dx = -range; dx <= range; dx++) {
            for (int dz = -range; dz <= range; dz++) {
                if (!predictions.containsKey(ChunkPos.pack(center.x() + dx, center.z() + dz))) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Precision: predicted blocks that are that ore in the world. Recall: the world's ore blocks of the inner chunks
     * ({@code inner} around the player, whose neighbours were all simulated) that were predicted.
     */
    private static boolean verify(Minecraft mc, int range, int inner, Set<Ore> ores) {
        OreSim oreSim = Client.getInstance().getModule(OreSim.class);
        ChunkPos center = mc.player.chunkPosition();
        Map<Ore, int[]> stats = new EnumMap<>(Ore.class); // predicted, matched, actual, found
        Set<Long> predicted = new HashSet<>();
        for (List<Hit> hits : oreSim.predictions().values()) {
            for (Hit hit : hits) {
                if (!ores.contains(hit.ore()) || !predicted.add(hit.pos().asLong())) {
                    continue;
                }
                int[] stat = stats.computeIfAbsent(hit.ore(), ore -> new int[4]);
                stat[0]++;
                if (hit.ore().blocks.contains(mc.level.getBlockState(hit.pos()).getBlock())) {
                    stat[1]++;
                }
            }
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int cx = center.x() - inner; cx <= center.x() + inner; cx++) {
            for (int cz = center.z() - inner; cz <= center.z() + inner; cz++) {
                for (int x = cx << 4; x < (cx << 4) + 16; x++) {
                    for (int z = cz << 4; z < (cz << 4) + 16; z++) {
                        for (int y = mc.level.getMinY(); y < mc.level.getMaxY(); y++) {
                            BlockState state = mc.level.getBlockState(pos.set(x, y, z));
                            Ore ore = Ore.of(state.getBlock());
                            if (ore == null || !ores.contains(ore)) {
                                continue;
                            }
                            int[] stat = stats.computeIfAbsent(ore, o -> new int[4]);
                            stat[2]++;
                            if (predicted.contains(pos.asLong())) {
                                stat[3]++;
                            }
                        }
                    }
                }
            }
        }
        // per placed feature: precision, and how many origin chunks were exact, mostly right (>= 50%) or mostly wrong
        Map<String, int[]> perFeature = new java.util.TreeMap<>(); // predicted, matched, exact, mostly right, mostly wrong
        for (List<Hit> hits : oreSim.predictions().values()) {
            Map<String, int[]> inChunk = new java.util.HashMap<>();
            for (Hit hit : hits) {
                if (ores.contains(hit.ore())) {
                    int[] stat = inChunk.computeIfAbsent(hit.feature(), name -> new int[2]);
                    stat[0]++;
                    if (hit.ore().blocks.contains(mc.level.getBlockState(hit.pos()).getBlock())) {
                        stat[1]++;
                    }
                }
            }
            inChunk.forEach((name, chunkStat) -> {
                int[] stat = perFeature.computeIfAbsent(name, key -> new int[5]);
                stat[0] += chunkStat[0];
                stat[1] += chunkStat[1];
                stat[chunkStat[1] == chunkStat[0] ? 2 : chunkStat[1] * 2 >= chunkStat[0] ? 3 : 4]++;
            });
        }
        perFeature.forEach((name, stat) -> info("  feature " + name + ": predicted " + stat[0] + ", in the world " + stat[1] + " ("
                + percent(stat[1], stat[0]) + "); chunks exact " + stat[2] + ", mostly right " + stat[3] + ", mostly wrong " + stat[4]));
        int predictedTotal = 0;
        int matchedTotal = 0;
        int actualTotal = 0;
        int foundTotal = 0;
        String dim = mc.level.dimension().identifier().getPath();
        for (Map.Entry<Ore, int[]> entry : stats.entrySet()) {
            int[] stat = entry.getValue();
            predictedTotal += stat[0];
            matchedTotal += stat[1];
            actualTotal += stat[2];
            foundTotal += stat[3];
            info("OreSim " + dim + " " + entry.getKey().displayName + ": predicted " + stat[0] + ", in the world " + stat[1]
                    + " (" + percent(stat[1], stat[0]) + " precision); world blocks in the inner chunks " + stat[2] + ", predicted "
                    + stat[3] + " (" + percent(stat[3], stat[2]) + " recall)");
        }
        double precision = predictedTotal == 0 ? 0 : (double) matchedTotal / predictedTotal;
        info("OreSim " + dim + " total: precision " + percent(matchedTotal, predictedTotal) + " (" + matchedTotal + "/" + predictedTotal
                + "), recall " + percent(foundTotal, actualTotal) + " (" + foundTotal + "/" + actualTotal + ")");
        return precision >= MIN_PRECISION;
    }

    private static String percent(int part, int whole) {
        return whole == 0 ? "n/a" : String.format("%.1f%%", 100.0 * part / whole);
    }

    // -------------------------------------------------------------------------------------------------------------

    private static IntegratedServer server() {
        return Minecraft.getInstance().getSingleplayerServer();
    }

    private static void add(String name, Runnable action, @Nullable BooleanSupplier until, int ticks, boolean report) {
        steps.add(new Step(name, action, until, ticks, report));
    }

    private static void cmd(String... commands) {
        for (String command : commands) {
            Minecraft.getInstance().player.connection.sendCommand(command);
        }
    }

    private static void chat(String message) {
        Client.getInstance().commandManager.handleChatMessage(message);
    }

    private static void enable(Class<? extends Module> type) {
        Client.getInstance().getModule(type).setEnabled(true);
    }

    private static void disable(Class<? extends Module> type) {
        Client.getInstance().getModule(type).setEnabled(false);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    /** OreSim shows exactly {@code ores}. */
    private static void only(Ore... ores) {
        Set<Ore> on = Set.of(ores);
        for (Ore ore : Ore.values()) {
            setting(OreSim.class, ore.displayName, on.contains(ore));
        }
    }

    private static void setting(Class<? extends Module> type, String name, Object value) {
        Setting setting = Client.getInstance().getModule(type).getSettingMap().get(name);
        setting.setCurrentValue(value);
    }

    private static void info(String line) {
        results.add("INFO " + line);
        LOGGER.info("[M3TEST] INFO {}", line);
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
        long passed = results.stream().filter(line -> line.startsWith("PASS")).count();
        long reported = results.stream().filter(line -> !line.startsWith("INFO")).count();
        String summary = "M3 in-game check: " + passed + "/" + reported + " passed";
        LOGGER.info("[M3TEST] {}", summary);
        if (OUT_DIR != null) {
            try {
                List<String> lines = new ArrayList<>(results);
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
