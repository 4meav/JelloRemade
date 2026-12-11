package com.mentalfrostbyte.jello.schematic;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * A loaded schematic: one block volume as 26.3 {@link BlockState}s, independent of the file format and of Baritone.
 * <p>Local coordinates run from {@link #minX()} (inclusive) for {@link #sizeX()} cells on each axis. They are 0-based for
 * every format except Litematica, whose regions may sit below the placement origin; a placement origin is always local
 * (0, 0, 0), as in Litematica. Palette index 0 is air. {@code minecraft:structure_void} marks cells the schematic does
 * not care about (vanilla structure files leave them out); {@link #isIgnored(BlockState)} tests for it.
 * <p>Immutable once built; safe to read from any thread.
 */
public final class Schematic {
    private final String name;
    private final SchematicFormat format;
    private final @Nullable String author;
    private final int minX;
    private final int minY;
    private final int minZ;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final List<BlockState> palette;
    private final PackedVolume cells;
    private final int regionCount;
    private final int dataVersion;
    private final long blockCount;
    private final long[] paletteCounts;
    private final Set<String> unknownBlocks;

    private Schematic(Builder builder) {
        this.name = builder.name;
        this.format = builder.format;
        this.author = builder.author;
        this.minX = builder.minX;
        this.minY = builder.minY;
        this.minZ = builder.minZ;
        this.sizeX = builder.sizeX;
        this.sizeY = builder.sizeY;
        this.sizeZ = builder.sizeZ;
        this.palette = List.copyOf(builder.palette);
        this.cells = builder.cells;
        this.regionCount = builder.regionCount;
        this.dataVersion = builder.dataVersion;
        this.unknownBlocks = Collections.unmodifiableSet(new TreeSet<>(builder.unknownBlocks));
        this.paletteCounts = new long[this.palette.size()];
        for (int i = 0, n = this.cells.length(); i < n; i++) {
            this.paletteCounts[this.cells.get(i)]++;
        }
        long count = 0L;
        for (int i = 0; i < this.palette.size(); i++) {
            if (!isAirOrIgnored(this.palette.get(i))) {
                count += this.paletteCounts[i];
            }
        }
        this.blockCount = count;
    }

    /** True for {@code minecraft:structure_void}: the cell is not part of the schematic. */
    public static boolean isIgnored(BlockState state) {
        return state.is(Blocks.STRUCTURE_VOID);
    }

    public static boolean isAirOrIgnored(BlockState state) {
        return state.isAir() || isIgnored(state);
    }

    public String name() {
        return this.name;
    }

    public SchematicFormat format() {
        return this.format;
    }

    public @Nullable String author() {
        return this.author;
    }

    public int minX() {
        return this.minX;
    }

    public int minY() {
        return this.minY;
    }

    public int minZ() {
        return this.minZ;
    }

    public int sizeX() {
        return this.sizeX;
    }

    public int sizeY() {
        return this.sizeY;
    }

    public int sizeZ() {
        return this.sizeZ;
    }

    public long volume() {
        return (long) this.sizeX * this.sizeY * this.sizeZ;
    }

    /** Blocks that are neither air nor structure void. */
    public long blockCount() {
        return this.blockCount;
    }

    public int regionCount() {
        return this.regionCount;
    }

    /** The data version the file was saved with (0 when the format does not say). */
    public int dataVersion() {
        return this.dataVersion;
    }

    /** Block ids the file used that 26.3 does not know (stored as air). */
    public Set<String> unknownBlocks() {
        return this.unknownBlocks;
    }

    public List<BlockState> palette() {
        return this.palette;
    }

    /** How many cells use each palette entry. */
    public long paletteCount(int paletteIndex) {
        return this.paletteCounts[paletteIndex];
    }

    public boolean contains(int x, int y, int z) {
        return x >= this.minX && y >= this.minY && z >= this.minZ
                && x < this.minX + this.sizeX && y < this.minY + this.sizeY && z < this.minZ + this.sizeZ;
    }

    /** The state at local coordinates; air outside the volume. */
    public BlockState get(int x, int y, int z) {
        return this.contains(x, y, z) ? this.palette.get(this.paletteIndex(x, y, z)) : Blocks.AIR.defaultBlockState();
    }

    /** Palette index at local coordinates, which must be inside the volume. */
    public int paletteIndex(int x, int y, int z) {
        return this.cells.get(index(x - this.minX, y - this.minY, z - this.minZ, this.sizeX, this.sizeZ));
    }

    static int index(int dx, int dy, int dz, int sizeX, int sizeZ) {
        return (dy * sizeZ + dz) * sizeX + dx;
    }

    @Override
    public String toString() {
        return this.format + " '" + this.name + "' " + this.sizeX + "x" + this.sizeY + "x" + this.sizeZ + " (" + this.blockCount + " blocks)";
    }

    /**
     * Builds a schematic cell by cell. Every cell starts as {@code fill} (air, or structure void for vanilla structures).
     */
    public static final class Builder {
        private String name;
        private final SchematicFormat format;
        private @Nullable String author;
        private final int minX;
        private final int minY;
        private final int minZ;
        private final int sizeX;
        private final int sizeY;
        private final int sizeZ;
        private final List<BlockState> palette = new ArrayList<>();
        private final Map<BlockState, Integer> ids = new IdentityHashMap<>();
        private final PackedVolume cells;
        private final Set<String> unknownBlocks = new TreeSet<>();
        private int regionCount = 1;
        private int dataVersion;

        public Builder(String name, SchematicFormat format, int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ) {
            if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0) {
                throw new SchematicException("Empty or negative size " + sizeX + "x" + sizeY + "x" + sizeZ);
            }
            long volume = (long) sizeX * sizeY * sizeZ;
            if (volume > SchematicLoader.MAX_VOLUME) {
                throw new SchematicException("Too large: " + sizeX + "x" + sizeY + "x" + sizeZ + " (" + volume + " cells)");
            }
            this.name = name;
            this.format = format;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
            this.cells = new PackedVolume((int) volume, 2);
            this.id(Blocks.AIR.defaultBlockState());
        }

        public Builder name(String name) {
            this.name = name;
            return this;
        }

        public Builder author(@Nullable String author) {
            this.author = author == null || author.isBlank() ? null : author;
            return this;
        }

        public Builder regionCount(int regionCount) {
            this.regionCount = regionCount;
            return this;
        }

        public Builder dataVersion(int dataVersion) {
            this.dataVersion = dataVersion;
            return this;
        }

        public Builder unknownBlock(String id) {
            this.unknownBlocks.add(id);
            return this;
        }

        public Builder unknownBlocks(Set<String> ids) {
            this.unknownBlocks.addAll(ids);
            return this;
        }

        /** Palette index for a state, adding it if new. */
        public int id(BlockState state) {
            Integer id = this.ids.get(state);
            if (id == null) {
                id = this.palette.size();
                this.palette.add(state);
                this.ids.put(state, id);
            }
            return id;
        }

        /** Sets the cell at local coordinates. */
        public Builder set(int x, int y, int z, BlockState state) {
            return this.setId(x, y, z, this.id(state));
        }

        public Builder setId(int x, int y, int z, int paletteId) {
            int dx = x - this.minX;
            int dy = y - this.minY;
            int dz = z - this.minZ;
            if (dx < 0 || dy < 0 || dz < 0 || dx >= this.sizeX || dy >= this.sizeY || dz >= this.sizeZ) {
                throw new SchematicException("Block outside the schematic at " + x + "," + y + "," + z);
            }
            this.cells.set(index(dx, dy, dz, this.sizeX, this.sizeZ), paletteId);
            return this;
        }

        /** Sets every cell to {@code state}. */
        public Builder fill(BlockState state) {
            int id = this.id(state);
            for (int i = 0, n = this.cells.length(); i < n; i++) {
                this.cells.set(i, id);
            }
            return this;
        }

        public Schematic build() {
            return new Schematic(this);
        }
    }
}
