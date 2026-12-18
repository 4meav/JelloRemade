package com.mentalfrostbyte.jello.studio.screen;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.studio.media.AudioTrack;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.model.CameraPath;
import com.mentalfrostbyte.jello.studio.model.StudioProject;
import com.mentalfrostbyte.jello.studio.play.PlaneCapture;
import com.mentalfrostbyte.jello.studio.ui.StudioStyle;
import com.mentalfrostbyte.jello.studio.ui.Icons;
import com.mentalfrostbyte.jello.studio.ui.StudioScreen;
import com.mentalfrostbyte.jello.studio.ui.Ui;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.function.DoubleConsumer;

/** The right-hand panel: every value of whatever is selected on the timeline. */
final class EditorInspector {
	private final EditorScreen editor;
	private float scroll;
	private @Nullable Object shown;
	/** Position and width of the column being drawn. */
	private float x;
	private float w;
	private String key = "";

	EditorInspector(EditorScreen editor) {
		this.editor = editor;
	}

	void draw(Ui ui, float left, float top, float width, float height) {
		Object selected = this.editor.selected;
		if (selected != this.shown) {
			this.shown = selected;
			this.scroll = 0.0F;
		}
		this.x = left + 16.0F;
		this.w = width - 32.0F;
		this.key = "in:" + (selected == null ? 0 : System.identityHashCode(selected)) + ":";
		ui.rect(left, top, width, height, StudioStyle.darkPanel());
		ui.rect(left, top, 1.0F, height, StudioStyle.darkEdge());
		ui.scroll("inspector", left, top, width, height, d -> this.scroll = Math.max(0.0F, this.scroll - d * 40.0F));
		ui.clip(left, top, width, height, () -> {
			float y = top + 14.0F - this.scroll;
			float end;
			if (selected instanceof StudioProject.CameraKey cameraKey && this.editor.project.camera.contains(cameraKey)) {
				end = this.camera(ui, y, cameraKey);
			} else if (selected instanceof StudioProject.SpeedKey speedKey && this.editor.project.speed.contains(speedKey)) {
				end = this.speed(ui, y, speedKey);
			} else if (selected instanceof StudioProject.Clip clip && this.editor.project.clips.contains(clip)) {
				end = this.clip(ui, y, clip);
			} else if (selected instanceof StudioProject.Title title && this.editor.project.titles.contains(title)) {
				end = this.title(ui, y, title);
			} else if (selected instanceof StudioProject.Plane plane && this.editor.project.planes.contains(plane)) {
				end = this.plane(ui, y, plane);
			} else if (selected instanceof StudioProject.Fx fx && this.editor.project.fx.contains(fx)) {
				end = this.fx(ui, y, fx);
			} else if (selected == EditorScreen.MUSIC && this.editor.project.music != null) {
				end = this.music(ui, y, this.editor.project.music);
			} else {
				end = this.summary(ui, y);
			}
			this.scroll = Math.min(this.scroll, Math.max(0.0F, end + this.scroll - (top + height) + 16.0F));
		});
	}

	// ---- building blocks ----

	private float header(Ui ui, float y, String title, String sub) {
		ui.text(ui.fit(title, 20.0F, Ui.Weight.MEDIUM, this.w - 60.0F), this.x, y, 20.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
		ui.text(ui.fit(sub, 12.0F, Ui.Weight.LIGHT, this.w), this.x, y + 28.0F, 12.0F, StudioStyle.darkFaint());
		return y + 56.0F;
	}

	private float section(Ui ui, float y, String label) {
		ui.rect(this.x - 16.0F, y + 2.0F, this.w + 32.0F, 1.0F, StudioStyle.darkEdge());
		ui.text(label, this.x, y + 14.0F, 11.0F, StudioStyle.darkFaint(), Ui.Weight.BOLD);
		return y + 36.0F;
	}

	/** Labelled number boxes side by side. */
	private float numbers(Ui ui, float y, String[] labels, double[] values, String format, DoubleConsumer[] set) {
		float cell = (this.w - 8.0F * (labels.length - 1)) / labels.length;
		for (int i = 0; i < labels.length; i++) {
			float at = this.x + i * (cell + 8.0F);
			ui.text(labels[i], at, y, 11.0F, StudioStyle.darkFaint());
			DoubleConsumer apply = set[i];
			String shown = String.format(Locale.ROOT, format, values[i]);
			ui.field(this.key + labels[i], at, y + 17.0F, cell, 30.0F, shown, "0", true, false, text -> {
				if (apply == null || text.equals(shown)) {
					return;
				}
				try {
					double value = Double.parseDouble(text.trim().replace(',', '.').replace("−", "-"));
					if (Double.isFinite(value)) {
						this.editor.edit(() -> apply.accept(value));
					}
				} catch (NumberFormatException e) {
					this.editor.say(JelloText.t("studio.inspector.thatIsNotANumber", "That is not a number"));
				}
			});
		}
		return y + 56.0F;
	}

	private float text(Ui ui, float y, String label, String value, java.util.function.Consumer<String> set) {
		ui.text(label, this.x, y, 11.0F, StudioStyle.darkFaint());
		ui.field(this.key + label, this.x, y + 17.0F, this.w, 30.0F, value, label, true, false, typed -> {
			if (!typed.equals(value)) {
				this.editor.edit(() -> set.accept(typed));
			}
		});
		return y + 56.0F;
	}

	/** A label, its value and a slider under them; one undo step per drag. */
	private float slider(Ui ui, float y, String label, String shown, double value, double min, double max, DoubleConsumer set) {
		ui.text(label, this.x, y, 13.0F, StudioStyle.darkInk());
		ui.right(shown, this.x + this.w, y + 8.0F, 12.0F, StudioStyle.darkMuted(), Ui.Weight.MEDIUM);
		float cy = y + 30.0F;
		float sx = this.x + 8.0F;
		float sw = this.w - 16.0F;
		String id = this.key + label;
		ui.slider(id, sx, cy, sw, (float) ((value - min) / (max - min)), true, v -> {
		});
		ui.drag(id, sx - 9.0F, cy - 11.0F, sw + 18.0F, 22.0F, new StudioScreen.Drag() {
			@Override
			public void press(float px, float py) {
				EditorInspector.this.editor.checkpoint();
				this.move(px, py);
			}

			@Override
			public void move(float px, float py) {
				set.accept(min + Math.max(0.0, Math.min(1.0, (px - sx) / sw)) * (max - min));
				EditorInspector.this.editor.changed();
			}
		});
		return y + 48.0F;
	}

	private float toggle(Ui ui, float y, String label, String detail, boolean on, Runnable change) {
		ui.text(label, this.x, y + 2.0F, 13.0F, StudioStyle.darkInk(), Ui.Weight.MEDIUM);
		if (!detail.isEmpty()) {
			ui.text(ui.fit(detail, 11.0F, Ui.Weight.LIGHT, this.w - 50.0F), this.x, y + 21.0F, 11.0F, StudioStyle.darkFaint());
		}
		ui.toggle(this.key + label, this.x + this.w - 38.0F, y + 6.0F, on, () -> this.editor.edit(change));
		return y + (detail.isEmpty() ? 34.0F : 44.0F);
	}

	private float chips(Ui ui, float y, String[] labels, int selected, java.util.function.IntConsumer pick) {
		float at = this.x;
		for (int i = 0; i < labels.length; i++) {
			float cw = ui.width(labels[i], 12.0F, Ui.Weight.MEDIUM) + 20.0F;
			if (at + cw > this.x + this.w + 0.5F) {
				at = this.x;
				y += 32.0F;
			}
			String id = this.key + "chip:" + labels[i];
			boolean on = i == selected;
			ui.round(at, y, cw, 26.0F, 13.0F, on ? Ui.accent() : ui.hovered(id) ? StudioStyle.darkRaised() : StudioStyle.darkField());
			ui.center(labels[i], at + cw / 2.0F, y + 13.0F, 12.0F, on ? StudioStyle.darkInkOnAccent() : StudioStyle.darkInk(), Ui.Weight.MEDIUM);
			int index = i;
			ui.click(id, at, y, cw, 26.0F, () -> pick.accept(index));
			at += cw + 6.0F;
		}
		return y + 36.0F;
	}

	private float buttons(Ui ui, float y, String[] labels, Runnable[] actions) {
		float cell = (this.w - 8.0F * (labels.length - 1)) / labels.length;
		for (int i = 0; i < labels.length; i++) {
			ui.button(this.key + "b:" + labels[i], labels[i], this.x + i * (cell + 8.0F), y, cell, 32.0F, Ui.Button.DARK, actions[i]);
		}
		return y + 42.0F;
	}

	// ---- panels ----

	private float camera(Ui ui, float y, StudioProject.CameraKey k) {
		StudioProject project = this.editor.project;
		int n = this.editor.keyNumber(k);
		boolean last = n >= project.camera.size();
		y = this.header(ui, y, JelloText.t("studio.inspector.keyframe", "Keyframe {0}", n), last ? JelloText.t("studio.inspector.lastKey", "Camera 1 · last key of the path") : JelloText.t("studio.inspector.movesOn", "Camera 1 · moves on to K{0}", n + 1));
		StudioProject.Music music = project.music;
		if (music != null && !music.file.isEmpty()) {
			double[] beats = AudioTrack.of(Library.resolve(music.file)).beats();
			for (double beat : beats) {
				if (Math.abs(beat - music.offset - k.t) < 0.02) {
					ui.tag(this.x + this.w - 62.0F, y - 52.0F, JelloText.t("studio.inspector.onBeat", "On beat"), StudioStyle.camera());
					break;
				}
			}
		}
		y = this.section(ui, y, JelloText.t("studio.inspector.time", "TIME"));
		y = this.numbers(ui, y, new String[]{JelloText.t("studio.inspector.timeS", "Time (s)"), JelloText.t("studio.inspector.holdS", "Hold (s)"), JelloText.t("studio.inspector.frame", "Frame")},
				new double[]{k.t, k.hold, Math.round(k.t * 60.0)}, "%.2f", new DoubleConsumer[]{
						v -> k.t = Math.max(0.0, Math.min(project.duration(), v)),
						v -> k.hold = Math.max(0.0, v),
						v -> k.t = Math.max(0.0, Math.min(project.duration(), v / 60.0))});
		y = this.section(ui, y, JelloText.t("studio.inspector.position", "POSITION"));
		y = this.numbers(ui, y, new String[]{"X", "Y", "Z"}, new double[]{k.x, k.y, k.z}, "%.2f",
				new DoubleConsumer[]{v -> k.x = v, v -> k.y = v, v -> k.z = v});
		y = this.section(ui, y, JelloText.t("studio.inspector.rotation", "ROTATION"));
		y = this.numbers(ui, y, new String[]{JelloText.t("studio.inspector.yaw", "Yaw"), JelloText.t("studio.inspector.pitch", "Pitch"), JelloText.t("studio.inspector.rollDutch", "Roll · dutch")}, new double[]{k.yaw, k.pitch, k.roll}, "%.1f",
				new DoubleConsumer[]{v -> k.yaw = (float) v, v -> k.pitch = (float) Math.max(-90.0, Math.min(90.0, v)),
						v -> k.roll = (float) Math.max(-180.0, Math.min(180.0, v))});
		y = this.buttons(ui, y, new String[]{JelloText.t("studio.inspector.setFromView", "Set from view"), JelloText.t("studio.inspector.levelRoll", "Level roll")}, new Runnable[]{
				() -> this.editor.setFromView(k), () -> this.editor.edit(() -> k.roll = 0.0F)});
		y = this.section(ui, y, JelloText.t("studio.inspector.lens", "LENS"));
		long equivalent = Math.round(12.0 / Math.tan(Math.toRadians(k.fov) / 2.0));
		y = this.slider(ui, y, JelloText.t("studio.inspector.fov", "FOV"), JelloText.t("studio.inspector.fovEq", "{0}° · {1} mm eq.", Math.round(k.fov), equivalent), k.fov, 20.0, 110.0,
				v -> k.fov = Math.round(v));

		y = this.section(ui, y, JelloText.t("studio.inspector.easingToNextKey", "EASING TO NEXT KEY"));
		ui.box(this.x, y, this.w, 90.0F, 8.0F, StudioStyle.darkBack(), 1.0F, StudioStyle.darkEdge());
		float px = this.x + 10.0F;
		float py = y + 80.0F;
		for (int i = 1; i <= 40; i++) {
			double a = (i - 1) / 40.0;
			double b = i / 40.0;
			ui.line(px + (float) a * (this.w - 20.0F), py - (float) CameraPath.ease(k.easing, a) * 70.0F,
					px + (float) b * (this.w - 20.0F), py - (float) CameraPath.ease(k.easing, b) * 70.0F, 2.0F, Ui.accent());
		}
		ui.circle(px, py, 3.5F, StudioStyle.onDark());
		ui.circle(px + this.w - 20.0F, py - 70.0F, 3.5F, StudioStyle.onDark());
		y += 100.0F;
		String[] kinds = {"linear", "in", "out", "outsoft", "inout", "inout3"};
		int at = 0;
		for (int i = 0; i < kinds.length; i++) {
			if (kinds[i].equals(k.easing)) {
				at = i;
			}
		}
		y = this.chips(ui, y, new String[]{JelloText.t("studio.inspector.linear", "Linear"), JelloText.t("studio.inspector.in", "In"), JelloText.t("studio.inspector.out", "Out"), JelloText.t("studio.inspector.outSoft", "Out soft"), JelloText.t("studio.inspector.inOut", "In-out"), JelloText.t("studio.inspector.inOut2", "In-out³")}, at,
				i -> this.editor.edit(() -> k.easing = kinds[i]));

		y = this.section(ui, y, JelloText.t("studio.inspector.depthOfField", "DEPTH OF FIELD"));
		y = this.toggle(ui, y, JelloText.t("studio.inspector.blurAwayFromFocus", "Blur away from focus"), JelloText.t("studio.inspector.sharpAtOneDistance", "Sharp at one distance"), k.focus, () -> k.focus = !k.focus);
		if (k.focus) {
			y = this.numbers(ui, y, new String[]{JelloText.t("studio.inspector.focusDistanceM", "Focus distance (m)")}, new double[]{k.focusDistance}, "%.1f",
					new DoubleConsumer[]{v -> k.focusDistance = Math.max(0.5, v)});
			y = this.buttons(ui, y, new String[]{JelloText.t("studio.inspector.focusOnWhatIsCentred", "Focus on what is centred")}, new Runnable[]{() -> {
				double distance = this.distanceAhead();
				if (distance > 0.0) {
					this.editor.edit(() -> k.focusDistance = distance);
				} else {
					this.editor.say(JelloText.t("studio.inspector.nothingWithin128BlocksIn", "Nothing within 128 blocks in the middle of the view"));
				}
			}});
			y = this.slider(ui, y, JelloText.t("studio.inspector.aperture", "Aperture"), "f/" + String.format(Locale.ROOT, "%.1f", k.aperture), k.aperture, 1.4, 16.0,
					v -> k.aperture = (float) (Math.round(v * 10.0) / 10.0));
		}
		y += 6.0F;
		return this.buttons(ui, y, new String[]{JelloText.t("studio.inspector.goToKey", "Go to key"), JelloText.t("studio.inspector.deleteKey", "Delete key")}, new Runnable[]{
				() -> this.editor.seek(k.t), () -> this.editor.delete(k)});
	}

	/** Metres from the camera to the block in the middle of the view, or -1. */
	private double distanceAhead() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.getCameraEntity() == null) {
			return -1.0;
		}
		var camera = mc.gameRenderer.mainCamera();
		var from = camera.position();
		var look = camera.forwardVector();
		var to = from.add(look.x() * 128.0, look.y() * 128.0, look.z() * 128.0);
		var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(from, to,
				net.minecraft.world.level.ClipContext.Block.VISUAL, net.minecraft.world.level.ClipContext.Fluid.ANY,
				mc.getCameraEntity()));
		return hit.getType() == HitResult.Type.MISS ? -1.0 : hit.getLocation().distanceTo(from);
	}

	private float speed(Ui ui, float y, StudioProject.SpeedKey k) {
		StudioProject project = this.editor.project;
		y = this.header(ui, y, JelloText.t("studio.inspector.speedKey", "Speed key"), JelloText.t("studio.inspector.theSpeedRampsSmoothlyBetween", "The speed ramps smoothly between keys"));
		y = this.section(ui, y, JelloText.t("studio.inspector.time", "TIME"));
		y = this.numbers(ui, y, new String[]{JelloText.t("studio.inspector.timeS", "Time (s)"), JelloText.t("studio.inspector.speed", "Speed (×)")}, new double[]{k.t, k.speed}, "%.2f",
				new DoubleConsumer[]{v -> k.t = Math.max(0.0, Math.min(project.duration(), v)),
						v -> k.speed = Math.max(0.1, Math.min(8.0, v))});
		double[] presets = {0.25, 0.3, 0.5, 1.0, 2.0, 4.0};
		int at = -1;
		for (int i = 0; i < presets.length; i++) {
			if (Math.abs(presets[i] - k.speed) < 1.0e-6) {
				at = i;
			}
		}
		y = this.chips(ui, y, new String[]{"0.25×", "0.3×", "0.5×", "1×", "2×", "4×"}, at,
				i -> this.editor.edit(() -> k.speed = presets[i]));
		return this.buttons(ui, y + 6.0F, new String[]{JelloText.t("studio.inspector.deleteKey", "Delete key")}, new Runnable[]{() -> this.editor.delete(k)});
	}

	private float clip(Ui ui, float y, StudioProject.Clip clip) {
		StudioProject project = this.editor.project;
		int index = project.clips.indexOf(clip);
		y = this.header(ui, y, clip.name, JelloText.t("studio.inspector.clipOf", "Clip {0} of {1} · from {2}", index + 1, project.clips.size(), EditorScreen.timecode(project.clipStart(index))));
		y = this.text(ui, y, JelloText.t("studio.inspector.name", "Name"), clip.name, v -> clip.name = v);
		y = this.numbers(ui, y, new String[]{JelloText.t("studio.inspector.startsInReplayS", "Starts in replay (s)"), JelloText.t("studio.inspector.lengthS", "Length (s)")},
				new double[]{clip.inMs / 1000.0, clip.length}, "%.2f",
				new DoubleConsumer[]{v -> clip.inMs = (int) Math.round(Math.max(0.0, v) * 1000.0),
						v -> clip.length = Math.max(0.3, Math.min(600.0, v))});
		y = this.buttons(ui, y, new String[]{JelloText.t("studio.inspector.moveEarlier", "Move earlier"), JelloText.t("studio.inspector.moveLater", "Move later")}, new Runnable[]{
				() -> this.move(clip, -1), () -> this.move(clip, 1)});
		return this.buttons(ui, y, new String[]{JelloText.t("studio.inspector.cutAtPlayhead", "Cut at playhead"), JelloText.t("studio.inspector.removeClip", "Remove clip")}, new Runnable[]{
				this.editor::split, () -> this.editor.delete(clip)});
	}

	private void move(StudioProject.Clip clip, int by) {
		StudioProject project = this.editor.project;
		int from = project.clips.indexOf(clip);
		int to = from + by;
		if (to >= 0 && to < project.clips.size()) {
			this.editor.edit(() -> java.util.Collections.swap(project.clips, from, to));
		}
	}

	private float timing(Ui ui, float y, double start, double end, double fade, DoubleConsumer setStart, DoubleConsumer setEnd,
						 DoubleConsumer setFade) {
		double duration = this.editor.project.duration();
		y = this.section(ui, y, JelloText.t("studio.inspector.timing", "TIMING"));
		return this.numbers(ui, y, new String[]{JelloText.t("studio.inspector.showS", "Show (s)"), JelloText.t("studio.inspector.hideS", "Hide (s)"), JelloText.t("studio.inspector.fadeS", "Fade (s)")}, new double[]{start, end, fade}, "%.2f",
				new DoubleConsumer[]{v -> setStart.accept(Math.max(0.0, Math.min(end - 0.1, v))),
						v -> setEnd.accept(Math.max(start + 0.1, Math.min(duration, v))),
						v -> setFade.accept(Math.max(0.0, Math.min(3.0, v)))});
	}

	private float title(Ui ui, float y, StudioProject.Title t) {
		y = this.header(ui, y, t.kind.equals("beat") ? JelloText.t("studio.inspector.beatWord", "Beat word") : t.kind.equals("lower") ? JelloText.t("studio.inspector.lowerThird", "Lower third") : JelloText.t("studio.inspector.title", "Title"),
				JelloText.t("studio.inspector.drawnInto", "Drawn into the video · {0} to {1}", EditorScreen.timecode(t.start), EditorScreen.timecode(t.end)));
		String[] kinds = {"title", "beat", "lower"};
		int at = t.kind.equals("beat") ? 1 : t.kind.equals("lower") ? 2 : 0;
		y = this.chips(ui, y, new String[]{JelloText.t("studio.inspector.title", "Title"), JelloText.t("studio.inspector.beatWord", "Beat word"), JelloText.t("studio.inspector.lowerThird", "Lower third")}, at, i -> this.editor.edit(() -> t.kind = kinds[i]));
		y = this.text(ui, y, JelloText.t("studio.inspector.text", "Text"), t.text, v -> t.text = v);
		if (t.kind.equals("lower")) {
			y = this.text(ui, y, JelloText.t("studio.inspector.secondLine", "Second line"), t.sub, v -> t.sub = v);
		}
		y = this.section(ui, y, JelloText.t("studio.inspector.place", "PLACE"));
		y = this.slider(ui, y, JelloText.t("studio.inspector.size", "Size"), Math.round(t.size * 100.0) + "%", t.size, 0.02, 0.3, v -> t.size = v);
		y = this.slider(ui, y, JelloText.t("studio.inspector.across", "Across"), Math.round(t.x * 100.0) + "%", t.x, 0.0, 1.0, v -> t.x = v);
		y = this.slider(ui, y, JelloText.t("studio.inspector.down", "Down"), Math.round(t.y * 100.0) + "%", t.y, 0.0, 1.0, v -> t.y = v);
		y = this.timing(ui, y, t.start, t.end, t.fade, v -> t.start = v, v -> t.end = v, v -> t.fade = v);
		return this.buttons(ui, y + 6.0F, new String[]{JelloText.t("studio.inspector.delete", "Delete")}, new Runnable[]{() -> this.editor.delete(t)});
	}

	private float plane(Ui ui, float y, StudioProject.Plane p) {
		y = this.header(ui, y, EditorScreen.planeName(p.label), JelloText.t("studio.inspector.uiPlane", "UI plane · {0} to {1}", EditorScreen.timecode(p.start), EditorScreen.timecode(p.end)));
		Ui6Texture picture = this.editor.pictures.get(com.mentalfrostbyte.jello.studio.StudioPaths.root().resolve(p.image));
		ui.image(picture, this.x, y, 112.0F, 63.0F, 7.0F);
		ui.text(JelloText.t("studio.inspector.visible", "Visible"), this.x + 124.0F, y + 6.0F, 13.0F, StudioStyle.darkInk(), Ui.Weight.MEDIUM);
		ui.toggle(this.key + "visible", this.x + this.w - 38.0F, y + 4.0F, p.visible, () -> this.editor.edit(() -> p.visible = !p.visible));
		ui.button(this.key + "retake", JelloText.t("studio.inspector.retakePicture", "Retake picture"), this.x + 124.0F, y + 32.0F, this.w - 124.0F, 30.0F, Ui.Button.DARK,
				() -> {
					if (!PlaneCapture.busy()) {
						this.editor.capturePlane(p.screen, () -> p.image = PlaneCapture.imageOf(p.screen));
					}
				});
		y += 76.0F;
		y = this.section(ui, y, JelloText.t("studio.inspector.positionAndDepth", "POSITION AND DEPTH"));
		y = this.slider(ui, y, JelloText.t("studio.inspector.size", "Size"), Math.round(p.size * 100.0) + "%", p.size, 0.1, 1.2, v -> p.size = v);
		y = this.slider(ui, y, JelloText.t("studio.inspector.offsetX", "Offset X"), signed(p.offsetX * 100.0) + "%", p.offsetX, -0.7, 0.7, v -> p.offsetX = v);
		y = this.slider(ui, y, JelloText.t("studio.inspector.offsetY", "Offset Y"), signed(p.offsetY * 100.0) + "%", p.offsetY, -0.7, 0.7, v -> p.offsetY = v);
		y = this.slider(ui, y, JelloText.t("studio.inspector.depth", "Depth"), signed(p.depth), p.depth, -600.0, 600.0, v -> p.depth = Math.round(v));
		y = this.section(ui, y, JelloText.t("studio.inspector.tilt", "TILT"));
		y = this.slider(ui, y, JelloText.t("studio.inspector.yaw", "Yaw"), signed(p.yaw) + "°", p.yaw, -60.0, 60.0, v -> p.yaw = Math.round(v));
		y = this.slider(ui, y, JelloText.t("studio.inspector.pitch", "Pitch"), signed(p.pitch) + "°", p.pitch, -45.0, 45.0, v -> p.pitch = Math.round(v));
		y = this.slider(ui, y, JelloText.t("studio.inspector.roll", "Roll"), signed(p.roll) + "°", p.roll, -45.0, 45.0, v -> p.roll = Math.round(v));
		y = this.section(ui, y, JelloText.t("studio.inspector.look", "LOOK"));
		y = this.slider(ui, y, JelloText.t("studio.inspector.shadow", "Shadow"), String.format(Locale.ROOT, "%.2f", p.shadow), p.shadow, 0.0, 1.0, v -> p.shadow = v);
		y = this.slider(ui, y, JelloText.t("studio.inspector.focusBlur", "Focus blur"), String.format(Locale.ROOT, "%.2f", p.focusBlur), p.focusBlur, 0.0, 1.0,
				v -> p.focusBlur = v);
		y = this.timing(ui, y, p.start, p.end, p.fade, v -> p.start = v, v -> p.end = v, v -> p.fade = v);
		y = this.toggle(ui, y, JelloText.t("studio.inspector.orbitTheCameraAroundThis", "Orbit the camera around this plane"), JelloText.t("studio.inspector.fixesItInTheWorld", "Fixes it in the world where it appears"), p.orbit,
				() -> {
					p.orbit = !p.orbit;
					p.anchor = null;
				});
		if (p.orbit && this.editor.project.camera.size() < 2) {
			y += ui.paragraph(JelloText.t("studio.inspector.addCameraKeysFirstThe", "Add camera keys first: the plane only moves when the camera does."), this.x, y, this.w, 12.0F, 17.0F,
					StudioStyle.camera());
		}
		return this.buttons(ui, y + 8.0F, new String[]{JelloText.t("studio.inspector.deletePlane", "Delete plane")}, new Runnable[]{() -> this.editor.delete(p)});
	}

	private static String signed(double value) {
		long n = Math.round(value);
		return n > 0 ? "+" + n : n < 0 ? "−" + -n : "0";
	}

	private float fx(Ui ui, float y, StudioProject.Fx fx) {
		double duration = this.editor.project.duration();
		y = this.header(ui, y, EditorTimeline.fxName(fx), JelloText.t("studio.inspector.effect", "Effect · {0} to {1}", EditorScreen.timecode(fx.start), EditorScreen.timecode(fx.end)));
		y = this.numbers(ui, y, new String[]{JelloText.t("studio.inspector.startS", "Start (s)"), JelloText.t("studio.inspector.endS", "End (s)")}, new double[]{fx.start, fx.end}, "%.2f",
				new DoubleConsumer[]{v -> fx.start = Math.max(0.0, Math.min(fx.end - 0.1, v)),
						v -> fx.end = Math.max(fx.start + 0.1, Math.min(duration, v))});
		if (fx.type.equals("dof")) {
			y = this.numbers(ui, y, new String[]{JelloText.t("studio.inspector.focusDistanceM", "Focus distance (m)"), JelloText.t("studio.inspector.apertureF", "Aperture f/")}, new double[]{fx.a, fx.b}, "%.1f",
					new DoubleConsumer[]{v -> fx.a = Math.max(0.5, v), v -> fx.b = Math.max(1.4, Math.min(16.0, v))});
		} else if (fx.type.equals("roll")) {
			y = this.numbers(ui, y, new String[]{JelloText.t("studio.inspector.from", "From (°)"), JelloText.t("studio.inspector.to", "To (°)")}, new double[]{fx.a, fx.b}, "%.1f",
					new DoubleConsumer[]{v -> fx.a = v, v -> fx.b = v});
			if (this.editor.project.camera.isEmpty()) {
				y += ui.paragraph(JelloText.t("studio.inspector.dutchRollTurnsThePath", "Dutch roll turns the path camera: add a camera key first."), this.x, y, this.w, 12.0F, 17.0F,
						StudioStyle.camera());
			}
		}
		return this.buttons(ui, y + 6.0F, new String[]{JelloText.t("studio.inspector.deleteEffect", "Delete effect")}, new Runnable[]{() -> this.editor.delete(fx)});
	}

	private float music(Ui ui, float y, StudioProject.Music music) {
		StudioProject project = this.editor.project;
		AudioTrack track = AudioTrack.of(Library.resolve(music.file));
		String found = track.ready() ? JelloText.t("studio.inspector.beatsInfo", "{0} beats · {1} BPM · {2}", track.beats().length, Math.round(track.bpm()), LibraryScreen.clock((int) (track.duration() * 1000.0)))
				: track.failed() ? JelloText.t("studio.inspector.ffmpegIsNeededToRead", "ffmpeg is needed to read this file") : JelloText.t("studio.inspector.readingTheSong", "Reading the song…");
		y = this.header(ui, y, JelloText.t("studio.inspector.music", "Music"), found);
		y = this.text(ui, y, JelloText.t("studio.inspector.title", "Title"), music.title, v -> music.title = v);
		y = this.text(ui, y, JelloText.t("studio.inspector.artist", "Artist"), music.artist, v -> music.artist = v);
		y = this.numbers(ui, y, new String[]{JelloText.t("studio.inspector.videoStartsThisFarInto", "Video starts this far into the song (s)")}, new double[]{music.offset}, "%.2f",
				new DoubleConsumer[]{v -> music.offset = Math.max(0.0, v)});
		y = this.toggle(ui, y, JelloText.t("studio.inspector.visualizer", "Visualizer"), JelloText.t("studio.inspector.spectrumTitleAndArtistIn", "Spectrum, title and artist in the video"), music.visualizer,
				() -> music.visualizer = !music.visualizer);
		y = this.toggle(ui, y, JelloText.t("studio.inspector.snapToBeat", "Snap to beat"), JelloText.t("studio.inspector.keysAndCutsLandOn", "Keys and cuts land on the beats"), project.snapToBeat,
				() -> project.snapToBeat = !project.snapToBeat);
		return this.buttons(ui, y + 6.0F, new String[]{JelloText.t("studio.inspector.removeMusic", "Remove music")}, new Runnable[]{() -> this.editor.delete(EditorScreen.MUSIC)});
	}

	private float summary(Ui ui, float y) {
		StudioProject project = this.editor.project;
		y = this.header(ui, y, JelloText.t("studio.inspector.project", "Project"), JelloText.t("studio.inspector.clickSomethingOnTheTimeline", "Click something on the timeline to edit it"));
		y = this.text(ui, y, JelloText.t("studio.inspector.name", "Name"), project.name, v -> {
			if (!v.isBlank()) {
				project.name = v.trim();
			}
		});
		String[][] rows = {
				{JelloText.t("studio.inspector.length", "Length"), LibraryScreen.clock((int) (project.duration() * 1000.0))},
				{JelloText.t("studio.inspector.clips", "Clips"), String.valueOf(project.clips.size())},
				{JelloText.t("studio.inspector.cameraKeys", "Camera keys"), String.valueOf(project.camera.size())},
				{JelloText.t("studio.inspector.speedKeys", "Speed keys"), String.valueOf(project.speed.size())},
				{JelloText.t("studio.inspector.titlesPlanes", "Titles · planes"), project.titles.size() + " · " + project.planes.size()},
				{JelloText.t("studio.inspector.effects", "Effects"), String.valueOf(project.fx.size())}
		};
		for (String[] row : rows) {
			ui.text(row[0], this.x, y, 13.0F, StudioStyle.darkMuted());
			ui.right(row[1], this.x + this.w, y + 8.0F, 13.0F, StudioStyle.darkInk(), Ui.Weight.MEDIUM);
			y += 24.0F;
		}
		y = this.section(ui, y + 8.0F, JelloText.t("studio.inspector.aspect", "ASPECT"));
		String[] aspects = {"16:9", "9:16", "1:1"};
		int at = project.aspect.equals("9:16") ? 1 : project.aspect.equals("1:1") ? 2 : 0;
		y = this.chips(ui, y, aspects, at, i -> this.editor.edit(() -> project.aspect = aspects[i]));
		ui.button(this.key + "add-key", JelloText.t("studio.inspector.addCameraKeyHereK", "Add camera key here (K)"), this.x, y + 6.0F, this.w, 34.0F, Ui.Button.DARK,
				this.editor::addCameraKey);
		ui.icon(Icons.VIDEO, this.x + 14.0F, y + 16.0F, 14.0F, StudioStyle.darkMuted());
		return y + 48.0F;
	}
}
