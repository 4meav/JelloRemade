package com.mentalfrostbyte.jello.schematic.format;

import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicException;
import com.mentalfrostbyte.jello.schematic.SchematicFormat;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * Sponge schematic, versions 1-3 ({@code .schem}, WorldEdit 7+). v3 nests everything in a {@code Schematic} compound
 * and keeps blocks under {@code Blocks: {Palette, Data}}; v1/v2 keep {@code Palette} and {@code BlockData} at the top.
 * Palette keys are flat state strings; block data is a varint per cell in {@code x + z * Width + y * Width * Length}
 * order. The paste offset is ignored: the minimum corner is local (0, 0, 0), as Baritone and Litematica place it.
 */
public final class SpongeParser {
    private SpongeParser() {
    }

    /** The compound holding Version/Width/...: the root (v1/v2) or {@code root.Schematic} (v3). */
    public static CompoundTag body(CompoundTag root) {
        if (root.get("Schematic") instanceof CompoundTag nested && nested.contains("Version")) {
            return nested;
        }
        return root;
    }

    public static boolean matches(CompoundTag root) {
        CompoundTag body = body(root);
        return body.contains("Version") && body.contains("Width") && (body.contains("BlockData") || body.get("Blocks") instanceof CompoundTag);
    }

    public static Schematic parse(CompoundTag root, String fallbackName) {
        CompoundTag body = body(root);
        int version = body.getIntOr("Version", 1);
        if (version > 3) {
            throw new SchematicException("Sponge schematic version " + version + " is newer than Sigma supports (3)");
        }
        int width = unsignedShort(body, "Width");
        int height = unsignedShort(body, "Height");
        int length = unsignedShort(body, "Length");
        BlockStateReader reader = new BlockStateReader(body.getIntOr("DataVersion", BlockStateReader.DEFAULT_MODERN_VERSION));

        CompoundTag palette;
        byte[] data;
        if (version >= 3) {
            CompoundTag blocks = body.getCompoundOrEmpty("Blocks");
            palette = blocks.getCompoundOrEmpty("Palette");
            data = blocks.getByteArray("Data").orElseThrow(() -> new SchematicException("No block data"));
        } else {
            palette = body.getCompoundOrEmpty("Palette");
            data = body.getByteArray("BlockData").orElseThrow(() -> new SchematicException("No block data"));
        }
        if (palette.keySet().isEmpty()) {
            throw new SchematicException("The schematic has no block palette");
        }

        String name = body.getCompoundOrEmpty("Metadata").getStringOr("Name", "");
        Schematic.Builder builder = new Schematic.Builder(name.isBlank() ? fallbackName : name, SchematicFormat.SPONGE, 0, 0, 0, width, height, length)
                .author(body.getCompoundOrEmpty("Metadata").getStringOr("Author", null))
                .dataVersion(reader.dataVersion());

        int paletteMax = 0;
        for (String key : palette.keySet()) {
            paletteMax = Math.max(paletteMax, palette.getIntOr(key, 0));
        }
        int[] ids = new int[paletteMax + 1];
        for (String key : palette.keySet()) {
            ids[palette.getIntOr(key, 0)] = builder.id(reader.fromString(key));
        }

        int cell = 0;
        int position = 0;
        int volume = width * height * length;
        int layer = width * length;
        while (cell < volume) {
            if (position >= data.length) {
                throw new SchematicException("Block data is truncated (" + cell + " of " + volume + " cells)");
            }
            int value = 0;
            int shift = 0;
            byte b;
            do {
                if (position >= data.length || shift > 28) {
                    throw new SchematicException("Bad varint in block data at cell " + cell);
                }
                b = data[position++];
                value |= (b & 0x7F) << shift;
                shift += 7;
            } while ((b & 0x80) != 0);
            if (value < 0 || value >= ids.length) {
                throw new SchematicException("Block data uses palette entry " + value + " of " + ids.length);
            }
            int y = cell / layer;
            int rest = cell - y * layer;
            int z = rest / width;
            int x = rest - z * width;
            if (ids[value] != 0) {
                builder.setId(x, y, z, ids[value]);
            }
            cell++;
        }
        return builder.unknownBlocks(reader.unknown()).build();
    }

    private static int unsignedShort(CompoundTag tag, String key) {
        Tag value = tag.get(key);
        int number = value == null ? 0 : value.asNumber().map(Number::intValue).orElse(0);
        if (value != null && value.getId() == Tag.TAG_SHORT) {
            number &= 0xFFFF;
        }
        if (number <= 0) {
            throw new SchematicException("Missing or empty " + key);
        }
        return number;
    }
}
