package com.mentalfrostbyte.jello.module.impl.misc.replay;

import org.jspecify.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipException;

/**
 * The {@code .sreplay} container (our own format, no Minecraft types in here so it can be unit-tested).
 * <pre>
 * header (uncompressed, big-endian):
 *   "SRPL"  int formatVersion  int protocolVersion  int durationMs  int entryCount
 *   long startMillis  long uuidMost  long uuidLeast  UTF gameVersion  UTF server  UTF playerName
 * body (gzip), until end of stream:
 *   int timeMs  byte type  int length  byte[length]
 * </pre>
 * {@code durationMs} and {@code entryCount} are written as 0 and patched when the recording closes cleanly; a file
 * that was cut short (crash) keeps 0 and its end is found by scanning. A truncated gzip tail reads as end of file.
 * Types: {@link #TYPE_CONFIG} and {@link #TYPE_PLAY} are one raw clientbound packet each (id + payload, exactly the
 * frame the packet decoder received), {@link #TYPE_PLAYER} is a 20 Hz sample of the recording player.
 */
public final class ReplayFile {
	public static final String EXTENSION = ".sreplay";
	public static final int FORMAT_VERSION = 1;
	public static final int TYPE_CONFIG = 1;
	public static final int TYPE_PLAY = 2;
	public static final int TYPE_PLAYER = 3;
	/** One recorded packet is far below this; a bigger length means a corrupt file. */
	private static final int MAX_ENTRY = 32 * 1024 * 1024;
	private static final byte[] MAGIC = {'S', 'R', 'P', 'L'};
	private static final long DURATION_OFFSET = 12L;

	private ReplayFile() {
	}

	public record Header(int formatVersion, int protocolVersion, int durationMs, int entryCount, long startMillis,
						 UUID playerId, String gameVersion, String server, String playerName) {
	}

	public record Entry(int timeMs, int type, byte[] data) {
	}

	private static void writeHeader(DataOutputStream out, Header header) throws IOException {
		out.write(MAGIC);
		out.writeInt(header.formatVersion());
		out.writeInt(header.protocolVersion());
		out.writeInt(header.durationMs());
		out.writeInt(header.entryCount());
		out.writeLong(header.startMillis());
		out.writeLong(header.playerId().getMostSignificantBits());
		out.writeLong(header.playerId().getLeastSignificantBits());
		out.writeUTF(header.gameVersion());
		out.writeUTF(header.server());
		out.writeUTF(header.playerName());
	}

	private static Header readHeader(DataInputStream in) throws IOException {
		byte[] magic = new byte[MAGIC.length];
		in.readFully(magic);
		if (!java.util.Arrays.equals(magic, MAGIC)) {
			throw new IOException("Not a Jello replay");
		}
		int version = in.readInt();
		if (version != FORMAT_VERSION) {
			throw new IOException("Unsupported replay format " + version);
		}
		int protocol = in.readInt();
		int duration = in.readInt();
		int count = in.readInt();
		long start = in.readLong();
		UUID player = new UUID(in.readLong(), in.readLong());
		return new Header(version, protocol, duration, count, start, player, in.readUTF(), in.readUTF(), in.readUTF());
	}

	/** Reads only the header (cheap; used by the list). */
	public static Header readHeader(Path file) throws IOException {
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), 512))) {
			return readHeader(in);
		}
	}

	public static final class Writer implements Closeable {
		private final Path file;
		private final Header header;
		private final DataOutputStream body;
		private final GZIPOutputStream gzip;
		private int count;
		private int lastTimeMs;
		private long lastFlush = System.nanoTime();
		private boolean closed;

		/** Creates the file and writes the header; {@code header}'s duration and count are ignored. */
		public Writer(Path file, Header header) throws IOException {
			this.file = file;
			this.header = header;
			OutputStream raw = Files.newOutputStream(file);
			boolean ok = false;
			try {
				DataOutputStream head = new DataOutputStream(raw);
				writeHeader(head, new Header(header.formatVersion(), header.protocolVersion(), 0, 0, header.startMillis(),
						header.playerId(), header.gameVersion(), header.server(), header.playerName()));
				head.flush();
				this.gzip = new GZIPOutputStream(raw, 1 << 16, true);
				this.body = new DataOutputStream(new BufferedOutputStream(this.gzip, 1 << 16));
				ok = true;
			} finally {
				if (!ok) {
					raw.close();
				}
			}
		}

		public void append(int timeMs, int type, byte[] data) throws IOException {
			this.body.writeInt(timeMs);
			this.body.writeByte(type);
			this.body.writeInt(data.length);
			this.body.write(data);
			this.count++;
			this.lastTimeMs = Math.max(this.lastTimeMs, timeMs);
			long now = System.nanoTime();
			if (now - this.lastFlush > 2_000_000_000L) {
				// Keep a crash from losing more than a couple of seconds.
				this.body.flush();
				this.lastFlush = now;
			}
		}

		public int count() {
			return this.count;
		}

		public int lastTimeMs() {
			return this.lastTimeMs;
		}

		/** Finishes the gzip stream and patches the duration and count into the header. */
		@Override
		public void close() throws IOException {
			if (this.closed) {
				return;
			}
			this.closed = true;
			this.body.close();
			try (RandomAccessFile patch = new RandomAccessFile(this.file.toFile(), "rw")) {
				patch.seek(DURATION_OFFSET);
				patch.writeInt(this.lastTimeMs);
				patch.writeInt(this.count);
			}
		}

		public Header header() {
			return this.header;
		}
	}

	public static final class Reader implements Closeable {
		private final DataInputStream raw;
		private final DataInputStream body;
		private final Header header;

		private Reader(DataInputStream raw, DataInputStream body, Header header) {
			this.raw = raw;
			this.body = body;
			this.header = header;
		}

		public static Reader open(Path file) throws IOException {
			DataInputStream raw = new DataInputStream(new BufferedInputStream(Files.newInputStream(file), 1 << 16));
			try {
				Header header = readHeader(raw);
				DataInputStream body = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw, 1 << 16), 1 << 16));
				return new Reader(raw, body, header);
			} catch (IOException | RuntimeException e) {
				raw.close();
				throw e;
			}
		}

		public Header header() {
			return this.header;
		}

		/** The next entry, or null at the end (also where a cut-short recording stops). */
		public @Nullable Entry next() throws IOException {
			int time;
			try {
				time = this.body.readInt();
			} catch (EOFException | ZipException e) {
				return null;
			}
			try {
				int type = this.body.readUnsignedByte();
				int length = this.body.readInt();
				if (length < 0 || length > MAX_ENTRY) {
					throw new IOException("Corrupt replay entry (" + length + " bytes)");
				}
				byte[] data = new byte[length];
				this.body.readFully(data);
				return new Entry(time, type, data);
			} catch (EOFException | ZipException e) {
				return null;
			}
		}

		@Override
		public void close() throws IOException {
			this.body.close();
			this.raw.close();
		}
	}

	/** The real duration: the header's when the recording closed cleanly, else the time of the last entry (a scan). */
	public static int duration(Path file) throws IOException {
		try (Reader reader = Reader.open(file)) {
			if (reader.header().durationMs() > 0) {
				return reader.header().durationMs();
			}
			int last = 0;
			for (Entry entry = reader.next(); entry != null; entry = reader.next()) {
				last = Math.max(last, entry.timeMs());
			}
			return last;
		}
	}
}
