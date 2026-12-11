package com.mentalfrostbyte.jello.schematic;

import com.mentalfrostbyte.jello.schematic.format.LegacySchematicParser;
import com.mentalfrostbyte.jello.schematic.format.LitematicParser;
import com.mentalfrostbyte.jello.schematic.format.SpongeParser;
import com.mentalfrostbyte.jello.schematic.format.StructureParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;

/**
 * Reads a schematic file with Minecraft's NBT IO (gzip or plain) and hands it to the parser for its format. The
 * format is detected from the content, so a Sponge file named {@code .schematic} still loads.
 */
public final class SchematicLoader {
    /** Largest volume Sigma will load (about 64 M cells, 256 x 384 x 680). */
    public static final long MAX_VOLUME = 64L * 1024L * 1024L;

    private SchematicLoader() {
    }

    public static Schematic load(Path file) throws IOException {
        String fileName = file.getFileName().toString();
        return parse(read(file), SchematicFormat.stripExtension(fileName));
    }

    /** The root compound, gzip-compressed or not. */
    public static CompoundTag read(Path file) throws IOException {
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(file))) {
            raw.mark(2);
            int b0 = raw.read();
            int b1 = raw.read();
            raw.reset();
            boolean gzip = b0 == (GZIPInputStream.GZIP_MAGIC & 0xFF) && b1 == (GZIPInputStream.GZIP_MAGIC >> 8 & 0xFF);
            if (gzip) {
                return NbtIo.readCompressed(raw, NbtAccounter.unlimitedHeap());
            }
            return NbtIo.read(new java.io.DataInputStream(raw), NbtAccounter.unlimitedHeap());
        }
    }

    /** Parses a root compound of any supported format. */
    public static Schematic parse(CompoundTag root, String fallbackName) {
        try {
            if (LitematicParser.matches(root)) {
                return LitematicParser.parse(root, fallbackName);
            }
            if (SpongeParser.matches(root)) {
                return SpongeParser.parse(root, fallbackName);
            }
            if (StructureParser.matches(root)) {
                return StructureParser.parse(root, fallbackName);
            }
            if (LegacySchematicParser.matches(root)) {
                return LegacySchematicParser.parse(root, fallbackName);
            }
        } catch (SchematicException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new SchematicException("Corrupt schematic: " + e.getMessage(), e);
        }
        throw new SchematicException("Not a Litematica, Sponge, structure or MCEdit schematic");
    }
}
