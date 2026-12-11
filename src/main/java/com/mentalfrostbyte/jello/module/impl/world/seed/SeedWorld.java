package com.mentalfrostbyte.jello.module.impl.world.seed;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseRouterData;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Vanilla 26.3 world generation for a seed, built on the client the way a dedicated server builds it: the vanilla data
 * pack's worldgen registries (biomes, placed features, structures and their tags) loaded with
 * {@link RegistryDataLoader}, the {@code minecraft:normal} world preset's chunk generators, and a {@link RandomState}
 * and {@link ChunkGeneratorStructureState} for the seed. Nothing here reads the server's world; the seed tools compare
 * against the client's world only where vanilla generation reads blocks (ore placement).
 * <p>The registries load once, off the client thread; {@link #dimension} returns empty until they are ready.
 * Worlds made with another preset (amplified, large biomes) or data packs that change worldgen will not match.
 */
public final class SeedWorld {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AtomicInteger THREADS = new AtomicInteger();
    /** Registry loading and {@code .locate} searches. */
    public static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2, task -> {
        Thread thread = new Thread(task, "Sigma seed worldgen " + THREADS.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });

    private static volatile @Nullable CompletableFuture<Loaded> loading;
    private static final Map<Key, Dimension> DIMENSIONS = new ConcurrentHashMap<>();
    private static volatile @Nullable StructureTemplateManager ownTemplates;

    private record Loaded(RegistryAccess.Frozen registries, CloseableResourceManager resources) {
    }

    private record Key(long seed, ResourceKey<Level> level) {
    }

    /**
     * One dimension of the seed's world.
     *
     * @param features   the decoration steps' feature lists and indices, as {@link ChunkGenerator} builds them
     * @param minSectionY the lowest section, whose origin is the decoration origin of a chunk
     */
    public record Dimension(long seed, ResourceKey<Level> level, RegistryAccess registries, ChunkGenerator generator,
                            RandomState randomState, ChunkGeneratorStructureState structureState,
                            List<FeatureSorter.StepFeatureData> features, LevelHeightAccessor height, int minSectionY) {

        public Registry<Biome> biomes() {
            return this.registries.lookupOrThrow(Registries.BIOME);
        }

        /** The loaded registry's holder for a biome the client knows by key. */
        public Optional<Holder.Reference<Biome>> biome(Holder<Biome> clientBiome) {
            return clientBiome.unwrapKey().flatMap(key -> this.biomes().get(key));
        }
    }

    private SeedWorld() {
    }

    /**
     * Starts loading the registries if they are not loaded yet. Chain work on the returned future rather than joining
     * it on {@link #EXECUTOR}, which loads them.
     */
    public static CompletableFuture<?> preload() {
        return loaded();
    }

    /** True once the registries finished loading (successfully or not). */
    public static boolean isLoaded() {
        CompletableFuture<Loaded> future = loading;
        return future != null && future.isDone();
    }

    /** The {@code level} dimension for {@code seed}, or empty while the registries load or if the preset lacks it. */
    public static Optional<Dimension> dimension(long seed, ResourceKey<Level> level) {
        CompletableFuture<Loaded> future = loaded();
        if (!future.isDone() || future.isCompletedExceptionally()) {
            return Optional.empty();
        }
        Loaded data = future.join();
        Key key = new Key(seed, level);
        Dimension dimension = DIMENSIONS.get(key);
        if (dimension == null) {
            dimension = create(data.registries(), seed, level);
            if (dimension == null) {
                return Optional.empty();
            }
            if (DIMENSIONS.size() > 8) {
                DIMENSIONS.clear();
            }
            DIMENSIONS.put(key, dimension);
        }
        return Optional.of(dimension);
    }

    /**
     * Structure templates, for jigsaw structures (villages, bastions, ...) whose start piece decides where they stand.
     * Singleplayer shares the integrated server's; on a server, one reads the vanilla data pack.
     */
    public static synchronized @Nullable StructureTemplateManager templates() {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server != null) {
            return server.getStructureTemplateManager();
        }
        if (ownTemplates == null) {
            Loaded data = loaded().join();
            try {
                Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("sigma5").resolve("seedgen");
                LevelStorageSource.LevelStorageAccess access = LevelStorageSource.createDefault(dir)
                        .createAccess("templates-" + ProcessHandle.current().pid());
                ownTemplates = new StructureTemplateManager(data.resources(), access, Minecraft.getInstance().getFixerUpper(), BuiltInRegistries.BLOCK);
            } catch (Exception e) {
                LOGGER.warn("Could not set up structure templates for .locate", e);
                return null;
            }
        }
        return ownTemplates;
    }

    private static synchronized CompletableFuture<Loaded> loaded() {
        CompletableFuture<Loaded> future = loading;
        if (future == null) {
            future = CompletableFuture.supplyAsync(SeedWorld::prepare, EXECUTOR).thenCompose(SeedWorld::load);
            future.whenComplete((data, error) -> {
                if (error != null) {
                    LOGGER.error("Could not load the vanilla worldgen registries for the seed tools", error);
                } else {
                    LOGGER.info("Seed tools: vanilla worldgen registries loaded");
                }
            });
            loading = future;
        }
        return future;
    }

    private record Prepared(CloseableResourceManager resources, List<HolderLookup.RegistryLookup<?>> context) {
    }

    /** As {@code WorldLoader.load}: the static registries' data-pack tags as lookups, without binding them. */
    private static Prepared prepare() {
        CloseableResourceManager resources = new MultiPackResourceManager(PackType.SERVER_DATA,
                List.of(ServerPacksSource.createVanillaPackSource().fullResources()));
        LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
        List<Registry.PendingTags<?>> staticTags = TagLoader.loadTagsForExistingRegistries(resources, layers.getLayer(RegistryLayer.STATIC));
        RegistryAccess.Frozen worldContext = layers.getAccessForLoading(RegistryLayer.WORLD);
        return new Prepared(resources, TagLoader.buildUpdatedLookups(worldContext, staticTags));
    }

    private static CompletableFuture<Loaded> load(Prepared prepared) {
        return RegistryDataLoader.load(prepared.resources(), prepared.context(), RegistryDataLoader.WORLD_REGISTRIES, EXECUTOR)
                .thenApply(registries -> new Loaded(registries, prepared.resources()));
    }

    private static @Nullable Dimension create(RegistryAccess.Frozen registries, long seed, ResourceKey<Level> level) {
        WorldDimensions dimensions = registries.lookupOrThrow(Registries.WORLD_PRESET).getValueOrThrow(WorldPresets.NORMAL).createWorldDimensions();
        LevelStem stem = dimensions.dimensions().get(ResourceKey.create(Registries.LEVEL_STEM, level.identifier()));
        if (stem == null) {
            return null;
        }
        ChunkGenerator generator = stem.generator();
        RandomState randomState = generator instanceof NoiseBasedChunkGenerator noise
                ? RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, noise.generatorSettings().value())
                : RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, false, Blocks.STONE.defaultBlockState(), 63, NoiseRouterData.none());
        ChunkGeneratorStructureState structureState = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
        // ChunkGenerator's own featuresPerStep, built the same way
        List<FeatureSorter.StepFeatureData> features = FeatureSorter.buildFeaturesPerStep(
                List.copyOf(generator.getBiomeSource().possibleBiomes()), biome -> generator.getBiomeGenerationSettings(biome).features(), true);
        DimensionType type = stem.type().value();
        LevelHeightAccessor height = LevelHeightAccessor.create(type.minY(), type.height());
        return new Dimension(seed, level, registries, generator, randomState, structureState, features, height, height.getMinSectionY());
    }
}
