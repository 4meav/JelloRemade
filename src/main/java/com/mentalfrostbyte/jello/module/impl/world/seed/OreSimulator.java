package com.mentalfrostbyte.jello.module.impl.world.seed;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.feature.AbstractOreFeature;
import net.minecraft.world.level.levelgen.feature.BlockReplacement;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.ScatteredOreFeature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Predicts ore veins from the seed with 26.3's own decoration logic: the chunk's decoration seed, each ore placed
 * feature's {@code (index, step)} feature seed, its placement modifiers (count, rarity, in-square, height range, biome
 * filter: vanilla's objects, run in {@code FeaturePlacer}'s order) and the vein shape of {@link OreFeature} and
 * {@link ScatteredOreFeature}, consuming the random exactly as they do.
 * <p>Ore placement tests the block it replaces and, with an air-exposure discard chance, its neighbours, and those tests
 * consume randomness. They are answered from the client's world plus the earlier features' predicted veins, with ore
 * blocks that this or a later feature could have placed read as the stone they replaced. Predictions drift only where
 * the terrain changed since generation (mined) or where a neighbouring chunk's veins were written first, which depends
 * on the server's chunk generation order.
 */
public final class OreSimulator {
    /** The ores OreSim can show, each with its blocks and box colour. */
    public enum Ore {
        DIAMOND("Diamond", 0x33EBFF, Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE),
        ANCIENT_DEBRIS("Ancient Debris", 0xA0522D, Blocks.ANCIENT_DEBRIS),
        GOLD("Gold", 0xFFD700, Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.NETHER_GOLD_ORE),
        IRON("Iron", 0xD8AF93, Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE),
        COAL("Coal", 0x2B2B2B, Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE),
        REDSTONE("Redstone", 0xFF2020, Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE),
        LAPIS("Lapis", 0x2050FF, Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE),
        EMERALD("Emerald", 0x20E060, Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE),
        COPPER("Copper", 0xE07040, Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE),
        QUARTZ("Quartz", 0xF0EAE0, Blocks.NETHER_QUARTZ_ORE);

        public final String displayName;
        public final int color;
        public final Set<Block> blocks;

        Ore(String displayName, int color, Block... blocks) {
            this.displayName = displayName;
            this.color = color;
            this.blocks = Set.of(blocks);
        }

        public static @Nullable Ore of(Block block) {
            for (Ore ore : values()) {
                if (ore.blocks.contains(block)) {
                    return ore;
                }
            }
            return null;
        }
    }

    /** A predicted ore block, and the placed feature that places it. */
    public record Hit(BlockPos pos, Ore ore, String feature) {
    }

    /** An ore placed feature of the dimension: its feature seed {@code (index, step)} and order of decoration. */
    private record Entry(PlacedFeature placed, AbstractOreFeature feature, int step, int index, Ore ore, String name) {
        long order() {
            return ((long) this.step << 32) | this.index;
        }
    }

    private record Plan(List<Entry> entries, Map<Block, Long> lastPlacedBy) {
    }

    private static SeedWorld.@Nullable Dimension planned;
    private static @Nullable Plan plan;

    private OreSimulator() {
    }

    private static synchronized Plan plan(SeedWorld.Dimension dimension) {
        if (planned != dimension || plan == null) {
            plan = buildPlan(dimension);
            planned = dimension;
        }
        return plan;
    }

    private static Plan buildPlan(SeedWorld.Dimension dimension) {
        List<Entry> entries = new ArrayList<>();
        Map<Block, Long> lastPlacedBy = new java.util.HashMap<>();
        List<FeatureSorter.StepFeatureData> steps = dimension.features();
        for (int step = 0; step < steps.size(); step++) {
            FeatureSorter.StepFeatureData data = steps.get(step);
            for (PlacedFeature placed : data.features()) {
                Feature feature = placed.feature().value();
                if (!(feature instanceof OreFeature) && !(feature instanceof ScatteredOreFeature)) {
                    continue;
                }
                AbstractOreFeature ore = (AbstractOreFeature) feature;
                Ore type = null;
                for (BlockReplacement replacement : ore.targetStates()) {
                    type = type != null ? type : Ore.of(replacement.state().getBlock());
                }
                if (type == null) {
                    continue;
                }
                String name = String.valueOf(dimension.registries().lookupOrThrow(Registries.PLACED_FEATURE).getKey(placed));
                Entry entry = new Entry(placed, ore, step, data.indexMapping().applyAsInt(placed), type, name);
                entries.add(entry);
                for (BlockReplacement replacement : ore.targetStates()) {
                    lastPlacedBy.merge(replacement.state().getBlock(), entry.order(), Math::max);
                }
            }
        }
        entries.sort((a, b) -> Long.compare(a.order(), b.order()));
        return new Plan(List.copyOf(entries), Map.copyOf(lastPlacedBy));
    }

    /**
     * Predicts the {@code wanted} ores that chunk {@code (chunkX, chunkZ)}'s decoration places. Reads {@code level}
     * (the client's world) for the placement tests; the chunk and its eight neighbours must be loaded.
     */
    public static void simulateChunk(SeedWorld.Dimension dimension, Level level, int chunkX, int chunkZ, Set<Ore> wanted, Consumer<Hit> output) {
        Plan plan = plan(dimension);
        WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(0L));
        BlockPos origin = new BlockPos(SectionPos.sectionToBlockCoord(chunkX), SectionPos.sectionToBlockCoord(dimension.minSectionY()),
                SectionPos.sectionToBlockCoord(chunkZ));
        long decorationSeed = random.setDecorationSeed(dimension.seed(), origin.getX(), origin.getZ());
        View view = new View(dimension, level, plan, chunkX, chunkZ);
        for (Entry entry : plan.entries()) {
            if (!wanted.contains(entry.ore())) {
                continue;
            }
            random.setFeatureSeed(decorationSeed, entry.index(), entry.step());
            view.current = entry.order();
            PlacementContext context = new PlacementContext(view.proxy, dimension.generator(), Optional.of(entry.placed()));
            place(entry, context, random, origin, view, output);
        }
    }

    /** {@code FeaturePlacer.place}: modifiers depth-first, the feature at every position the last one yields. */
    private static void place(Entry entry, PlacementContext context, RandomSource random, BlockPos origin, View view, Consumer<Hit> output) {
        List<PlacementModifier> placement = entry.placed().placement();
        if (placement.isEmpty()) {
            placeFeature(entry, random, origin, view, output);
            return;
        }
        List<BlockPos> positions = new ArrayList<>();
        IntArrayList modifierIndices = new IntArrayList();
        List<BlockPos> modified = new ArrayList<>();
        positions.add(origin);
        modifierIndices.add(0);
        while (!positions.isEmpty()) {
            BlockPos pos = positions.removeLast();
            int modifierIndex = modifierIndices.removeInt(modifierIndices.size() - 1);
            modified.clear();
            placement.get(modifierIndex).modify(context, random, pos, modified::add);
            int next = modifierIndex + 1;
            if (next < placement.size()) {
                for (int i = modified.size() - 1; i >= 0; i--) {
                    positions.add(modified.get(i));
                    modifierIndices.add(next);
                }
            } else {
                for (BlockPos at : modified) {
                    placeFeature(entry, random, at, view, output);
                }
            }
        }
    }

    private static void placeFeature(Entry entry, RandomSource random, BlockPos origin, View view, Consumer<Hit> output) {
        if (entry.feature() instanceof ScatteredOreFeature) {
            placeScattered(entry, random, origin, view, output);
        } else {
            placeVein(entry, random, origin, view, output);
        }
    }

    /** {@link OreFeature#place}. */
    private static void placeVein(Entry entry, RandomSource random, BlockPos origin, View view, Consumer<Hit> output) {
        int size = entry.feature().size();
        float dir = random.nextFloat() * (float) Math.PI;
        float spreadXY = size / 8.0F;
        int maxRadius = Mth.ceil((size / 16.0F * 2.0F + 1.0F) / 2.0F);
        double x0 = origin.getX() + Math.sin(dir) * spreadXY;
        double x1 = origin.getX() - Math.sin(dir) * spreadXY;
        double z0 = origin.getZ() + Math.cos(dir) * spreadXY;
        double z1 = origin.getZ() - Math.cos(dir) * spreadXY;
        double y0 = origin.getY() + random.nextInt(3) - 2;
        double y1 = origin.getY() + random.nextInt(3) - 2;
        int xStart = origin.getX() - Mth.ceil(spreadXY) - maxRadius;
        int yStart = origin.getY() - 2 - maxRadius;
        int zStart = origin.getZ() - Mth.ceil(spreadXY) - maxRadius;
        int sizeXZ = 2 * (Mth.ceil(spreadXY) + maxRadius);
        int sizeY = 2 * (2 + maxRadius);

        for (int xprobe = xStart; xprobe <= xStart + sizeXZ; xprobe++) {
            for (int zprobe = zStart; zprobe <= zStart + sizeXZ; zprobe++) {
                if (yStart <= view.oceanFloor(xprobe, zprobe)) {
                    doPlaceVein(entry, random, view, output, x0, x1, z0, z1, y0, y1, xStart, yStart, zStart, sizeXZ, sizeY);
                    return;
                }
            }
        }
    }

    /** {@code OreFeature.doPlace}. */
    private static void doPlaceVein(Entry entry, RandomSource random, View view, Consumer<Hit> output, double x0, double x1, double z0, double z1,
                                    double y0, double y1, int xStart, int yStart, int zStart, int sizeXZ, int sizeY) {
        int size = entry.feature().size();
        BitSet tested = new BitSet(sizeXZ * sizeY * sizeXZ);
        BlockPos.MutableBlockPos orePos = new BlockPos.MutableBlockPos();
        double[] data = new double[size * 4];

        for (int i = 0; i < size; i++) {
            float step = (float) i / size;
            double xx = Mth.lerp(step, x0, x1);
            double yy = Mth.lerp(step, y0, y1);
            double zz = Mth.lerp(step, z0, z1);
            double ss = random.nextDouble() * size / 16.0;
            double r = ((Mth.sin((float) Math.PI * step) + 1.0F) * ss + 1.0) / 2.0;
            data[i * 4] = xx;
            data[i * 4 + 1] = yy;
            data[i * 4 + 2] = zz;
            data[i * 4 + 3] = r;
        }

        for (int i1 = 0; i1 < size - 1; i1++) {
            if (!(data[i1 * 4 + 3] <= 0.0)) {
                for (int i2 = i1 + 1; i2 < size; i2++) {
                    if (!(data[i2 * 4 + 3] <= 0.0)) {
                        double dx = data[i1 * 4] - data[i2 * 4];
                        double dy = data[i1 * 4 + 1] - data[i2 * 4 + 1];
                        double dz = data[i1 * 4 + 2] - data[i2 * 4 + 2];
                        double dr = data[i1 * 4 + 3] - data[i2 * 4 + 3];
                        if (dr * dr > dx * dx + dy * dy + dz * dz) {
                            if (dr > 0.0) {
                                data[i2 * 4 + 3] = -1.0;
                            } else {
                                data[i1 * 4 + 3] = -1.0;
                            }
                        }
                    }
                }
            }
        }

        for (int i = 0; i < size; i++) {
            double r = data[i * 4 + 3];
            if (r < 0.0) {
                continue;
            }
            double xx = data[i * 4];
            double yy = data[i * 4 + 1];
            double zz = data[i * 4 + 2];
            int xMin = Math.max(Mth.floor(xx - r), xStart);
            int yMin = Math.max(Mth.floor(yy - r), yStart);
            int zMin = Math.max(Mth.floor(zz - r), zStart);
            int xMax = Math.max(Mth.floor(xx + r), xMin);
            int yMax = Math.max(Mth.floor(yy + r), yMin);
            int zMax = Math.max(Mth.floor(zz + r), zMin);
            for (int x = xMin; x <= xMax; x++) {
                double xd = (x + 0.5 - xx) / r;
                if (!(xd * xd < 1.0)) {
                    continue;
                }
                for (int y = yMin; y <= yMax; y++) {
                    double yd = (y + 0.5 - yy) / r;
                    if (!(xd * xd + yd * yd < 1.0)) {
                        continue;
                    }
                    for (int z = zMin; z <= zMax; z++) {
                        double zd = (z + 0.5 - zz) / r;
                        if (!(xd * xd + yd * yd + zd * zd < 1.0) || view.dimension.height().isOutsideBuildHeight(y)) {
                            continue;
                        }
                        int bitSetIndex = x - xStart + (y - yStart) * sizeXZ + (z - zStart) * sizeXZ * sizeY;
                        if (tested.get(bitSetIndex)) {
                            continue;
                        }
                        tested.set(bitSetIndex);
                        orePos.set(x, y, z);
                        if (!view.canWrite(orePos)) {
                            continue;
                        }
                        BlockState state = view.get(orePos);
                        for (BlockReplacement target : entry.feature().targetStates()) {
                            if (canPlaceOre(entry, state, view, random, target, orePos)) {
                                view.set(orePos, target.state());
                                output.accept(new Hit(orePos.immutable(), entry.ore(), entry.name()));
                                break;
                            }
                        }
                    }
                }
            }
        }
    }

    /** {@link ScatteredOreFeature#place}. */
    private static void placeScattered(Entry entry, RandomSource random, BlockPos origin, View view, Consumer<Hit> output) {
        int tries = random.nextInt(entry.feature().size() + 1);
        BlockPos.MutableBlockPos targetPos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < tries; i++) {
            int maxDist = Math.min(i, 7);
            int xd = Math.round((random.nextFloat() - random.nextFloat()) * maxDist);
            int yd = Math.round((random.nextFloat() - random.nextFloat()) * maxDist);
            int zd = Math.round((random.nextFloat() - random.nextFloat()) * maxDist);
            targetPos.setWithOffset(origin, xd, yd, zd);
            BlockState state = view.get(targetPos);
            for (BlockReplacement target : entry.feature().targetStates()) {
                if (canPlaceOre(entry, state, view, random, target, targetPos)) {
                    if (view.canWrite(targetPos) && !view.dimension.height().isOutsideBuildHeight(targetPos)) {
                        view.set(targetPos, target.state());
                        output.accept(new Hit(targetPos.immutable(), entry.ore(), entry.name()));
                    }
                    break;
                }
            }
        }
    }

    /** {@link AbstractOreFeature#canPlaceOre}, including its random draws. */
    private static boolean canPlaceOre(Entry entry, BlockState state, View view, RandomSource random, BlockReplacement target, BlockPos pos) {
        if (!target.target().test(state, pos, random)) {
            return false;
        }
        float discard = entry.feature().discardChanceOnAirExposure();
        boolean skipAirCheck = discard <= 0.0F || (discard < 1.0F && random.nextFloat() >= discard);
        return skipAirCheck || !view.isAdjacentToAir(pos);
    }

    /**
     * The world as decoration saw it: the client's blocks, ores placed by features later in decoration order read as
     * the stone they replaced, and this simulation's own placements on top. Also stands in for the
     * {@link WorldGenLevel} that placement modifiers receive (height range, biome filter).
     */
    private static final class View {
        private final SeedWorld.Dimension dimension;
        private final Level level;
        private final Plan plan;
        private final int chunkX;
        private final int chunkZ;
        private final Long2ObjectOpenHashMap<BlockState> placed = new Long2ObjectOpenHashMap<>();
        private final Long2IntOpenHashMap oceanFloor = new Long2IntOpenHashMap();
        private final BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
        private final WorldGenLevel proxy;
        long current;

        View(SeedWorld.Dimension dimension, Level level, Plan plan, int chunkX, int chunkZ) {
            this.dimension = dimension;
            this.level = level;
            this.plan = plan;
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.oceanFloor.defaultReturnValue(Integer.MIN_VALUE);
            this.proxy = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[]{WorldGenLevel.class},
                    (self, method, args) -> this.invoke(self, method, args));
        }

        private Object invoke(Object self, Method method, Object[] args) {
            int count = args == null ? 0 : args.length;
            return switch (method.getName()) {
                case "getMinY" -> this.dimension.height().getMinY();
                case "getHeight" -> count == 0 ? this.dimension.height().getHeight() : this.oceanFloor((Integer) args[1], (Integer) args[2]);
                case "getBiome" -> this.biome((BlockPos) args[0]);
                case "getBlockState" -> this.get((BlockPos) args[0]);
                case "getSeed" -> this.dimension.seed();
                case "hashCode" -> System.identityHashCode(self);
                case "equals" -> self == args[0];
                case "toString" -> "OreSim view";
                default -> throw new UnsupportedOperationException("OreSim view: " + method.getName());
            };
        }

        private Holder<Biome> biome(BlockPos pos) {
            Holder<Biome> client = this.level.getBiome(pos);
            return this.dimension.biome(client).<Holder<Biome>>map(holder -> holder).orElse(client);
        }

        boolean canWrite(BlockPos pos) {
            return Math.abs(SectionPos.blockToSectionCoord(pos.getX()) - this.chunkX) <= 1
                    && Math.abs(SectionPos.blockToSectionCoord(pos.getZ()) - this.chunkZ) <= 1;
        }

        BlockState get(BlockPos pos) {
            BlockState own = this.placed.get(pos.asLong());
            if (own != null) {
                return own;
            }
            BlockState state = this.level.getBlockState(pos);
            // an ore that this or a later feature places may be one this feature's veins must see as stone
            Long lastPlaced = this.plan.lastPlacedBy().get(state.getBlock());
            if (lastPlaced != null && lastPlaced >= this.current) {
                return replacedBy(state.getBlock());
            }
            return state;
        }

        void set(BlockPos pos, BlockState state) {
            this.placed.put(pos.asLong(), state);
        }

        boolean isAdjacentToAir(BlockPos pos) {
            for (Direction direction : Direction.values()) {
                this.scratch.setWithOffset(pos, direction);
                if (this.get(this.scratch).isAir()) {
                    return true;
                }
            }
            return false;
        }

        /**
         * {@code WorldGenRegion.getHeight(OCEAN_FLOOR_WG, x, z)} (the top block's Y + 1). The client has no worldgen
         * heightmaps, so this walks down from the world surface past blocks that did not exist yet when ores generated
         * (trees) or that do not block motion.
         */
        int oceanFloor(int x, int z) {
            long key = BlockPos.asLong(x, 0, z);
            int cached = this.oceanFloor.get(key);
            if (cached != Integer.MIN_VALUE) {
                return cached;
            }
            int minY = this.dimension.height().getMinY();
            int y = this.level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, y, z);
            while (y > minY) {
                BlockState state = this.level.getBlockState(pos.setY(y));
                if (state.is(BlockTags.BLOCKS_MOTION_IN_HEIGHTMAP) && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS)) {
                    break;
                }
                y--;
            }
            this.oceanFloor.put(key, y + 1);
            return y + 1;
        }

        private static BlockState replacedBy(Block ore) {
            if (ore == Blocks.ANCIENT_DEBRIS || ore == Blocks.NETHER_GOLD_ORE || ore == Blocks.NETHER_QUARTZ_ORE) {
                return Blocks.NETHERRACK.defaultBlockState();
            }
            return BuiltInRegistries.BLOCK.getKey(ore).getPath().startsWith("deepslate_")
                    ? Blocks.DEEPSLATE.defaultBlockState()
                    : Blocks.STONE.defaultBlockState();
        }
    }

    /** All ores. */
    public static Set<Ore> allOres() {
        return EnumSet.allOf(Ore.class);
    }
}
