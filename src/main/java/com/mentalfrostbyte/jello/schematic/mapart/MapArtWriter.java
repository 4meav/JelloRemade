package com.mentalfrostbyte.jello.schematic.mapart;

import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Writes a picture's blocks as a flat floor in a Sponge version 2 schematic, north at the top of the picture. */
public final class MapArtWriter {
    private MapArtWriter() {
    }

    /**
     * @param cells  palette index per block, row by row from the north, -1 for nothing
     * @param width  blocks west to east
     * @param length blocks north to south
     */
    public static void write(Path file, String name, int[] cells, int width, int length, List<MapArtPalette.Entry> palette)
            throws IOException {
        CompoundTag states = new CompoundTag();
        states.putInt("minecraft:air", 0);
        for (int i = 0; i < palette.size(); i++) {
            states.putInt(palette.get(i).state(), i + 1);
        }
        ByteArrayOutputStream data = new ByteArrayOutputStream(cells.length);
        for (int cell : cells) {
            int value = cell + 1;
            while (value >= 0x80) {
                data.write(value & 0x7F | 0x80);
                value >>>= 7;
            }
            data.write(value);
        }
        CompoundTag metadata = new CompoundTag();
        metadata.putString("Name", name);
        CompoundTag root = new CompoundTag();
        root.putInt("Version", 2);
        root.putInt("DataVersion", SharedConstants.getCurrentVersion().dataVersion().version());
        root.putShort("Width", (short) width);
        root.putShort("Height", (short) 1);
        root.putShort("Length", (short) length);
        root.putInt("PaletteMax", palette.size() + 1);
        root.put("Palette", states);
        root.putByteArray("BlockData", data.toByteArray());
        root.put("Metadata", metadata);
        Files.createDirectories(file.getParent());
        NbtIo.writeCompressed(root, file);
    }
}
