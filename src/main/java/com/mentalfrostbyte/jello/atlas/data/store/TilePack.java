package com.mentalfrostbyte.jello.atlas.data.store;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The timeline's tile pack, {@code timeline/tiles.jatp}: the surface of 8×8-chunk tiles as they were when snapshots
 * were taken, each stored once however many snapshots share it (content-addressed by a SHA-256 prefix). Appended to,
 * and compacted when snapshots are dropped. A cut-off last entry (a crash while appending) is ignored and overwritten.
 *
 * <pre>
 * "JATP" u16 version=1
 * entries: u32 length, u32 crc32c (of the stored bytes), 16-byte SHA-256 prefix (of the raw content), u8 codec, stored
 * content: u16 N, N x (u8 len, UTF-8 biome name), then a surface record ({@link RegionCodec#encodeSurface})
 * </pre>
 */
public final class TilePack {
    private static final int MAGIC = 0x4A415450; // "JATP"
    private static final int VERSION = 1;
    private static final int START = 6;
    private static final int ENTRY_HEAD = 4 + 4 + 16 + 1;
    /** The key the index uses for a tile with nothing explored in it. */
    public static final String EMPTY = "-";

    private record Entry(long offset, int length, int crc, int codec) {
    }

    private final Path file;
    private final Map<String, Entry> entries = new HashMap<>();
    private long end = START;
    private boolean loaded;

    public TilePack(Path file) {
        this.file = file;
    }

    public Path file() {
        return this.file;
    }

    /** Reads the entry list; entries that fail their check, and anything after a cut, are left out. */
    public synchronized void load() throws IOException {
        this.entries.clear();
        this.end = START;
        this.loaded = true;
        try (FileChannel channel = FileChannel.open(this.file, StandardOpenOption.READ)) {
            long size = channel.size();
            ByteBuffer head = ByteBuffer.allocate(START);
            if (read(channel, head, 0) < START || head.flip().getInt() != MAGIC || (head.getShort() & 0xFFFF) != VERSION) {
                this.end = -1; // not a pack: replaced on the next write
                return;
            }
            long position = START;
            ByteBuffer entry = ByteBuffer.allocate(ENTRY_HEAD);
            while (position + ENTRY_HEAD <= size) {
                entry.clear();
                if (read(channel, entry, position) < ENTRY_HEAD) {
                    break;
                }
                entry.flip();
                int length = entry.getInt();
                int crc = entry.getInt();
                byte[] hash = new byte[16];
                entry.get(hash);
                int codec = entry.get() & 0xFF;
                if (length < 0 || position + ENTRY_HEAD + length > size) {
                    break;
                }
                this.entries.putIfAbsent(HexFormat.of().formatHex(hash), new Entry(position + ENTRY_HEAD, length, crc, codec));
                position += ENTRY_HEAD + length;
            }
            this.end = position;
        } catch (NoSuchFileException e) {
            this.end = START;
        }
    }

    private void ensureLoaded() throws IOException {
        if (!this.loaded) {
            this.load();
        }
    }

    private static int read(FileChannel channel, ByteBuffer buffer, long position) throws IOException {
        int total = 0;
        while (buffer.hasRemaining()) {
            int n = channel.read(buffer, position + total);
            if (n < 0) {
                break;
            }
            total += n;
        }
        return total;
    }

    public synchronized boolean has(String key) throws IOException {
        this.ensureLoaded();
        return this.entries.containsKey(key);
    }

    public synchronized int size() throws IOException {
        this.ensureLoaded();
        return this.entries.size();
    }

    /** Bytes of the pack file. */
    public synchronized long bytes() {
        try {
            return Files.exists(this.file) ? Files.size(this.file) : 0;
        } catch (IOException e) {
            return 0;
        }
    }

    /** The key of some content (SHA-256 prefix, hex). */
    public static String key(byte[] content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(content);
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Stores contents not stored yet, in one append (flushed to disk), and returns their keys in order ({@link #EMPTY}
     * for null contents).
     */
    public synchronized List<String> putAll(List<byte @Nullable []> contents) throws IOException {
        this.ensureLoaded();
        List<String> keys = new ArrayList<>();
        Map<String, byte[]> fresh = new LinkedHashMap<>();
        for (byte[] content : contents) {
            if (content == null) {
                keys.add(EMPTY);
                continue;
            }
            String key = key(content);
            keys.add(key);
            if (!this.entries.containsKey(key)) {
                fresh.putIfAbsent(key, content);
            }
        }
        if (fresh.isEmpty()) {
            return keys;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        boolean restart = this.end < 0;
        if (restart) {
            this.end = START;
        }
        if (this.end == START) {
            out.writeInt(MAGIC);
            out.writeShort(VERSION);
        }
        long position = this.end == START ? START : this.end;
        Map<String, Entry> added = new HashMap<>();
        for (Map.Entry<String, byte[]> e : fresh.entrySet()) {
            RegionFile.Blob blob = RegionFile.Blob.pack(e.getValue());
            out.writeInt(blob.stored().length);
            out.writeInt(blob.crc());
            out.write(HexFormat.of().parseHex(e.getKey()));
            out.writeByte(blob.codec());
            out.write(blob.stored());
            added.put(e.getKey(), new Entry(position + ENTRY_HEAD, blob.stored().length, blob.crc(), blob.codec()));
            position += ENTRY_HEAD + blob.stored().length;
        }
        Files.createDirectories(this.file.getParent());
        try (FileChannel channel = FileChannel.open(this.file, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            long at = this.end == START ? 0 : this.end;
            if (channel.size() > at || restart) {
                channel.truncate(at); // drop a cut-off entry (or a file that wasn't a pack)
            }
            ByteBuffer buffer = ByteBuffer.wrap(bytes.toByteArray());
            while (buffer.hasRemaining()) {
                at += channel.write(buffer, at);
            }
            channel.force(true);
        }
        this.entries.putAll(added);
        this.end = position;
        return keys;
    }

    /** The content stored under {@code key}, checked; null when there is none or it fails its check. */
    public synchronized byte @Nullable [] get(String key) throws IOException {
        this.ensureLoaded();
        Entry entry = this.entries.get(key);
        if (entry == null) {
            return null;
        }
        byte[] stored = new byte[entry.length];
        try (FileChannel channel = FileChannel.open(this.file, StandardOpenOption.READ)) {
            if (read(channel, ByteBuffer.wrap(stored), entry.offset) < stored.length) {
                return null;
            }
        }
        if (RegionCodec.crc(stored) != entry.crc) {
            return null;
        }
        try {
            return RegionCodec.unpack(stored, entry.codec, 4 << 20);
        } catch (IOException e) {
            return null;
        }
    }

    /** Rewrites the pack with only the {@code live} entries when at least a quarter of it is unused. Returns bytes freed. */
    public synchronized long compact(Set<String> live) throws IOException {
        this.ensureLoaded();
        long used = 0;
        long total = 0;
        for (Map.Entry<String, Entry> e : this.entries.entrySet()) {
            total += ENTRY_HEAD + e.getValue().length;
            if (live.contains(e.getKey())) {
                used += ENTRY_HEAD + e.getValue().length;
            }
        }
        long before = this.end < 0 ? 0 : this.end;
        if (total == 0 || used * 4 > total * 3 && before - START <= total) {
            return 0;
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeInt(MAGIC);
        out.writeShort(VERSION);
        Map<String, Entry> kept = new HashMap<>();
        try (FileChannel channel = FileChannel.open(this.file, StandardOpenOption.READ)) {
            for (Map.Entry<String, Entry> e : this.entries.entrySet()) {
                if (!live.contains(e.getKey())) {
                    continue;
                }
                Entry entry = e.getValue();
                byte[] stored = new byte[entry.length];
                if (read(channel, ByteBuffer.wrap(stored), entry.offset) < stored.length) {
                    continue;
                }
                out.writeInt(entry.length);
                out.writeInt(entry.crc);
                out.write(HexFormat.of().parseHex(e.getKey()));
                out.writeByte(entry.codec);
                kept.put(e.getKey(), new Entry(bytes.size(), entry.length, entry.crc, entry.codec));
                out.write(stored);
            }
        }
        byte[] all = bytes.toByteArray();
        AtomicFiles.write(this.file, all);
        this.entries.clear();
        this.entries.putAll(kept);
        this.end = all.length;
        return Math.max(0, before - all.length);
    }

    // ------------------------------------------------------------------------------------------------ tile content

    /** A tile's surface as pack content: its biome names, then a surface record. Null when nothing is explored. */
    public static byte @Nullable [] content(ChunkData[] chunks, java.util.function.IntFunction<String> biomeName) {
        boolean any = false;
        for (ChunkData c : chunks) {
            any |= c != null;
        }
        if (!any) {
            return null;
        }
        RegionBuilder.BiomeTable table = new RegionBuilder.BiomeTable(biomeName, List.of());
        byte[] surface = RegionCodec.encodeSurface(chunks, table::localOf);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(surface.length + 128);
        DataOutputStream out = new DataOutputStream(bytes);
        try {
            List<String> names = table.names();
            out.writeShort(names.size());
            for (String name : names) {
                byte[] utf = name.getBytes(StandardCharsets.UTF_8);
                int n = Math.min(255, utf.length);
                out.writeByte(n);
                out.write(utf, 0, n);
            }
            out.write(surface);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }

    /** The chunks of pack content (biomes as ids from {@code biomeId}); null when it can't be read. */
    public static ChunkData @Nullable [] chunks(byte[] content, java.util.function.ToIntFunction<String> biomeId) {
        try {
            ByteBuffer in = ByteBuffer.wrap(content);
            int n = in.getShort() & 0xFFFF;
            int[] ids = new int[n];
            for (int i = 0; i < n; i++) {
                byte[] name = new byte[in.get() & 0xFF];
                in.get(name);
                ids[i] = biomeId.applyAsInt(new String(name, StandardCharsets.UTF_8));
            }
            byte[] surface = new byte[in.remaining()];
            in.get(surface);
            return RegionCodec.decodeSurface(surface, local -> local >= 0 && local < ids.length ? ids[local] : -1);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
