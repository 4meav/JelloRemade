package com.mentalfrostbyte.jello.studio.model;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayFile;
import com.mentalfrostbyte.jello.studio.StudioPaths;
import com.mentalfrostbyte.jello.studio.media.Library;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * One Studio project: clips cut from replays, a camera path, speed keys, titles and UI planes, music and effects.
 * Times named {@code t}, {@code start} and {@code end} are seconds of the <i>output</i> video. Saved as JSON in
 * {@code jello/studio/projects/<id>.json}.
 */
public final class StudioProject {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public String schema = "jello-studio-project/1";
	public String id = UUID.randomUUID().toString().substring(0, 8);
	public String name = "New project";
	public String server = "";
	public long createdAt = System.currentTimeMillis();
	public long modifiedAt = System.currentTimeMillis();
	public List<Clip> clips = new ArrayList<>();
	public List<CameraKey> camera = new ArrayList<>();
	public List<SpeedKey> speed = new ArrayList<>();
	public List<Title> titles = new ArrayList<>();
	public List<Plane> planes = new ArrayList<>();
	public List<Fx> fx = new ArrayList<>();
	public Music music;
	public String aspect = "16:9";
	/** "free" (the keys' own angles), "player" (look at the recording player) or "point" (look at {@link #aimAt}). */
	public String aim = "free";
	public double[] aimAt;
	public boolean snapToBeat = true;
	public List<String> tags = new ArrayList<>();
	public boolean favourite;
	public String thumb = "";

	/** A stretch of one replay. */
	public static final class Clip {
		public String name = "Clip";
		/** Replay file, relative to {@code jello/studio} (or absolute). */
		public String replay = "";
		/** Replay time where the clip starts. */
		public int inMs;
		/** Length on the output timeline, in seconds (speed ramps decide how much replay that covers). */
		public double length = 10.0;

		public Clip copy() {
			Clip c = new Clip();
			c.name = this.name;
			c.replay = this.replay;
			c.inMs = this.inMs;
			c.length = this.length;
			return c;
		}
	}

	public static final class CameraKey {
		public double t;
		public double x;
		public double y;
		public double z;
		public float yaw;
		public float pitch;
		public float roll;
		public float fov = 70.0F;
		/** "linear", "in", "out", "outsoft", "inout", "inout3": easing from this key to the next. */
		public String easing = "inout";
		public double hold;
		public boolean focus;
		public double focusDistance = 20.0;
		public float aperture = 2.0F;

		public CameraKey copy() {
			CameraKey k = new CameraKey();
			k.t = this.t;
			k.x = this.x;
			k.y = this.y;
			k.z = this.z;
			k.yaw = this.yaw;
			k.pitch = this.pitch;
			k.roll = this.roll;
			k.fov = this.fov;
			k.easing = this.easing;
			k.hold = this.hold;
			k.focus = this.focus;
			k.focusDistance = this.focusDistance;
			k.aperture = this.aperture;
			return k;
		}
	}

	public static final class SpeedKey {
		public double t;
		public double speed = 1.0;

		public SpeedKey() {
		}

		public SpeedKey(double t, double speed) {
			this.t = t;
			this.speed = speed;
		}
	}

	public static final class Title {
		/** "title", "beat" or "lower". */
		public String kind = "title";
		public String text = "Jello";
		public String sub = "";
		public double start;
		public double end = 3.0;
		public double fade = 0.28;
		/** Position of the text's left/centre in the frame, 0..1. */
		public double x = 0.06;
		public double y = 0.72;
		/** Text height as a fraction of the frame height. */
		public double size = 0.085;
	}

	public static final class Plane {
		/** "clickgui", "atlas", "keyboard" or "multiplayer". */
		public String screen = "clickgui";
		public String label = "Click GUI";
		/** Captured picture of the screen, relative to {@code jello/studio}. */
		public String image = "";
		public boolean visible = true;
		public double start;
		public double end = 6.0;
		public double fade = 0.28;
		/** Width as a fraction of the frame. */
		public double size = 0.55;
		public double offsetX = 0.12;
		public double offsetY = 0.0;
		/** Pixels of 1080p toward the viewer (positive is nearer). */
		public double depth = 40.0;
		public double yaw = -16.0;
		public double pitch = 3.0;
		public double roll = 1.0;
		public double shadow = 0.34;
		public double focusBlur = 0.0;
		/** True: the camera moves around the plane (the plane is fixed in the world where it first appears). */
		public boolean orbit;
		/** World pose of the plane, filled in the first time it is drawn with {@link #orbit}. */
		public double[] anchor;
	}

	/** "fadein", "fadeout", "flash", "dof" or "roll" over a stretch of the output. */
	public static final class Fx {
		public String type = "fadein";
		public double start;
		public double end = 1.0;
		public double a;
		public double b;

		public Fx() {
		}

		public Fx(String type, double start, double end) {
			this.type = type;
			this.start = start;
			this.end = end;
		}
	}

	public static final class Music {
		/** Audio file, relative to {@code jello/studio} (or absolute). */
		public String file = "";
		public String title = "";
		public String artist = "";
		/** Seconds into the song where the video starts. */
		public double offset;
		public boolean visualizer;
	}

	// ---- camera ----

	/** The path camera at output time {@code t}, with the dutch roll effects and the look-at point applied; null without keys. */
	public CameraPath.Pose cameraAt(List<CameraKey> keys, double t) {
		CameraPath.Pose pose = CameraPath.sample(keys, t);
		if (pose == null) {
			return null;
		}
		float yaw = pose.yaw();
		float pitch = pose.pitch();
		float roll = pose.roll();
		if (this.aim.equals("point") && this.aimAt != null && this.aimAt.length == 3) {
			float[] look = CameraPath.lookAt(pose.x(), pose.y(), pose.z(), this.aimAt[0], this.aimAt[1], this.aimAt[2]);
			yaw = look[0];
			pitch = look[1];
		}
		for (Fx effect : this.fx) {
			// A dutch roll turns the horizon from a to b degrees on top of the path's own roll.
			if (effect.type.equals("roll") && t >= effect.start && t < effect.end) {
				double u = (t - effect.start) / Math.max(1.0e-4, effect.end - effect.start);
				roll += (float) (effect.a + (effect.b - effect.a) * CameraPath.ease("inout", u));
			}
		}
		return new CameraPath.Pose(pose.x(), pose.y(), pose.z(), yaw, pitch, roll, pose.fov(), pose.focus(), pose.focusDistance(),
				pose.aperture());
	}

	// ---- derived ----

	public double duration() {
		double d = 0.0;
		for (Clip clip : this.clips) {
			d += clip.length;
		}
		return d;
	}

	/** Index of the clip at output time {@code t}; the last clip for t at or past the end; -1 when there are none. */
	public int clipAt(double t) {
		double start = 0.0;
		for (int i = 0; i < this.clips.size(); i++) {
			start += this.clips.get(i).length;
			if (t < start) {
				return i;
			}
		}
		return this.clips.size() - 1;
	}

	public double clipStart(int index) {
		double start = 0.0;
		for (int i = 0; i < index && i < this.clips.size(); i++) {
			start += this.clips.get(i).length;
		}
		return start;
	}

	/** The speed multiplier at output time {@code t} (piecewise linear between the keys, 1 without keys). */
	public double speedAt(double t) {
		if (this.speed.isEmpty()) {
			return 1.0;
		}
		SpeedKey first = this.speed.get(0);
		if (t <= first.t) {
			return first.speed;
		}
		for (int i = 1; i < this.speed.size(); i++) {
			SpeedKey b = this.speed.get(i);
			if (t <= b.t) {
				SpeedKey a = this.speed.get(i - 1);
				double u = b.t - a.t <= 1.0e-6 ? 1.0 : (t - a.t) / (b.t - a.t);
				double s = u * u * (3.0 - 2.0 * u);
				return a.speed + (b.speed - a.speed) * s;
			}
		}
		return this.speed.get(this.speed.size() - 1).speed;
	}

	/** Replay seconds covered by the output stretch [from, to] (the integral of the speed). */
	public double replaySeconds(double from, double to) {
		if (to <= from) {
			return 0.0;
		}
		if (this.speed.isEmpty()) {
			return to - from;
		}
		int steps = Math.max(1, (int) Math.ceil((to - from) / 0.02));
		double h = (to - from) / steps;
		double sum = 0.0;
		for (int i = 0; i < steps; i++) {
			sum += this.speedAt(from + (i + 0.5) * h) * h;
		}
		return sum;
	}

	/** Replay time (ms, fractional) shown at output time {@code t}, in the clip {@link #clipAt} picks. */
	public double replayMsAt(double t) {
		int index = this.clipAt(t);
		if (index < 0) {
			return 0.0;
		}
		Clip clip = this.clips.get(index);
		double start = this.clipStart(index);
		return clip.inMs + 1000.0 * this.replaySeconds(start, Math.min(t, start + clip.length));
	}

	public void sortKeys() {
		this.camera.sort(Comparator.comparingDouble(k -> k.t));
		this.speed.sort(Comparator.comparingDouble(k -> k.t));
	}

	/** Splits the clip under {@code t} into two at {@code t}; false when t is at an edge. */
	public boolean splitAt(double t) {
		int index = this.clipAt(t);
		if (index < 0) {
			return false;
		}
		Clip clip = this.clips.get(index);
		double start = this.clipStart(index);
		double local = t - start;
		if (local < 0.2 || local > clip.length - 0.2) {
			return false;
		}
		Clip tail = clip.copy();
		tail.inMs = (int) Math.round(clip.inMs + 1000.0 * this.replaySeconds(start, t));
		tail.length = clip.length - local;
		tail.name = clip.name + " (2)";
		clip.length = local;
		this.clips.add(index + 1, tail);
		return true;
	}

	/** A new, unsaved project with the whole of one replay as its only clip; null when the replay cannot be read. */
	public static StudioProject fromReplay(Path replay) {
		try {
			ReplayFile.Header header = ReplayFile.readHeader(replay);
			int duration = header.durationMs() > 0 ? header.durationMs() : ReplayFile.duration(replay);
			StudioProject project = new StudioProject();
			project.server = header.server();
			project.name = header.server() + " - " + new SimpleDateFormat("MMM d, HH:mm", Locale.ROOT).format(new Date());
			Clip clip = new Clip();
			clip.name = "Clip 1";
			clip.replay = Library.idOf(replay);
			clip.length = Math.max(1.0, duration / 1000.0);
			project.clips.add(clip);
			return project;
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	// ---- storage ----

	public Path file() {
		return StudioPaths.projects().resolve(this.id + ".json");
	}

	public String toJson() {
		return GSON.toJson(this);
	}

	public static StudioProject fromJson(String json) {
		StudioProject project = GSON.fromJson(json, StudioProject.class);
		if (project == null) {
			throw new IllegalArgumentException("empty project");
		}
		for (Clip clip : project.clips) {
			if (clip.replay != null) {
				clip.replay = Library.current(clip.replay);
			}
		}
		return project;
	}

	public void save() throws IOException {
		this.modifiedAt = System.currentTimeMillis();
		StudioPaths.writeAtomically(this.file(), this.toJson().getBytes(StandardCharsets.UTF_8));
	}

	public static StudioProject load(Path file) throws IOException {
		return fromJson(Files.readString(file, StandardCharsets.UTF_8));
	}

	public static List<StudioProject> list() {
		List<StudioProject> out = new ArrayList<>();
		Path dir = StudioPaths.projects();
		if (!Files.isDirectory(dir)) {
			return out;
		}
		try (Stream<Path> files = Files.list(dir)) {
			files.filter(f -> f.getFileName().toString().endsWith(".json")).forEach(f -> {
				try {
					out.add(load(f));
				} catch (IOException | RuntimeException ignored) {
					// A broken project file is skipped, never deleted.
				}
			});
		} catch (IOException ignored) {
			// Listed as empty.
		}
		out.sort(Comparator.comparingLong((StudioProject p) -> p.modifiedAt).reversed());
		return out;
	}
}
