package com.mentalfrostbyte.jello.schematic.format;

import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicException;
import com.mentalfrostbyte.jello.schematic.SchematicFormat;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * MCEdit / Schematica {@code .schematic} (Materials "Alpha", numeric ids from before 1.13). {@code Blocks} holds the
 * low 8 bits of each id, {@code AddBlocks} the high nibbles (two cells per byte; even cells use the low nibble),
 * {@code Data} the metadata. Cells are in {@code (y * Length + z) * Width + x} order. Ids go through the flattening
 * table and the DataFixer ({@link BlockStateReader#fromLegacy}). Mod ids (SchematicaMapping) are not supported.
 */
public final class LegacySchematicParser {
    private LegacySchematicParser() {
    }

    public static boolean matches(CompoundTag root) {
        return root.getByteArray("Blocks").isPresent() && root.getByteArray("Data").isPresent();
    }

    public static Schematic parse(CompoundTag root, String fallbackName) {
        String materials = root.getStringOr("Materials", "Alpha");
        if (!"Alpha".equals(materials)) {
            throw new SchematicException("Unsupported .schematic materials '" + materials + "' (only Alpha)");
        }
        int width = unsignedShort(root, "Width");
        int height = unsignedShort(root, "Height");
        int length = unsignedShort(root, "Length");
        byte[] blocks = root.getByteArray("Blocks").orElseThrow();
        byte[] data = root.getByteArray("Data").orElseThrow();
        byte[] add = root.getByteArray("AddBlocks").orElse(new byte[0]);
        int volume = width * height * length;
        if (blocks.length < volume || data.length < volume) {
            throw new SchematicException("Block data is truncated");
        }

        BlockStateReader reader = new BlockStateReader(0);
        Schematic.Builder builder = new Schematic.Builder(fallbackName, SchematicFormat.MCEDIT, 0, 0, 0, width, height, length)
                .dataVersion(0);
        int layer = width * length;
        for (int index = 0; index < volume; index++) {
            int id = blocks[index] & 0xFF;
            int half = index >> 1;
            if (half < add.length) {
                id |= (index & 1) == 0 ? (add[half] & 0x0F) << 8 : (add[half] & 0xF0) << 4;
            }
            if (id == 0) {
                continue;
            }
            int y = index / layer;
            int rest = index - y * layer;
            int z = rest / width;
            int x = rest - z * width;
            builder.set(x, y, z, reader.fromLegacy(id, data[index] & 0x0F));
        }
        return builder.unknownBlocks(reader.unknown()).build();
    }

    private static int unsignedShort(CompoundTag tag, String key) {
        Tag value = tag.get(key);
        int number = value == null ? 0 : value.asNumber().map(Number::intValue).orElse(0) & 0xFFFF;
        if (number <= 0) {
            throw new SchematicException("Missing or empty " + key);
        }
        return number;
    }
}
