package com.mentalfrostbyte.jello.studio.screen;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.studio.media.AudioTrack;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.model.StudioProject;
import com.mentalfrostbyte.jello.studio.play.Director;
import com.mentalfrostbyte.jello.studio.ui.StudioStyle;
import com.mentalfrostbyte.jello.studio.ui.Icons;
import com.mentalfrostbyte.jello.studio.ui.StudioScreen;
import com.mentalfrostbyte.jello.studio.ui.Ui;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;

/** The tracks under the preview: camera keys, speed, clips and cuts, music, visualizer, titles and effects. */
final class EditorTimeline {
	private static final float LABELS = 168.0F;

	/** Something on a track that a right click can reach. */
	private record Hit(float x, float y, float w, float h, Object item) {
	}

	private final EditorScreen editor;
	private float pps = 46.0F;
	private double scroll;
	private final List<Hit> hits = new ArrayList<>();
	private @Nullable Object menuFor;
	private float menuX;
	private float menuY;
	private boolean addMenu;
	private float width = 1760.0F;

	EditorTimeline(EditorScreen editor) {
		this.editor = editor;
	}

	private float tx(double t) {
		return LABELS + 14.0F + (float) ((t - this.scroll) * this.pps);
	}

	private double time(float x) {
		return this.scroll + (x - LABELS - 14.0F) / this.pps;
	}

	private double clamp(double t) {
		return Math.max(0.0, Math.min(this.editor.project.duration(), t));
	}

	void rightClick(float x, float y) {
		this.menuFor = null;
		this.addMenu = false;
		for (int i = this.hits.size() - 1; i >= 0; i--) {
			Hit hit = this.hits.get(i);
			if (x >= hit.x() && y >= hit.y() && x < hit.x() + hit.w() && y < hit.y() + hit.h()) {
				this.menuFor = hit.item();
				this.menuX = x;
				this.menuY = y;
				this.editor.selected = hit.item();
				return;
			}
		}
	}

	void draw(Ui ui, float top, float width, float height, boolean compact) {
		this.width = width;
		this.hits.clear();
		StudioProject project = this.editor.project;
		double duration = project.duration();
		float visible = (width - LABELS - 28.0F) / this.pps;
		this.scroll = Math.max(0.0, Math.min(Math.max(0.0, duration - visible * 0.9), this.scroll));
		Director d = this.editor.director;
		if (d != null && d.playing() && (d.time() < this.scroll || d.time() > this.scroll + visible - 0.5)) {
			this.scroll = Math.max(0.0, d.time() - 0.5);
		}

		ui.rect(0.0F, top, width, height, StudioStyle.darkPanel());
		ui.rect(0.0F, top, width, 1.0F, StudioStyle.darkEdge());
		ui.mid(JelloText.t("studio.timeline.tracks", "Tracks"), 14.0F, top + 15.0F, 12.0F, StudioStyle.darkFaint());
		this.editor.iconButton(ui, "add-track", Icons.PLUS, LABELS - 40.0F, top + 1.0F, true, () -> this.addMenu = !this.addMenu);
		ui.scroll("timeline", 0.0F, top, width, height, delta -> {
			if (com.mentalfrostbyte.jello.util.client.Shortcuts.down()) { // Command on a Mac
				float x = ui.pointerX();
				double at = this.time(x);
				this.pps = Math.max(8.0F, Math.min(240.0F, this.pps * (delta > 0 ? 1.2F : 1.0F / 1.2F)));
				this.scroll = at - (x - LABELS - 14.0F) / this.pps;
			} else {
				this.scroll -= delta * 60.0F / this.pps;
			}
		});

		float y = top + 28.0F;
		float bottom = top + height - (compact ? 24.0F : 30.0F);
		this.ruler(ui, top, width, bottom);
		if (compact) {
			y = this.clips(ui, y, 46.0F, JelloText.t("studio.timeline.footage", "Footage"), JelloText.t("studio.timeline.clipsCount", "{0} clips", project.clips.size()));
			y = this.camera(ui, y, 34.0F);
			y = this.titles(ui, y, 88.0F, JelloText.t("studio.timeline.titlesPlanes", "Titles & planes"), JelloText.t("studio.timeline.planesTitles", "{0} planes · {1} titles", project.planes.size(), project.titles.size()));
			this.music(ui, y, 42.0F);
		} else {
			y = this.camera(ui, y, 46.0F);
			y = this.speed(ui, y, 64.0F);
			y = this.clips(ui, y, 50.0F, JelloText.t("studio.timeline.cutsClips", "Cuts & clips"), JelloText.t("studio.timeline.clipsCuts", "{0} clips · {1} cuts", project.clips.size(), Math.max(0, project.clips.size() - 1)));
			y = this.music(ui, y, 62.0F);
			y = this.visualizer(ui, y, 36.0F);
			y = this.titles(ui, y, 46.0F, JelloText.t("studio.timeline.titles", "Titles"), JelloText.t("studio.timeline.titlesPlanesCount", "{0} titles · {1} planes", project.titles.size(), project.planes.size()));
			this.effects(ui, y, 44.0F);
		}
		this.playhead(ui, top, bottom);
		this.status(ui, bottom, width, height - (bottom - top));
		this.menus(ui, top);
	}

	private void ruler(Ui ui, float top, float width, float bottom) {
		double duration = this.editor.project.duration();
		float from = LABELS + 14.0F;
		ui.ruler(from, top + 8.0F, width - from, this.scroll, this.scroll + (width - from) / this.pps, EditorTimeline::tick);
		StudioProject.Music music = this.editor.project.music;
		if (music != null && !music.file.isEmpty()) {
			for (double beat : AudioTrack.of(Library.resolve(music.file)).beats()) {
				double t = beat - music.offset;
				float x = this.tx(t);
				if (t >= 0.0 && t <= duration && x >= LABELS && x < width) {
					ui.rect(x, top + 21.0F, 1.0F, 5.0F, Ui.alpha(StudioStyle.camera(), 0.7F));
				}
			}
		}
		ui.drag("ruler", LABELS, top, width - LABELS, 28.0F, new StudioScreen.Drag() {
			@Override
			public void move(float x, float y) {
				Director d = EditorTimeline.this.editor.director;
				if (d != null) {
					d.scrubbing(true);
					d.seek(EditorTimeline.this.clamp(EditorTimeline.this.time(x)));
				}
			}

			@Override
			public void release(float x, float y) {
				Director d = EditorTimeline.this.editor.director;
				if (d != null) {
					d.scrubbing(false);
				}
			}
		});
	}

	private void row(Ui ui, float y, float h, Icons icon, String name, String detail) {
		ui.rect(0.0F, y, this.width, 1.0F, StudioStyle.darkEdge());
		ui.rect(LABELS - 1.0F, y, 1.0F, h, StudioStyle.darkEdge());
		ui.icon(icon, 16.0F, y + h / 2.0F - 7.0F, 14.0F, StudioStyle.darkMuted());
		if (h >= 42.0F) {
			ui.mid(name, 44.0F, y + h / 2.0F - 7.0F, 13.0F, StudioStyle.darkInk(), Ui.Weight.MEDIUM);
			ui.mid(ui.fit(detail, 10.0F, Ui.Weight.LIGHT, LABELS - 52.0F), 44.0F, y + h / 2.0F + 9.0F, 10.0F, StudioStyle.darkFaint());
		} else {
			ui.mid(name, 44.0F, y + h / 2.0F, 13.0F, StudioStyle.darkInk(), Ui.Weight.MEDIUM);
		}
		// Empty track: click to put the playhead there.
		ui.click("row:" + name, LABELS, y, this.width - LABELS, h, () -> {
			this.editor.selected = null;
			this.editor.seek(this.clamp(this.time(ui.pointerX())));
		});
	}

	private float camera(Ui ui, float y, float h) {
		StudioProject project = this.editor.project;
		this.row(ui, y, h, Icons.VIDEO, JelloText.t("studio.timeline.camera", "Camera"), JelloText.t("studio.timeline.keyframes", "{0} keyframes · K adds", project.camera.size()));
		if (h >= 42.0F) {
			this.editor.iconButton(ui, "add-key", Icons.PLUS, LABELS - 40.0F, y + h / 2.0F - 15.0F, true, this.editor::addCameraKey);
		}
		float mid = y + h / 2.0F;
		ui.clip(LABELS, y, this.width - LABELS, h, () -> {
			if (project.camera.size() > 1) {
				float a = this.tx(project.camera.get(0).t);
				float b = this.tx(project.camera.get(project.camera.size() - 1).t);
				ui.rect(a, mid - 3.0F, b - a, 6.0F, Ui.alpha(Ui.accent(), 0.35F));
			}
			if (project.camera.isEmpty()) {
				ui.mid(JelloText.t("studio.timeline.noKeysTheVideoLooks", "No keys: the video looks through the recording player's eyes"), LABELS + 16.0F, mid, 11.0F, StudioStyle.darkFaint());
			}
			for (StudioProject.CameraKey key : project.camera) {
				float x = this.tx(key.t);
				boolean on = this.editor.selected == key;
				float r = on ? 9.0F : 7.0F;
				diamond(ui, x, mid, r + 2.0F, on ? Ui.alpha(Ui.accent(), 0.4F) : 0);
				diamond(ui, x, mid, r, on ? StudioStyle.onDark() : Ui.accent());
				this.hits.add(new Hit(x - 9.0F, y, 18.0F, h, key));
				ui.drag("key:" + System.identityHashCode(key), x - 9.0F, y, 18.0F, h, new StudioScreen.Drag() {
					private float from;
					private double at;
					private boolean moved;

					@Override
					public void press(float px, float py) {
						this.from = px;
						this.at = key.t;
						this.moved = false;
						EditorTimeline.this.editor.selected = key;
						EditorTimeline.this.editor.seek(key.t);
					}

					@Override
					public void move(float px, float py) {
						if (!this.moved && Math.abs(px - this.from) < 4.0F) {
							return;
						}
						if (!this.moved) {
							this.moved = true;
							EditorTimeline.this.editor.checkpoint();
						}
						key.t = EditorTimeline.this.clamp(EditorTimeline.this.editor.snap(this.at + (px - this.from) / EditorTimeline.this.pps));
						EditorTimeline.this.editor.project.sortKeys();
						EditorTimeline.this.editor.seek(key.t);
						EditorTimeline.this.editor.changed();
					}
				});
			}
		});
		return y + h;
	}

	/** A diamond from stacked strips (the canvas has no rotation). */
	private static void diamond(Ui ui, float cx, float cy, float r, int color) {
		if (color == 0) {
			return;
		}
		for (float dy = -r; dy < r; dy += 1.0F) {
			float w = r - Math.abs(dy + 0.5F);
			ui.rect(cx - w, cy + dy, w * 2.0F, 1.0F, color);
		}
	}

	private float speed(Ui ui, float y, float h) {
		StudioProject project = this.editor.project;
		double low = 10.0;
		double high = 0.0;
		for (StudioProject.SpeedKey key : project.speed) {
			low = Math.min(low, key.speed);
			high = Math.max(high, key.speed);
		}
		String range = project.speed.isEmpty() ? JelloText.t("studio.timeline.1Throughout", "1× throughout")
				: JelloText.t("studio.timeline.ramp", "ramp {0}", String.format(Locale.ROOT, "%.1f× – %.1f×", low, high));
		this.row(ui, y, h, Icons.DOT, JelloText.t("studio.timeline.speed", "Speed"), range);
		this.editor.iconButton(ui, "add-speed", Icons.PLUS, LABELS - 40.0F, y + h / 2.0F - 15.0F, true, () -> {
			double t = this.editor.snap(this.editor.time());
			StudioProject.SpeedKey key = new StudioProject.SpeedKey(t, project.speedAt(t));
			this.editor.edit(() -> project.speed.add(key));
			this.editor.selected = key;
		});
		float one = y + h * 0.42F;
		float unit = h * 0.24F;
		ui.clip(LABELS, y, this.width - LABELS, h, () -> {
			ui.mid("2×", LABELS + 4.0F, one - unit, 9.0F, StudioStyle.darkFaint());
			ui.mid("1×", LABELS + 4.0F, one, 9.0F, StudioStyle.darkFaint());
			ui.mid("¼×", LABELS + 4.0F, one + 2.0F * unit, 9.0F, StudioStyle.darkFaint());
			float from = Math.max(LABELS + 14.0F, this.tx(0.0));
			float to = Math.min(this.width, this.tx(project.duration()));
			float lastX = from;
			float lastY = speedY(project.speedAt(this.time(from)), one, unit);
			for (float x = from + 6.0F; x <= to + 5.9F; x += 6.0F) {
				float cx = Math.min(x, to);
				float cy = speedY(project.speedAt(this.time(cx)), one, unit);
				ui.rect(lastX, cy, cx - lastX, y + h - 4.0F - cy, Ui.alpha(StudioStyle.planes(), 0.10F));
				ui.line(lastX, lastY, cx, cy, 2.0F, StudioStyle.planes());
				lastX = cx;
				lastY = cy;
			}
			for (StudioProject.SpeedKey key : project.speed) {
				float x = this.tx(key.t);
				float ky = speedY(key.speed, one, unit);
				boolean on = this.editor.selected == key;
				ui.circle(x, ky, on ? 7.0F : 5.0F, on ? StudioStyle.onDark() : StudioStyle.planes());
				ui.circle(x, ky, on ? 4.0F : 3.0F, StudioStyle.darkPanel());
				if (on || key.speed != 1.0) {
					String label = String.format(Locale.ROOT, "%.1f×", key.speed) + (key.speed < 0.6 ? " slow-mo" : "");
					ui.mid(label, x + 10.0F, ky - 8.0F, 10.0F, StudioStyle.planes(), Ui.Weight.MEDIUM);
				}
				this.hits.add(new Hit(x - 8.0F, y, 16.0F, h, key));
				ui.drag("speed:" + System.identityHashCode(key), x - 8.0F, y, 16.0F, h, new StudioScreen.Drag() {
					private float fromX;
					private float fromY;
					private double at;
					private double speed;
					private boolean moved;

					@Override
					public void press(float px, float py) {
						this.fromX = px;
						this.fromY = py;
						this.at = key.t;
						this.speed = key.speed;
						this.moved = false;
						EditorTimeline.this.editor.selected = key;
					}

					@Override
					public void move(float px, float py) {
						if (!this.moved && Math.hypot(px - this.fromX, py - this.fromY) < 3.0) {
							return;
						}
						if (!this.moved) {
							this.moved = true;
							EditorTimeline.this.editor.checkpoint();
						}
						key.t = EditorTimeline.this.clamp(this.at + (px - this.fromX) / EditorTimeline.this.pps);
						double value = this.speed * Math.pow(2.0, (this.fromY - py) / unit);
						key.speed = Math.max(0.1, Math.min(8.0, Math.round(value * 10.0) / 10.0));
						EditorTimeline.this.editor.project.sortKeys();
						EditorTimeline.this.editor.changed();
					}
				});
			}
		});
		return y + h;
	}

	private static float speedY(double speed, float one, float unit) {
		double octaves = Math.log(Math.max(0.1, speed)) / Math.log(2.0);
		return (float) (one - Math.max(-2.2, Math.min(1.5, octaves)) * unit);
	}

	private float clips(Ui ui, float y, float h, String name, String detail) {
		StudioProject project = this.editor.project;
		this.row(ui, y, h, Icons.SCISSORS, name, detail);
		this.editor.iconButton(ui, "cut", Icons.SCISSORS, LABELS - 40.0F, y + h / 2.0F - 15.0F, true, this.editor::split);
		ui.clip(LABELS, y, this.width - LABELS, h, () -> {
			double start = 0.0;
			for (StudioProject.Clip clip : project.clips) {
				float a = this.tx(start);
				float b = this.tx(start + clip.length);
				float top = y + 6.0F;
				float tall = h - 12.0F;
				boolean on = this.editor.selected == clip;
				if (b > LABELS && a < this.width) {
					ui.round(a + 1.0F, top, b - a - 2.0F, tall, 6.0F, StudioStyle.darkSelected());
					List<Ui6Texture> strip = this.editor.pictures.strip(Library.stripFor(clip.replay));
					Ui6Texture poster = strip.isEmpty() ? this.editor.pictures.get(Library.posterFor(clip.replay)) : null;
					float tile = tall * 16.0F / 9.0F;
					for (float x = a + 1.0F; x < b - 1.0F; x += tile) {
						if (x + tile < LABELS || x > this.width) {
							continue;
						}
						Ui6Texture picture = strip.isEmpty() ? poster
								: strip.get((int) Math.max(0, Math.min(strip.size() - 1, (x - a) / Math.max(1.0F, b - a) * strip.size())));
						if (picture != null) {
							ui.image(picture, x, top, Math.min(tile, b - 1.0F - x), tall, 0.0F);
						}
					}
					ui.box(a + 1.0F, top, b - a - 2.0F, tall, 6.0F, StudioStyle.shade(0.2F), on ? 2.0F : 1.0F, on ? StudioStyle.onDark() : Ui.alpha(StudioStyle.onDark(), 0.25F));
					ui.mid(ui.fit(clip.name, 12.0F, Ui.Weight.MEDIUM, b - a - 20.0F), a + 9.0F, top + 11.0F, 12.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
					this.hits.add(new Hit(a, y, b - a, h, clip));
					ui.click("clip:" + System.identityHashCode(clip), a, y, b - a, h, () -> {
						this.editor.selected = clip;
						this.editor.seek(this.clamp(this.time(ui.pointerX())));
					});
					this.trim(ui, "trim:" + System.identityHashCode(clip), b - 6.0F, y, h, clip);
				}
				start += clip.length;
			}
			double cut = 0.0;
			for (int i = 0; i + 1 < project.clips.size(); i++) {
				cut += project.clips.get(i).length;
				float x = this.tx(cut);
				ui.rect(x - 1.0F, y + 4.0F, 2.0F, h - 8.0F, StudioStyle.camera());
				ui.circle(x, y + h / 2.0F, 8.0F, StudioStyle.camera());
				ui.icon(Icons.SCISSORS, x - 5.0F, y + h / 2.0F - 5.0F, 10.0F, StudioStyle.darkInkOnAccent());
			}
		});
		return y + h;
	}

	/** Drag a clip's right edge to make it longer or shorter. */
	private void trim(Ui ui, String id, float x, float y, float h, StudioProject.Clip clip) {
		ui.drag(id, x, y, 10.0F, h, new StudioScreen.Drag() {
			private float from;
			private double length;
			private boolean moved;

			@Override
			public void press(float px, float py) {
				this.from = px;
				this.length = clip.length;
				this.moved = false;
				EditorTimeline.this.editor.selected = clip;
			}

			@Override
			public void move(float px, float py) {
				if (!this.moved && Math.abs(px - this.from) < 3.0F) {
					return;
				}
				if (!this.moved) {
					this.moved = true;
					EditorTimeline.this.editor.checkpoint();
				}
				double start = EditorTimeline.this.editor.project.clipStart(EditorTimeline.this.editor.project.clips.indexOf(clip));
				double end = EditorTimeline.this.editor.snap(start + this.length + (px - this.from) / EditorTimeline.this.pps);
				clip.length = Math.max(0.3, Math.min(600.0, end - start));
				EditorTimeline.this.editor.changed();
			}
		});
	}

	private float music(Ui ui, float y, float h) {
		StudioProject.Music music = this.editor.project.music;
		this.row(ui, y, h, Icons.MUSIC, JelloText.t("studio.timeline.music", "Music"), music == null ? JelloText.t("studio.timeline.none", "none") : this.editor.project.snapToBeat ? JelloText.t("studio.timeline.snapToBeatOn", "snap to beat on") : JelloText.t("studio.timeline.snapOff", "snap off"));
		if (music == null || music.file.isEmpty()) {
			ui.mid(JelloText.t("studio.timeline.pickASongInMedia", "Pick a song in Media to add it here"), LABELS + 16.0F, y + h / 2.0F, 11.0F, StudioStyle.darkFaint());
			return y + h;
		}
		AudioTrack track = AudioTrack.of(Library.resolve(music.file));
		double duration = this.editor.project.duration();
		ui.clip(LABELS, y, this.width - LABELS, h, () -> {
			float from = Math.max(LABELS, this.tx(0.0));
			float to = Math.min(this.width, this.tx(duration));
			float mid = y + h / 2.0F;
			for (float x = from; x < to; x += 4.0F) {
				float peak = track.peak(this.time(x) + music.offset, this.time(x + 4.0F) + music.offset);
				float tall = Math.max(1.0F, peak * (h - 14.0F));
				ui.rect(x, mid - tall / 2.0F, 2.5F, tall, Ui.mix(Ui.accent(), StudioStyle.darkMuted(), 0.35F));
			}
			for (double beat : track.beats()) {
				double t = beat - music.offset;
				if (t >= 0.0 && t <= duration) {
					float x = this.tx(t);
					ui.rect(x, y + 2.0F, 1.0F, h - 4.0F, Ui.alpha(StudioStyle.camera(), 0.35F));
					ui.circle(x + 0.5F, y + 4.0F, 2.5F, StudioStyle.camera());
				}
			}
			String label = JelloText.t("studio.timeline.songLine", "{0}  ·  {1}", music.title.isEmpty() ? JelloText.t("studio.timeline.song", "Song") : music.title,
					track.ready() ? JelloText.t("studio.timeline.beatsFound", "{0} beats found", track.beats().length) : track.failed() ? JelloText.t("studio.timeline.noWaveform", "no waveform without ffmpeg") : JelloText.t("studio.timeline.findingBeats", "finding beats…"));
			float w = ui.width(label, 11.0F, Ui.Weight.MEDIUM) + 16.0F;
			ui.round(LABELS + 8.0F, y + 6.0F, w, 20.0F, 6.0F, StudioStyle.tag(0.85F));
			ui.mid(label, LABELS + 16.0F, y + 16.0F, 11.0F, StudioStyle.darkInk(), Ui.Weight.MEDIUM);
			if (this.editor.selected == EditorScreen.MUSIC) {
				ui.box(from, y + 2.0F, to - from, h - 4.0F, 5.0F, 0, 1.5F, StudioStyle.onDark());
			}
		});
		this.hits.add(new Hit(LABELS, y, this.width - LABELS, h, EditorScreen.MUSIC));
		ui.drag("music", LABELS, y, this.width - LABELS, h, new StudioScreen.Drag() {
			private float from;
			private double offset;
			private boolean moved;

			@Override
			public void press(float px, float py) {
				this.from = px;
				this.offset = music.offset;
				this.moved = false;
				EditorTimeline.this.editor.selected = EditorScreen.MUSIC;
			}

			@Override
			public void move(float px, float py) {
				// Dragging the wave left starts the video later in the song.
				if (!this.moved && Math.abs(px - this.from) < 4.0F) {
					return;
				}
				if (!this.moved) {
					this.moved = true;
					EditorTimeline.this.editor.checkpoint();
				}
				music.offset = Math.max(0.0, Math.min(Math.max(0.0, track.duration() - 1.0), this.offset - (px - this.from) / EditorTimeline.this.pps));
				EditorTimeline.this.editor.changed();
			}
		});
		return y + h;
	}

	private float visualizer(Ui ui, float y, float h) {
		StudioProject.Music music = this.editor.project.music;
		boolean on = music != null && music.visualizer;
		this.row(ui, y, h, Icons.GRID, JelloText.t("studio.timeline.visualizer", "Visualizer"), "");
		if (music == null || music.file.isEmpty()) {
			return y + h;
		}
		if (on) {
			AudioTrack track = AudioTrack.of(Library.resolve(music.file));
			float from = Math.max(LABELS, this.tx(0.0));
			float to = Math.min(this.width, this.tx(this.editor.project.duration()));
			ui.clip(LABELS, y, this.width - LABELS, h, () -> {
				ui.box(from, y + 4.0F, to - from, h - 8.0F, 5.0F, Ui.alpha(StudioStyle.music(), 0.1F), 1.0F, Ui.alpha(StudioStyle.music(), 0.35F));
				for (float x = from + 2.0F; x < to - 4.0F; x += 7.0F) {
					float level = track.peak(this.time(x) + music.offset, this.time(x) + music.offset + 0.05);
					float tall = 2.0F + level * (h - 14.0F);
					ui.rect(x, y + h - 5.0F - tall, 4.0F, tall, Ui.alpha(StudioStyle.music(), 0.65F));
				}
				ui.mid(JelloText.t("studio.timeline.jelloSpectrum", "Jello spectrum"), from + 10.0F, y + h / 2.0F, 11.0F, StudioStyle.music(), Ui.Weight.MEDIUM);
			});
		} else {
			ui.mid(JelloText.t("studio.timeline.offClickToDrawThe", "Off. Click to draw the spectrum along the bottom of the video."), LABELS + 16.0F, y + h / 2.0F, 11.0F, StudioStyle.darkFaint());
		}
		ui.click("viz", LABELS, y, this.width - LABELS, h, () -> this.editor.edit(() -> music.visualizer = !on));
		return y + h;
	}

	/** A span that can be moved, and resized at either end. */
	private void span(Ui ui, Object item, String label, Icons icon, int color, double start, double end, float y, float h,
					  DoubleConsumer setStart, DoubleConsumer setEnd) {
		float a = this.tx(start);
		float b = Math.max(a + 14.0F, this.tx(end));
		boolean on = this.editor.selected == item;
		ui.box(a, y, b - a, h, 5.0F, Ui.alpha(color, on ? 0.34F : 0.20F), on ? 2.0F : 1.0F, on ? StudioStyle.onDark() : Ui.alpha(color, 0.75F));
		ui.icon(icon, a + 6.0F, y + h / 2.0F - 5.0F, 10.0F, color);
		ui.mid(ui.fit(label, 11.0F, Ui.Weight.MEDIUM, b - a - 26.0F), a + 21.0F, y + h / 2.0F, 11.0F, color, Ui.Weight.MEDIUM);
		this.hits.add(new Hit(a, y, b - a, h, item));
		String id = "span:" + System.identityHashCode(item);
		ui.drag(id, a, y, b - a, h, new StudioScreen.Drag() {
			private float from;
			private int part;
			private boolean moved;

			@Override
			public void press(float px, float py) {
				this.from = px;
				this.part = px - a < 7.0F ? -1 : b - px < 7.0F ? 1 : 0;
				this.moved = false;
				EditorTimeline.this.editor.selected = item;
			}

			@Override
			public void move(float px, float py) {
				if (!this.moved && Math.abs(px - this.from) < 3.0F) {
					return;
				}
				if (!this.moved) {
					this.moved = true;
					EditorTimeline.this.editor.checkpoint();
				}
				double dt = (px - this.from) / EditorTimeline.this.pps;
				double length = end - start;
				double total = EditorTimeline.this.editor.project.duration();
				if (this.part < 0) {
					setStart.accept(Math.max(0.0, Math.min(end - 0.1, EditorTimeline.this.editor.snap(start + dt))));
				} else if (this.part > 0) {
					setEnd.accept(Math.max(start + 0.1, Math.min(total, EditorTimeline.this.editor.snap(end + dt))));
				} else {
					double moved = Math.max(0.0, Math.min(total - length, EditorTimeline.this.editor.snap(start + dt)));
					setStart.accept(moved);
					setEnd.accept(moved + length);
				}
				EditorTimeline.this.editor.changed();
			}
		});
	}

	private float titles(Ui ui, float y, float h, String name, String detail) {
		StudioProject project = this.editor.project;
		this.row(ui, y, h, Icons.TYPE, name, detail);
		float lane = (h - 6.0F) / 2.0F;
		ui.clip(LABELS, y, this.width - LABELS, h, () -> {
			for (StudioProject.Plane plane : project.planes) {
				this.span(ui, plane, JelloText.t("studio.timeline.uiPlane", "UI plane · {0}", EditorScreen.planeName(plane.label)), Icons.LAYERS, StudioStyle.titles(), plane.start, plane.end,
						y + 3.0F, lane - 1.0F, v -> plane.start = v, v -> plane.end = v);
			}
			for (StudioProject.Title title : project.titles) {
				String label = title.kind.equals("beat") ? JelloText.t("studio.timeline.beatWordTitle", "Beat word · {0}", title.text)
						: title.kind.equals("lower") ? JelloText.t("studio.timeline.lowerThirdTitle", "Lower third · {0}", title.text)
						: JelloText.t("studio.timeline.titleTitle", "Title · {0}", title.text);
				this.span(ui, title, label, Icons.TYPE, StudioStyle.titles(), title.start, title.end, y + 4.0F + lane, lane - 1.0F,
						v -> title.start = v, v -> title.end = v);
			}
		});
		return y + h;
	}

	private void effects(Ui ui, float y, float h) {
		StudioProject project = this.editor.project;
		this.row(ui, y, h, Icons.FLASH, JelloText.t("studio.timeline.fx", "FX"), JelloText.t("studio.timeline.fadesDofRoll", "fades · DoF · roll"));
		float lane = (h - 6.0F) / 2.0F;
		ui.clip(LABELS, y, this.width - LABELS, h, () -> {
			for (StudioProject.Fx fx : project.fx) {
				boolean second = fx.type.equals("roll") || fx.type.equals("flash");
				this.span(ui, fx, fxName(fx), fx.type.equals("flash") ? Icons.FLASH : Icons.RING, StudioStyle.focus(), fx.start, fx.end,
						y + 3.0F + (second ? lane : 0.0F), lane - 1.0F, v -> fx.start = v, v -> fx.end = v);
			}
		});
	}

	static String fxName(StudioProject.Fx fx) {
		return switch (fx.type) {
			case "fadein" -> JelloText.t("studio.timeline.fadeIn", "Fade in");
			case "fadeout" -> JelloText.t("studio.timeline.fadeOut", "Fade out");
			case "flash" -> JelloText.t("studio.timeline.flash", "Flash");
			case "dof" -> JelloText.t("studio.timeline.dofAt", "Depth of field · {0} m", Math.round(fx.a));
			case "roll" -> JelloText.t("studio.timeline.rollRange", "Dutch roll {0}° → {1}°", Math.round(fx.a), Math.round(fx.b));
			default -> fx.type;
		};
	}

	private void playhead(Ui ui, float top, float bottom) {
		float x = this.tx(this.editor.time());
		if (x >= LABELS && x <= this.width) {
			ui.playhead(x, top + 6.0F, bottom, Ui.accent());
		}
	}

	/** A ruler label: minutes and seconds, with tenths when the ticks are closer than that. */
	private static String tick(double seconds) {
		int tenths = (int) Math.round(seconds * 10.0);
		int s = tenths / 10;
		String label = s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
		return tenths % 10 == 0 ? label : label + "." + tenths % 10;
	}

	private void status(Ui ui, float y, float width, float h) {
		ui.rect(0.0F, y, width, h, StudioStyle.darkPanel());
		ui.rect(0.0F, y, width, 1.0F, StudioStyle.darkEdge());
		float mid = y + h / 2.0F;
		long bytes = 0L;
		for (Library.Item item : this.editor.replays) {
			for (StudioProject.Clip clip : this.editor.project.clips) {
				if (item.id.equals(clip.replay)) {
					bytes += item.size;
					break;
				}
			}
		}
		ui.icon(Icons.FOLDER, 14.0F, mid - 6.0F, 12.0F, StudioStyle.darkFaint());
		ui.mid(JelloText.t("studio.timeline.autosaved", "Autosaved") + (bytes > 0 ? JelloText.t("studio.timeline.replayData", " · replay data {0}", com.mentalfrostbyte.jello.studio.buffer.BufferHud.megabytes(bytes)) : "")
				+ JelloText.t("studio.timeline.keysHint", " · space plays, K keys the camera, C cuts, F flies"), 34.0F, mid, 11.0F, StudioStyle.darkFaint());
		float v = (float) (Math.log(this.pps / 8.0F) / Math.log(30.0));
		ui.mid(JelloText.t("studio.timeline.pxPerS", "{0} px / s", Math.round(this.pps)), width - 64.0F, mid, 11.0F, StudioStyle.darkFaint());
		ui.slider("zoom", width - 180.0F, mid, 100.0F, v, true, value -> this.pps = (float) (8.0 * Math.pow(30.0, value)));
	}

	private void menus(Ui ui, float top) {
		Object target = this.menuFor;
		if (target != null) {
			ui.click("tl-menu-away", 0.0F, 0.0F, this.width, 4000.0F, () -> this.menuFor = null);
			boolean copy = target instanceof StudioProject.Title || target instanceof StudioProject.Fx
					|| target instanceof StudioProject.Plane || target instanceof StudioProject.Clip;
			String[] rows = copy ? new String[]{JelloText.t("studio.timeline.duplicate", "Duplicate"), JelloText.t("studio.timeline.delete", "Delete")} : new String[]{JelloText.t("studio.timeline.delete", "Delete")};
			this.menu(ui, this.menuX, this.menuY - rows.length * 30.0F - 12.0F, rows, i -> {
				this.menuFor = null;
				if (rows[i].equals(JelloText.t("studio.timeline.delete", "Delete"))) {
					this.editor.delete(target);
				} else {
					this.duplicate(target);
				}
			});
		}
		if (this.addMenu) {
			ui.click("add-away", 0.0F, 0.0F, this.width, 4000.0F, () -> this.addMenu = false);
			String[] rows = {JelloText.t("studio.timeline.cameraKeyAtPlayhead", "Camera key at playhead"), JelloText.t("studio.timeline.title", "Title"), JelloText.t("studio.timeline.fadeIn", "Fade in"), JelloText.t("studio.timeline.fadeOut", "Fade out"), JelloText.t("studio.timeline.flash", "Flash"), JelloText.t("studio.timeline.depthOfField", "Depth of field"), JelloText.t("studio.timeline.dutchRoll", "Dutch roll")};
			this.menu(ui, 14.0F, top - rows.length * 30.0F - 14.0F, rows, i -> {
				this.addMenu = false;
				switch (i) {
					case 0 -> this.editor.addCameraKey();
					case 1 -> this.editor.addTitle("title");
					case 2 -> this.editor.addFx("fadein");
					case 3 -> this.editor.addFx("fadeout");
					case 4 -> this.editor.addFx("flash");
					case 5 -> this.editor.addFx("dof");
					default -> this.editor.addFx("roll");
				}
			});
		}
	}

	private void menu(Ui ui, float x, float y, String[] rows, java.util.function.IntConsumer pick) {
		float w = 220.0F;
		float h = rows.length * 30.0F + 12.0F;
		float left = Math.min(x, this.width - w - 8.0F);
		ui.shadow(left, y, w, h, 10.0F, "popover");
		ui.box(left, y, w, h, 10.0F, StudioStyle.darkField(), 1.0F, StudioStyle.darkEdge());
		for (int i = 0; i < rows.length; i++) {
			float at = y + 6.0F + i * 30.0F;
			Object id = "tlm:" + i;
			if (ui.hovered(id)) {
				ui.round(left + 6.0F, at, w - 12.0F, 30.0F, 6.0F, StudioStyle.darkRaised());
			}
			ui.mid(rows[i], left + 16.0F, at + 15.0F, 13.0F, rows[i].equals(JelloText.t("studio.timeline.delete", "Delete")) ? StudioStyle.focus() : StudioStyle.darkInk());
			int index = i;
			ui.click(id, left + 6.0F, at, w - 12.0F, 30.0F, () -> pick.accept(index));
		}
	}

	private void duplicate(Object target) {
		StudioProject project = this.editor.project;
		com.google.gson.Gson gson = new com.google.gson.Gson();
		this.editor.edit(() -> {
			if (target instanceof StudioProject.Title title) {
				StudioProject.Title copy = gson.fromJson(gson.toJson(title), StudioProject.Title.class);
				copy.start = this.clamp(title.end);
				copy.end = this.clamp(title.end + (title.end - title.start));
				project.titles.add(copy);
			} else if (target instanceof StudioProject.Plane plane) {
				StudioProject.Plane copy = gson.fromJson(gson.toJson(plane), StudioProject.Plane.class);
				copy.start = this.clamp(plane.end);
				copy.end = this.clamp(plane.end + (plane.end - plane.start));
				project.planes.add(copy);
			} else if (target instanceof StudioProject.Fx fx) {
				StudioProject.Fx copy = gson.fromJson(gson.toJson(fx), StudioProject.Fx.class);
				copy.start = this.clamp(fx.end);
				copy.end = this.clamp(fx.end + (fx.end - fx.start));
				project.fx.add(copy);
			} else if (target instanceof StudioProject.Clip clip) {
				project.clips.add(project.clips.indexOf(clip) + 1, clip.copy());
			}
		});
	}
}
