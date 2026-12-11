package com.mentalfrostbyte.jello.util.system.sound;

import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

/**
 * Reads AAC frames out of an MP4 audio file (m4a), for the music player.
 * <p>
 * Replaces JAAD's MP4 API, which upstream used on YouTube's progressive format 18. JAAD only reads the sample table in
 * {@code moov}; YouTube's audio-only m4a (format 140) is fragmented DASH: an empty sample table, a {@code sidx}
 * segment index, then {@code moof}+{@code mdat} pairs. This demuxer handles both layouts:
 * <ul>
 *   <li><b>Fragmented:</b> {@code moov} (codec config, {@code trex} defaults), optional {@code sidx} (used to seek and
 *   to report the buffered time), then each {@code moof}'s {@code tfhd}/{@code tfdt}/{@code trun} gives the samples of
 *   the following {@code mdat}. Fragments are read in order as the download arrives.</li>
 *   <li><b>Progressive:</b> the sample table ({@code stts}, {@code stsz}, {@code stsc}, {@code stco}/{@code co64}).</li>
 * </ul>
 * Only the first sound track with an {@code mp4a} sample entry is read. Reads go through a {@link Source}, which blocks
 * until the requested bytes have been downloaded (see {@link MusicStream}).
 */
public final class M4aDemuxer {
	/** Random-access bytes of the file. */
	public interface Source {
		/**
		 * Reads up to {@code length} bytes at {@code position}, blocking until at least one is available.
		 *
		 * @return the number of bytes read, or -1 at the end of the file
		 */
		int read(long position, byte[] buffer, int offset, int length) throws IOException;

		/** Bytes downloaded so far, counted from the start of the file. */
		long buffered();

		/** The file size, or -1 while it is unknown. */
		long length();

		/** A source over bytes that are all present (tests, local files). */
		static Source of(byte[] data) {
			return new Source() {
				@Override
				public int read(long position, byte[] buffer, int offset, int length) {
					if (position >= data.length) {
						return -1;
					}

					int count = (int) Math.min(length, data.length - position);
					System.arraycopy(data, (int) position, buffer, offset, count);
					return count;
				}

				@Override
				public long buffered() {
					return data.length;
				}

				@Override
				public long length() {
					return data.length;
				}
			};
		}
	}

	/** One AAC access unit and its presentation time in seconds. */
	public record Frame(byte[] data, double time) {
	}

	/** Thrown for files that are not an AAC-in-MP4 audio file this demuxer can read. */
	public static final class UnsupportedFormatException extends IOException {
		public UnsupportedFormatException(String message) {
			super(message);
		}
	}

	private static final int MAX_HEADER_BOX = 16 << 20;

	private final Source source;

	// Track description (from moov).
	private byte[] decoderSpecificInfo;
	private int sampleRate;
	private int channelCount;
	private long timescale;
	private long mediaDuration;
	private int trackId;
	private long defaultSampleDuration;
	private long defaultSampleSize;
	private long movieTimescale;
	private long movieDuration;
	private long fragmentDuration;

	// Progressive sample table.
	private long[] sampleOffsets;
	private int[] sampleSizes;
	private long[] sampleTimes;
	private int nextSample;

	// Fragments.
	private boolean fragmented;
	private long firstFragmentPosition = -1;
	private long nextBoxPosition;
	private long nextFragmentTime;
	private final ArrayDeque<Sample> pending = new ArrayDeque<>();
	private long[] segmentOffsets;
	private long[] segmentSizes;
	private long[] segmentTimes;
	private long[] segmentDurations;
	private long segmentTimescale;
	private boolean endReached;
	/** Duration of the last sample parsed from a fragment, in {@link #timescale} units. */
	private long lastDuration;
	private double lastTime;

	private record Sample(long offset, int size, long time) {
	}

	/** Parses the file header (everything up to the first fragment, or {@code moov}), waiting for it to download. */
	public M4aDemuxer(Source source) throws IOException {
		this.source = source;
		this.readHeader();
	}

	public byte[] getDecoderSpecificInfo() {
		return this.decoderSpecificInfo.clone();
	}

	/** Sample rate from the sample entry (the decoder may report another one, e.g. with SBR). */
	public int getSampleRate() {
		return this.sampleRate;
	}

	public int getChannelCount() {
		return this.channelCount;
	}

	public boolean isFragmented() {
		return this.fragmented;
	}

	/** Duration in seconds, or -1 if the file does not say. */
	public double getDuration() {
		if (this.timescale > 0 && this.mediaDuration > 0) {
			return (double) this.mediaDuration / this.timescale;
		} else if (this.movieTimescale > 0 && this.fragmentDuration > 0) {
			return (double) this.fragmentDuration / this.movieTimescale;
		} else if (this.segmentTimes != null && this.segmentTimescale > 0) {
			int last = this.segmentTimes.length - 1;
			return last < 0 ? -1.0 : (double) (this.segmentTimes[last] + this.segmentDurations[last]) / this.segmentTimescale;
		} else if (this.movieTimescale > 0 && this.movieDuration > 0) {
			return (double) this.movieDuration / this.movieTimescale;
		} else {
			return -1.0;
		}
	}

	/** Whether another frame follows. Blocks while the next fragment header is downloading. */
	public boolean hasMoreFrames() throws IOException {
		if (!this.fragmented) {
			return this.nextSample < this.sampleSizes.length;
		}

		while (this.pending.isEmpty() && !this.endReached) {
			this.readNextFragment();
		}

		return !this.pending.isEmpty();
	}

	/** The next frame, waiting for its bytes to download. */
	public Frame readNextFrame() throws IOException {
		if (!this.hasMoreFrames()) {
			throw new EOFException("No more frames");
		}

		Sample sample;
		if (this.fragmented) {
			sample = this.pending.poll();
		} else {
			int index = this.nextSample++;
			sample = new Sample(this.sampleOffsets[index], this.sampleSizes[index], this.sampleTimes[index]);
		}

		byte[] data = new byte[sample.size];
		this.readFully(sample.offset, data, 0, data.length);
		this.lastTime = (double) sample.time / this.timescale;
		return new Frame(data, this.lastTime);
	}

	/** Time in seconds of the frame {@link #readNextFrame()} returns next (the last one's time at the end). */
	public double getNextTimeStamp() throws IOException {
		if (!this.hasMoreFrames()) {
			return this.lastTime;
		}

		long time = this.fragmented ? this.pending.peek().time : this.sampleTimes[this.nextSample];
		return (double) time / this.timescale;
	}

	/**
	 * Moves to the frame that contains {@code seconds} (the first one for 0 or less, the end for times past it).
	 * Fragmented files without {@code sidx} are rescanned from the first fragment.
	 *
	 * @return the time of the frame that is read next
	 */
	public double seek(double seconds) throws IOException {
		long target = Math.round(Math.max(0.0, seconds) * this.timescale);
		if (!this.fragmented) {
			int index = Arrays.binarySearch(this.sampleTimes, target);
			if (index < 0) {
				index = Math.max(0, -index - 2);
			}

			this.nextSample = Math.min(index, this.sampleTimes.length);
			return this.getNextTimeStamp();
		}

		this.pending.clear();
		this.endReached = false;
		this.nextFragmentTime = 0L;
		this.nextBoxPosition = this.firstFragmentPosition;
		if (this.segmentOffsets != null && this.segmentTimescale > 0) {
			long segmentTarget = Math.round(Math.max(0.0, seconds) * this.segmentTimescale);
			for (int i = this.segmentOffsets.length - 1; i >= 0; i--) {
				if (this.segmentTimes[i] <= segmentTarget) {
					this.nextBoxPosition = this.segmentOffsets[i];
					this.nextFragmentTime = this.segmentTimes[i] * this.timescale / this.segmentTimescale;
					break;
				}
			}
		}

		while (this.hasMoreFrames()) {
			Sample last = this.pending.peekLast();
			if (last.time + this.lastDuration <= target) {
				// The whole fragment ends before the target.
				this.pending.clear();
				continue;
			}

			// Drop the frames before the one that contains the target.
			while (this.pending.size() > 1) {
				Iterator<Sample> iterator = this.pending.iterator();
				iterator.next();
				if (iterator.next().time > target) {
					break;
				}

				this.pending.poll();
			}

			break;
		}

		return this.getNextTimeStamp();
	}

	/** Seconds of audio whose bytes have been downloaded. */
	public double getBufferedTime() {
		long available = this.source.buffered();
		long length = this.source.length();
		double duration = this.getDuration();
		if (length > 0 && available >= length) {
			return Math.max(duration, this.lastTime);
		}

		if (!this.fragmented) {
			double buffered = 0.0;
			for (int i = 0; i < this.sampleOffsets.length; i++) {
				if (this.sampleOffsets[i] + this.sampleSizes[i] <= available) {
					buffered = Math.max(buffered, (double) this.sampleTimes[i] / this.timescale);
				}
			}

			return buffered;
		}

		if (this.segmentOffsets != null && this.segmentTimescale > 0) {
			double buffered = 0.0;
			for (int i = 0; i < this.segmentOffsets.length; i++) {
				long start = this.segmentOffsets[i];
				long size = this.segmentSizes[i];
				double startTime = (double) this.segmentTimes[i] / this.segmentTimescale;
				double segmentDuration = (double) this.segmentDurations[i] / this.segmentTimescale;
				if (start + size <= available) {
					buffered = startTime + segmentDuration;
				} else {
					if (start < available) {
						buffered = startTime + segmentDuration * (double) (available - start) / (double) size;
					}

					break;
				}
			}

			return buffered;
		}

		return length > 0 && duration > 0.0 ? duration * (double) available / (double) length : this.lastTime;
	}

	// ---- header ----

	private void readHeader() throws IOException {
		long position = 0L;
		boolean haveMoov = false;
		while (true) {
			BoxHeader box = this.readBoxHeader(position);
			if (box == null) {
				break;
			}

			if (box.type.equals("moov")) {
				this.parseMoov(this.readBox(box), box.headerSize);
				haveMoov = true;
			} else if (box.type.equals("sidx") && this.segmentOffsets == null) {
				this.parseSidx(this.readBox(box), box.headerSize, box.end);
			} else if (box.type.equals("moof") || box.type.equals("mdat") && haveMoov && this.fragmented) {
				if (this.firstFragmentPosition < 0L) {
					this.firstFragmentPosition = box.start;
				}

				if (haveMoov) {
					break;
				}
			}

			if (box.end <= position) {
				break;
			}

			position = box.end;
			if (haveMoov && !this.fragmented) {
				break;
			}
		}

		if (!haveMoov || this.decoderSpecificInfo == null) {
			throw new UnsupportedFormatException("No AAC sound track in the file");
		}

		if (this.fragmented) {
			if (this.firstFragmentPosition < 0L) {
				this.firstFragmentPosition = position;
			}

			this.nextBoxPosition = this.firstFragmentPosition;
		}
	}

	private void parseMoov(byte[] data, int offset) throws IOException {
		Reader moov = new Reader(data, offset, data.length);
		while (moov.remaining() >= 8) {
			Reader box = moov.child();
			switch (box.type) {
				case "mvhd" -> {
					int version = box.u8();
					box.skip(3);
					box.skip(version == 1 ? 16 : 8);
					this.movieTimescale = box.u32();
					this.movieDuration = version == 1 ? box.u64() : box.u32();
				}
				case "trak" -> {
					if (this.decoderSpecificInfo == null) {
						this.parseTrak(box);
					}
				}
				case "mvex" -> {
					while (box.remaining() >= 8) {
						Reader child = box.child();
						if (child.type.equals("mehd")) {
							int version = child.u8();
							child.skip(3);
							this.fragmentDuration = version == 1 ? child.u64() : child.u32();
						} else if (child.type.equals("trex")) {
							this.fragmented = true;
							child.skip(4);
							long id = child.u32();
							child.skip(4);
							long duration = child.u32();
							long size = child.u32();
							if (this.trackId == 0 || id == this.trackId) {
								this.defaultSampleDuration = duration;
								this.defaultSampleSize = size;
							}
						}
					}
				}
				default -> {
				}
			}
		}

		if (!this.fragmented && this.decoderSpecificInfo != null && this.sampleSizes == null) {
			throw new UnsupportedFormatException("No sample table");
		}

		if (this.sampleSizes != null && this.sampleSizes.length > 0) {
			// A progressive file with a real sample table; trex alone does not make it fragmented.
			this.fragmented = false;
		}
	}

	private void parseTrak(Reader trak) throws IOException {
		int id = 0;
		Reader mdia = null;
		while (trak.remaining() >= 8) {
			Reader box = trak.child();
			if (box.type.equals("tkhd")) {
				int version = box.u8();
				box.skip(3);
				box.skip(version == 1 ? 16 : 8);
				id = (int) box.u32();
			} else if (box.type.equals("mdia")) {
				mdia = box;
			}
		}

		if (mdia == null) {
			return;
		}

		long trackTimescale = 0L;
		long trackDuration = 0L;
		String handler = "";
		Reader stbl = null;
		while (mdia.remaining() >= 8) {
			Reader box = mdia.child();
			switch (box.type) {
				case "mdhd" -> {
					int version = box.u8();
					box.skip(3);
					box.skip(version == 1 ? 16 : 8);
					trackTimescale = box.u32();
					trackDuration = version == 1 ? box.u64() : box.u32();
				}
				case "hdlr" -> {
					box.skip(8);
					handler = box.fourcc();
				}
				case "minf" -> {
					while (box.remaining() >= 8) {
						Reader child = box.child();
						if (child.type.equals("stbl")) {
							stbl = child;
						}
					}
				}
				default -> {
				}
			}
		}

		if (!handler.equals("soun") || stbl == null || trackTimescale <= 0L) {
			return;
		}

		byte[] asc = null;
		List<long[]> stts = null;
		int[] sizes = null;
		long[][] stsc = null;
		long[] chunks = null;
		while (stbl.remaining() >= 8) {
			Reader box = stbl.child();
			switch (box.type) {
				case "stsd" -> asc = this.parseStsd(box);
				case "stts" -> {
					box.skip(4);
					int count = box.count(8);
					stts = new ArrayList<>(count);
					for (int i = 0; i < count; i++) {
						stts.add(new long[]{box.u32(), box.u32()});
					}
				}
				case "stsz" -> {
					box.skip(4);
					long fixed = box.u32();
					int count = (int) box.u32();
					if (count < 0 || fixed == 0L && count > box.remaining() / 4) {
						throw new UnsupportedFormatException("Bad stsz");
					}

					sizes = new int[count];
					for (int i = 0; i < count; i++) {
						sizes[i] = (int) (fixed != 0L ? fixed : box.u32());
					}
				}
				case "stsc" -> {
					box.skip(4);
					int count = box.count(12);
					stsc = new long[count][];
					for (int i = 0; i < count; i++) {
						stsc[i] = new long[]{box.u32(), box.u32(), box.u32()};
					}
				}
				case "stco", "co64" -> {
					boolean wide = box.type.equals("co64");
					box.skip(4);
					int count = box.count(wide ? 8 : 4);
					chunks = new long[count];
					for (int i = 0; i < count; i++) {
						chunks[i] = wide ? box.u64() : box.u32();
					}
				}
				default -> {
				}
			}
		}

		if (asc == null) {
			return;
		}

		this.decoderSpecificInfo = asc;
		this.trackId = id;
		this.timescale = trackTimescale;
		this.mediaDuration = trackDuration;
		if (sizes != null && sizes.length > 0) {
			this.buildSampleTable(sizes, stts, stsc, chunks);
		}
	}

	private void buildSampleTable(int[] sizes, List<long[]> stts, long[][] stsc, long[] chunks) throws IOException {
		if (stts == null || stsc == null || stsc.length == 0 || chunks == null) {
			throw new UnsupportedFormatException("Incomplete sample table");
		}

		int count = sizes.length;
		long[] times = new long[count];
		int sample = 0;
		long time = 0L;
		for (long[] entry : stts) {
			for (long i = 0; i < entry[0] && sample < count; i++) {
				times[sample++] = time;
				time += entry[1];
			}
		}

		while (sample < count) {
			times[sample++] = time;
		}

		long[] offsets = new long[count];
		sample = 0;
		for (int entry = 0; entry < stsc.length && sample < count; entry++) {
			int firstChunk = (int) stsc[entry][0] - 1;
			int lastChunk = entry + 1 < stsc.length ? (int) stsc[entry + 1][0] - 1 : chunks.length;
			long perChunk = stsc[entry][1];
			for (int chunk = Math.max(0, firstChunk); chunk < Math.min(lastChunk, chunks.length) && sample < count; chunk++) {
				long offset = chunks[chunk];
				for (long i = 0; i < perChunk && sample < count; i++) {
					offsets[sample] = offset;
					offset += sizes[sample];
					sample++;
				}
			}
		}

		if (sample < count) {
			throw new UnsupportedFormatException("Sample table does not cover every sample");
		}

		this.sampleOffsets = offsets;
		this.sampleSizes = sizes;
		this.sampleTimes = times;
	}

	/** {@code stsd}: the {@code mp4a} entry's channel count, sample rate and AudioSpecificConfig. */
	private byte[] parseStsd(Reader stsd) throws IOException {
		stsd.skip(4);
		long entries = stsd.u32();
		for (long i = 0; i < entries && stsd.remaining() >= 8; i++) {
			Reader entry = stsd.child();
			if (!entry.type.equals("mp4a")) {
				continue;
			}

			entry.skip(8);
			int version = entry.u16();
			entry.skip(6);
			this.channelCount = entry.u16();
			entry.skip(6);
			this.sampleRate = (int) (entry.u32() >>> 16);
			if (version == 1) {
				entry.skip(16);
			} else if (version == 2) {
				entry.skip(36);
			}

			byte[] asc = findEsds(entry);
			if (asc != null) {
				return asc;
			}
		}

		return null;
	}

	private static byte[] findEsds(Reader parent) throws IOException {
		while (parent.remaining() >= 8) {
			Reader box = parent.child();
			if (box.type.equals("esds")) {
				box.skip(4);
				return parseEsDescriptor(box);
			} else if (box.type.equals("wave")) {
				byte[] nested = findEsds(box);
				if (nested != null) {
					return nested;
				}
			}
		}

		return null;
	}

	/** ES_Descriptor (tag 3) → DecoderConfigDescriptor (tag 4) → DecoderSpecificInfo (tag 5). */
	private static byte[] parseEsDescriptor(Reader esds) throws IOException {
		if (esds.u8() != 3) {
			return null;
		}

		descriptorLength(esds);
		esds.skip(2);
		int flags = esds.u8();
		if ((flags & 0x80) != 0) {
			esds.skip(2);
		}

		if ((flags & 0x40) != 0) {
			esds.skip(esds.u8());
		}

		if ((flags & 0x20) != 0) {
			esds.skip(2);
		}

		if (esds.u8() != 4) {
			return null;
		}

		descriptorLength(esds);
		int objectType = esds.u8();
		if (objectType != 0x40 && objectType != 0x66 && objectType != 0x67 && objectType != 0x68) {
			throw new UnsupportedFormatException("Not AAC (object type 0x" + Integer.toHexString(objectType) + ")");
		}

		esds.skip(12);
		if (esds.u8() != 5) {
			return null;
		}

		int length = descriptorLength(esds);
		return esds.bytes(length);
	}

	private static int descriptorLength(Reader reader) throws IOException {
		int length = 0;
		for (int i = 0; i < 4; i++) {
			int b = reader.u8();
			length = length << 7 | b & 0x7F;
			if ((b & 0x80) == 0) {
				break;
			}
		}

		return length;
	}

	private void parseSidx(byte[] data, int offset, long boxEnd) throws IOException {
		Reader sidx = new Reader(data, offset, data.length);
		int version = sidx.u8();
		sidx.skip(3);
		sidx.skip(4);
		long sidxTimescale = sidx.u32();
		long earliest = version == 0 ? sidx.u32() : sidx.u64();
		long firstOffset = version == 0 ? sidx.u32() : sidx.u64();
		sidx.skip(2);
		int count = sidx.u16();
		if (count > sidx.remaining() / 12 || sidxTimescale <= 0L) {
			return;
		}

		long[] offsets = new long[count];
		long[] sizes = new long[count];
		long[] times = new long[count];
		long[] durations = new long[count];
		long position = boxEnd + firstOffset;
		long time = earliest;
		for (int i = 0; i < count; i++) {
			long reference = sidx.u32();
			if ((reference & 0x80000000L) != 0L) {
				return; // A hierarchical index (references to other sidx boxes): not used by YouTube; seek by scanning.
			}

			offsets[i] = position;
			sizes[i] = reference & 0x7FFFFFFFL;
			times[i] = time;
			durations[i] = sidx.u32();
			sidx.skip(4);
			position += sizes[i];
			time += durations[i];
		}

		this.segmentOffsets = offsets;
		this.segmentSizes = sizes;
		this.segmentTimes = times;
		this.segmentDurations = durations;
		this.segmentTimescale = sidxTimescale;
	}

	// ---- fragments ----

	/** Scans top-level boxes from {@link #nextBoxPosition} up to and including the next {@code moof}. */
	private void readNextFragment() throws IOException {
		while (true) {
			BoxHeader box = this.readBoxHeader(this.nextBoxPosition);
			if (box == null) {
				this.endReached = true;
				return;
			}

			this.nextBoxPosition = box.end;
			if (box.type.equals("moof")) {
				this.parseMoof(this.readBox(box), box.headerSize, box.start);
				return;
			}
		}
	}

	private void parseMoof(byte[] data, int offset, long moofStart) throws IOException {
		Reader moof = new Reader(data, offset, data.length);
		while (moof.remaining() >= 8) {
			Reader traf = moof.child();
			if (!traf.type.equals("traf")) {
				continue;
			}

			long baseOffset = moofStart;
			long sampleDuration = this.defaultSampleDuration;
			long sampleSize = this.defaultSampleSize;
			long decodeTime = this.nextFragmentTime;
			boolean ours = true;
			List<Reader> runs = new ArrayList<>();
			while (traf.remaining() >= 8) {
				Reader box = traf.child();
				switch (box.type) {
					case "tfhd" -> {
						box.skip(1);
						int flags = box.u24();
						long id = box.u32();
						ours = this.trackId == 0 || id == this.trackId;
						if ((flags & 0x01) != 0) {
							baseOffset = box.u64();
						}

						if ((flags & 0x02) != 0) {
							box.skip(4);
						}

						if ((flags & 0x08) != 0) {
							sampleDuration = box.u32();
						}

						if ((flags & 0x10) != 0) {
							sampleSize = box.u32();
						}
					}
					case "tfdt" -> {
						int version = box.u8();
						box.skip(3);
						decodeTime = version == 1 ? box.u64() : box.u32();
					}
					case "trun" -> runs.add(box);
					default -> {
					}
				}
			}

			if (!ours) {
				continue;
			}

			long dataPosition = baseOffset;
			long time = decodeTime;
			for (Reader trun : runs) {
				trun.skip(1);
				int flags = trun.u24();
				int count = (int) trun.u32();
				if ((flags & 0x001) != 0) {
					dataPosition = baseOffset + (int) trun.u32();
				}

				if ((flags & 0x004) != 0) {
					trun.skip(4);
				}

				int fieldsSize = Integer.bitCount(flags & 0xF00) * 4;
				if (count < 0 || fieldsSize > 0 && count > trun.remaining() / fieldsSize) {
					throw new UnsupportedFormatException("Bad trun");
				}

				for (int i = 0; i < count; i++) {
					long duration = (flags & 0x100) != 0 ? trun.u32() : sampleDuration;
					long size = (flags & 0x200) != 0 ? trun.u32() : sampleSize;
					if ((flags & 0x400) != 0) {
						trun.skip(4);
					}

					if ((flags & 0x800) != 0) {
						trun.skip(4);
					}

					if (size <= 0L || size > MAX_HEADER_BOX) {
						throw new UnsupportedFormatException("Bad sample size " + size);
					}

					this.pending.add(new Sample(dataPosition, (int) size, time));
					this.lastDuration = duration;
					dataPosition += size;
					time += duration;
				}
			}

			this.nextFragmentTime = time;
		}
	}

	// ---- box reading ----

	private record BoxHeader(String type, long start, long end, int headerSize) {
	}

	/** The box header at {@code position}, or null at the end of the file. */
	private BoxHeader readBoxHeader(long position) throws IOException {
		long length = this.source.length();
		if (length >= 0L && position + 8L > length) {
			return null;
		}

		byte[] header = new byte[16];
		if (!this.tryReadFully(position, header, 0, 8)) {
			return null;
		}

		long size = readU32(header, 0);
		String type = new String(header, 4, 4, StandardCharsets.ISO_8859_1);
		int headerSize = 8;
		if (size == 1L) {
			this.readFully(position + 8L, header, 8, 8);
			size = readU32(header, 8) << 32 | readU32(header, 12);
			headerSize = 16;
		} else if (size == 0L) {
			if (length < 0L) {
				throw new UnsupportedFormatException("Box '" + type + "' runs to the end of a file of unknown size");
			}

			size = length - position;
		}

		if (size < headerSize) {
			throw new UnsupportedFormatException("Bad box size " + size + " for '" + type + "' at " + position);
		}

		return new BoxHeader(type, position, position + size, headerSize);
	}

	private byte[] readBox(BoxHeader box) throws IOException {
		long size = box.end - box.start;
		if (size > MAX_HEADER_BOX) {
			throw new UnsupportedFormatException("Box '" + box.type + "' is too large (" + size + " bytes)");
		}

		byte[] data = new byte[(int) size];
		this.readFully(box.start, data, 0, data.length);
		return data;
	}

	private void readFully(long position, byte[] buffer, int offset, int length) throws IOException {
		if (!this.tryReadFully(position, buffer, offset, length)) {
			throw new EOFException("File ends at " + position);
		}
	}

	/** False if the file ends before the first byte; an EOF after that is an error. */
	private boolean tryReadFully(long position, byte[] buffer, int offset, int length) throws IOException {
		int done = 0;
		while (done < length) {
			int read = this.source.read(position + done, buffer, offset + done, length - done);
			if (read < 0) {
				if (done == 0) {
					return false;
				}

				throw new EOFException("File ends inside a box at " + (position + done));
			}

			done += read;
		}

		return true;
	}

	private static long readU32(byte[] data, int offset) {
		return (data[offset] & 0xFFL) << 24 | (data[offset + 1] & 0xFFL) << 16 | (data[offset + 2] & 0xFFL) << 8 | data[offset + 3] & 0xFFL;
	}

	/** A bounds-checked big-endian reader over one box's payload. */
	private static final class Reader {
		final byte[] data;
		final int end;
		int position;
		String type = "";

		Reader(byte[] data, int position, int end) {
			this.data = data;
			this.position = position;
			this.end = end;
		}

		int remaining() {
			return this.end - this.position;
		}

		/** The next child box; this reader moves past it. */
		Reader child() throws IOException {
			long size = this.u32();
			String childType = this.fourcc();
			int headerSize = 8;
			if (size == 1L) {
				size = this.u64();
				headerSize = 16;
			} else if (size == 0L) {
				size = this.remaining() + 8L;
			}

			int start = this.position - headerSize;
			if (size < headerSize || start + size > this.end) {
				throw new UnsupportedFormatException("Bad box size " + size + " for '" + childType + "'");
			}

			Reader child = new Reader(this.data, this.position, (int) (start + size));
			child.type = childType;
			this.position = (int) (start + size);
			return child;
		}

		void need(int count) throws IOException {
			if (count < 0 || this.position + count > this.end) {
				throw new UnsupportedFormatException("Truncated box '" + this.type + "'");
			}
		}

		void skip(int count) throws IOException {
			this.need(count);
			this.position += count;
		}

		int u8() throws IOException {
			this.need(1);
			return this.data[this.position++] & 0xFF;
		}

		int u16() throws IOException {
			return this.u8() << 8 | this.u8();
		}

		int u24() throws IOException {
			return this.u16() << 8 | this.u8();
		}

		long u32() throws IOException {
			this.need(4);
			long value = readU32(this.data, this.position);
			this.position += 4;
			return value;
		}

		long u64() throws IOException {
			long value = this.u32() << 32 | this.u32();
			if (value < 0L) {
				throw new UnsupportedFormatException("64-bit value out of range in '" + this.type + "'");
			}

			return value;
		}

		/** An entry count followed by {@code entrySize}-byte entries that must fit in the box. */
		int count(int entrySize) throws IOException {
			long count = this.u32();
			if (count > this.remaining() / entrySize) {
				throw new UnsupportedFormatException("Bad entry count in '" + this.type + "'");
			}

			return (int) count;
		}

		String fourcc() throws IOException {
			this.need(4);
			String value = new String(this.data, this.position, 4, StandardCharsets.ISO_8859_1);
			this.position += 4;
			return value;
		}

		byte[] bytes(int count) throws IOException {
			this.need(count);
			byte[] value = Arrays.copyOfRange(this.data, this.position, this.position + count);
			this.position += count;
			return value;
		}
	}
}
