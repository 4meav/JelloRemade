package com.mentalfrostbyte.jello.schematic.format;

import com.mentalfrostbyte.jello.schematic.Schematic;
import com.mentalfrostbyte.jello.schematic.SchematicException;
import com.mentalfrostbyte.jello.schematic.SchematicFormat;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.block.Blocks;

/**
 * Vanilla structure block files ({@code .nbt}). Older files are upgraded as a whole with
 * {@link DataFixTypes#STRUCTURE}, exactly as the game loads them. The first palette is used when the file has several
 * ({@code palettes}, shipwrecks). Cells the file does not list are structure void (not part of the schematic).
 */
public final class StructureParser {
    private StructureParser() {
    }

    public static boolean matches(CompoundTag root) {
        return root.contains("size") && root.contains("blocks") && (root.contains("palette") || root.contains("palettes"));
    }

    public static Schematic parse(CompoundTag root, String fallbackName) {
        int dataVersion = NbtUtils.getDataVersion(root, 500);
        int current = BlockStateReader.currentDataVersion();
        CompoundTag tag = dataVersion < current ? DataFixTypes.STRUCTURE.update(DataFixers.getDataFixer(), root, dataVersion, current) : root;
        // Fixed above as a whole; the reader must not fix again.
        BlockStateReader reader = new BlockStateReader(current);

        ListTag size = tag.getListOrEmpty("size");
        int sizeX = size.getIntOr(0, 0);
        int sizeY = size.getIntOr(1, 0);
        int sizeZ = size.getIntOr(2, 0);
        ListTag palette = tag.contains("palettes") ? tag.getListOrEmpty("palettes").getListOrEmpty(0) : tag.getListOrEmpty("palette");
        if (palette.isEmpty()) {
            throw new SchematicException("The structure has no block palette");
        }

        Schematic.Builder builder = new Schematic.Builder(fallbackName, SchematicFormat.STRUCTURE, 0, 0, 0, sizeX, sizeY, sizeZ)
                .author(tag.getStringOr("author", null))
                .dataVersion(dataVersion);
        builder.fill(Blocks.STRUCTURE_VOID.defaultBlockState());
        int[] ids = new int[palette.size()];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = builder.id(reader.fromTag(palette.getCompoundOrEmpty(i)));
        }

        ListTag blocks = tag.getListOrEmpty("blocks");
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag block = blocks.getCompoundOrEmpty(i);
            ListTag pos = block.getListOrEmpty("pos");
            int state = block.getIntOr("state", -1);
            if (pos.size() != 3 || state < 0 || state >= ids.length) {
                throw new SchematicException("Bad block entry " + i);
            }
            builder.setId(pos.getIntOr(0, 0), pos.getIntOr(1, 0), pos.getIntOr(2, 0), ids[state]);
        }
        return builder.unknownBlocks(reader.unknown()).build();
    }
}
