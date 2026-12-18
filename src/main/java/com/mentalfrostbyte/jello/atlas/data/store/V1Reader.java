package com.mentalfrostbyte.jello.atlas.data.store;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import org.jspecify.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.InflaterInputStream;
import java.util.zip.ZipException;

/**
 * Reads Atlas map format 1 ({@code <dimension>/r.X.Z.bin} and the world's {@code biomes.txt}), which Jello 6.0 beta 4
 * and older write. Never writes. Pure Java.
 */
public final class V1Reader {
    public static final String SUFFIX = ".bin";
    private static final int MAGIC = 0x4A41544C;
    private static final int VERSION = 1;
    private static final int CHUNKS = 1024;

    private V1Reader() {
    }

    /** What a v1 read found. */
    public enum Status {
        MISSING,
        OK,
        /** Not a v1 region of a known version: left alone. */
        UNKNOWN,
        /** Readable up to some point only. {@link Region#chunks} holds what came before the damage. */
        DAMAGED
    }

    /** A v1 region: chunks in region order ({@code x + z * 32}), biome ids into the world's {@code biomes.txt}. */
    public record Region(Status status, ChunkData[] chunks, long size, long modified, @Nullable String problem) {
        public int count() {
            int n = 0;
            for (ChunkData c : this.chunks) {
                if (c != null) {
                    n++;
                }
            }
            return n;
        }
    }

    public static Path file(Path dimensionDir, int rx, int rz) {
        return dimensionDir.resolve("r." + rx + "." + rz + SUFFIX);
    }

    /** Region coordinates from a file name {@code r.X.Z.bin}, or null. */
    public static int @Nullable [] coords(String fileName) {
        if (!fileName.startsWith("r.") || !fileName.endsWith(SUFFIX)) {
            return null;
        }
        String[] parts = fileName.substring(2, fileName.length() - SUFFIX.length()).split("\\.");
        if (parts.length != 2) {
            return null;
        }
        try {
            return new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1])};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The 1024 presence bits of a v1 region from its 136-byte header, or null when it isn't a v1 region. */
    public static long @Nullable [] presence(Path file) {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), 160))) {
            if (in.readInt() != MAGIC || in.readInt() != VERSION) {
                return null;
            }
            long[] bits = new long[16];
            for (int i = 0; i < 16; i++) {
                bits[i] = in.readLong();
            }
            return bits;
        } catch (IOException e) {
            return null;
        }
    }

    /** Reads a whole v1 region. Never throws. */
    public static Region read(Path file) {
        ChunkData[] chunks = new ChunkData[CHUNKS];
        long size;
        long modified;
        try {
            size = Files.size(file);
            modified = Files.getLastModifiedTime(file).toMillis();
        } catch (NoSuchFileException e) {
            return new Region(Status.MISSING, chunks, 0, 0, null);
        } catch (IOException e) {
            return new Region(Status.DAMAGED, chunks, 0, 0, e.getMessage());
        }
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(file), 65536)) {
            DataInputStream header = new DataInputStream(raw);
            if (header.readInt() != MAGIC || header.readInt() != VERSION) {
                return new Region(Status.UNKNOWN, chunks, size, modified, "not a v1 region");
            }
            long[] bits = new long[16];
            for (int i = 0; i < 16; i++) {
                bits[i] = header.readLong();
            }
            DataInputStream in = new DataInputStream(new BufferedInputStream(new InflaterInputStream(raw), 65536));
            try {
                for (int i = 0; i < CHUNKS; i++) {
                    if ((bits[i >>> 6] >>> (i & 63) & 1L) != 0L) {
                        chunks[i] = ChunkData.read(in);
                    }
                }
            } catch (EOFException | ZipException e) {
                return new Region(Status.DAMAGED, chunks, size, modified, "cut short or damaged: " + e.getMessage());
            } catch (IOException e) {
                return new Region(Status.DAMAGED, chunks, size, modified, e.getMessage());
            }
            return new Region(Status.OK, chunks, size, modified, null);
        } catch (EOFException e) {
            return new Region(Status.UNKNOWN, chunks, size, modified, "header cut short");
        } catch (IOException | RuntimeException e) {
            return new Region(Status.DAMAGED, chunks, size, modified, String.valueOf(e.getMessage()));
        }
    }

    /** The world's v1 biome table ({@code biomes.txt}: the line number is the id), or an empty list. */
    public static List<String> biomes(Path worldDir) {
        Path file = worldDir.resolve("biomes.txt");
        try {
            return Files.exists(file) ? Files.readAllLines(file, StandardCharsets.UTF_8) : List.of();
        } catch (IOException e) {
            return List.of();
        }
    }
}
