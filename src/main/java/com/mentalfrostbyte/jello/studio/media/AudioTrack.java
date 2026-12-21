package com.mentalfrostbyte.jello.studio.media;

import com.mentalfrostbyte.jello.studio.export.Ffmpeg;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * A song as Studio needs it: waveform peaks for the timeline, a beat grid to snap to, and a spectrum for the
 * visualizer. Decoded once, in the background, by ffmpeg; without ffmpeg there is no waveform and no beats.
 */
public final class AudioTrack {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final int RATE = 22050;
	private static final int HOP = 512;
	private static final int WINDOW = 1024;
	/**
	 * Decoded songs, the most recently used last. A project has one song, asked for every frame, so it is always the
	 * newest; a few more are kept for switching back (undo, another project) without decoding again. A 3-minute song
	 * holds about 8 MB.
	 */
	static final int KEPT = 3;
	private static final Map<Path, AudioTrack> CACHE = new LinkedHashMap<>(8, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Path, AudioTrack> eldest) {
			return this.size() > KEPT;
		}
	};

	private volatile short @Nullable [] samples;
	private volatile double[] beats = new double[0];
	private volatile double bpm;
	private volatile boolean failed;

	AudioTrack() {
	}

	/** The track for a file; decoding starts on the first call, and again when it was let go to make room. */
	public static AudioTrack of(Path file) {
		return of(file, path -> {
			AudioTrack track = new AudioTrack();
			Thread thread = new Thread(() -> track.decode(path), "Jello-StudioAudio");
			thread.setDaemon(true);
			thread.start();
			return track;
		});
	}

	static synchronized AudioTrack of(Path file, Function<Path, AudioTrack> decode) {
		return CACHE.computeIfAbsent(file.toAbsolutePath().normalize(), decode);
	}

	static synchronized boolean kept(Path file) {
		return CACHE.containsKey(file.toAbsolutePath().normalize());
	}

	public boolean ready() {
		return this.samples != null;
	}

	public boolean failed() {
		return this.failed;
	}

	public double duration() {
		short[] s = this.samples;
		return s == null ? 0.0 : s.length / (double) RATE;
	}

	/** Beat times in seconds of the song; empty until decoded. */
	public double[] beats() {
		return this.beats;
	}

	public double bpm() {
		return this.bpm;
	}

	/** The beat nearest to a song time, or the time itself when there are no beats. */
	public double nearestBeat(double t) {
		double best = t;
		double distance = Double.MAX_VALUE;
		for (double beat : this.beats) {
			if (Math.abs(beat - t) < distance) {
				distance = Math.abs(beat - t);
				best = beat;
			}
		}
		return best;
	}

	/** The loudest sample between two song times, 0..1. */
	public float peak(double from, double to) {
		short[] s = this.samples;
		if (s == null) {
			return 0.0F;
		}
		int a = Math.max(0, (int) (from * RATE));
		int b = Math.min(s.length, (int) (to * RATE) + 1);
		int max = 0;
		for (int i = a; i < b; i += 4) {
			max = Math.max(max, Math.abs(s[i]));
		}
		return max / 32768.0F;
	}

	/** {@code bands} levels (0..1), low to high, around a song time. */
	public float[] spectrum(double t, int bands) {
		float[] out = new float[bands];
		short[] s = this.samples;
		if (s == null) {
			return out;
		}
		int start = (int) (t * RATE) - WINDOW;
		float[] re = new float[WINDOW * 2];
		float[] im = new float[WINDOW * 2];
		for (int i = 0; i < re.length; i++) {
			int at = start + i;
			if (at >= 0 && at < s.length) {
				re[i] = (float) (s[at] / 32768.0 * (0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / (re.length - 1))));
			}
		}
		fft(re, im);
		double low = Math.log(40.0);
		double high = Math.log(9000.0);
		double perBin = RATE / (double) re.length;
		for (int b = 0; b < bands; b++) {
			int from = (int) (Math.exp(low + (high - low) * b / bands) / perBin);
			int to = Math.max(from + 1, (int) (Math.exp(low + (high - low) * (b + 1) / bands) / perBin));
			double max = 0.0;
			for (int i = from; i < to && i < WINDOW; i++) {
				max = Math.max(max, Math.hypot(re[i], im[i]));
			}
			// Decibels over a 50 dB range, with a lift for the quieter high bands.
			double db = 20.0 * Math.log10(max / 250.0 + 1.0e-6) + 14.0 * b / bands;
			out[b] = (float) Math.max(0.0, Math.min(1.0, (db + 46.0) / 46.0));
		}
		return out;
	}

	private void decode(Path file) {
		Path ffmpeg = Ffmpeg.find();
		if (ffmpeg == null) {
			this.failed = true;
			return;
		}
		try {
			Process process = new ProcessBuilder(ffmpeg.toString(), "-v", "error", "-nostdin", "-i", file.toString(),
					"-t", "900", "-vn", "-ac", "1", "-ar", String.valueOf(RATE), "-f", "s16le", "-")
					.redirectError(ProcessBuilder.Redirect.DISCARD).start();
			byte[] raw;
			try (InputStream in = process.getInputStream()) {
				raw = in.readAllBytes();
			}
			if (raw.length < RATE) {
				this.failed = true;
				return;
			}
			ShortBuffer buffer = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
			short[] s = new short[buffer.remaining()];
			buffer.get(s);
			this.findBeats(s);
			this.samples = s;
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Studio: cannot read the song {}", file.getFileName(), e);
			this.failed = true;
		}
	}

	/** Onsets by spectral flux, the tempo by autocorrelation, then the grid phase that lands on the most onsets. */
	private void findBeats(short[] s) {
		int frames = Math.max(0, (s.length - WINDOW) / HOP);
		if (frames < 64) {
			return;
		}
		float[] flux = new float[frames];
		float[] last = new float[WINDOW / 2];
		float[] re = new float[WINDOW];
		float[] im = new float[WINDOW];
		for (int f = 0; f < frames; f++) {
			for (int i = 0; i < WINDOW; i++) {
				re[i] = (float) (s[f * HOP + i] / 32768.0 * (0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / (WINDOW - 1))));
				im[i] = 0.0F;
			}
			fft(re, im);
			float sum = 0.0F;
			for (int i = 0; i < WINDOW / 2; i++) {
				float magnitude = (float) Math.hypot(re[i], im[i]);
				sum += Math.max(0.0F, magnitude - last[i]) * (i < 12 ? 2.0F : 1.0F);
				last[i] = magnitude;
			}
			flux[f] = sum;
		}
		double perSecond = RATE / (double) HOP;
		int shortest = (int) Math.floor(perSecond * 60.0 / 180.0);
		int longest = (int) Math.ceil(perSecond * 60.0 / 70.0);
		double best = 0.0;
		int lag = 0;
		for (int l = shortest; l <= longest && l < frames; l++) {
			double sum = 0.0;
			for (int i = l; i < frames; i++) {
				sum += flux[i] * flux[i - l];
			}
			sum /= frames - l;
			if (sum > best) {
				best = sum;
				lag = l;
			}
		}
		if (lag == 0) {
			return;
		}
		// Refine the period to a fraction of a frame: a whole-frame lag drifts by seconds over a song.
		double period = lag;
		double phase = 0.0;
		double score = -1.0;
		for (double p = lag - 1.0; p <= lag + 1.0; p += 0.02) {
			for (double o = 0.0; o < p; o += 1.0) {
				double sum = 0.0;
				int n = 0;
				for (double at = o; at < frames - 1; at += p) {
					int i = (int) Math.round(at);
					sum += Math.max(flux[i], Math.max(flux[Math.max(0, i - 1)], flux[Math.min(frames - 1, i + 1)]));
					n++;
				}
				sum /= Math.max(1, n);
				if (sum > score) {
					score = sum;
					period = p;
					phase = o;
				}
			}
		}
		int count = (int) ((frames - phase) / period) + 1;
		double[] found = new double[Math.max(0, count)];
		for (int i = 0; i < found.length; i++) {
			found[i] = (phase + i * period) * HOP / RATE + WINDOW / 2.0 / RATE;
		}
		this.bpm = 60.0 * perSecond / period;
		this.beats = found;
	}

	/** In-place radix-2 FFT; the length is a power of two. */
	private static void fft(float[] re, float[] im) {
		int n = re.length;
		for (int i = 1, j = 0; i < n; i++) {
			int bit = n >> 1;
			for (; (j & bit) != 0; bit >>= 1) {
				j ^= bit;
			}
			j ^= bit;
			if (i < j) {
				float t = re[i];
				re[i] = re[j];
				re[j] = t;
				t = im[i];
				im[i] = im[j];
				im[j] = t;
			}
		}
		for (int length = 2; length <= n; length <<= 1) {
			double angle = -2.0 * Math.PI / length;
			float wr = (float) Math.cos(angle);
			float wi = (float) Math.sin(angle);
			for (int i = 0; i < n; i += length) {
				float cr = 1.0F;
				float ci = 0.0F;
				for (int k = 0; k < length / 2; k++) {
					int a = i + k;
					int b = a + length / 2;
					float tr = re[b] * cr - im[b] * ci;
					float ti = re[b] * ci + im[b] * cr;
					re[b] = re[a] - tr;
					im[b] = im[a] - ti;
					re[a] += tr;
					im[a] += ti;
					float next = cr * wr - ci * wi;
					ci = cr * wi + ci * wr;
					cr = next;
				}
			}
		}
	}
}
