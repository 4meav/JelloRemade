package com.mentalfrostbyte.jello.schematic.format;

import com.mentalfrostbyte.jello.schematic.Schematic;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.IntUnaryOperator;

/** Writes a Sponge version 2 schematic, which {@link SpongeParser}, WorldEdit and Litematica read. */
public final class SpongeWriter {
    private SpongeWriter() {
    }

    /** {@code schematic} with every cell, air and structure void included. */
    public static void write(Path file, Schematic schematic) throws IOException {
        int width = schematic.sizeX();
        int length = schematic.sizeZ();
        write(file, schematic.name(), width, schematic.sizeY(), length,
                schematic.palette().stream().map(BlockStateParser::serialize).toList(),
                cell -> schematic.paletteIndex(schematic.minX() + cell % width, schematic.minY() + cell / (width * length),
                        schematic.minZ() + cell / width % length));
    }

    /**
     * @param palette block states as text ({@code minecraft:oak_log[axis=x]}), by index
     * @param cells   palette index of each cell: x first, then z, then y
     */
    public static void write(Path file, String name, int width, int height, int length, List<String> palette, IntUnaryOperator cells)
            throws IOException {
        CompoundTag states = new CompoundTag();
        for (int i = 0; i < palette.size(); i++) {
            states.putInt(palette.get(i), i);
        }
        int volume = width * height * length;
        ByteArrayOutputStream data = new ByteArrayOutputStream(volume);
        for (int cell = 0; cell < volume; cell++) {
            int value = cells.applyAsInt(cell);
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
        root.putShort("Height", (short) height);
        root.putShort("Length", (short) length);
        root.putInt("PaletteMax", palette.size());
        root.put("Palette", states);
        root.putByteArray("BlockData", data.toByteArray());
        root.put("Metadata", metadata);
        Files.createDirectories(file.getParent());
        NbtIo.writeCompressed(root, file);
    }
}
