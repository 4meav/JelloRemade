package com.mentalfrostbyte.mixin.b5mapstore;

import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.Set;

/**
 * The generator's terrain step on the calling thread, for Atlas's predicted land: the public one runs on the game's own
 * worker threads, which a map filling up would keep busy.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public interface TerrainInvoker {
    @Invoker("buildTerrain")
    ChunkAccess jello$buildTerrain(ChunkAccess chunk, Blender blender, RandomState randomState, StructureManager structures,
                                   @Nullable WorldGenRegion carverBiomes, Set<Holder<Biome>> biomes, NoiseSettings settings);
}
