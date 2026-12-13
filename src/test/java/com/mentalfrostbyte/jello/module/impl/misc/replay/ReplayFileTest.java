package com.mentalfrostbyte.jello.module.impl.misc.replay;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ReplayFileTest {
	private static ReplayFile.Header header(UUID id) {
		return new ReplayFile.Header(ReplayFile.FORMAT_VERSION, 775, 0, 0, 1_700_000_000_000L, id, "26.3", "play.example.net", "Steve");
	}

	@Test
	void roundTrip(@TempDir Path dir) throws IOException {
		Path file = dir.resolve("a.sreplay");
		UUID id = UUID.randomUUID();
		byte[] big = new byte[200_000];
		new Random(7).nextBytes(big);
		try (ReplayFile.Writer writer = new ReplayFile.Writer(file, header(id))) {
			writer.append(0, ReplayFile.TYPE_CONFIG, new byte[] {1, 2, 3});
			writer.append(50, ReplayFile.TYPE_PLAY, big);
			writer.append(1234, ReplayFile.TYPE_PLAYER, new byte[0]);
		}

		ReplayFile.Header read = ReplayFile.readHeader(file);
		assertEquals(775, read.protocolVersion());
		assertEquals(1234, read.durationMs());
		assertEquals(3, read.entryCount());
		assertEquals(id, read.playerId());
		assertEquals("play.example.net", read.server());
		assertEquals("Steve", read.playerName());
		assertEquals("26.3", read.gameVersion());
		assertEquals(1234, ReplayFile.duration(file));

		try (ReplayFile.Reader reader = ReplayFile.Reader.open(file)) {
			ReplayFile.Entry first = reader.next();
			assertNotNull(first);
			assertEquals(ReplayFile.TYPE_CONFIG, first.type());
			assertArrayEquals(new byte[] {1, 2, 3}, first.data());
			ReplayFile.Entry second = reader.next();
			assertNotNull(second);
			assertEquals(50, second.timeMs());
			assertArrayEquals(big, second.data());
			ReplayFile.Entry third = reader.next();
			assertNotNull(third);
			assertEquals(0, third.data().length);
			assertNull(reader.next());
		}
	}

	@Test
	void truncatedFileStillReadsItsPrefix(@TempDir Path dir) throws IOException {
		Path file = dir.resolve("b.sreplay");
		byte[] noise = new byte[50_000];
		new Random(3).nextBytes(noise);
		try (ReplayFile.Writer writer = new ReplayFile.Writer(file, header(UUID.randomUUID()))) {
			for (int i = 0; i < 20; i++) {
				writer.append(i * 50, ReplayFile.TYPE_PLAY, noise);
			}
		}
		byte[] bytes = Files.readAllBytes(file);
		Files.write(file, java.util.Arrays.copyOf(bytes, bytes.length - 100_000));
		// Cut short: the header still says 950 ms, the body ends early; reading must not throw.
		try (ReplayFile.Reader reader = ReplayFile.Reader.open(file)) {
			int n = 0;
			while (reader.next() != null) {
				n++;
			}
			assertEquals(true, n > 0 && n < 20);
		}
	}

	@Test
	void unfinishedRecordingScansItsDuration(@TempDir Path dir) throws IOException {
		Path file = dir.resolve("c.sreplay");
		try (ReplayFile.Writer writer = new ReplayFile.Writer(file, header(UUID.randomUUID()))) {
			writer.append(10, ReplayFile.TYPE_PLAY, new byte[] {9});
			writer.append(700, ReplayFile.TYPE_PLAY, new byte[] {9});
		}
		try (RandomAccessFile patch = new RandomAccessFile(file.toFile(), "rw")) {
			patch.seek(12);
			patch.writeInt(0);
		}
		assertEquals(700, ReplayFile.duration(file));
	}

	@Test
	void rejectsOtherFiles(@TempDir Path dir) throws IOException {
		Path file = dir.resolve("d.sreplay");
		Files.write(file, new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30});
		assertThrows(IOException.class, () -> ReplayFile.readHeader(file));
	}
}
