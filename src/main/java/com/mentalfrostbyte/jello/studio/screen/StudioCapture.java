package com.mentalfrostbyte.jello.studio.screen;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayPlayback;
import com.mentalfrostbyte.jello.studio.StudioEntry;
import com.mentalfrostbyte.jello.studio.StudioPaths;
import com.mentalfrostbyte.jello.studio.StudioPrefs;
import com.mentalfrostbyte.jello.studio.buffer.InstantReplay;
import com.mentalfrostbyte.jello.studio.export.Exporter;
import com.mentalfrostbyte.jello.studio.media.AudioTrack;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.model.CameraPath;
import com.mentalfrostbyte.jello.studio.model.StudioProject;
import com.mentalfrostbyte.jello.studio.play.Director;
import com.mentalfrostbyte.jello.studio.play.PlaneCapture;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Random;

/**
 * The {@code studio ...} commands of the scripted capture runner: seeds a project and walks Studio's screens for the
 * board screenshots. Development only.
 */
public final class StudioCapture {
	private static boolean saving;
	private static long waitingSince;
	private static long reportedAt;
	private static InstantReplay.@Nullable Saved saved;

	private StudioCapture() {
	}

	/** @return false when the command has to be asked again next frame (it is waiting for something). */
	public static boolean run(Minecraft mc, String line) {
		boolean finished = step(mc, line);
		if (!finished && System.currentTimeMillis() - reportedAt > 5_000L) {
			reportedAt = System.currentTimeMillis();
			report(mc, line);
		}
		if (finished) {
			waitingSince = 0L;
		} else if (waitingSince == 0L) {
			waitingSince = System.currentTimeMillis();
		} else if (System.currentTimeMillis() - waitingSince > 300_000L) {
			throw new IllegalStateException("studio: gave up waiting at " + line);
		}
		return finished;
	}

	private static boolean step(Minecraft mc, String line) {
		String[] a = line.split("\\s+");
		switch (a[0]) {
			case "music" -> writeSong();
			case "prefs" -> {
				StudioPrefs prefs = StudioPrefs.get();
				prefs.buffer = true;
				prefs.showPill = true;
				prefs.save();
			}
			case "save" -> {
				if (!saving) {
					saving = true;
					saved = null;
					StudioEntry.saveReplay();
				}
				if (InstantReplay.isSaving()) {
					return false;
				}
				saving = false;
				Client.logger.info("[capture] studio replay saved: {}", newestReplay());
			}
			case "library" -> StudioEntry.openLibrary();
			case "settings" -> StudioEntry.openSettings();
			case "project" -> {
				Path replay = newestReplay();
				if (replay == null) {
					throw new IllegalStateException("studio: no saved replay");
				}
				seed(mc, replay, Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]));
			}
			case "wait" -> {
				Director director = Director.active();
				boolean ready = director != null && director.ready() && !director.loading() && !PlaneCapture.busy();
				if (!ready && director != null && director.error() != null) {
					throw new IllegalStateException("studio: " + director.error());
				}
				return ready;
			}
			case "mode" -> editor(mc).setMode(EditorScreen.Mode.valueOf(a[1].toUpperCase(Locale.ROOT)));
			case "seek" -> editor(mc).seek(Double.parseDouble(a[1]));
			case "select" -> {
				EditorScreen editor = editor(mc);
				StudioProject project = editor.project;
				editor.selected = switch (a[1]) {
					case "key" -> project.camera.get(Integer.parseInt(a[2]));
					case "plane" -> project.planes.get(0);
					case "title" -> project.titles.get(0);
					default -> null;
				};
			}
			case "preset" -> editor(mc).pathView.preset(a[1]);
			case "plane" -> {
				EditorScreen editor = editor(mc);
				if (PlaneCapture.busy()) {
					return false;
				}
				editor.capturePlane(a[1], () -> {
					StudioProject.Plane plane = new StudioProject.Plane();
					plane.screen = a[1];
					plane.label = a[2].replace('_', ' ');
					plane.image = PlaneCapture.imageOf(a[1]);
					plane.start = Double.parseDouble(a[3]);
					plane.end = Math.min(plane.start + 6.0, editor.project.duration());
					editor.edit(() -> editor.project.planes.add(plane));
				});
			}
			case "export" -> mc.gui.setScreen(new ExportScreen(editor(mc)));
			case "render" -> {
				StudioPrefs prefs = StudioPrefs.get();
				prefs.resolution = a[1];
				prefs.fps = Integer.parseInt(a[2]);
				prefs.format = "mp4-h264-high";
				prefs.includeMusic = true;
				prefs.burnVisualizer = true;
				Director director = Director.active();
				if (director == null || !(mc.gui.screen() instanceof ExportScreen screen)) {
					throw new IllegalStateException("studio: open the export screen first");
				}
				screen.start();
			}
			case "wait-export" -> {
				Exporter export = Exporter.current();
				if (export != null && export.phase() == Exporter.Phase.FAILED) {
					throw new IllegalStateException("studio: export failed: " + export.error());
				}
				double part = a.length > 1 ? Double.parseDouble(a[1]) : 1.0;
				if (export == null) {
					return false;
				}
				if (part >= 1.0) {
					if (export.phase() != Exporter.Phase.DONE) {
						return false;
					}
					Client.logger.info("[capture] studio export: {} ({} frames, {} bytes)", StudioPaths.display(export.output()),
							export.framesDone(), export.outputBytes());
					return true;
				}
				return export.framesDone() >= export.frames() * part;
			}
			case "state" -> report(mc, line);
			case "close" -> {
				if (mc.gui.screen() != null) {
					mc.gui.screen().onClose();
				}
			}
			default -> throw new UnsupportedOperationException("studio " + a[0]);
		}
		return true;
	}

	private static void report(Minecraft mc, String line) {
		ReplayPlayback.Session s = ReplayPlayback.current();
		Director director = Director.active();
		Client.logger.info("[capture] studio state at '{}': screen={} level={} player={} session={} seeking={} reached={}/{} "
						+ "director={} time={} ready={} planes={} error={}",
				line, mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName(), mc.level != null,
				mc.player != null, s != null, s != null && s.seeking(), s == null ? -1 : s.reachedMs(),
				s == null ? -1 : s.durationMs(), director != null, director == null ? -1 : director.time(),
				director != null && director.ready(), PlaneCapture.busy(), director == null ? "" : director.error());
	}

	private static EditorScreen editor(Minecraft mc) {
		if (mc.gui.screen() instanceof EditorScreen editor) {
			return editor;
		}
		throw new IllegalStateException("studio: the editor is not open");
	}

	private static @Nullable Path newestReplay() {
		return Library.scan().stream()
				.filter(i -> i.kind == Library.Kind.REPLAY)
				.max((x, y) -> Long.compare(x.createdAt, y.createdAt))
				.map(i -> i.file)
				.orElse(null);
	}

	/** A project that shows every track: two clips, an orbit around the given point, a ramp, titles, effects and music. */
	private static void seed(Minecraft mc, Path replay, double cx, double cy, double cz) {
		StudioProject project = StudioProject.fromReplay(replay);
		if (project == null) {
			throw new IllegalStateException("studio: the replay cannot be read");
		}
		project.name = "Cherry plateau flyover";
		double total = project.duration();
		double cut = Math.round(total * 0.55 * 2.0) / 2.0;
		project.splitAt(cut);
		project.camera.addAll(CameraPath.build(new CameraPath.Preset("orbit", cx, cy + 1.0, cz, 14.0, 7.0, 1.5, 270.0, true, 0.0,
				8.0, -90.0), 0.0, total, 70.0F));
		project.speed.add(new StudioProject.SpeedKey(0.0, 1.0));
		project.speed.add(new StudioProject.SpeedKey(total * 0.45, 0.5));
		project.speed.add(new StudioProject.SpeedKey(total * 0.6, 1.0));
		StudioProject.Title title = new StudioProject.Title();
		title.text = "Cherry plateau";
		title.start = 0.3;
		title.end = Math.min(4.5, total);
		project.titles.add(title);
		StudioProject.Title lower = new StudioProject.Title();
		lower.kind = "lower";
		lower.text = "Capture";
		lower.sub = "Jello Studio";
		lower.y = 0.82;
		lower.start = total * 0.65;
		lower.end = total - 0.4;
		project.titles.add(lower);
		project.fx.add(new StudioProject.Fx("fadein", 0.0, 0.8));
		StudioProject.Fx roll = new StudioProject.Fx("roll", total * 0.4, total * 0.7);
		roll.b = 10.0;
		project.fx.add(roll);
		project.fx.add(new StudioProject.Fx("fadeout", total - 1.0, total));
		Path song = StudioPaths.music().resolve("Jello - Capture Beat.wav");
		if (Files.isRegularFile(song)) {
			StudioProject.Music music = new StudioProject.Music();
			music.file = Library.idOf(song);
			music.artist = "Jello";
			music.title = "Capture Beat";
			music.visualizer = true;
			project.music = music;
			AudioTrack.of(song);
		}
		try {
			project.save();
		} catch (IOException e) {
			throw new IllegalStateException("studio: cannot save the project", e);
		}
		EditorScreen editor = new EditorScreen(project, null);
		editor.leaveAgreed = true; // the "leave this world?" question is answered for the script
		mc.gui.setScreen(editor);
	}

	/** 30 seconds at 120 beats a minute: a kick on every beat, a hat between them and a slow chord, made here. */
	private static void writeSong() {
		int rate = 44100;
		int seconds = 30;
		short[] samples = new short[rate * seconds];
		Random noise = new Random(7L);
		for (int i = 0; i < samples.length; i++) {
			double t = i / (double) rate;
			double beat = t % 0.5;
			double off = (t + 0.25) % 0.5;
			double kick = Math.sin(2.0 * Math.PI * (55.0 * beat + 3.0 * (1.0 - Math.exp(-beat * 30.0)))) * Math.exp(-beat * 12.0);
			double hat = (noise.nextDouble() * 2.0 - 1.0) * Math.exp(-off * 60.0) * 0.25;
			double chord = 0.0;
			for (double f : new double[]{220.0, 261.63, 329.63}) {
				chord += Math.sin(2.0 * Math.PI * f * t) * 0.05;
			}
			samples[i] = (short) Math.max(-32767.0, Math.min(32767.0, (kick * 0.8 + hat + chord) * 26000.0));
		}
		ByteBuffer out = ByteBuffer.allocate(44 + samples.length * 2).order(ByteOrder.LITTLE_ENDIAN);
		out.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + samples.length * 2)
				.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16).putShort((short) 1).putShort((short) 1)
				.putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16)
				.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(samples.length * 2);
		for (short sample : samples) {
			out.putShort(sample);
		}
		try {
			StudioPaths.ensure();
			Files.write(StudioPaths.music().resolve("Jello - Capture Beat.wav"), out.array());
		} catch (IOException e) {
			throw new IllegalStateException("studio: cannot write the test song", e);
		}
	}
}
