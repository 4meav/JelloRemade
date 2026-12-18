package com.mentalfrostbyte.jello.atlas.data.store;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * An Atlas map region file, format 2: {@code <dimension>/r.<rx>.<rz>.jatl}, 32×32 chunks kept as 16 tiles of 8×8
 * chunks. Each tile has its own surface and slice record and the region has one overview record, so a reader loads only
 * what it draws and a writer copies unchanged records as they are. Big-endian. Pure Java.
 *
 * <pre>
 * Header
 *   u32 magic 'JATL'     u16 format = 2      u16 header length (through the header CRC)
 *   i32 rx, rz           u64 written at (ms) u8 tileShift = 3      u8 flags
 *   u16 N, N x (u8 length, UTF-8)            the region's biome table
 *   16 x tile: u64 presence, u64 slicePresence, surface ref, slice ref
 *   overview ref, u8 rendererVersion
 *   u32 CRC32C of everything above
 * Records (ref = u32 offset, u32 length, u32 CRC32C of the stored bytes, u8 codec)
 * </pre>
 *
 * A header that fails its check is never written over: the store sets the file aside. A record that fails its check
 * reads as unexplored, and its bytes are copied unchanged into the next write. A file of a newer format is read-only.
 */
public final class RegionFile {
    public static final int MAGIC = 0x4A41544C; // "JATL"
    public static final int FORMAT = 2;
    public static final String SUFFIX = ".jatl";
    public static final int TILE_SHIFT = 3;
    private static final int REF_BYTES = 13;
    private static final int FIXED_START = 26;
    private static final int MAX_HEADER = 0xFFFF;

    private RegionFile() {
    }

    /** The file of region ({@code rx}, {@code rz}) in a dimension folder. */
    public static Path file(Path dimensionDir, int rx, int rz) {
        return dimensionDir.resolve("r." + rx + "." + rz + SUFFIX);
    }

    /** Region coordinates from a file name {@code r.X.Z.jatl}, or null. */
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

    // ------------------------------------------------------------------------------------------------ model

    /** Where a record sits in the file. A length of 0 means there is no record. */
    public record Ref(long offset, int length, int crc, int codec) {
        public static final Ref NONE = new Ref(0, 0, 0, 0);

        public boolean present() {
            return this.length > 0;
        }
    }

    /** A record ready to write: its stored bytes, their CRC and codec. Copied records keep their CRC as read. */
    public record Blob(byte[] stored, int crc, int codec) {
        /** Compresses a raw record. */
        public static Blob pack(byte[] raw) {
            byte[] stored = RegionCodec.deflate(raw, RegionCodec.LEVEL);
            return new Blob(stored, RegionCodec.crc(stored), RegionCodec.CODEC_DEFLATE);
        }
    }

    /** Everything in a header. */
    public static final class Header {
        public int format = FORMAT;
        public int rx;
        public int rz;
        public long writtenAt;
        public int tileShift = TILE_SHIFT;
        public int flags;
        public final List<String> biomes = new ArrayList<>();
        public final long[] presence = new long[RegionCodec.TILES];
        public final long[] slicePresence = new long[RegionCodec.TILES];
        public final Ref[] surface = new Ref[RegionCodec.TILES];
        public final Ref[] slices = new Ref[RegionCodec.TILES];
        public Ref overview = Ref.NONE;
        public int rendererVersion;

        public Header() {
            java.util.Arrays.fill(this.surface, Ref.NONE);
            java.util.Arrays.fill(this.slices, Ref.NONE);
        }

        /** The 1024 presence bits of the region in chunk order ({@code x + z * 32}), as 16 longs. */
        public long[] regionPresence() {
            long[] bits = new long[16];
            for (int tile = 0; tile < RegionCodec.TILES; tile++) {
                long p = this.presence[tile];
                while (p != 0) {
                    int i = Long.numberOfTrailingZeros(p);
                    p &= p - 1;
                    int c = RegionCodec.regionChunk(tile, i);
                    bits[c >>> 6] |= 1L << (c & 63);
                }
            }
            return bits;
        }

        public int chunkCount() {
            int n = 0;
            for (long p : this.presence) {
                n += Long.bitCount(p);
            }
            return n;
        }
    }

    /** What reading a file found. */
    public enum Status {
        /** No file. */
        MISSING,
        OK,
        /** Made by a newer Jello: read-only. The header is filled when its layout could still be read. */
        NEWER,
        /** The header can't be read; the file is (or should be) set aside. */
        DAMAGED,
        /** The file exists but could not be opened (in use): try again later; it is not damaged. */
        UNAVAILABLE
    }

    /** The bad header of a file that is not an Atlas region of a known layout. */
    public static final class DamagedException extends IOException {
        DamagedException(String message) {
            super(message);
        }

        DamagedException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** A record whose bytes fail their check: its tile reads as unexplored. */
    public static final class BadRecordException extends IOException {
        BadRecordException(String message) {
            super(message);
        }

        BadRecordException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** Refused: the file on disk was made by a newer Jello. */
    public static final class NewerFileException extends IOException {
        NewerFileException(String message) {
            super(message);
        }
    }

    // ------------------------------------------------------------------------------------------------ reading

    /** The result of opening a region file: its status and header. Closing it closes the file. */
    public static final class Reader implements AutoCloseable {
        public final Path file;
        public final Status status;
        public final @Nullable Header header;
        public final long size;
        /** Why it is damaged, for the log. */
        public final @Nullable String problem;
        private final @Nullable FileChannel channel;

        private Reader(Path file, Status status, @Nullable Header header, long size, @Nullable String problem,
                       @Nullable FileChannel channel) {
            this.file = file;
            this.status = status;
            this.header = header;
            this.size = size;
            this.problem = problem;
            this.channel = channel;
        }

        /** True when tiles can be read (OK, or NEWER with a readable header). */
        public boolean readable() {
            return this.header != null && this.channel != null;
        }

        /** The stored bytes of a record as they are (no check), for copying into the next write. */
        public byte[] stored(Ref ref) throws IOException {
            if (!ref.present() || this.channel == null) {
                return new byte[0];
            }
            if (ref.offset() < 0 || ref.offset() + ref.length() > this.size) {
                throw new BadRecordException("record runs past the end of the file");
            }
            ByteBuffer buffer = ByteBuffer.allocate(ref.length());
            long position = ref.offset();
            while (buffer.hasRemaining()) {
                int n = this.channel.read(buffer, position);
                if (n < 0) {
                    throw new BadRecordException("record runs past the end of the file");
                }
                position += n;
            }
            return buffer.array();
        }

        /** The stored record as a {@link Blob} to copy, with its CRC as read; null when there is none or it can't be read. */
        public @Nullable Blob copy(Ref ref) {
            if (!ref.present()) {
                return null;
            }
            try {
                return new Blob(this.stored(ref), ref.crc(), ref.codec());
            } catch (IOException e) {
                return null;
            }
        }

        /** A record checked and decompressed, or null when there is none. */
        public byte @Nullable [] raw(Ref ref, int max) throws IOException {
            if (!ref.present()) {
                return null;
            }
            byte[] stored = this.stored(ref);
            if (RegionCodec.crc(stored) != ref.crc()) {
                throw new BadRecordException("record check failed");
            }
            try {
                return RegionCodec.unpack(stored, ref.codec(), max);
            } catch (IOException e) {
                throw new BadRecordException(e.getMessage(), e);
            }
        }

        /** Tile {@code tile}'s chunks without slices (null where unexplored), or null when it has no surface record. */
        public ChunkData @Nullable [] surface(int tile, IntUnaryOperator localToBiome) throws IOException {
            if (this.header == null) {
                return null;
            }
            byte[] raw = this.raw(this.header.surface[tile], RegionCodec.maxSurfaceBytes());
            if (raw == null) {
                return null;
            }
            try {
                return RegionCodec.decodeSurface(raw, localToBiome);
            } catch (IOException e) {
                throw new BadRecordException(e.getMessage(), e);
            }
        }

        /** Tile {@code tile}'s unpacked slice masks (null entries for chunks without), or null when it has no slice record. */
        public long @Nullable [][] slices(int tile) throws IOException {
            if (this.header == null) {
                return null;
            }
            byte[] raw = this.raw(this.header.slices[tile], SliceCodec.maxBytes());
            if (raw == null) {
                return null;
            }
            try {
                return SliceCodec.decode(raw);
            } catch (IOException e) {
                throw new BadRecordException(e.getMessage(), e);
            }
        }

        public OverviewCodec.@Nullable Overview overview() throws IOException {
            if (this.header == null) {
                return null;
            }
            byte[] raw = this.raw(this.header.overview, OverviewCodec.maxBytes());
            if (raw == null) {
                return null;
            }
            try {
                return OverviewCodec.decode(raw);
            } catch (IOException e) {
                throw new BadRecordException(e.getMessage(), e);
            }
        }

        @Override
        public void close() {
            if (this.channel != null) {
                try {
                    this.channel.close();
                } catch (IOException ignored) {
                    // read-only channel: nothing to lose
                }
            }
        }
    }

    /** Opens a region file for reading. Never throws: problems come back as the status. */
    public static Reader open(Path file) {
        FileChannel channel;
        long size;
        try {
            channel = FileChannel.open(file, StandardOpenOption.READ);
            size = channel.size();
        } catch (NoSuchFileException e) {
            return new Reader(file, Status.MISSING, null, 0, null, null);
        } catch (IOException e) {
            if (!Files.exists(file)) {
                return new Reader(file, Status.MISSING, null, 0, null, null);
            }
            // exists but can't be opened (locked): neither damaged nor readable; the caller retries later
            return new Reader(file, Status.UNAVAILABLE, null, 0, "could not open: " + e.getMessage(), null);
        }
        try {
            ByteBuffer start = ByteBuffer.allocate(8);
            readFully(channel, start, 0);
            start.flip();
            if (start.remaining() < 8 || start.getInt() != MAGIC) {
                channel.close();
                return new Reader(file, Status.DAMAGED, null, size, "not an Atlas region file", null);
            }
            int format = start.getShort() & 0xFFFF;
            int length = start.getShort() & 0xFFFF;
            if (length < FIXED_START + 4 || length > size) {
                channel.close();
                return new Reader(file, format > FORMAT ? Status.NEWER : Status.DAMAGED, null, size,
                        "header length " + length + " of a " + size + " byte file", null);
            }
            ByteBuffer bytes = ByteBuffer.allocate(length);
            readFully(channel, bytes, 0);
            Header header;
            try {
                header = parseHeader(bytes.array(), length);
            } catch (DamagedException e) {
                channel.close();
                return new Reader(file, format > FORMAT ? Status.NEWER : Status.DAMAGED, null, size, e.getMessage(), null);
            }
            if (format > FORMAT) {
                return new Reader(file, Status.NEWER, header, size, null, channel);
            }
            if (format < FORMAT) {
                channel.close();
                return new Reader(file, Status.DAMAGED, null, size, "format " + format, null);
            }
            return new Reader(file, Status.OK, header, size, null, channel);
        } catch (IOException e) {
            try {
                channel.close();
            } catch (IOException ignored) {
                // already failing
            }
            return new Reader(file, Status.UNAVAILABLE, null, size, e.getMessage(), null);
        }
    }

    private static void readFully(FileChannel channel, ByteBuffer buffer, long position) throws IOException {
        while (buffer.hasRemaining()) {
            int n = channel.read(buffer, position);
            if (n < 0) {
                break;
            }
            position += n;
        }
    }

    /** Parses and checks a header of {@code length} bytes. Fields a newer format adds after the known ones are skipped. */
    static Header parseHeader(byte[] bytes, int length) throws DamagedException {
        int stored = ByteBuffer.wrap(bytes, length - 4, 4).getInt();
        if (RegionCodec.crc(bytes, 0, length - 4) != stored) {
            throw new DamagedException("header check failed");
        }
        try {
            ByteBuffer in = ByteBuffer.wrap(bytes, 0, length - 4);
            Header h = new Header();
            in.getInt();
            h.format = in.getShort() & 0xFFFF;
            in.getShort();
            h.rx = in.getInt();
            h.rz = in.getInt();
            h.writtenAt = in.getLong();
            h.tileShift = in.get() & 0xFF;
            h.flags = in.get() & 0xFF;
            if (h.tileShift != TILE_SHIFT) {
                throw new DamagedException("tile size " + h.tileShift);
            }
            int names = in.getShort() & 0xFFFF;
            for (int i = 0; i < names; i++) {
                byte[] name = new byte[in.get() & 0xFF];
                in.get(name);
                h.biomes.add(new String(name, StandardCharsets.UTF_8));
            }
            for (int t = 0; t < RegionCodec.TILES; t++) {
                h.presence[t] = in.getLong();
                h.slicePresence[t] = in.getLong();
                h.surface[t] = getRef(in);
                h.slices[t] = getRef(in);
            }
            h.overview = getRef(in);
            h.rendererVersion = in.get() & 0xFF;
            return h;
        } catch (BufferUnderflowException e) {
            throw new DamagedException("header is cut short", e);
        }
    }

    private static Ref getRef(ByteBuffer in) {
        long offset = in.getInt() & 0xFFFFFFFFL;
        int length = in.getInt();
        int crc = in.getInt();
        int codec = in.get() & 0xFF;
        return length <= 0 ? Ref.NONE : new Ref(offset, length, crc, codec);
    }

    /** The format number of a file on disk without reading the rest: -1 when missing, 0 when not an Atlas region. */
    public static int peekFormat(Path file) {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            ByteBuffer start = ByteBuffer.allocate(6);
            readFully(channel, start, 0);
            start.flip();
            if (start.remaining() < 6 || start.getInt() != MAGIC) {
                return 0;
            }
            return start.getShort() & 0xFFFF;
        } catch (NoSuchFileException e) {
            return -1;
        } catch (IOException e) {
            return Files.exists(file) ? 0 : -1;
        }
    }

    // ------------------------------------------------------------------------------------------------ writing

    /**
     * Writes a whole region crash-safe: header fields from {@code meta} (rx, rz, biomes, presence, slicePresence,
     * rendererVersion), the given records, {@code writtenAt = now}. A file of a newer format is never replaced; a file
     * whose header can't be read is set aside first. Returns the bytes written.
     */
    public static long write(Path file, Header meta, @Nullable Blob[] surface, @Nullable Blob[] slices,
                             @Nullable Blob overview, long now) throws IOException {
        int existing = peekFormat(file);
        if (existing > FORMAT) {
            throw new NewerFileException(file.getFileName() + " was made by a newer Jello");
        }
        boolean damaged = existing == 0 || existing > 0 && existing < FORMAT;
        if (existing == FORMAT) {
            try (Reader reader = open(file)) {
                damaged = reader.status == Status.DAMAGED;
                if (reader.status == Status.UNAVAILABLE) {
                    throw new IOException(file.getFileName() + " is in use");
                }
            }
        }
        if (damaged && AtomicFiles.setAside(file, now) == null) {
            throw new IOException("could not set " + file.getFileName() + " aside");
        }
        byte[][] parts = layout(meta, surface, slices, overview, now);
        AtomicFiles.write(file, parts);
        long total = 0;
        for (byte[] part : parts) {
            total += part.length;
        }
        return total;
    }

    /** The header and records of a region file, in file order. */
    static byte[][] layout(Header meta, @Nullable Blob[] surface, @Nullable Blob[] slices, @Nullable Blob overview, long now)
            throws IOException {
        byte[][] names = new byte[meta.biomes.size()][];
        int headerLength = FIXED_START + 2;
        for (int i = 0; i < names.length; i++) {
            byte[] name = meta.biomes.get(i).getBytes(StandardCharsets.UTF_8);
            names[i] = name.length > 255 ? java.util.Arrays.copyOf(name, 255) : name;
            headerLength += 1 + names[i].length;
        }
        headerLength += RegionCodec.TILES * (16 + 2 * REF_BYTES) + REF_BYTES + 1 + 4;
        if (headerLength > MAX_HEADER || names.length > 0xFFFF) {
            throw new IOException("region header too large (" + names.length + " biomes)");
        }
        List<byte[]> parts = new ArrayList<>();
        parts.add(null);
        long offset = headerLength;
        Ref[] surfaceRefs = new Ref[RegionCodec.TILES];
        Ref[] sliceRefs = new Ref[RegionCodec.TILES];
        for (int t = 0; t < RegionCodec.TILES; t++) {
            Blob s = surface[t];
            if (s != null && s.stored().length > 0 && meta.presence[t] != 0) {
                surfaceRefs[t] = new Ref(offset, s.stored().length, s.crc(), s.codec());
                parts.add(s.stored());
                offset += s.stored().length;
            } else {
                surfaceRefs[t] = Ref.NONE;
            }
        }
        for (int t = 0; t < RegionCodec.TILES; t++) {
            Blob s = slices[t];
            if (s != null && s.stored().length > 0 && meta.slicePresence[t] != 0) {
                sliceRefs[t] = new Ref(offset, s.stored().length, s.crc(), s.codec());
                parts.add(s.stored());
                offset += s.stored().length;
            } else {
                sliceRefs[t] = Ref.NONE;
            }
        }
        Ref overviewRef = Ref.NONE;
        if (overview != null && overview.stored().length > 0) {
            overviewRef = new Ref(offset, overview.stored().length, overview.crc(), overview.codec());
            parts.add(overview.stored());
            offset += overview.stored().length;
        }
        if (offset > 0xFFFFFFFFL) {
            throw new IOException("region file too large");
        }
        ByteBuffer h = ByteBuffer.allocate(headerLength);
        h.putInt(MAGIC);
        h.putShort((short) FORMAT);
        h.putShort((short) headerLength);
        h.putInt(meta.rx);
        h.putInt(meta.rz);
        h.putLong(now);
        h.put((byte) TILE_SHIFT);
        h.put((byte) meta.flags);
        h.putShort((short) names.length);
        for (byte[] name : names) {
            h.put((byte) name.length);
            h.put(name);
        }
        for (int t = 0; t < RegionCodec.TILES; t++) {
            boolean surfaceKept = surfaceRefs[t].present();
            h.putLong(surfaceKept ? meta.presence[t] : 0);
            h.putLong(sliceRefs[t].present() ? meta.slicePresence[t] : 0);
            putRef(h, surfaceRefs[t]);
            putRef(h, sliceRefs[t]);
        }
        putRef(h, overviewRef);
        h.put((byte) meta.rendererVersion);
        h.putInt(RegionCodec.crc(h.array(), 0, headerLength - 4));
        parts.set(0, h.array());
        return parts.toArray(new byte[0][]);
    }

    private static void putRef(ByteBuffer out, Ref ref) {
        out.putInt((int) ref.offset());
        out.putInt(ref.length());
        out.putInt(ref.crc());
        out.put((byte) ref.codec());
    }
}
