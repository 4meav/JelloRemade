package com.mentalfrostbyte.jello.atlas.data;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.tags.FluidTags;

/**
 * Reads one loaded chunk into {@link ChunkData}. Client thread. Ceiling dimensions (the Nether) are read below the
 * roof: the first floor under air when scanning down from Y 120.
 */
public final class TerrainSampler {
    /** The top of the band the Nether is mapped in. */
    public static final int NETHER_TOP = 120;
    public static final int NETHER_BOTTOM = 31;
    private static final int MAX_DEPTH = 40;

    private TerrainSampler() {
    }

    public static ChunkData sample(ClientLevel level, LevelChunk chunk, TerrainStore store) {
        return sample(level, chunk, store, true);
    }

    /** As {@link #sample(ClientLevel, LevelChunk, TerrainStore)}; without {@code caves} the caves are not sampled (the stored ones stay). */
    public static ChunkData sample(ClientLevel level, LevelChunk chunk, TerrainStore store, boolean caves) {
        boolean ceiling = level.dimensionType().hasCeiling();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        ChunkData data = new ChunkData(ceiling || !caves ? null : slices(level, chunk));
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();

        for (int bx = 0; bx < 4; bx++) {
            for (int bz = 0; bz < 4; bz++) {
                int y = ceiling ? 64 : chunk.getHeight(Heightmap.Types.WORLD_SURFACE, bx * 4 + 2, bz * 4 + 2);
                // 26.4: biomes are stored per block (no more 4x4x4 noise cells); sample the cell centre, where the height is read.
                Holder<Biome> biome = chunk.getBiome(baseX + bx * 4 + 2, y, baseZ + bz * 4 + 2);
                String id = biome.unwrapKey().map(key -> key.identifier().toString()).orElse("minecraft:plains");
                data.biome[bx + bz * 4] = (short) store.biomeId(id);
            }
        }

        int[] ground = new int[ChunkData.COLUMNS];
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int column = x + z * 16;
                int wx = baseX + x;
                int wz = baseZ + z;
                int y = ceiling ? netherFloor(chunk, pos, wx, wz) : chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                column(level, chunk, data, pos, column, x, z, wx, y, wz);
                ground[column] = data.height[column];
            }
        }
        countTowers(data, ground);
        return data;
    }

    private static int netherFloor(LevelChunk chunk, BlockPos.MutableBlockPos pos, int x, int z) {
        int y = NETHER_TOP;
        while (y > NETHER_BOTTOM && !chunk.getBlockState(pos.set(x, y, z)).isAir()) {
            y--;
        }
        while (y > NETHER_BOTTOM && chunk.getBlockState(pos.set(x, y, z)).isAir()) {
            y--;
        }
        return y;
    }

    private static void column(ClientLevel level, LevelChunk chunk, ChunkData data, BlockPos.MutableBlockPos pos,
                               int column, int lx, int lz, int x, int y, int z) {
        int flags = 0;
        BlockState state = chunk.getBlockState(pos.set(x, y, z));
        int min = level.getMinY();
        // Skip things the map should look through: torches, grass tufts, flowers, glass panes of air colour.
        while (y > min && (state.isAir() || seeThrough(level, pos, state))) {
            if (state.is(Blocks.TORCH)) {
                flags |= ChunkData.BUILT;
            }
            if (state.is(Blocks.SNOW)) {
                flags |= ChunkData.SNOW;
            }
            state = chunk.getBlockState(pos.set(x, --y, z));
        }

        int color;
        int depth = 0;
        FluidState fluid = state.getFluidState();
        if (fluid.is(FluidTags.WATER) && !state.isSolid()) {
            flags |= ChunkData.WATER;
            pos.set(x, y, z);
            color = level.getBiome(pos).value().getWaterColor();
            int down = y;
            while (depth < MAX_DEPTH && down > min && chunk.getBlockState(pos.set(x, down, z)).getFluidState().is(FluidTags.WATER)) {
                depth++;
                down--;
            }
        } else if (fluid.is(FluidTags.LAVA)) {
            flags |= ChunkData.LAVA;
            color = 0xE0651E;
        } else {
            pos.set(x, y, z);
            MapColor map = state.getMapColor(level, pos);
            color = map.col;
            if (state.getBlock() instanceof LeavesBlock) {
                flags |= ChunkData.FOLIAGE;
                if (state.is(Blocks.CHERRY_LEAVES)) {
                    color = 0xF0A9CC;
                } else if (state.is(Blocks.SPRUCE_LEAVES)) {
                    color = 0x3F6B45;
                } else if (state.is(Blocks.BIRCH_LEAVES)) {
                    color = 0x6F9A52;
                } else {
                    color = scale(level.getBiome(pos).value().getFoliageColor(), 0.86F);
                }
            } else if (map == MapColor.GRASS) {
                color = level.getBiome(pos).value().getGrassColor(x + 0.5, z + 0.5);
            } else if (state.getBlock() instanceof CropBlock) {
                color = state.is(Blocks.WHEAT) ? 0xD1B35A : 0x9DAE45;
            } else if (state.is(Blocks.FARMLAND)) {
                color = 0x8A6440;
            } else if (state.is(Blocks.DIRT_PATH)) {
                color = 0xC9A86A;
                flags |= ChunkData.PATH;
            }
            if (map == MapColor.SNOW) {
                flags |= ChunkData.SNOW;
            }
        }
        if ((flags & ChunkData.SNOW) != 0 && (flags & ChunkData.WATER) == 0) {
            color = mix(color, 0xF4F7FA, 0.82F);
        }

        int kind = kindOf(state);
        if (kind >= 0) {
            flags |= ChunkData.BUILT;
            data.kindCount[kind]++;
            data.kindX[kind] += (short) lx;
            data.kindZ[kind] += (short) lz;
        }

        data.height[column] = (short) y;
        data.color[column] = color & 0xFFFFFF;
        data.depth[column] = (byte) depth;
        data.flags[column] = (byte) flags;
        data.light[column] = (byte) level.getBrightness(LightLayer.BLOCK, pos.set(x, y + 1, z));
    }

    /** Blocks the map looks through to the ground: grass tufts, flowers, torches, powder snow. */
    public static boolean seeThrough(BlockGetter level, BlockPos pos, BlockState state) {
        if (!state.getFluidState().isEmpty() || state.getBlock() instanceof CropBlock) {
            return false;
        }
        if (state.is(Blocks.SNOW) || state.is(BlockTags.RAILS)) {
            return true;
        }
        return state.getMapColor(level, pos) == MapColor.NONE || !state.isSolid() && state.getCollisionShape(level, pos).isEmpty();
    }

    /** The build kind of a block for timeline features and the built slice mask, or -1 for natural blocks. */
    private static int kindOf(BlockState state) {
        if (state.is(Blocks.FARMLAND) || state.getBlock() instanceof CropBlock) {
            return ChunkData.KIND_FARM;
        }
        if (state.is(Blocks.DIRT_PATH) || state.is(BlockTags.RAILS)) {
            return ChunkData.KIND_PATH;
        }
        if (state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES)) {
            return ChunkData.KIND_PEN;
        }
        if (state.is(Blocks.FURNACE) || state.is(Blocks.BLAST_FURNACE) || state.is(Blocks.SMOKER) || state.is(Blocks.ANVIL)
                || state.is(Blocks.SMITHING_TABLE) || state.is(Blocks.GRINDSTONE)) {
            return ChunkData.KIND_SMITHY;
        }
        if (state.is(Blocks.CHEST) || state.is(Blocks.BARREL) || state.is(Blocks.CRAFTING_TABLE)) {
            return ChunkData.KIND_STORAGE;
        }
        if (state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.WOODEN_SLABS)
                || state.is(BlockTags.DOORS) || state.is(BlockTags.BEDS) || state.is(BlockTags.WOOL)) {
            return ChunkData.KIND_WOOD;
        }
        if (state.is(Blocks.COBBLESTONE) || state.is(Blocks.STONE_BRICKS) || state.is(Blocks.BRICKS)
                || state.is(Blocks.SMOOTH_STONE) || state.is(BlockTags.STAIRS) || state.is(BlockTags.SLABS)
                || state.is(BlockTags.WALLS)) {
            return ChunkData.KIND_STONE;
        }
        return -1;
    }

    /** Built columns standing well above the chunk's middle ground count as tower. */
    private static void countTowers(ChunkData data, int[] ground) {
        int[] sorted = ground.clone();
        java.util.Arrays.sort(sorted);
        int median = sorted[sorted.length / 2];
        for (int column = 0; column < ChunkData.COLUMNS; column++) {
            if ((data.flags[column] & ChunkData.BUILT) != 0 && ground[column] >= median + 8) {
                data.kindCount[ChunkData.KIND_TOWER]++;
                data.kindX[ChunkData.KIND_TOWER] += (short) (column & 15);
                data.kindZ[ChunkData.KIND_TOWER] += (short) (column >> 4);
            }
        }
    }

    /**
     * The cave slices: air, water and built blocks of the band, one bit each. Each block state is classified once per
     * chunk ({@link SliceCodes}), and a section whose palette holds only states that mark nothing (all solid, natural,
     * no torch) is skipped whole: the same bits as reading every block, at a fraction of the cost.
     */
    private static byte[] slices(ClientLevel level, LevelChunk chunk) {
        long[] masks = ChunkData.newMasks();
        LevelChunkSection[] sections = chunk.getSections();
        int minSection = level.getMinY() >> 4;
        SliceCodes codes = new SliceCodes();
        for (int sy = ChunkData.SLICE_MIN_Y >> 4; sy <= ChunkData.SLICE_MAX_Y >> 4; sy++) {
            int i = sy - minSection;
            LevelChunkSection section = i >= 0 && i < sections.length ? sections[i] : null;
            boolean empty = section == null || section.hasOnlyAir();
            if (!empty && !section.maybeHas(codes::marks)) {
                continue;
            }
            for (int ly = 0; ly < 16; ly++) {
                int y = (sy << 4) + ly;
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        int column = x + z * 16;
                        if (empty) {
                            ChunkData.setSliceBit(masks, 0, y, column);
                            continue;
                        }
                        int code = codes.of(section.getBlockState(x, ly, z));
                        if (code >= 0) {
                            ChunkData.setSliceBit(masks, code, y, column);
                        }
                    }
                }
            }
        }
        return ChunkData.packSlices(masks);
    }

    /**
     * The slice bit a block state sets ({@link #slices}): 0 air or a see-through block, 1 water, 2 built (or a torch),
     * -1 none. Worked out once per state for one chunk: the last state, then a small identity map.
     */
    private static final class SliceCodes {
        private final it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap<BlockState> known =
                new it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap<>();
        private BlockState last;
        private int lastCode;

        SliceCodes() {
            this.known.defaultReturnValue(Integer.MIN_VALUE);
        }

        int of(BlockState state) {
            if (state == this.last) {
                return this.lastCode;
            }
            int code = this.known.getInt(state);
            if (code == Integer.MIN_VALUE) {
                code = code(state);
                this.known.put(state, code);
            }
            this.last = state;
            this.lastCode = code;
            return code;
        }

        boolean marks(BlockState state) {
            return this.of(state) >= 0;
        }

        private static int code(BlockState state) {
            if (state.isAir()) {
                return 0;
            }
            if (!state.getFluidState().isEmpty() && !state.isSolid()) {
                return 1;
            }
            if (kindOf(state) >= 0 || state.is(Blocks.TORCH) || !state.isSolid()) {
                return state.is(Blocks.TORCH) || kindOf(state) >= 0 ? 2 : 0;
            }
            return -1;
        }
    }

    private static int scale(int rgb, float k) {
        int r = Math.min(255, Math.round((rgb >> 16 & 0xFF) * k));
        int g = Math.min(255, Math.round((rgb >> 8 & 0xFF) * k));
        int b = Math.min(255, Math.round((rgb & 0xFF) * k));
        return r << 16 | g << 8 | b;
    }

    public static int mix(int a, int b, float t) {
        int r = Math.round((a >> 16 & 0xFF) * (1 - t) + (b >> 16 & 0xFF) * t);
        int g = Math.round((a >> 8 & 0xFF) * (1 - t) + (b >> 8 & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return r << 16 | g << 8 | bl;
    }
}
