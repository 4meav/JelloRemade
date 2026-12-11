package com.mentalfrostbyte.jello.schematic.format;

import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicException;
import com.mentalfrostbyte.jello.schematic.SchematicFormat;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Litematica {@code .litematic} (versions 4-7). Every region is read and merged into one volume; region positions are
 * relative to the placement origin and sizes may be negative (the region then extends toward negative coordinates
 * from its position). Block indices are {@code (y * sizeZ + z) * sizeX + x} from the region's minimum corner, packed
 * with {@code max(2, ceil(log2(palette)))} bits per entry, and entries may span two longs (LitematicaBitArray).
 */
public final class LitematicParser {
    private LitematicParser() {
    }

    public static boolean matches(CompoundTag root) {
        return root.get("Regions") instanceof CompoundTag;
    }

    public static Schematic parse(CompoundTag root, String fallbackName) {
        int version = root.getIntOr("Version", 0);
        if (version > 7) {
            throw new SchematicException("Litematica format version " + version + " is newer than Sigma supports (7)");
        }
        CompoundTag metadata = root.getCompoundOrEmpty("Metadata");
        BlockStateReader reader = new BlockStateReader(root.getIntOr("MinecraftDataVersion", BlockStateReader.DEFAULT_MODERN_VERSION));
        CompoundTag regions = root.getCompoundOrEmpty("Regions");
        if (regions.keySet().isEmpty()) {
            throw new SchematicException("The schematic has no regions");
        }

        List<Region> parsed = new ArrayList<>();
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (String name : regions.keySet()) {
            CompoundTag tag = regions.getCompoundOrEmpty(name);
            Region region = Region.read(name, tag);
            parsed.add(region);
            minX = Math.min(minX, region.minX);
            minY = Math.min(minY, region.minY);
            minZ = Math.min(minZ, region.minZ);
            maxX = Math.max(maxX, region.minX + region.sizeX - 1);
            maxY = Math.max(maxY, region.minY + region.sizeY - 1);
            maxZ = Math.max(maxZ, region.minZ + region.sizeZ - 1);
        }

        String name = metadata.getStringOr("Name", "");
        Schematic.Builder builder = new Schematic.Builder(name.isBlank() ? fallbackName : name, SchematicFormat.LITEMATIC,
                minX, minY, minZ, maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1)
                .author(metadata.getStringOr("Author", null))
                .regionCount(parsed.size())
                .dataVersion(reader.dataVersion());

        for (Region region : parsed) {
            int[] ids = new int[region.palette.size()];
            for (int i = 0; i < ids.length; i++) {
                BlockState state = reader.fromTag(region.palette.getCompoundOrEmpty(i));
                ids[i] = builder.id(state);
            }
            region.decode(builder, ids);
        }
        return builder.unknownBlocks(reader.unknown()).build();
    }

    private static final class Region {
        final String name;
        final int minX;
        final int minY;
        final int minZ;
        final int sizeX;
        final int sizeY;
        final int sizeZ;
        final ListTag palette;
        final long[] states;

        private Region(String name, int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ, ListTag palette, long[] states) {
            this.name = name;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
            this.palette = palette;
            this.states = states;
        }

        static Region read(String name, CompoundTag tag) {
            CompoundTag position = tag.getCompoundOrEmpty("Position");
            CompoundTag size = tag.getCompoundOrEmpty("Size");
            int px = position.getIntOr("x", 0);
            int py = position.getIntOr("y", 0);
            int pz = position.getIntOr("z", 0);
            int sx = size.getIntOr("x", 0);
            int sy = size.getIntOr("y", 0);
            int sz = size.getIntOr("z", 0);
            if (sx == 0 || sy == 0 || sz == 0) {
                throw new SchematicException("Region '" + name + "' is empty");
            }
            ListTag palette = tag.getListOrEmpty("BlockStatePalette");
            if (palette.isEmpty()) {
                throw new SchematicException("Region '" + name + "' has no block palette");
            }
            long[] states = tag.getLongArray("BlockStates").orElseThrow(() -> new SchematicException("Region '" + name + "' has no BlockStates"));
            return new Region(name, minCorner(px, sx), minCorner(py, sy), minCorner(pz, sz), Math.abs(sx), Math.abs(sy), Math.abs(sz), palette, states);
        }

        /** Litematica: a negative size extends from the position toward negative coordinates, the position included. */
        static int minCorner(int position, int size) {
            return size < 0 ? position + size + 1 : position;
        }

        void decode(Schematic.Builder builder, int[] ids) {
            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(this.palette.size() - 1));
            long volume = (long) this.sizeX * this.sizeY * this.sizeZ;
            if ((volume * bits + 63) / 64 > this.states.length) {
                throw new SchematicException("Region '" + this.name + "' block data is truncated");
            }
            long mask = (1L << bits) - 1L;
            int layer = this.sizeX * this.sizeZ;
            for (long index = 0; index < volume; index++) {
                int value = bitArrayGet(this.states, index, bits, mask);
                if (value >= ids.length) {
                    throw new SchematicException("Region '" + this.name + "' uses palette entry " + value + " of " + ids.length);
                }
                if (ids[value] == 0) {
                    // Air (builder id 0) is the default; skipping it keeps an earlier region's blocks where regions overlap.
                    continue;
                }
                int y = (int) (index / layer);
                int rest = (int) (index - (long) y * layer);
                int z = rest / this.sizeX;
                int x = rest - z * this.sizeX;
                builder.setId(this.minX + x, this.minY + y, this.minZ + z, ids[value]);
            }
        }
    }

    /** LitematicaBitArray.getAt: entries are packed back to back and may straddle two longs. */
    static int bitArrayGet(long[] data, long index, int bits, long mask) {
        long startOffset = index * bits;
        int startCell = (int) (startOffset >> 6);
        int endCell = (int) ((index + 1L) * bits - 1L >> 6);
        int startBit = (int) (startOffset & 63L);
        if (startCell == endCell) {
            return (int) (data[startCell] >>> startBit & mask);
        }
        int endOffset = 64 - startBit;
        return (int) ((data[startCell] >>> startBit | data[endCell] << endOffset) & mask);
    }
}
