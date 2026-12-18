package com.mentalfrostbyte.jello.atlas.data.store;

import com.mentalfrostbyte.jello.atlas.data.ChunkData;
import com.mentalfrostbyte.jello.atlas.render.OverviewRaster;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionFileTest {
    private static final long NOW = 1_800_000_000_000L;
    private final AtomicFiles.Mover realMover = AtomicFiles.mover;

    @TempDir
    Path dir;

    @AfterEach
    void restoreMover() {
        AtomicFiles.mover = this.realMover;
    }

    private Path writeRegion(ChunkData[] chunks, int rx, int rz) throws IOException {
        TestTerrain.Source source = new TestTerrain.Source();
        source.putRegion(rx, rz, chunks);
        RegionBuilder.Built built = RegionBuilder.build(rx, rz, chunks, TestTerrain::biomeName,
                OverviewRaster.region(source, "o", rx, rz), OverviewRaster.VERSION);
        Path file = RegionFile.file(this.dir, rx, rz);
        built.write(file, NOW);
        return file;
    }

    private static ChunkData[] readBack(Path file) {
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            assertEquals(RegionFile.Status.OK, reader.status, String.valueOf(reader.problem));
            RegionBuilder.Read read = RegionBuilder.readAll(reader, TestTerrain::biomeId, true);
            assertEquals(0, read.badTiles());
            return read.chunks();
        }
    }

    @Test
    void regionRoundTripsWithSlicesAndOverview() throws IOException {
        ChunkData[] chunks = TestTerrain.region(1, -2, 3, 0.7, false);
        Path file = this.writeRegion(chunks, -2, 3);
        TestTerrain.assertSameRegion(chunks, readBack(file));
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            RegionFile.Header h = reader.header;
            assertNotNull(h);
            assertEquals(-2, h.rx);
            assertEquals(3, h.rz);
            assertEquals(NOW, h.writtenAt);
            assertEquals(OverviewRaster.VERSION, h.rendererVersion);
            int expected = 0;
            for (ChunkData c : chunks) {
                expected += c == null ? 0 : 1;
            }
            assertEquals(expected, h.chunkCount());
            assertFalse(reader.overview().isEmpty());
        }
    }

    @Test
    void netherRegionHasNoSliceRecords() throws IOException {
        ChunkData[] chunks = TestTerrain.region(2, 0, 0, 0.5, true);
        Path file = this.writeRegion(chunks, 0, 0);
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            for (int t = 0; t < RegionCodec.TILES; t++) {
                assertFalse(reader.header.slices[t].present());
                assertEquals(0L, reader.header.slicePresence[t]);
            }
        }
        TestTerrain.assertSameRegion(chunks, readBack(file));
    }

    @Test
    void presenceMatchesTheChunks() throws IOException {
        ChunkData[] chunks = TestTerrain.region(3, 5, 5, 0.2, false);
        Path file = this.writeRegion(chunks, 5, 5);
        long[] bits = new long[16];
        for (int i = 0; i < 1024; i++) {
            if (chunks[i] != null) {
                bits[i >>> 6] |= 1L << (i & 63);
            }
        }
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            assertArrayEquals(bits, reader.header.regionPresence());
        }
    }

    @Test
    void headerDamageIsDetected() throws IOException {
        Path file = this.writeRegion(TestTerrain.region(4, 0, 0, 0.5, false), 0, 0);
        byte[] bytes = Files.readAllBytes(file);
        bytes[40] ^= 0x10; // inside the tile table
        Files.write(file, bytes);
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            assertEquals(RegionFile.Status.DAMAGED, reader.status);
            assertNull(reader.header);
        }
    }

    @Test
    void recordDamageLosesOnlyThatTile() throws IOException {
        ChunkData[] chunks = TestTerrain.region(5, 0, 0, 1.0, false);
        Path file = this.writeRegion(chunks, 0, 0);
        RegionFile.Ref hit;
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            hit = reader.header.surface[6];
        }
        byte[] bytes = Files.readAllBytes(file);
        bytes[(int) hit.offset() + hit.length() / 2] ^= 0x01;
        Files.write(file, bytes);
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            assertEquals(RegionFile.Status.OK, reader.status);
            assertThrows(RegionFile.BadRecordException.class, () -> reader.surface(6, i -> i));
            RegionBuilder.Read read = RegionBuilder.readAll(reader, TestTerrain::biomeId, true);
            assertEquals(1, read.badTiles());
            for (int i = 0; i < 1024; i++) {
                if (RegionCodec.tileOf(i) == 6) {
                    assertNull(read.chunks()[i]);
                } else {
                    TestTerrain.assertSameChunk(chunks[i], read.chunks()[i], "chunk " + i);
                }
            }
        }
    }

    @Test
    void badRecordBytesAreCopiedAsTheyAre() throws IOException {
        ChunkData[] chunks = TestTerrain.region(6, 0, 0, 1.0, false);
        Path file = this.writeRegion(chunks, 0, 0);
        RegionFile.Ref hit;
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            hit = reader.header.surface[2];
        }
        byte[] bytes = Files.readAllBytes(file);
        bytes[(int) hit.offset() + 3] ^= 0x40;
        Files.write(file, bytes);
        byte[] damaged = java.util.Arrays.copyOfRange(bytes, (int) hit.offset(), (int) hit.offset() + hit.length());

        // a later save copies every record it didn't change, the damaged one included
        RegionFile.Header meta;
        RegionFile.Blob[] surface = new RegionFile.Blob[16];
        RegionFile.Blob[] slices = new RegionFile.Blob[16];
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            meta = reader.header;
            for (int t = 0; t < 16; t++) {
                surface[t] = reader.copy(meta.surface[t]);
                slices[t] = reader.copy(meta.slices[t]);
            }
        }
        RegionFile.write(file, meta, surface, slices, null, NOW + 1);
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            assertArrayEquals(damaged, reader.stored(reader.header.surface[2]));
            assertThrows(RegionFile.BadRecordException.class, () -> reader.surface(2, i -> i));
            assertNotNull(reader.surface(3, i -> i));
        }
    }

    @Test
    void cutFilesNeverThrowAndKeepIntactRecords() throws IOException {
        ChunkData[] chunks = TestTerrain.region(7, 1, 1, 0.8, false);
        Path original = this.writeRegion(chunks, 1, 1);
        byte[] bytes = Files.readAllBytes(original);
        RegionFile.Header full;
        try (RegionFile.Reader reader = RegionFile.open(original)) {
            full = reader.header;
        }
        int headerLength = ByteBuffer.wrap(bytes, 6, 2).getShort() & 0xFFFF;
        Random random = new Random(8);
        for (int n = 0; n < 200; n++) {
            int cut = random.nextInt(bytes.length);
            Path file = this.dir.resolve("cut").resolve(RegionFile.file(this.dir, 1, 1).getFileName());
            Files.createDirectories(file.getParent());
            Files.write(file, java.util.Arrays.copyOf(bytes, cut));
            assertDoesNotThrow(() -> {
                try (RegionFile.Reader reader = RegionFile.open(file)) {
                    if (cut < headerLength) {
                        assertEquals(RegionFile.Status.DAMAGED, reader.status, "cut at " + cut);
                        return;
                    }
                    assertEquals(RegionFile.Status.OK, reader.status, "cut at " + cut);
                    RegionBuilder.Read read = RegionBuilder.readAll(reader, TestTerrain::biomeId, true);
                    for (int t = 0; t < 16; t++) {
                        RegionFile.Ref surface = full.surface[t];
                        RegionFile.Ref slices = full.slices[t];
                        boolean intact = surface.offset() + surface.length() <= cut
                                && slices.offset() + slices.length() <= cut;
                        for (int i = 0; i < 64; i++) {
                            int c = RegionCodec.regionChunk(t, i);
                            if (intact && chunks[c] != null) {
                                TestTerrain.assertSameChunk(chunks[c], read.chunks()[c], "cut " + cut + " chunk " + c);
                            }
                        }
                    }
                }
            });
            // a damaged header is set aside, never written over
            if (cut < headerLength) {
                RegionFile.write(file, full, new RegionFile.Blob[16], new RegionFile.Blob[16], null, NOW);
                try (Stream<Path> files = Files.list(file.getParent())) {
                    List<Path> aside = files.filter(p -> p.getFileName().toString().contains(".bad-")).toList();
                    assertEquals(1, aside.size(), "cut at " + cut);
                    assertArrayEquals(java.util.Arrays.copyOf(bytes, cut), Files.readAllBytes(aside.get(0)));
                    Files.delete(aside.get(0));
                }
            }
            Files.deleteIfExists(file);
        }
    }

    @Test
    void newerFormatIsReadOnly() throws IOException {
        ChunkData[] chunks = TestTerrain.region(9, 0, 0, 0.5, false);
        Path file = this.writeRegion(chunks, 0, 0);
        byte[] bytes = Files.readAllBytes(file);
        int headerLength = ByteBuffer.wrap(bytes, 6, 2).getShort() & 0xFFFF;
        ByteBuffer.wrap(bytes).putShort(4, (short) 3);
        ByteBuffer.wrap(bytes).putInt(headerLength - 4, RegionCodec.crc(bytes, 0, headerLength - 4));
        Files.write(file, bytes);
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            assertEquals(RegionFile.Status.NEWER, reader.status);
            assertTrue(reader.readable(), "same layout: its tiles still render");
            assertNotNull(reader.surface(5, i -> i));
        }
        assertThrows(RegionFile.NewerFileException.class, () -> this.writeRegion(chunks, 0, 0));
        assertArrayEquals(bytes, Files.readAllBytes(file), "never overwritten");

        ByteBuffer.wrap(bytes).putShort(4, (short) 9); // a newer layout we can't read
        ByteBuffer.wrap(bytes).putInt(headerLength - 4, 12345);
        Files.write(file, bytes);
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            assertEquals(RegionFile.Status.NEWER, reader.status);
            assertFalse(reader.readable());
        }
        assertThrows(RegionFile.NewerFileException.class, () -> this.writeRegion(chunks, 0, 0));
        assertArrayEquals(bytes, Files.readAllBytes(file));
    }

    @Test
    void notARegionFileIsSetAsideBeforeWriting() throws IOException {
        Path file = RegionFile.file(this.dir, 0, 0);
        Files.writeString(file, "hello");
        try (RegionFile.Reader reader = RegionFile.open(file)) {
            assertEquals(RegionFile.Status.DAMAGED, reader.status);
        }
        ChunkData[] chunks = TestTerrain.region(10, 0, 0, 0.3, false);
        this.writeRegion(chunks, 0, 0);
        TestTerrain.assertSameRegion(chunks, readBack(file));
        try (Stream<Path> files = Files.list(this.dir)) {
            assertEquals(1, files.filter(p -> p.getFileName().toString().contains(".bad-")).count());
        }
    }

    @Test
    void fallsBackWhenAtomicMoveIsNotSupported() throws IOException {
        List<String> calls = new ArrayList<>();
        AtomicFiles.mover = (from, to, options) -> {
            calls.add(List.of(options).toString());
            if (List.of(options).contains(StandardCopyOption.ATOMIC_MOVE)) {
                throw new AtomicMoveNotSupportedException(from.toString(), to.toString(), "test");
            }
            this.realMover.move(from, to, options);
        };
        ChunkData[] chunks = TestTerrain.region(11, 0, 0, 0.4, false);
        Path file = this.writeRegion(chunks, 0, 0);
        assertEquals(2, calls.size());
        TestTerrain.assertSameRegion(chunks, readBack(file));
        assertFalse(Files.exists(file.resolveSibling(file.getFileName() + AtomicFiles.TMP)));
    }

    @Test
    void retriesWhileTheFileIsLocked() throws IOException {
        int[] failures = {2};
        AtomicFiles.mover = (from, to, options) -> {
            if (failures[0]-- > 0) {
                throw new AccessDeniedException(to.toString());
            }
            this.realMover.move(from, to, options);
        };
        ChunkData[] chunks = TestTerrain.region(12, 0, 0, 0.4, false);
        TestTerrain.assertSameRegion(chunks, readBack(this.writeRegion(chunks, 0, 0)));
    }

    @Test
    void aFileLockedTooLongKeepsItsOldContent() throws IOException {
        ChunkData[] first = TestTerrain.region(13, 0, 0, 0.4, false);
        Path file = this.writeRegion(first, 0, 0);
        AtomicFiles.mover = (from, to, options) -> {
            throw new AccessDeniedException(to.toString());
        };
        assertThrows(AccessDeniedException.class, () -> this.writeRegion(TestTerrain.region(14, 0, 0, 0.4, false), 0, 0));
        AtomicFiles.mover = this.realMover;
        TestTerrain.assertSameRegion(first, readBack(file));
    }

    @Test
    void tempFilesFromACrashAreIgnoredAndCleaned() throws IOException {
        ChunkData[] chunks = TestTerrain.region(15, 0, 0, 0.4, false);
        Path file = this.writeRegion(chunks, 0, 0);
        Path oldTemp = file.resolveSibling(file.getFileName() + AtomicFiles.TMP);
        Files.write(oldTemp, new byte[] {1, 2, 3}); // a crash mid-write
        Files.setLastModifiedTime(oldTemp, FileTime.fromMillis(NOW - 2 * 86_400_000L));
        Path newTemp = this.dir.resolve("r.9.9.jatl" + AtomicFiles.TMP);
        Files.write(newTemp, new byte[] {4});
        Files.setLastModifiedTime(newTemp, FileTime.fromMillis(NOW - 1000));

        TestTerrain.assertSameRegion(chunks, readBack(file));
        assertEquals(1, AtomicFiles.cleanTemp(this.dir, NOW, 86_400_000L));
        assertFalse(Files.exists(oldTemp));
        assertTrue(Files.exists(newTemp));
    }

    @Test
    void fileNamesParse() {
        assertArrayEquals(new int[] {-3, 12}, RegionFile.coords("r.-3.12.jatl"));
        assertNull(RegionFile.coords("r.-3.12.bin"));
        assertNull(RegionFile.coords("r.x.1.jatl"));
        assertArrayEquals(new int[] {0, -1}, V1Reader.coords("r.0.-1.bin"));
    }
}
