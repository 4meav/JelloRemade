package com.mentalfrostbyte.jello.module.impl.misc.noteblock;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A Note Block Studio song: name, author, tempo and the notes of every tick. Replaces upstream's {@code NBSFile},
 * {@code NBSFileReader} and their helper classes ({@code Class9616} layers, {@code Class8255} notes, ...).
 * <p>Reads the classic format and OpenNBS versions 1 to 5. Upstream fixes: it swapped the song name and author, and
 * could not read version 4+ files (the loop fields in the header and velocity, panning and pitch per note), which is
 * what Note Block Studio saves by default now.
 * <p>Layers are not read: the player plays every note, at full volume, as upstream did.
 */
public final class NbsSong {
	/** One note: NBS instrument id and piano key (0 = A0; noteblocks span keys 33 to 57, F#3 to F#5). */
	public record Note(int instrument, int key, boolean custom) {
	}

	private final String name;
	private final String author;
	private final float tempo;
	private final List<List<Note>> ticks;

	private NbsSong(String name, String author, float tempo, List<List<Note>> ticks) {
		this.name = name;
		this.author = author;
		this.tempo = tempo;
		this.ticks = ticks;
	}

	/** The song name, else the file name it came from (NBS songs often leave the name empty). */
	public String name() {
		return this.name;
	}

	public String author() {
		return this.author;
	}

	/** Song ticks per second. */
	public float tempo() {
		return this.tempo;
	}

	/** Number of song ticks (one past the last tick with a note). */
	public int length() {
		return this.ticks.size();
	}

	public List<Note> notesAt(int tick) {
		return tick >= 0 && tick < this.ticks.size() ? this.ticks.get(tick) : List.of();
	}

	/** Every note of the song, tick by tick. */
	public List<List<Note>> ticks() {
		return Collections.unmodifiableList(this.ticks);
	}

	/**
	 * Reads a song; {@code fallbackName} is used when the file has no song name.
	 *
	 * @throws IOException if the stream ends early or is not an NBS file
	 */
	public static NbsSong read(InputStream input, String fallbackName) throws IOException {
		DataInputStream in = new DataInputStream(input);
		int version = 0;
		int vanillaInstruments = 10;
		int first = readShort(in);
		if (first == 0) {
			version = in.readUnsignedByte();
			vanillaInstruments = in.readUnsignedByte();
			if (version >= 3) {
				readShort(in); // song length
			}
		}
		if (version > 5) {
			throw new IOException("unsupported NBS version " + version);
		}

		readShort(in); // layer count
		String name = readString(in);
		String author = readString(in);
		String originalAuthor = readString(in);
		readString(in); // description
		float tempo = readShort(in) / 100.0F;
		in.readUnsignedByte(); // auto-save
		in.readUnsignedByte(); // auto-save minutes
		in.readUnsignedByte(); // time signature
		readInt(in); // minutes spent
		readInt(in); // left clicks
		readInt(in); // right clicks
		readInt(in); // blocks added
		readInt(in); // blocks removed
		readString(in); // imported file name
		if (version >= 4) {
			in.readUnsignedByte(); // loop
			in.readUnsignedByte(); // max loop count
			readShort(in); // loop start tick
		}

		List<List<Note>> ticks = new ArrayList<>();
		int tick = -1;
		while (true) {
			int jumpTicks = readShort(in);
			if (jumpTicks == 0) {
				break;
			}
			tick += jumpTicks;
			while (ticks.size() <= tick) {
				ticks.add(new ArrayList<>());
			}
			while (true) {
				int jumpLayers = readShort(in);
				if (jumpLayers == 0) {
					break;
				}
				int instrument = in.readUnsignedByte();
				int key = in.readUnsignedByte();
				if (version >= 4) {
					in.readUnsignedByte(); // velocity
					in.readUnsignedByte(); // panning
					readShort(in); // fine pitch
				}
				ticks.get(tick).add(new Note(instrument, key, instrument >= vanillaInstruments));
			}
		}

		if (name.isBlank()) {
			name = fallbackName;
		}
		if (author.isBlank()) {
			author = originalAuthor;
		}
		return new NbsSong(name, author, tempo > 0.0F ? tempo : 10.0F, ticks);
	}

	private static int readShort(DataInputStream in) throws IOException {
		int low = in.readUnsignedByte();
		int high = in.readUnsignedByte();
		return (short) (low | high << 8);
	}

	private static int readInt(DataInputStream in) throws IOException {
		int b0 = in.readUnsignedByte();
		int b1 = in.readUnsignedByte();
		int b2 = in.readUnsignedByte();
		int b3 = in.readUnsignedByte();
		return b0 | b1 << 8 | b2 << 16 | b3 << 24;
	}

	private static String readString(DataInputStream in) throws IOException {
		int length = readInt(in);
		if (length < 0 || length > 1 << 20) {
			throw new EOFException("bad string length " + length);
		}
		byte[] bytes = new byte[length];
		in.readFully(bytes);
		return new String(bytes, StandardCharsets.UTF_8).replace('\r', ' ');
	}
}
