package com.mentalfrostbyte.jello.atlas.seed;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.render.AtlasRaster;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import org.jspecify.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * One square of predicted land: its picture, grey and dark beside explored land, with the height and biome under every
 * pixel for the coordinate pill. Kept in memory only.
 */
final class Land {
    /** Pixels across a detailed square. */
    static final int SIZE = 128;
    /** Parts across a square that are worked out together. */
    private static final int PARTS = 8;

    /** Biomes only, no heights: the first picture. */
    final boolean rough;
    /** Pixels across. */
    final int size;
    /** 0 where there is nothing to show. */
    private final int[] argb;
    private final int blocks;
    /** Y of what lies on top, by pixel. Null for a rough picture. */
    private final short @Nullable [] height;
    private final short[] biome;
    private final int biomeSize;
    /** The parts left out, since the player had explored all of them: bit {@code x + z * 8}. */
    private final long holes;

    private Land(boolean rough, int blocks, int size, int[] argb, short @Nullable [] height, short[] biome, int biomeSize, long holes) {
        this.rough = rough;
        this.blocks = blocks;
        this.size = size;
        this.argb = argb;
        this.height = height;
        this.biome = biome;
        this.biomeSize = biomeSize;
        this.holes = holes;
    }

    long bytes() {
        return this.argb.length * 4L + (this.height == null ? 0 : this.height.length * 2L) + this.biome.length * 2L + 96;
    }

    /** Biome number at a block of the square, or -1 where nothing is shown. */
    int biomeAt(int x, int z) {
        return this.argb[this.pixel(x, z)] == 0 ? -1
                : this.biome[(int) ((long) x * this.biomeSize / this.blocks) + (int) ((long) z * this.biomeSize / this.blocks) * this.biomeSize];
    }

    /** Y of the land or water at a block of the square. */
    int heightAt(int x, int z) {
        return this.height == null ? LandPredictor.NONE : this.height[this.pixel(x, z)];
    }

    private int pixel(int x, int z) {
        return (int) ((long) x * this.size / this.blocks) + (int) ((long) z * this.size / this.blocks) * this.size;
    }

    /** Whether a part that was left out is no longer explored (the map was cleared): it has to be worked out after all. */
    boolean lacks(ExploredLand explored, int x0, int z0) {
        int across = this.blocks / PARTS >> 4;
        for (long bits = this.holes; bits != 0; bits &= bits - 1) {
            int part = Long.numberOfTrailingZeros(bits);
            if (!explored.covers((x0 >> 4) + part % PARTS * across, (z0 >> 4) + part / PARTS * across, across)) {
                return true;
            }
        }
        return false;
    }

    /** The picture without the chunks the player has explored, which the map draws itself. */
    int[] picture(ExploredLand explored, int x0, int z0) {
        int[] out = this.argb.clone();
        int per = this.blocks / this.size;
        int lastX = Integer.MIN_VALUE;
        int lastZ = Integer.MIN_VALUE;
        boolean seen = false;
        for (int z = 0; z < this.size; z++) {
            int cz = z0 + z * per >> 4;
            for (int x = 0; x < this.size; x++) {
                int cx = x0 + x * per >> 4;
                if (cx != lastX || cz != lastZ) {
                    lastX = cx;
                    lastZ = cz;
                    seen = explored.has(cx, cz);
                }
                if (seen) {
                    out[x + z * this.size] = 0;
                }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ making

    /** The square's land by biome alone, in cells of {@code cell} blocks. Null for the End, whose islands need heights. */
    static @Nullable Land rough(LandPredictor land, int x0, int z0, int blocks, int cell) {
        if (land.islands()) {
            return null;
        }
        NoiseBiomeResolver resolver = land.resolver();
        int n = blocks / cell;
        int[] argb = new int[n * n];
        short[] biome = new short[n * n];
        for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
                int wx = x0 + x * cell + cell / 2;
                int wz = z0 + z * cell + cell / 2;
                Holder<Biome> b = land.surfaceBiome(resolver, wx, wz);
                int rgb;
                if (!LandPredictor.isWater(b)) {
                    rgb = land.landColor(b, wx, 70, wz);
                } else if (land.cold(b, wx, land.seaLevel(), wz)) {
                    rgb = ICE;
                } else {
                    rgb = water(b.value().getWaterColor(), b.unwrapKey().map(k -> k.identifier().getPath().endsWith("river")).orElse(false) ? 4 : 11);
                }
                argb[x + z * n] = ROUGH_ALPHA << 24 | ghost(rgb);
                biome[x + z * n] = (short) land.biomeId(b);
            }
        }
        return new Land(true, blocks, n, argb, null, biome, n, 0);
    }

    /** The square block by block, from whole chunks. Null when {@code live} ends before it is done. */
    static @Nullable Land near(LandPredictor land, int x0, int z0, ExploredLand explored, BooleanSupplier live) {
        int across = PARTS;
        int baseX = x0 >> 4;
        int baseZ = z0 >> 4;
        ChunkData[] chunks = new ChunkData[(across + 1) * (across + 1)];
        long holes = 0;
        for (int cz = 0; cz < across; cz++) {
            for (int cx = 0; cx < across; cx++) {
                if (explored.has(baseX + cx, baseZ + cz)) {
                    holes |= 1L << cx + cz * PARTS;
                    continue;
                }
                if (!live.getAsBoolean()) {
                    return null;
                }
                chunks[cx + 1 + (cz + 1) * (across + 1)] = land.chunk(baseX + cx, baseZ + cz);
            }
        }
        // the row to the north and the column to the west give the slopes at the edge their heights
        if (holes != -1L) {
            margin(chunks, across, land.grid(x0 - 1, z0 - 1, SIZE + 1, 1, 1));
            margin(chunks, across, land.grid(x0 - 1, z0, 1, SIZE, 1));
        }
        int[] argb = AtlasRaster.blocks((d, cx, cz) -> {
            int x = cx - baseX + 1;
            int z = cz - baseZ + 1;
            return x < 0 || z < 0 || x > across || z > across ? null : chunks[x + z * (across + 1)];
        }, AtlasRaster.Request.surface(""), x0, z0, SIZE, SIZE);
        short[] height = new short[SIZE * SIZE];
        short[] biome = new short[SIZE / 4 * (SIZE / 4)];
        int min = land.dimension().height().getMinY();
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                int i = x + z * SIZE;
                ChunkData chunk = chunks[(x >> 4) + 1 + ((z >> 4) + 1) * (across + 1)];
                if (chunk == null) {
                    argb[i] = 0;
                    continue;
                }
                height[i] = chunk.height[(x & 15) + (z & 15) * 16];
                argb[i] = height[i] <= min ? 0 : 0xFF000000 | ghost(argb[i]);
                biome[(x >> 2) + (z >> 2) * (SIZE / 4)] = chunk.biome[(x & 15) >> 2 | (z & 15) >> 2 << 2];
            }
        }
        return new Land(false, SIZE, SIZE, argb, height, biome, SIZE / 4, holes);
    }

    private static void margin(ChunkData[] chunks, int across, LandPredictor.Grid grid) {
        for (int i = 0; i < grid.ground.length; i++) {
            int x = grid.nx > 1 ? i : 0; // 0 is the column west of the square
            int z = grid.nx > 1 ? 0 : i + 1;
            int at = (x + 15 >> 4) + (z + 15 >> 4) * (across + 1);
            if (chunks[at] == null) {
                chunks[at] = new ChunkData(null);
            }
            chunks[at].height[(x + 15 & 15) + (z + 15 & 15) * 16] = (short) Math.max(grid.ground[i], grid.fluid[i]);
        }
    }

    /** Columns across that are worked out together. */
    private static final int BATCH = 22;

    /**
     * The square with a pixel every {@code step} blocks (4 or more), coloured by biome and height. In the Overworld every
     * second column is worked out and the ground between them follows from its neighbours, shores included. Null when
     * {@code live} ends before it is done.
     */
    static @Nullable Land far(LandPredictor land, int x0, int z0, int step, BooleanSupplier live) {
        boolean between = !land.ceiling() && !land.islands();
        int spacing = between ? step * 2 : step;
        int across = between ? SIZE / 2 + 2 : SIZE + 1; // with one more to the north and west, for the slopes
        int first = between ? -spacing : step / 2 - step;
        Columns columns = new Columns(across);
        for (int bz = 0; bz < across; bz += BATCH) {
            for (int bx = 0; bx < across; bx += BATCH) {
                if (!live.getAsBoolean()) {
                    return null;
                }
                columns.put(bx, bz, land.grid(x0 + first + bx * spacing, z0 + first + bz * spacing, Math.min(BATCH, across - bx),
                        Math.min(BATCH, across - bz), spacing));
            }
        }
        if (between) {
            columns = columns.halfway(SIZE + 1);
        }
        NoiseBiomeResolver resolver = land.resolver();
        short[] biome = new short[SIZE * SIZE];
        int[] argb = new int[SIZE * SIZE];
        short[] height = new short[SIZE * SIZE];
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                int i = x + 1 + (z + 1) * columns.across;
                int top = columns.top(i);
                if (top == LandPredictor.NONE) {
                    continue;
                }
                int wx = x0 + x * step + step / 2;
                int wz = z0 + z * step + step / 2;
                Holder<Biome> here = land.surfaceBiome(resolver, wx, wz);
                biome[x + z * SIZE] = (short) land.biomeId(here);
                height[x + z * SIZE] = (short) top;
                argb[x + z * SIZE] = 0xFF000000 | ghost(color(land, here, columns, i, step, wx, wz));
            }
        }
        return new Land(false, SIZE * step, SIZE, argb, height, biome, SIZE, 0);
    }

    /** Ground and water of a square of columns. */
    private static final class Columns {
        final int across;
        final short[] ground;
        final short[] fluid;
        final boolean[] lava;

        Columns(int across) {
            this.across = across;
            this.ground = new short[across * across];
            this.fluid = new short[across * across];
            this.lava = new boolean[across * across];
        }

        void put(int x0, int z0, LandPredictor.Grid grid) {
            for (int z = 0; z < grid.nz; z++) {
                int from = z * grid.nx;
                int to = x0 + (z0 + z) * this.across;
                System.arraycopy(grid.ground, from, this.ground, to, grid.nx);
                System.arraycopy(grid.fluid, from, this.fluid, to, grid.nx);
                System.arraycopy(grid.lava, from, this.lava, to, grid.nx);
            }
        }

        int top(int i) {
            return Math.max(this.ground[i], this.fluid[i]);
        }

        /**
         * The pixels' columns, two for each of these: ground on the slope between its four neighbours, and under water where
         * that is below the surface of the nearest one's water. Pixel 0 is the one before the square's first.
         */
        Columns halfway(int size) {
            Columns out = new Columns(size);
            for (int z = 0; z < size; z++) {
                for (int x = 0; x < size; x++) {
                    this.between(out, x + z * size, (x + 1) / 2 + (z + 1) / 2 * this.across, x % 2 == 0 ? 0.75F : 0.25F, z % 2 == 0 ? 0.75F : 0.25F);
                }
            }
            return out;
        }

        private void between(Columns out, int to, int i, float tx, float tz) {
            float ground = 0;
            float weight = 0;
            float nearest = 0;
            int water = -1;
            for (int corner = 0; corner < 4; corner++) {
                int at = i + (corner & 1) + (corner >> 1) * this.across;
                float w = ((corner & 1) == 0 ? 1 - tx : tx) * (corner < 2 ? 1 - tz : tz);
                if (this.ground[at] != LandPredictor.NONE) {
                    ground += this.ground[at] * w;
                    weight += w;
                }
                if (this.fluid[at] > this.ground[at] && w > nearest) {
                    nearest = w;
                    water = at;
                }
            }
            out.ground[to] = weight == 0 ? LandPredictor.NONE : (short) Math.round(ground / weight);
            boolean wet = water >= 0 && this.fluid[water] > out.ground[to];
            out.fluid[to] = wet ? this.fluid[water] : LandPredictor.NONE;
            out.lava[to] = wet && this.lava[water];
        }
    }

    private static final int ICE = 0xB4D4F4;
    private static final int LAVA = 0xE0651E;

    /** As {@link AtlasRaster} colours a block, with the slope between columns further apart. */
    private static int color(LandPredictor land, Holder<Biome> biome, Columns columns, int i, int step, int x, int z) {
        int h = columns.top(i);
        int ground = columns.ground[i];
        if (h > ground) {
            if (columns.lava[i]) {
                return LAVA;
            }
            return land.cold(biome, x, h, z) ? ICE
                    : water(biome.value().getWaterColor(), ground == LandPredictor.NONE ? 40 : Math.min(40, h - ground));
        }
        int west = level(columns, i - 1, h);
        int north = level(columns, i - columns.across, h);
        int northWest = level(columns, i - columns.across - 1, h);
        float slope = ((h - northWest) * 0.6F + (h - west) * 0.2F + (h - north) * 0.2F) / step;
        float k = Math.max(-0.26F, Math.min(0.22F, slope * 0.085F)) + Math.max(-0.08F, Math.min(0.12F, (h - 64) * 0.0022F));
        return AtlasRaster.shade(land.landColor(biome, x, h, z), k);
    }

    private static int level(Columns columns, int i, int otherwise) {
        int h = columns.top(i);
        return h == LandPredictor.NONE ? otherwise : h;
    }

    private static int water(int color, int depth) {
        int base = color & 0xFFFFFF;
        return AtlasRaster.mix(AtlasRaster.mix(base, 0x6FB7E8, 0.45F), AtlasRaster.mix(base, 0x1E4C8F, 0.55F), Math.min(1.0F, depth / 14.0F));
    }

    // ------------------------------------------------------------------------------------------------ the look

    private static final int ROUGH_ALPHA = 0xA6;
    private static final int DUSK = 0x2B3850;

    /** Predicted land is greyer and darker than land the player has seen. */
    static int ghost(int rgb) {
        int grey = Math.round((rgb >> 16 & 0xFF) * 0.3F + (rgb >> 8 & 0xFF) * 0.59F + (rgb & 0xFF) * 0.11F);
        return AtlasRaster.mix(AtlasRaster.mix(rgb & 0xFFFFFF, grey * 0x010101, 0.42F), DUSK, 0.30F);
    }
}
