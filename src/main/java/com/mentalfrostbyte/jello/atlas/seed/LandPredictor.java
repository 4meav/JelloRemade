package com.mentalfrostbyte.jello.atlas.seed;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.data.TerrainSampler;
import com.mentalfrostbyte.jello.module.impl.world.seed.SeedWorld;
import com.mentalfrostbyte.mixin.b5mapstore.TerrainInvoker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.IdMap;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * The land a seed makes in one dimension, worked out with the game's own generator: the ground, water and colours the
 * map needs, without trees, buildings or anything else that comes after the ground. It only computes: nothing is read
 * from a world and nothing is written. Any thread but the game's; calls don't share state.
 */
public final class LandPredictor {
    /** No water or ground at a column (below the world). */
    public static final short NONE = Short.MIN_VALUE;
    private static final int MAX_DEPTH = 40;
    private static final int LAVA = 0xE0651E;
    private static final int SNOW = 0xF4F7FA;
    /** A height no cave biome reaches: the land's own biome. */
    private static final int ABOVE = 320;

    private static final StructureManager NO_STRUCTURES = new StructureManager(null, WorldOptions.defaultWithRandomSeed(), null) {
        @Override
        public List<StructureStart> startsForStructure(int x, int z, Predicate<Structure> wanted) {
            return List.of();
        }
    };

    /** Columns {@link #step} blocks apart from ({@link #x0}, {@link #z0}), indexed {@code x + z * nx}. */
    public static final class Grid {
        public final int x0;
        public final int z0;
        public final int nx;
        public final int nz;
        public final int step;
        /** Y of the top solid block, or {@link #NONE}. */
        public final short[] ground;
        /** Y of the water (or lava) surface over it, or {@link #NONE}. */
        public final short[] fluid;
        public final boolean[] lava;

        Grid(int x0, int z0, int nx, int nz, int step) {
            this.x0 = x0;
            this.z0 = z0;
            this.nx = nx;
            this.nz = nz;
            this.step = step;
            this.ground = new short[nx * nz];
            this.fluid = new short[nx * nz];
            this.lava = new boolean[nx * nz];
        }
    }

    private final SeedWorld.Dimension dimension;
    private final NoiseBasedChunkGenerator generator;
    private final NoiseGeneratorSettings settings;
    private final NoiseSettings noise;
    private final PalettedContainerFactory containers;
    private final Aquifer.FluidPicker fluids;
    private final Registry<Biome> biomes;
    private final IdMap<Holder<Biome>> biomeIds;
    private final long biomeSeed;
    private final boolean ceiling;
    private final int sea;
    private final Map<ResourceKey<Biome>, Integer> ground = new ConcurrentHashMap<>();

    private LandPredictor(SeedWorld.Dimension dimension, NoiseBasedChunkGenerator generator) {
        this.dimension = dimension;
        this.generator = generator;
        this.settings = generator.generatorSettings().value();
        this.noise = this.settings.noiseSettings().clampToHeightAccessor(dimension.height());
        this.containers = PalettedContainerFactory.create(dimension.registries());
        this.biomes = dimension.biomes();
        this.biomeIds = this.biomes.asHolderIdMap();
        this.biomeSeed = BiomeManager.obfuscateSeed(dimension.seed());
        this.ceiling = dimension.level().equals(Level.NETHER);
        this.sea = generator.getSeaLevel();
        Aquifer.FluidStatus deep = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
        Aquifer.FluidStatus open = new Aquifer.FluidStatus(this.sea, this.settings.defaultFluid());
        int line = Math.min(-54, this.sea);
        this.fluids = (x, y, z) -> y < line ? deep : open;
    }

    /**
     * The predictor of a dimension in worlds made by {@code version}, or null for one that isn't made from noise (a flat
     * world). The ground is the same for every version from 1.18 on; only the Overworld's biomes changed.
     */
    public static @Nullable LandPredictor of(SeedWorld.Dimension dimension, SeedVersion version) {
        if (!(dimension.generator() instanceof NoiseBasedChunkGenerator now)) {
            return null;
        }
        if (version == SeedVersion.V26_3 || !dimension.level().equals(Level.OVERWORLD)) {
            return new LandPredictor(dimension, now);
        }
        return new LandPredictor(dimension, new NoiseBasedChunkGenerator(
                MultiNoiseBiomeSource.createFromList(OlderBiomes.table(version, dimension.biomes())), now.generatorSettings()));
    }

    public SeedWorld.Dimension dimension() {
        return this.dimension;
    }

    /** The biome of an index in {@link ChunkData#biome} of a predicted chunk: these are not the store's numbers. */
    public String biomeName(int id) {
        Holder<Biome> biome = this.biomeIds.byId(id);
        return biome == null ? "" : biome.unwrapKey().map(key -> key.identifier().toString()).orElse("");
    }

    // ------------------------------------------------------------------------------------------------ biomes

    /** Biomes by position; one for each job, since it keeps what it worked out. */
    public NoiseBiomeResolver resolver() {
        return this.generator.getBiomeSource().createResolver(
                this.dimension.randomState().createClimateSampler(SamplerContext.builder().enableCaches().build()));
    }

    /** The land's biome at a column, whatever caves lie under it. */
    public Holder<Biome> surfaceBiome(NoiseBiomeResolver resolver, int x, int z) {
        return resolver.getNoiseBiome(x >> 2, (this.ceiling ? 64 : ABOVE) >> 2, z >> 2);
    }

    public int biomeId(Holder<Biome> biome) {
        return this.biomeIds.getId(biome);
    }

    // ------------------------------------------------------------------------------------------------ whole chunks

    /** A chunk that works out its biomes only where the generator asks for them. */
    private static final class LandChunk extends ProtoChunk {
        private final BiomeManager biomes;

        LandChunk(LandPredictor land, ChunkPos pos, NoiseBiomeResolver resolver) {
            super(pos, UpgradeData.EMPTY, land.dimension.height(), land.containers, null);
            this.biomes = new BiomeManager(resolver, land.biomeSeed);
            this.setPersistedStatus(ChunkStatus.BIOMES);
        }

        @Override
        public Holder<Biome> getBiome(int x, int y, int z) {
            return this.biomes.getBiome(x, y, z);
        }
    }

    /**
     * One chunk as the map would keep it once explored, without trees, buildings and light. Its biomes are numbers for
     * {@link #biomeName}.
     */
    public ChunkData chunk(int chunkX, int chunkZ) {
        NoiseBiomeResolver resolver = this.resolver();
        LandChunk chunk = new LandChunk(this, new ChunkPos(chunkX, chunkZ), resolver);
        this.build(chunk, this.nearby(resolver, chunkX, chunkZ));
        return this.read(chunk, chunkX << 4, chunkZ << 4);
    }

    private void build(ProtoChunk chunk, Set<Holder<Biome>> nearby) {
        if ((Object) this.generator instanceof TerrainInvoker invoker) {
            invoker.jello$buildTerrain(chunk, Blender.empty(), this.dimension.randomState(), NO_STRUCTURES, null, nearby, this.noise);
        } else { // unit tests run without mixins
            this.generator.buildTerrain(chunk, Blender.empty(), this.dimension.randomState(), NO_STRUCTURES, null, nearby).join();
        }
    }

    /** The biomes at and near the surface: the only ones whose ground rules show on a map. */
    private Set<Holder<Biome>> nearby(NoiseBiomeResolver resolver, int chunkX, int chunkZ) {
        Set<Holder<Biome>> out = new HashSet<>();
        int top = this.ceiling ? 112 : 160;
        for (int x = -1; x <= 4; x++) {
            for (int z = -1; z <= 4; z++) {
                for (int y = 32; y <= top; y += 16) {
                    out.add(resolver.getNoiseBiome((chunkX << 2) + x, y >> 2, (chunkZ << 2) + z));
                }
            }
        }
        return out;
    }

    private ChunkData read(LandChunk chunk, int baseX, int baseZ) {
        ChunkData data = new ChunkData(null);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int min = this.dimension.height().getMinY();
        int top = this.ceiling ? TerrainSampler.NETHER_TOP : highest(chunk, min);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                this.column(chunk, data, pos, x + z * 16, baseX + x, top, min, baseZ + z);
            }
        }
        for (int bx = 0; bx < 4; bx++) {
            for (int bz = 0; bz < 4; bz++) {
                int y = this.ceiling ? 64 : data.height[bx * 4 + 2 + (bz * 4 + 2) * 16];
                data.biome[bx + bz * 4] = (short) this.biomeId(chunk.getBiome(baseX + bx * 4 + 2, y, baseZ + bz * 4 + 2));
            }
        }
        return data;
    }

    private static boolean isWater(FluidState fluid) {
        return fluid.is(Fluids.WATER);
    }

    private static boolean isLava(FluidState fluid) {
        return fluid.is(Fluids.LAVA);
    }

    /** The top Y of the highest section with a block in it. */
    private static int highest(ProtoChunk chunk, int min) {
        for (int i = chunk.getSectionsCount() - 1; i >= 0; i--) {
            if (!chunk.getSection(i).hasOnlyAir()) {
                return min + i * 16 + 15;
            }
        }
        return min;
    }

    /** One column, with {@link TerrainSampler}'s colours and the ice and snow that come after the ground. */
    private void column(LandChunk chunk, ChunkData data, BlockPos.MutableBlockPos pos, int column, int x, int top, int min, int z) {
        int y = top;
        if (this.ceiling) {
            while (y > TerrainSampler.NETHER_BOTTOM && !chunk.getBlockState(pos.set(x, y, z)).isAir()) {
                y--;
            }
            while (y > TerrainSampler.NETHER_BOTTOM && chunk.getBlockState(pos.set(x, y, z)).isAir()) {
                y--;
            }
        }
        BlockState state = chunk.getBlockState(pos.set(x, y, z));
        while (y > min && (state.isAir() || TerrainSampler.seeThrough(EmptyBlockGetter.INSTANCE, pos, state))) {
            state = chunk.getBlockState(pos.set(x, --y, z));
        }
        int flags = 0;
        int depth = 0;
        int color = 0;
        if (y > min) {
            Holder<Biome> biome = chunk.getBiome(x, y, z);
            boolean cold = !this.ceiling && biome.value().coldEnoughToSnow(pos.set(x, y + 1, z), this.sea);
            FluidState fluid = state.getFluidState();
            if (isWater(fluid) && !state.isSolid()) {
                if (cold && y == this.sea - 1) {
                    color = MapColor.ICE.col;
                } else {
                    flags |= ChunkData.WATER;
                    color = biome.value().getWaterColor();
                    int down = y;
                    while (depth < MAX_DEPTH && down > min && isWater(chunk.getBlockState(pos.set(x, down, z)).getFluidState())) {
                        depth++;
                        down--;
                    }
                }
            } else if (isLava(fluid)) {
                flags |= ChunkData.LAVA;
                color = LAVA;
            } else {
                MapColor map = state.getMapColor(EmptyBlockGetter.INSTANCE, pos.set(x, y, z));
                color = map == MapColor.GRASS ? biome.value().getGrassColor(x + 0.5, z + 0.5) : map.col;
                if (map != MapColor.ICE && (cold || map == MapColor.SNOW)) {
                    flags |= ChunkData.SNOW;
                    color = TerrainSampler.mix(color, SNOW, 0.82F);
                }
            }
        }
        data.height[column] = (short) y;
        data.color[column] = color & 0xFFFFFF;
        data.depth[column] = (byte) depth;
        data.flags[column] = (byte) flags;
    }

    // ------------------------------------------------------------------------------------------------ a grid of columns

    /** Nearly all ground lies between these heights; looking only there takes a little over half the time. */
    private static final int LOW = 0;
    private static final int HIGH = 192;

    /**
     * Ground and water heights of {@code nx × nz} columns {@code step} blocks apart, without the biome's ground layer and
     * without caves that open to the sky: a block off here and there, which a zoomed-out map doesn't show.
     */
    public Grid grid(int x0, int z0, int nx, int nz, int step) {
        Grid grid = new Grid(x0, z0, nx, nz, step);
        int top = this.noise.minY() + this.noise.height();
        if (this.ceiling || this.noise.minY() >= LOW || top <= HIGH || !this.fill(grid, LOW, HIGH)) {
            this.fill(grid, this.noise.minY(), top);
        }
        return grid;
    }

    /** Fills {@code grid} from the heights {@code min} to {@code max}; false when ground may lie outside them. */
    private boolean fill(Grid grid, int min, int max) {
        boolean whole = min == this.noise.minY();
        DensityVolume volume = new DensityVolume(grid.nx, max - min, grid.nz, grid.x0, min, grid.z0, grid.step, 1, grid.step);
        int start = Math.min(TerrainSampler.NETHER_TOP, max - 1) - min;
        int floor = TerrainSampler.NETHER_BOTTOM - min;
        try (NoiseChunk chunk = new NoiseChunk(this.dimension.randomState(), volume, ContextMap.EMPTY,
                this.settings.noiseRouter().finalDensity(), this.settings.aquifers().orElse(null), this.fluids)) {
            for (int z = 0; z < grid.nz; z++) {
                for (int x = 0; x < grid.nx; x++) {
                    NoiseColumn column = chunk.prepareColumn(x, z);
                    int i = column.topIndexY();
                    if (!whole && i == max - min - 1) {
                        return false;
                    }
                    if (this.ceiling) {
                        i = start;
                        while (i > floor && column.getBlockForIndex(i) != NoiseColumn.AIR) {
                            i--;
                        }
                        while (i > floor && column.getBlockForIndex(i) == NoiseColumn.AIR) {
                            i--;
                        }
                    }
                    short ground = NONE;
                    short fluid = NONE;
                    boolean lava = false;
                    for (; i >= 0; i--) {
                        BlockState block = column.getBlockForIndex(i);
                        if (block == NoiseColumn.SOLID) {
                            ground = (short) (min + i);
                            break;
                        }
                        if (block != NoiseColumn.AIR && fluid == NONE) {
                            fluid = (short) (min + i);
                            lava = isLava(block.getFluidState());
                        }
                    }
                    if (!whole && ground == NONE) {
                        return false;
                    }
                    int at = x + z * grid.nx;
                    grid.ground[at] = ground;
                    grid.fluid[at] = fluid;
                    grid.lava[at] = lava;
                }
            }
        }
        return true;
    }

    /** What the map shows of a biome's land without working out its blocks: grass, sand, stone, snow. */
    public int landColor(Holder<Biome> biome, int x, int y, int z) {
        int color = this.ground.computeIfAbsent(biome.unwrapKey().orElse(Biomes.PLAINS), LandPredictor::groundColor);
        if (color < 0) {
            color = biome.value().getGrassColor(x + 0.5, z + 0.5) & 0xFFFFFF;
        }
        if (this.cold(biome, x, y, z)) {
            color = TerrainSampler.mix(color, SNOW, 0.82F);
        }
        return color;
    }

    /** Whether snow lies and water freezes at a spot. */
    public boolean cold(Holder<Biome> biome, int x, int y, int z) {
        return !this.ceiling && !this.dimension.level().equals(Level.END)
                && biome.value().coldEnoughToSnow(new BlockPos(x, y + 1, z), this.sea);
    }

    /** Whether a biome is water: what the first, rough picture goes by. */
    public static boolean isWater(Holder<Biome> biome) {
        String path = biome.unwrapKey().map(key -> key.identifier().getPath()).orElse("");
        return path.endsWith("ocean") || path.endsWith("river");
    }

    /** The ground of biomes that aren't grass, or -1 for grass. */
    private static int groundColor(ResourceKey<Biome> biome) {
        MapColor color = switch (biome.identifier().getPath()) {
            case "desert", "beach", "snowy_beach" -> MapColor.SAND;
            case "badlands", "eroded_badlands" -> MapColor.COLOR_ORANGE;
            case "stony_shore", "stony_peaks", "windswept_gravelly_hills", "jagged_peaks", "frozen_peaks", "snowy_slopes" -> MapColor.STONE;
            case "mushroom_fields" -> MapColor.COLOR_PURPLE;
            case "mangrove_swamp" -> MapColor.TERRACOTTA_CYAN;
            case "nether_wastes" -> MapColor.NETHER;
            case "crimson_forest" -> MapColor.CRIMSON_NYLIUM;
            case "warped_forest" -> MapColor.WARPED_NYLIUM;
            case "soul_sand_valley" -> MapColor.COLOR_BROWN;
            case "basalt_deltas" -> MapColor.COLOR_BLACK;
            case "the_end", "end_highlands", "end_midlands", "end_barrens", "small_end_islands" -> MapColor.SAND;
            default -> null;
        };
        return color == null ? -1 : color.col;
    }

    public boolean ceiling() {
        return this.ceiling;
    }

    /** Whether most of the dimension is empty space (the End). */
    public boolean islands() {
        return this.dimension.level().equals(Level.END);
    }

    public int seaLevel() {
        return this.sea;
    }
}
