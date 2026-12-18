package com.mentalfrostbyte.jello.studio.export;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayPlayback;
import com.mentalfrostbyte.jello.studio.media.AudioTrack;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.model.StudioProject;
import com.mentalfrostbyte.jello.studio.play.Director;
import com.mentalfrostbyte.jello.studio.play.StudioRender;
import com.mentalfrostbyte.mixin.capture.DeltaTrackerTimerAccessor;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * A frame-exact offline render of a project. The game's tick clock follows the video, not the wall: for every frame the
 * replay is advanced to exactly that frame's time, the world is drawn off screen at the video's size, the overlays are
 * composited and the pixels go to ffmpeg (or into numbered PNG files when there is no ffmpeg). A slow frame only makes
 * the export take longer; nothing is dropped.
 */
public final class Exporter {
	public enum Phase {
		PREPARING, RENDERING, FINISHING, DONE, FAILED, CANCELLED
	}

	/** {@code format}: "mp4-h264-high", "mp4-h264-small", "mp4-h265", "webm-vp9" or "png". */
	public record Settings(int width, int height, int fps, String format, boolean music, boolean visualizer,
						   boolean beatSync, Path file) {
	}

	private record Frame(int[] pixels, double t) {
	}

	private static final Frame END = new Frame(new int[0], 0.0);
	/** Real frames to wait in a freshly loaded world for chunks and entities to settle. */
	private static final int SETTLE_FRAMES = 60;
	/** Longest wait for chunks before a frame is taken anyway. */
	private static final int CHUNK_WAIT_FRAMES = 240;
	public static final double BEAT_SNAP = 0.12;

	private static @Nullable Exporter current;

	private final Director director;
	private final Settings settings;
	private final StudioProject original;
	private final StudioProject project;
	private final int total;
	private final boolean png;
	private final long startedAt = System.currentTimeMillis();
	private final BlockingQueue<Frame> queue = new ArrayBlockingQueue<>(3);
	private final Thread writer;

	private volatile Phase phase = Phase.PREPARING;
	private volatile @Nullable String error;
	private volatile int written;
	private volatile boolean cancelled;
	private volatile boolean writerDone;
	private volatile @Nullable BufferedImage lastFrame;
	private volatile long outputBytes;
	private volatile @Nullable Process process;

	/** Frames drawn so far, the index of the next one. */
	private int rendered;
	/** Readbacks asked for and not yet delivered. */
	private int reading;
	private int settle;
	private int chunkWait;
	private int preparing;
	private long virtualMs;
	private long lastRealMs;
	private long alignedVirtualMs;
	private double alignedReplayMs;
	private int alignedClip = -1;
	private boolean captureWanted;
	private double captureTime;
	private boolean captureTaken;
	private boolean endSent;
	private boolean restored;
	private long finishedAt;

	private @Nullable TextureTarget main;
	private @Nullable TextureTarget hud;

	private final boolean oldVsync;
	private final int oldFramerate;
	private final boolean oldPauseOnLostFocus;

	private Exporter(Director director, Settings settings) {
		this.director = director;
		this.settings = settings;
		this.original = director.project();
		this.project = StudioProject.fromJson(this.original.toJson());
		if (settings.beatSync) {
			nudgeCuts(this.project);
		}
		this.total = Math.max(1, (int) Math.round(this.project.duration() * settings.fps));
		this.png = "png".equals(settings.format) || Ffmpeg.find() == null;
		Minecraft mc = Minecraft.getInstance();
		this.oldVsync = mc.options.enableVsync().get();
		this.oldFramerate = mc.options.framerateLimit().get();
		this.oldPauseOnLostFocus = mc.options.pauseOnLostFocus;
		this.writer = new Thread(this::writeLoop, "Jello-StudioExport");
		this.writer.setDaemon(true);
	}

	public static @Nullable Exporter current() {
		return current;
	}

	public static Exporter start(Director director, Settings settings) {
		if (current != null && current.running()) {
			return current;
		}
		Exporter e = new Exporter(director, settings);
		Minecraft mc = Minecraft.getInstance();
		mc.options.enableVsync().set(false);
		mc.options.framerateLimit().set(260);
		mc.options.pauseOnLostFocus = false;
		director.swap(e.project);
		director.exporting(true);
		e.virtualMs = e.lastRealMs = Util.getMillis();
		current = e;
		if (settings.music && e.project.music != null && !e.project.music.file.isEmpty()) {
			AudioTrack.of(Library.resolve(e.project.music.file));
		}
		e.writer.start();
		director.load(0.0);
		return e;
	}

	/** Moves cuts onto the nearest beat when one is close; returns how far each moved cut went, in seconds. */
	public static List<Double> nudgeCuts(StudioProject project) {
		List<Double> moved = new ArrayList<>();
		if (project.music == null || project.music.file.isEmpty()) {
			return moved;
		}
		AudioTrack track = AudioTrack.of(Library.resolve(project.music.file));
		if (track.beats().length == 0) {
			return moved;
		}
		double at = 0.0;
		for (int i = 0; i + 1 < project.clips.size(); i++) {
			StudioProject.Clip clip = project.clips.get(i);
			StudioProject.Clip next = project.clips.get(i + 1);
			at += clip.length;
			double delta = track.nearestBeat(at + project.music.offset) - project.music.offset - at;
			if (Math.abs(delta) < 0.001 || Math.abs(delta) > BEAT_SNAP || clip.length + delta < 0.2 || next.length - delta < 0.2) {
				continue;
			}
			clip.length += delta;
			next.length -= delta;
			next.inMs = Math.max(0, next.inMs + (int) Math.round(delta * 1000.0));
			at += delta;
			moved.add(delta);
		}
		return moved;
	}

	// ---- state for the progress screen ----

	public Phase phase() {
		return this.phase;
	}

	public boolean running() {
		return this.phase == Phase.PREPARING || this.phase == Phase.RENDERING || this.phase == Phase.FINISHING;
	}

	public @Nullable String error() {
		return this.error;
	}

	public int framesDone() {
		return this.written;
	}

	public int frames() {
		return this.total;
	}

	public double elapsedSeconds() {
		return ((this.running() ? System.currentTimeMillis() : this.finishedAt) - this.startedAt) / 1000.0;
	}

	/** A small copy of a recently written frame, or null. */
	public @Nullable BufferedImage preview() {
		return this.lastFrame;
	}

	public long outputBytes() {
		return this.outputBytes;
	}

	public Settings settings() {
		return this.settings;
	}

	public boolean writingPictures() {
		return this.png;
	}

	/** Where the video (or the folder of frames) goes. */
	public Path output() {
		if (!this.png) {
			return this.settings.file;
		}
		String name = this.settings.file.getFileName().toString();
		int dot = name.lastIndexOf('.');
		return this.settings.file.resolveSibling((dot > 0 ? name.substring(0, dot) : name) + "-frames");
	}

	public StudioProject project() {
		return this.original;
	}

	public void cancel() {
		if (!this.running()) {
			return;
		}
		this.cancelled = true;
		this.queue.clear();
		this.queue.offer(END);
		Process p = this.process;
		if (p != null) {
			p.destroy();
		}
	}

	// ---- hooks ----

	/** For the mixin: the time the game's tick timer should see. */
	public static long gameMillis(long real) {
		Exporter e = current;
		if (e == null || e.restored) {
			return real;
		}
		if (e.phase != Phase.RENDERING) {
			// While a world loads and settles the game runs at its normal pace.
			e.virtualMs += Math.max(0L, Math.min(250L, real - e.lastRealMs));
		}
		e.lastRealMs = real;
		return e.virtualMs;
	}

	public static void beforeFrame(Minecraft mc) {
		Exporter e = current;
		if (e == null || e.restored) {
			return;
		}
		try {
			e.step(mc);
		} catch (Throwable t) {
			Client.logger.error("Studio: the export failed", t);
			e.fail(t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage()));
			e.restore(mc);
		}
	}

	/** Called right after the world was drawn: takes the frame the step asked for. */
	public static void afterWorld(RenderTarget target) {
		Exporter e = current;
		if (e == null || !e.captureWanted) {
			return;
		}
		e.captureWanted = false;
		e.captureTaken = true;
		e.reading++;
		double t = e.captureTime;
		Screenshot.takeScreenshot(target, image -> e.receive(image, t));
	}

	private void receive(NativeImage image, double t) {
		this.reading--;
		try (image) {
			if (this.cancelled || this.phase == Phase.FAILED) {
				return;
			}
			int w = image.getWidth();
			int h = image.getHeight();
			int[] pixels = new int[w * h];
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					pixels[y * w + x] = image.getPixel(x, y) | 0xFF000000;
				}
			}
			// Room was checked before the readback was asked for.
			if (!this.queue.offer(new Frame(pixels, t))) {
				this.fail(JelloText.t("studio.export.encoderBehind", "The encoder fell behind"));
			}
		}
	}

	private void fail(String message) {
		this.error = message;
		this.phase = Phase.FAILED;
		this.finishedAt = System.currentTimeMillis();
		this.queue.clear();
		this.queue.offer(END);
		Process p = this.process;
		if (p != null) {
			p.destroy();
		}
	}

	private void step(Minecraft mc) {
		if (this.cancelled) {
			this.phase = Phase.CANCELLED;
			this.finishedAt = System.currentTimeMillis();
			this.restore(mc);
			return;
		}
		if (this.phase == Phase.FAILED) {
			this.restore(mc);
			return;
		}
		if (this.director.error() != null) {
			this.fail(this.director.error());
			return;
		}
		switch (this.phase) {
			case PREPARING -> this.prepare(mc);
			case RENDERING -> this.render(mc);
			case FINISHING -> this.finish(mc);
			default -> this.restore(mc);
		}
	}

	/** Waits for the replay to be in its world with its chunks built, then lines the clock up with the next frame. */
	private void prepare(Minecraft mc) {
		double t = this.rendered / (double) this.settings.fps;
		this.director.exportAt(t);
		ReplayPlayback.setPaused(true);
		if (++this.preparing > 60_000) {
			this.fail(JelloText.t("studio.export.neverLoaded", "The replay never finished loading"));
			return;
		}
		if (this.director.loading()) {
			this.settle = 0;
			return;
		}
		ReplayPlayback.Session s = ReplayPlayback.current();
		if (s == null) {
			this.fail(JelloText.t("studio.export.replayStopped", "The replay stopped"));
			return;
		}
		if (!mc.levelRenderer.hasRenderedAllSections() && this.preparing < CHUNK_WAIT_FRAMES * 4) {
			return;
		}
		if (++this.settle < SETTLE_FRAMES) {
			return;
		}
		// Tick boundary now; frame times are measured from here.
		DeltaTrackerTimerAccessor timer = (DeltaTrackerTimerAccessor) (Object) mc.getDeltaTracker();
		timer.sigma$setLastMs(this.virtualMs);
		timer.sigma$setDeltaTickResidual(0.0F);
		this.alignedVirtualMs = this.virtualMs;
		this.alignedReplayMs = s.reachedMs();
		this.alignedClip = this.project.clipAt(t);
		ReplayPlayback.setSpeed(1.0F);
		ReplayPlayback.setPaused(false);
		this.settle = 0;
		this.preparing = 0;
		this.chunkWait = 0;
		this.phase = Phase.RENDERING;
		this.advanceTo(t);
	}

	/** Sets the clock so the ticks before the next frame bring the replay to output time {@code t}. */
	private void advanceTo(double t) {
		double ahead = this.project.replayMsAt(t) - this.alignedReplayMs;
		this.virtualMs = Math.max(this.virtualMs, this.alignedVirtualMs + Math.round(Math.max(0.0, ahead)));
	}

	private void render(Minecraft mc) {
		// Wait for the encoder; the clock does not move, so nothing is missed.
		if (this.reading > 0 || this.queue.remainingCapacity() == 0) {
			return;
		}
		double t = this.rendered / (double) this.settings.fps;
		if (this.director.loading()) {
			return;
		}
		this.director.exportAt(t);
		this.captureTime = t;
		boolean chunksBuilt = mc.levelRenderer.hasRenderedAllSections();
		boolean take = chunksBuilt || this.chunkWait >= CHUNK_WAIT_FRAMES;
		this.captureWanted = take;
		this.captureTaken = false;
		this.renderWorld(mc);
		this.captureWanted = false;
		if (!take) {
			this.chunkWait++;
			return;
		}
		if (!this.captureTaken) {
			if (++this.chunkWait > CHUNK_WAIT_FRAMES * 2) {
				this.fail(JelloText.t("studio.export.worldNotDrawn", "The world could not be drawn"));
			}
			return;
		}
		this.chunkWait = 0;
		this.rendered++;
		if (this.rendered >= this.total) {
			ReplayPlayback.setPaused(true);
			this.phase = Phase.FINISHING;
			return;
		}
		double next = this.rendered / (double) this.settings.fps;
		int clip = this.project.clipAt(next);
		boolean cut = clip != this.alignedClip
				&& (this.director.needsReload(next) || Math.abs(this.project.replayMsAt(next) - this.project.replayMsAt(t)) > 500.0);
		if (cut) {
			// The next clip is somewhere else in time: wind there, settle, and line the clock up again.
			this.phase = Phase.PREPARING;
			if (this.director.needsReload(next)) {
				this.director.load(next);
			} else {
				this.director.windTo(next);
			}
			return;
		}
		this.alignedClip = clip;
		this.advanceTo(next);
	}

	/** One world render at the video's size into Studio's own targets. */
	private void renderWorld(Minecraft mc) {
		if (this.main == null) {
			TextureTarget[] targets = StudioRender.targets(mc, "Jello Studio export", this.settings.width, this.settings.height);
			this.main = targets[0];
			this.hud = targets[1];
		}
		StudioRender.drawWorld(mc, this.main, this.hud);
	}

	private void finish(Minecraft mc) {
		if (this.reading == 0 && !this.endSent && this.queue.offer(END)) {
			this.endSent = true;
		}
		if (this.writerDone) {
			this.phase = this.error == null ? Phase.DONE : Phase.FAILED;
			this.finishedAt = System.currentTimeMillis();
			this.restore(mc);
		}
	}

	private void restore(Minecraft mc) {
		if (this.restored || this.reading > 0 && this.phase != Phase.FAILED) {
			return;
		}
		this.restored = true;
		this.captureWanted = false;
		mc.options.enableVsync().set(this.oldVsync);
		mc.options.framerateLimit().set(this.oldFramerate);
		mc.options.pauseOnLostFocus = this.oldPauseOnLostFocus;
		DeltaTrackerTimerAccessor timer = (DeltaTrackerTimerAccessor) (Object) mc.getDeltaTracker();
		timer.sigma$setLastMs(Util.getMillis());
		timer.sigma$setDeltaTickResidual(0.0F);
		if (this.main != null) {
			this.main.destroyBuffers();
			this.main = null;
		}
		if (this.hud != null) {
			this.hud.destroyBuffers();
			this.hud = null;
		}
		ReplayPlayback.setPaused(true);
		this.director.swap(this.original);
		this.director.exporting(false);
		if (Director.active() == this.director) {
			this.director.seek(0.0);
		}
	}

	// ---- the writer thread ----

	private void writeLoop() {
		Path out = this.output();
		Path log = null;
		OutputStream pipe = null;
		boolean complete = false;
		try {
			Files.createDirectories(out.toAbsolutePath().getParent());
			if (this.png) {
				Files.createDirectories(out);
			}
			byte[] bytes = null;
			BufferedImage first = null;
			// The poster: from the middle, since a video's ends are often faded to black.
			BufferedImage middle = null;
			while (true) {
				Frame frame = this.queue.take();
				if (frame == END) {
					break;
				}
				int w = this.settings.width;
				int h = this.settings.height;
				if (Overlay.anything(this.project, frame.t, this.settings.visualizer)) {
					Overlay.draw(frame.pixels, w, h, this.project, frame.t, this.settings.visualizer);
				}
				if (this.png) {
					BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
					image.setRGB(0, 0, w, h, frame.pixels, 0, w);
					ImageIO.write(image, "png", out.resolve(String.format(Locale.ROOT, "frame_%05d.png", this.written)).toFile());
				} else {
					if (pipe == null) {
						log = Files.createTempFile("jello-studio-ffmpeg", ".log");
						ProcessBuilder builder = new ProcessBuilder(this.command(out));
						builder.redirectError(log.toFile());
						builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
						Process started = builder.start();
						this.process = started;
						pipe = new BufferedOutputStream(started.getOutputStream(), 1 << 20);
						bytes = new byte[w * h * 4];
					}
					// ARGB ints in little-endian order are the bytes B, G, R, A.
					ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(frame.pixels);
					pipe.write(bytes);
				}
				if (first == null) {
					first = small(frame.pixels, w, h);
				}
				this.written++;
				if (middle == null && this.written >= this.total / 2) {
					middle = small(frame.pixels, w, h);
				}
				if (this.written % 8 == 1) {
					this.lastFrame = small(frame.pixels, w, h);
				}
			}
			if (this.cancelled || this.phase == Phase.FAILED) {
				return;
			}
			if (pipe != null) {
				pipe.close();
				pipe = null;
				Process p = this.process;
				if (p != null && (!p.waitFor(10, TimeUnit.MINUTES) || p.exitValue() != 0)) {
					throw new IOException("ffmpeg failed: " + lastLine(log));
				}
			}
			complete = this.written > 0;
			if (complete) {
				this.lastFrame = middle != null ? middle : first;
				this.publish(out, this.lastFrame);
			}
		} catch (IOException e) {
			if (!this.cancelled) {
				String detail = log == null ? "" : lastLine(log);
				this.error = detail.isEmpty() ? JelloText.t("studio.export.cannotWrite", "Cannot write the video: {0}", e.getMessage()) : "ffmpeg: " + detail;
				Client.logger.warn("Studio: export failed", e);
				this.fail(this.error);
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} finally {
			if (pipe != null) {
				try {
					pipe.close();
				} catch (IOException ignored) {
					// The process is gone.
				}
			}
			Process p = this.process;
			if (p != null && p.isAlive()) {
				p.destroy();
				try {
					p.waitFor(5, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}
			if (!complete) {
				this.deletePartial(out);
			}
			if (log != null) {
				try {
					Files.deleteIfExists(log);
				} catch (IOException ignored) {
					// A temporary file.
				}
			}
			this.writerDone = true;
		}
	}

	private List<String> command(Path out) {
		Path ffmpeg = Ffmpeg.find();
		if (ffmpeg == null) {
			throw new IllegalStateException("ffmpeg is gone");
		}
		double seconds = this.total / (double) this.settings.fps;
		List<String> args = new ArrayList<>(List.of(ffmpeg.toString(), "-y", "-hide_banner", "-loglevel", "error",
				"-f", "rawvideo", "-pix_fmt", "bgra", "-s", this.settings.width + "x" + this.settings.height,
				"-r", String.valueOf(this.settings.fps), "-i", "pipe:0"));
		StudioProject.Music music = this.project.music;
		Path song = this.settings.music && music != null && !music.file.isEmpty() ? Library.resolve(music.file) : null;
		if (song != null && Files.isRegularFile(song)) {
			args.addAll(List.of("-ss", number(Math.max(0.0, music.offset)), "-t", number(seconds), "-i", song.toString(),
					"-map", "0:v:0", "-map", "1:a:0",
					"-af", "afade=t=out:st=" + number(Math.max(0.0, seconds - 1.5)) + ":d=1.5"));
			args.addAll("webm-vp9".equals(this.settings.format)
					? List.of("-c:a", "libopus", "-b:a", "160k")
					: List.of("-c:a", "aac", "-b:a", "192k"));
		} else {
			args.add("-an");
		}
		args.addAll(switch (this.settings.format) {
			case "mp4-h264-small" -> List.of("-c:v", "libx264", "-preset", "medium", "-crf", "25", "-pix_fmt", "yuv420p",
					"-movflags", "+faststart");
			case "mp4-h265" -> List.of("-c:v", "libx265", "-preset", "medium", "-crf", "22", "-pix_fmt", "yuv420p",
					"-tag:v", "hvc1", "-movflags", "+faststart");
			case "webm-vp9" -> List.of("-c:v", "libvpx-vp9", "-crf", "31", "-b:v", "0", "-row-mt", "1", "-deadline", "good",
					"-cpu-used", "2", "-pix_fmt", "yuv420p");
			default -> List.of("-c:v", "libx264", "-preset", "medium", "-crf", "18", "-pix_fmt", "yuv420p",
					"-movflags", "+faststart");
		});
		args.add(out.toString());
		return args;
	}

	private static String number(double value) {
		return String.format(Locale.ROOT, "%.3f", value);
	}

	private static String lastLine(@Nullable Path log) {
		if (log == null) {
			return "";
		}
		try {
			String text = Files.readString(log, StandardCharsets.UTF_8).strip();
			String line = text.substring(text.lastIndexOf('\n') + 1).strip();
			// No folders of this computer on screen.
			line = line.replace(File.separatorChar, '/').replaceAll("[A-Za-z]:/(?:[^/:]+/)+", "");
			return line.length() > 140 ? line.substring(0, 140) : line;
		} catch (IOException e) {
			return "";
		}
	}

	private static BufferedImage small(int[] pixels, int w, int h) {
		BufferedImage full = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		full.setRGB(0, 0, w, h, pixels, 0, w);
		BufferedImage out = new BufferedImage(480, Math.max(1, 480 * h / w), BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(full, 0, 0, out.getWidth(), out.getHeight(), null);
		g.dispose();
		return out;
	}

	/** Titles the new video in the library, gives it a poster and lets the launcher's index know. */
	private void publish(Path out, @Nullable BufferedImage poster) {
		try {
			if (Files.isDirectory(out)) {
				try (Stream<Path> files = Files.list(out)) {
					this.outputBytes = files.mapToLong(p -> p.toFile().length()).sum();
				}
			} else {
				this.outputBytes = Files.size(out);
			}
			String id = Library.idOf(out);
			Library.describeExport(id, this.original.name, this.original.server,
					(int) Math.round(this.total * 1000.0 / this.settings.fps), this.settings.width, this.settings.height,
					this.settings.fps, this.original.id, this.original.tags);
			if (poster != null) {
				Path file = Library.posterFor(id);
				Files.createDirectories(file.getParent());
				ImageIO.write(poster, "png", file.toFile());
			}
			Library.scan();
		} catch (IOException | RuntimeException e) {
			// The video is there; only its library entry is incomplete.
			Client.logger.warn("Studio: cannot add the export to the library", e);
		}
	}

	private void deletePartial(Path out) {
		try {
			if (this.png && Files.isDirectory(out)) {
				try (Stream<Path> files = Files.walk(out)) {
					files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
				}
			} else {
				Files.deleteIfExists(out);
			}
		} catch (IOException ignored) {
			// Left behind; the library shows it and it can be deleted there.
		}
	}
}
