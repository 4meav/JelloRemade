package com.mentalfrostbyte.jello.studio.screen;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayPlayback;
import com.mentalfrostbyte.jello.studio.export.Overlay;
import com.mentalfrostbyte.jello.studio.model.CameraPath;
import com.mentalfrostbyte.jello.studio.model.StudioProject;
import com.mentalfrostbyte.jello.studio.play.Director;
import com.mentalfrostbyte.jello.studio.play.StudioRender;
import com.mentalfrostbyte.jello.studio.ui.StudioStyle;
import com.mentalfrostbyte.jello.studio.ui.Icons;
import com.mentalfrostbyte.jello.studio.ui.StudioScreen;
import com.mentalfrostbyte.jello.studio.ui.Ui;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.DoubleConsumer;

/** Board 4: the camera path in the world, its presets and aim, and the same path drawn over the editor's preview. */
final class PathView {
	static final String[][] PRESETS = {
			{"orbit", "Orbit", "around a point"}, {"dolly", "Dolly", "push in or out"}, {"dutch", "Dutch roll", "tilt the horizon"},
			{"crane", "Crane", "rise or drop"}, {"reveal", "Reveal", "pull back and tilt"}, {"fly", "Fly-through", "through the keys"}
	};

	static String presetLabel(String id) {
		return switch (id) {
			case "orbit" -> JelloText.t("studio.path.presetOrbit", "Orbit");
			case "dolly" -> JelloText.t("studio.path.presetDolly", "Dolly");
			case "dutch" -> JelloText.t("studio.path.presetDutch", "Dutch roll");
			case "crane" -> JelloText.t("studio.path.presetCrane", "Crane");
			case "reveal" -> JelloText.t("studio.path.presetReveal", "Reveal");
			case "fly" -> JelloText.t("studio.path.presetFly", "Fly-through");
			default -> id;
		};
	}

	static String presetHint(String id) {
		return switch (id) {
			case "orbit" -> JelloText.t("studio.path.hintOrbit", "around a point");
			case "dolly" -> JelloText.t("studio.path.hintDolly", "push in or out");
			case "dutch" -> JelloText.t("studio.path.hintDutch", "tilt the horizon");
			case "crane" -> JelloText.t("studio.path.hintCrane", "rise or drop");
			case "reveal" -> JelloText.t("studio.path.hintReveal", "pull back and tilt");
			case "fly" -> JelloText.t("studio.path.hintFly", "through the keys");
			default -> "";
		};
	}

	/** The centre's name for showing; the field itself keeps the English id. */
	private String centerLabel() {
		return switch (this.centerName) {
			case "In front of the camera" -> JelloText.t("studio.path.centerAhead", "In front of the camera");
			case "The recording player" -> JelloText.t("studio.path.centerPlayer", "The recording player");
			default -> this.centerName;
		};
	}

	/** The pose a frame was seen from, and where that frame is on screen. */
	private record View(CameraPath.Pose pose, double[][] basis, float x, float y, float w, float h, double focal) {
		/** Screen position and depth of a world point, or null when it is behind the camera. */
		float @Nullable [] at(double px, double py, double pz) {
			double dx = px - this.pose.x();
			double dy = py - this.pose.y();
			double dz = pz - this.pose.z();
			double right = dx * this.basis[0][0] + dy * this.basis[0][1] + dz * this.basis[0][2];
			double down = dx * this.basis[1][0] + dy * this.basis[1][1] + dz * this.basis[1][2];
			double forward = dx * this.basis[2][0] + dy * this.basis[2][1] + dz * this.basis[2][2];
			if (forward < 0.6) {
				return null;
			}
			return new float[]{(float) (this.x + this.w / 2.0F + this.focal * right / forward),
					(float) (this.y + this.h / 2.0F + this.focal * down / forward), (float) forward};
		}
	}

	private final EditorScreen editor;
	private String preset = "orbit";
	/** A preset has been picked and its proposed keys are shown. */
	private boolean armed;
	private double radius = 24.0;
	private double height = 9.0;
	private double wobble = 2.0;
	private double sweep = 270.0;
	private boolean clockwise = true;
	private double roll = 12.0;
	private double length = 9.0;
	private double @Nullable [] center;
	private String centerName = "In front of the camera";
	private double startAngle;
	private double previewFrom = -1.0;
	private double previewTo;
	private boolean handles = true;
	private boolean grid = true;
	/** Where the recording player has been, by output time in quarter seconds. */
	private final Map<Integer, double[]> route = new TreeMap<>();

	PathView(EditorScreen editor) {
		this.editor = editor;
	}

	void preset(String kind) {
		this.preset = kind;
		this.armed = true;
		if (this.center == null) {
			this.centerAhead();
		}
		this.angleFromCamera();
	}

	void aimAt(Waypoint point) {
		Minecraft mc = Minecraft.getInstance();
		double y = point.yKnown() || mc.player == null ? point.pos().getY() + 0.5 : mc.player.getY();
		this.center = new double[]{point.pos().getX() + 0.5, y, point.pos().getZ() + 0.5};
		this.centerName = point.name();
		if (this.editor.project.aim.equals("point")) {
			double[] at = this.center.clone();
			this.editor.edit(() -> this.editor.project.aimAt = at);
		}
		this.angleFromCamera();
	}

	private void centerAhead() {
		var camera = Minecraft.getInstance().gameRenderer.mainCamera();
		Vec3 at = camera.position();
		var look = camera.forwardVector();
		this.center = new double[]{at.x + look.x() * 16.0, at.y + look.y() * 16.0, at.z + look.z() * 16.0};
		this.centerName = "In front of the camera";
	}

	private void centerOnPlayer() {
		Entity avatar = avatar();
		if (avatar != null) {
			this.center = new double[]{avatar.getX(), avatar.getY() + 1.2, avatar.getZ()};
			this.centerName = "The recording player";
			this.angleFromCamera();
		}
	}

	private static @Nullable Entity avatar() {
		ReplayPlayback.Session s = ReplayPlayback.current();
		return s == null ? null : s.avatar();
	}

	private void angleFromCamera() {
		double[] c = this.center;
		Director d = this.editor.director;
		CameraPath.Pose pose = d == null ? null : d.pose();
		if (c != null && pose != null) {
			this.startAngle = Math.toDegrees(Math.atan2(pose.z() - c[2], pose.x() - c[0]));
		}
	}

	void stopPreview() {
		Director d = this.editor.director;
		if (this.previewFrom >= 0.0 && d != null) {
			d.draft(null);
			d.setPlaying(false);
			d.setFreeView(this.editor.mode == EditorScreen.Mode.PATH);
		}
		this.previewFrom = -1.0;
	}

	/** The keys the picked preset would write from the playhead on. */
	private List<StudioProject.CameraKey> draft(double from) {
		double to = Math.min(from + this.length, this.editor.project.duration());
		if (to - from < 0.3) {
			return List.of();
		}
		if (this.preset.equals("fly")) {
			// Through the keys there are: the camera looks where it is going.
			List<StudioProject.CameraKey> keys = new ArrayList<>();
			for (StudioProject.CameraKey key : this.editor.project.camera) {
				if (key.t >= from - 0.05 && key.t <= to + 0.05) {
					keys.add(key.copy());
				}
			}
			for (int i = 0; i < keys.size(); i++) {
				StudioProject.CameraKey a = keys.get(Math.max(0, i == keys.size() - 1 ? i - 1 : i));
				StudioProject.CameraKey b = keys.get(Math.min(keys.size() - 1, a == keys.get(i) ? i + 1 : i));
				if (a != b) {
					float[] look = CameraPath.lookAt(a.x, a.y, a.z, b.x, b.y, b.z);
					keys.get(i).yaw = look[0];
					keys.get(i).pitch = look[1];
				}
				keys.get(i).easing = "linear";
			}
			return keys;
		}
		double[] c = this.center;
		if (c == null) {
			return List.of();
		}
		double rollStart = this.preset.equals("dutch") ? -this.roll : 0.0;
		return CameraPath.build(new CameraPath.Preset(this.preset, c[0], c[1], c[2], this.radius, this.height, this.wobble,
				this.sweep, this.clockwise, rollStart, this.roll, this.startAngle), from, to, 70.0F);
	}

	private void apply() {
		double from = this.previewFrom >= 0.0 ? this.previewFrom : this.editor.time();
		this.stopPreview();
		List<StudioProject.CameraKey> keys = this.draft(from);
		if (keys.size() < 2) {
			this.editor.say(this.preset.equals("fly") ? JelloText.t("studio.path.flyThroughNeedsAtLeast", "Fly-through needs at least two camera keys after the playhead")
					: JelloText.t("studio.path.moveThePlayheadEarlierThere", "Move the playhead earlier: there is no room for the move here"));
			return;
		}
		double to = keys.get(keys.size() - 1).t;
		this.editor.edit(() -> {
			this.editor.project.camera.removeIf(k -> k.t >= from - 0.05 && k.t <= to + 0.05);
			this.editor.project.camera.addAll(keys);
		});
		this.armed = false;
		this.editor.selected = keys.get(0);
		this.editor.seek(from);
	}

	// ---- drawing over a frame ----

	private @Nullable View view(Ui ui, float x, float y, float w, float h) {
		Director d = this.editor.director;
		if (d == null) {
			return null;
		}
		CameraPath.Pose pose = d.pose();
		if (pose == null) {
			return null;
		}
		double texture = StudioRender.previewWidth() / (double) Math.max(1, StudioRender.previewHeight());
		if (!(texture > 0.0)) {
			texture = 16.0 / 9.0;
		}
		// The frame is cropped to the panel: what is visible of the camera's height.
		double visible = Math.min(1.0, texture / (w / h));
		double focal = h / visible / 2.0 / Math.tan(Math.toRadians(pose.fov()) / 2.0);
		return new View(pose, Overlay.basis(pose), x, y, w, h, focal);
	}

	/** The path, its keys and the camera at the playhead, over a frame drawn at the given rectangle. */
	void drawPath(Ui ui, float x, float y, float w, float h, boolean editable) {
		View view = this.view(ui, x, y, w, h);
		if (view == null) {
			return;
		}
		List<StudioProject.CameraKey> keys = this.editor.project.camera;
		this.curve(ui, view, keys, Ui.alpha(Ui.accent(), 0.25F), 8.0F);
		this.curve(ui, view, keys, StudioStyle.onDark(), 2.5F);
		for (int i = 0; i < keys.size(); i++) {
			StudioProject.CameraKey key = keys.get(i);
			float[] at = view.at(key.x, key.y, key.z);
			if (at == null || at[0] < x || at[0] > x + w || at[1] < y || at[1] > y + h) {
				continue;
			}
			boolean on = this.editor.selected == key;
			ui.circle(at[0], at[1], on ? 13.0F : 10.0F, on ? Ui.accent() : StudioStyle.darkField());
			ui.ring(at[0], at[1], on ? 13.0F : 10.0F, 2.0F, on ? StudioStyle.onDark() : Ui.accent());
			ui.center(String.valueOf(i + 1), at[0], at[1], 11.0F, StudioStyle.onDark(), Ui.Weight.BOLD);
			if (on) {
				String label = "K" + (i + 1) + " · " + EditorScreen.timecode(key.t) + " · " + key.easing;
				this.editor.tag(ui, label, at[0] + 18.0F, at[1] + 12.0F, StudioStyle.onDark());
			}
			if (editable) {
				this.keyDrag(ui, view, key, at);
			}
		}
	}

	private void curve(Ui ui, View view, List<StudioProject.CameraKey> keys, int color, float width) {
		if (keys.size() < 2) {
			return;
		}
		double from = keys.get(0).t;
		double to = keys.get(keys.size() - 1).t;
		int steps = Math.min(240, Math.max(24, keys.size() * 24));
		float[] last = null;
		for (int i = 0; i <= steps; i++) {
			CameraPath.Pose p = CameraPath.sample(keys, from + (to - from) * i / steps);
			float[] at = p == null ? null : view.at(p.x(), p.y(), p.z());
			if (at != null && last != null && Math.abs(at[0] - last[0]) < view.w && Math.abs(at[1] - last[1]) < view.h) {
				ui.line(last[0], last[1], at[0], at[1], width, color);
			}
			last = at;
		}
	}

	/** Drag a key across the screen; it keeps its distance from the viewer. Shift drags up and down only. */
	private void keyDrag(Ui ui, View view, StudioProject.CameraKey key, float[] at) {
		double depth = at[2];
		ui.drag("path-key:" + System.identityHashCode(key), at[0] - 13.0F, at[1] - 13.0F, 26.0F, 26.0F, new StudioScreen.Drag() {
			private float lastX;
			private float lastY;
			private boolean moved;

			@Override
			public void press(float px, float py) {
				this.lastX = px;
				this.lastY = py;
				this.moved = false;
				PathView.this.editor.selected = key;
			}

			@Override
			public void move(float px, float py) {
				float dx = px - this.lastX;
				float dy = py - this.lastY;
				if (!this.moved && Math.hypot(dx, dy) < 3.0) {
					return;
				}
				if (!this.moved) {
					this.moved = true;
					PathView.this.editor.checkpoint();
				}
				this.lastX = px;
				this.lastY = py;
				double right = dx * depth / view.focal();
				double down = dy * depth / view.focal();
				key.x += view.basis()[0][0] * right + view.basis()[1][0] * down;
				key.y += view.basis()[0][1] * right + view.basis()[1][1] * down;
				key.z += view.basis()[0][2] * right + view.basis()[1][2] * down;
				PathView.this.editor.changed();
			}
		});
	}

	private void worldLine(Ui ui, View view, double[] a, double[] b, int color, float width) {
		float[] p = view.at(a[0], a[1], a[2]);
		float[] q = view.at(b[0], b[1], b[2]);
		if (p != null && q != null) {
			ui.line(p[0], p[1], q[0], q[1], width, color);
		}
	}

	private void decorations(Ui ui, View view) {
		double[] c = this.center;
		if (this.grid && c != null) {
			double y = Math.floor(c[1]) - 0.0;
			double cx = Math.floor(c[0] / 8.0) * 8.0;
			double cz = Math.floor(c[2] / 8.0) * 8.0;
			for (int i = -5; i <= 5; i++) {
				for (int j = -5; j < 5; j++) {
					this.worldLine(ui, view, new double[]{cx + i * 8.0, y, cz + j * 8.0}, new double[]{cx + i * 8.0, y, cz + j * 8.0 + 8.0},
							Ui.alpha(StudioStyle.onDark(), 0.15F), 1.0F);
					this.worldLine(ui, view, new double[]{cx + j * 8.0, y, cz + i * 8.0}, new double[]{cx + j * 8.0 + 8.0, y, cz + i * 8.0},
							Ui.alpha(StudioStyle.onDark(), 0.15F), 1.0F);
				}
			}
		}
		if (c != null) {
			this.worldLine(ui, view, c, new double[]{c[0], c[1] + 40.0, c[2]}, Ui.alpha(StudioStyle.path(), 0.7F), 4.0F);
			for (double r : new double[]{2.0, 4.0}) {
				double[] last = null;
				for (int i = 0; i <= 32; i++) {
					double a = i / 32.0 * Math.PI * 2.0;
					double[] p = {c[0] + Math.cos(a) * r, c[1], c[2] + Math.sin(a) * r};
					if (last != null) {
						this.worldLine(ui, view, last, p, Ui.alpha(StudioStyle.path(), 0.5F), 1.5F);
					}
					last = p;
				}
			}
			float[] at = view.at(c[0], c[1] + 3.0, c[2]);
			if (at != null) {
				this.editor.tag(ui, this.centerLabel() + " · x " + Math.round(c[0]) + " y " + Math.round(c[1]) + " z " + Math.round(c[2]),
						at[0] + 12.0F, at[1] - 12.0F, StudioStyle.path());
			}
		}
		double[] lastSpot = null;
		for (double[] spot : this.route.values()) {
			if (lastSpot != null && Math.abs(spot[0] - lastSpot[0]) + Math.abs(spot[2] - lastSpot[2]) < 30.0) {
				this.worldLine(ui, view, lastSpot, spot, StudioStyle.camera(), 2.0F);
			}
			lastSpot = spot;
		}
		Entity avatar = avatar();
		if (avatar != null) {
			float[] at = view.at(avatar.getX(), avatar.getY() + 2.4, avatar.getZ());
			if (at != null) {
				this.editor.tag(ui, JelloText.t("studio.path.playerRoute", "{0} · player route", avatar.getName().getString()), at[0] - 40.0F, at[1] - 24.0F, StudioStyle.camera());
			}
		}
	}

	/** The camera as a small pyramid where it is at the playhead. */
	private void frustum(Ui ui, View view) {
		Director d = this.editor.director;
		if (d == null) {
			return;
		}
		d.peek(true);
		CameraPath.Pose camera = d.pose();
		d.peek(false);
		if (camera == null) {
			return;
		}
		double[][] basis = Overlay.basis(camera);
		double half = 3.0 * Math.tan(Math.toRadians(camera.fov()) / 2.0);
		double[] apex = {camera.x(), camera.y(), camera.z()};
		double[][] corners = new double[4][3];
		int[][] signs = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
		for (int i = 0; i < 4; i++) {
			for (int a = 0; a < 3; a++) {
				corners[i][a] = apex[a] + basis[2][a] * 3.0 + basis[0][a] * signs[i][0] * half * 16.0 / 9.0
						+ basis[1][a] * signs[i][1] * half;
			}
		}
		for (int i = 0; i < 4; i++) {
			this.worldLine(ui, view, apex, corners[i], Ui.alpha(StudioStyle.onDark(), 0.7F), 1.5F);
			this.worldLine(ui, view, corners[i], corners[(i + 1) % 4], StudioStyle.onDark(), 2.0F);
		}
		float[] at = view.at(apex[0], apex[1], apex[2]);
		if (at != null) {
			ui.circle(at[0], at[1], 5.0F, StudioStyle.onDark());
			this.editor.tag(ui, JelloText.t("studio.path.cameraAt", "Camera · {0}", EditorScreen.timecode(d.time())), at[0] - 50.0F, at[1] + 14.0F, StudioStyle.onDark());
		}
	}

	// ---- the screen ----

	void draw(Ui ui, float dw, float dh) {
		Director d = this.editor.director;
		if (d == null) {
			return;
		}
		if (this.previewFrom >= 0.0 && (!d.playing() && d.ready() && !d.loading() || d.time() >= this.previewTo - 0.02)) {
			if (d.time() >= this.previewTo - 0.02) {
				this.stopPreview();
			}
		}
		if (this.center == null && d.ready()) {
			this.centerAhead();
		}
		Entity avatar = avatar();
		if (avatar != null && d.ready() && !d.loading()) {
			this.route.put((int) Math.round(d.time() * 4.0), new double[]{avatar.getX(), avatar.getY() + 0.1, avatar.getZ()});
		}

		ui.frame(StudioRender.previewView(), StudioRender.previewWidth(), StudioRender.previewHeight(), 0.0F, 0.0F, dw, dh);
		ui.drag("world", 0.0F, 52.0F, dw, dh - 52.0F, new StudioScreen.Drag() {
			private float lastX;
			private float lastY;

			@Override
			public void press(float x, float y) {
				this.lastX = x;
				this.lastY = y;
			}

			@Override
			public void move(float x, float y) {
				if (d.freeView()) {
					d.look((x - this.lastX) * 0.25F, (y - this.lastY) * 0.25F);
				}
				this.lastX = x;
				this.lastY = y;
			}
		});
		ui.scroll("world", 0.0F, 52.0F, dw, dh - 52.0F, delta -> d.freeFov(-delta * 3.0F));

		if (d.freeView()) {
			View view = this.view(ui, 0.0F, 0.0F, dw, dh);
			if (view != null) {
				this.decorations(ui, view);
				this.drawPath(ui, 0.0F, 0.0F, dw, dh, this.handles);
				if (this.armed) {
					List<StudioProject.CameraKey> keys = this.draft(this.previewFrom >= 0.0 ? this.previewFrom : d.time());
					this.curve(ui, view, keys, StudioStyle.camera(), 2.0F);
				}
				this.frustum(ui, view);
			}
		}
		if (d.loading()) {
			ui.center(JelloText.t("studio.path.loadingTheReplay", "Loading the replay…"), dw / 2.0F, dh / 2.0F, 18.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
		} else if (d.error() != null) {
			ui.center(d.error(), dw / 2.0F, dh / 2.0F, 18.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
		}

		this.chips(ui, d);
		this.left(ui, dh);
		this.right(ui, d, dw);
		this.inset(ui, d, dw, dh);
		this.bottom(ui, d, dw, dh);
	}

	private void chips(Ui ui, Director d) {
		float x = 341.0F;
		x = this.chip(ui, "free", x, Icons.GRID, d.freeView() ? JelloText.t("studio.path.freeView", "Free view") : JelloText.t("studio.path.cameraView", "Camera view"), d.freeView(),
				() -> d.setFreeView(!d.freeView()));
		x = this.chip(ui, "handles", x, Icons.DOT, this.handles ? JelloText.t("studio.path.pathHandlesOn", "Path handles on") : JelloText.t("studio.path.pathHandlesOff", "Path handles off"), this.handles,
				() -> this.handles = !this.handles);
		this.chip(ui, "grid", x, Icons.TILES, JelloText.t("studio.path.grid", "Grid"), this.grid, () -> this.grid = !this.grid);
	}

	private float chip(Ui ui, String id, float x, Icons icon, String label, boolean on, Runnable action) {
		float w = ui.width(label, 12.0F, Ui.Weight.MEDIUM) + 40.0F;
		ui.round(x, 71.0F, w, 28.0F, 14.0F, ui.hovered(id) ? Ui.alpha(StudioStyle.darkRaised(), 0.95F) : Ui.alpha(StudioStyle.darkPanel(), 0.9F));
		ui.icon(icon, x + 12.0F, 79.0F, 12.0F, on ? Ui.accent() : StudioStyle.darkFaint());
		ui.mid(label, x + 29.0F, 85.0F, 12.0F, on ? StudioStyle.onDark() : StudioStyle.darkMuted(), Ui.Weight.MEDIUM);
		ui.click(id, x, 71.0F, w, 28.0F, action);
		return x + w + 10.0F;
	}

	private void left(Ui ui, float dh) {
		StudioProject project = this.editor.project;
		float h = Math.min(715.0F, dh - 90.0F);
		ui.block("path-left", 20.0F, 70.0F, 300.0F, h);
		ui.box(20.0F, 70.0F, 300.0F, h, 12.0F, Ui.alpha(StudioStyle.darkPanel(), 0.9F), 1.0F, StudioStyle.darkEdge());
		ui.text(JelloText.t("studio.path.pathPresets", "PATH PRESETS"), 37.0F, 88.0F, 11.0F, StudioStyle.darkFaint(), Ui.Weight.BOLD);
		for (int i = 0; i < PRESETS.length; i++) {
			String[] preset = PRESETS[i];
			float x = 37.0F + (i % 2) * 137.0F;
			float y = 111.0F + (i / 2) * 100.0F;
			Object id = "preset:" + preset[0];
			boolean on = this.armed && this.preset.equals(preset[0]);
			ui.box(x, y, 129.0F, 92.0F, 9.0F, on ? Ui.alpha(Ui.accent(), 0.2F) : ui.hovered(id) ? Ui.alpha(StudioStyle.onDark(), 0.12F) : Ui.alpha(StudioStyle.onDark(), 0.05F), 1.0F,
					on ? Ui.accent() : StudioStyle.darkEdge());
			sketch(ui, preset[0], x + 10.0F, y + 8.0F);
			ui.text(presetLabel(preset[0]), x + 10.0F, y + 52.0F, 13.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
			ui.text(presetHint(preset[0]), x + 10.0F, y + 70.0F, 11.0F, StudioStyle.darkFaint());
			ui.click(id, x, y, 129.0F, 92.0F, () -> {
				this.stopPreview();
				this.preset(preset[0]);
			});
		}
		float y = 420.0F;
		ui.text(JelloText.t("studio.path.aimTheCamera", "AIM THE CAMERA"), 37.0F, y, 11.0F, StudioStyle.darkFaint(), Ui.Weight.BOLD);
		String[] aims = {"free", "player", "point"};
		String[] labels = {JelloText.t("studio.path.free", "Free"), JelloText.t("studio.path.followPlayer", "Follow player"), JelloText.t("studio.path.lookAt", "Look at")};
		int at = project.aim.equals("player") ? 1 : project.aim.equals("point") ? 2 : 0;
		ui.segmented("aim", 37.0F, y + 22.0F, labels, at, true, i -> {
			if (this.center == null) {
				this.centerAhead();
			}
			double[] target = this.center;
			this.editor.edit(() -> {
				project.aim = aims[i];
				project.aimAt = i == 2 && target != null ? target.clone() : null;
			});
		});
		y += 66.0F;
		ui.text(JelloText.t("studio.path.waypointsFromJelloAtlas", "Waypoints from Jello Atlas"), 37.0F, y, 11.0F, StudioStyle.darkFaint());
		ui.right(JelloText.t("studio.path.distance", "distance"), 303.0F, y + 7.0F, 11.0F, StudioStyle.darkFaint(), Ui.Weight.LIGHT);
		y += 22.0F;
		Entity avatar = avatar();
		float bottom = 70.0F + h - 70.0F;
		float rowsTop = y;
		List<Waypoint> points = this.editor.waypoints;
		ui.clip(30.0F, rowsTop, 280.0F, Math.max(0.0F, bottom - rowsTop), () -> {
			float row = rowsTop;
			for (Waypoint point : points) {
				Object id = "aim-way:" + point.id();
				boolean on = this.centerName.equals(point.name());
				if (on || ui.hovered(id)) {
					ui.box(37.0F, row, 266.0F, 34.0F, 8.0F, on ? Ui.alpha(StudioStyle.path(), 0.18F) : Ui.alpha(StudioStyle.onDark(), 0.08F), 1.0F, on ? Ui.alpha(StudioStyle.path(), 0.5F) : 0);
				}
				ui.circle(53.0F, row + 17.0F, 5.0F, 0xFF000000 | point.color());
				ui.mid(ui.fit(point.name(), 13.0F, Ui.Weight.MEDIUM, 150.0F), 68.0F, row + 17.0F, 13.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
				if (avatar != null) {
					double distance = Math.hypot(avatar.getX() - point.pos().getX(), avatar.getZ() - point.pos().getZ());
					ui.right(Math.round(distance) + " m", on ? 276.0F : 292.0F, row + 17.0F, 12.0F, StudioStyle.darkFaint(), Ui.Weight.LIGHT);
				}
				if (on) {
					ui.icon(Icons.CHECK, 282.0F, row + 11.0F, 12.0F, StudioStyle.path());
				}
				ui.click(id, 37.0F, row, 266.0F, 34.0F, () -> this.aimAt(point));
				row += 38.0F;
			}
			if (points.isEmpty()) {
				ui.paragraph(JelloText.t("studio.path.noneSavedForThisServer", "None saved for this server. The centre is in front of the camera, or the player."), 37.0F, row, 266.0F,
						12.0F, 17.0F, StudioStyle.darkMuted());
			}
		});
		ui.rect(37.0F, bottom + 6.0F, 266.0F, 1.0F, StudioStyle.darkEdge());
		ui.paragraph(JelloText.t("studio.path.pickAWaypointAsThe", "Pick a waypoint as the centre, then apply a move. Drag a numbered key to bend the path."), 37.0F,
				bottom + 18.0F, 266.0F, 12.0F, 18.0F, StudioStyle.darkMuted());
	}

	/** The little drawing on a preset card. */
	private static void sketch(Ui ui, String kind, float x, float y) {
		int grey = StudioStyle.darkMuted();
		switch (kind) {
			case "orbit" -> {
				for (int i = 0; i < 24; i++) {
					double a = i / 24.0 * Math.PI * 2.0;
					ui.circle((float) (x + 55.0 + Math.cos(a) * 40.0), (float) (y + 22.0 + Math.sin(a) * 14.0), 1.3F, Ui.accent());
				}
				ui.circle(x + 55.0F, y + 22.0F, 4.0F, StudioStyle.path());
				ui.circle(x + 95.0F, y + 18.0F, 5.0F, Ui.accent());
			}
			case "dolly" -> {
				ui.line(x + 12.0F, y + 22.0F, x + 104.0F, y + 22.0F, 2.0F, grey);
				ui.line(x + 104.0F, y + 22.0F, x + 96.0F, y + 16.0F, 2.0F, grey);
				ui.line(x + 104.0F, y + 22.0F, x + 96.0F, y + 28.0F, 2.0F, grey);
				for (int i = 0; i < 3; i++) {
					float size = 8.0F + i * 6.0F;
					ui.box(x + 14.0F + i * 28.0F, y + 22.0F - size / 2.0F, size, size, 3.0F, 0, 1.2F, grey);
				}
			}
			case "dutch" -> {
				ui.line(x + 26.0F, y + 16.0F, x + 84.0F, y + 4.0F, 2.0F, StudioStyle.focus());
				ui.line(x + 84.0F, y + 4.0F, x + 90.0F, y + 30.0F, 2.0F, StudioStyle.focus());
				ui.line(x + 90.0F, y + 30.0F, x + 32.0F, y + 42.0F, 2.0F, StudioStyle.focus());
				ui.line(x + 32.0F, y + 42.0F, x + 26.0F, y + 16.0F, 2.0F, StudioStyle.focus());
				ui.line(x + 22.0F, y + 24.0F, x + 96.0F, y + 24.0F, 1.0F, grey);
			}
			case "crane" -> {
				ui.line(x + 34.0F, y + 38.0F, x + 34.0F, y + 6.0F, 2.0F, grey);
				ui.line(x + 34.0F, y + 6.0F, x + 28.0F, y + 14.0F, 2.0F, grey);
				ui.line(x + 34.0F, y + 6.0F, x + 40.0F, y + 14.0F, 2.0F, grey);
				ui.box(x + 66.0F, y + 20.0F, 26.0F, 18.0F, 4.0F, 0, 1.2F, grey);
			}
			default -> {
				boolean reveal = kind.equals("reveal");
				float lastX = x + 10.0F;
				float lastY = y + 36.0F;
				for (int i = 1; i <= 20; i++) {
					float u = i / 20.0F;
					float px = x + 10.0F + 92.0F * u;
					float py = reveal ? y + 36.0F - 30.0F * u * u : y + 24.0F - (float) Math.sin(u * Math.PI * 2.0) * 13.0F;
					if (!reveal && i == 1) {
						lastY = y + 24.0F;
					}
					ui.line(lastX, lastY, px, py, 2.0F, grey);
					lastX = px;
					lastY = py;
				}
				ui.circle(x + 10.0F, y + (reveal ? 36.0F : 24.0F), 3.5F, grey);
				ui.circle(x + 102.0F, lastY, 3.5F, grey);
			}
		}
	}

	private float shape(Ui ui, float x, float y, String label, String shown, double value, double min, double max,
						DoubleConsumer set) {
		ui.mid(label, x, y, 12.0F, StudioStyle.darkMuted());
		ui.slider("shape:" + label, x + 76.0F, y, 154.0F, (float) ((value - min) / (max - min)), true,
				v -> set.accept(min + v * (max - min)));
		ui.right(shown, x + 296.0F, y, 13.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
		return y + 30.0F;
	}

	private void right(Ui ui, Director d, float dw) {
		float x = dw - 350.0F;
		ui.block("path-right", x, 70.0F, 330.0F, 552.0F);
		ui.box(x, 70.0F, 330.0F, 552.0F, 12.0F, Ui.alpha(StudioStyle.darkPanel(), 0.9F), 1.0F, StudioStyle.darkEdge());
		float left = x + 17.0F;
		String name = presetLabel("orbit");
		for (String[] preset : PRESETS) {
			if (preset[0].equals(this.preset)) {
				name = presetLabel(preset[0]);
			}
		}
		ui.round(left, 88.0F, 32.0F, 32.0F, 8.0F, Ui.alpha(Ui.accent(), 0.2F));
		ui.icon(Icons.EYE, left + 9.0F, 97.0F, 14.0F, Ui.accent());
		ui.text(name, left + 42.0F, 87.0F, 16.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
		double from = this.previewFrom >= 0.0 ? this.previewFrom : d.time();
		double to = Math.min(from + this.length, this.editor.project.duration());
		ui.text(JelloText.t("studio.path.fromTo", "From {0} · {1}", EditorScreen.timecode(from), String.format(Locale.ROOT, "%.1f s", to - from)), left + 42.0F, 108.0F,
				11.0F, StudioStyle.darkFaint());

		ui.text(JelloText.t("studio.path.center", "CENTER"), left, 136.0F, 11.0F, StudioStyle.darkFaint(), Ui.Weight.BOLD);
		ui.box(left, 158.0F, 296.0F, 36.0F, 8.0F, Ui.alpha(StudioStyle.path(), 0.1F), 1.0F, Ui.alpha(StudioStyle.path(), 0.4F));
		ui.icon(Icons.PIN, left + 12.0F, 169.0F, 14.0F, StudioStyle.path());
		ui.mid(ui.fit(this.centerLabel(), 13.0F, Ui.Weight.MEDIUM, 190.0F), left + 34.0F, 176.0F, 13.0F, StudioStyle.onDark(), Ui.Weight.MEDIUM);
		ui.right(JelloText.t("studio.path.change", "change"), left + 284.0F, 176.0F, 11.0F, StudioStyle.darkFaint(), Ui.Weight.LIGHT);
		ui.click("center", left, 158.0F, 296.0F, 36.0F, this::nextCenter);

		ui.rect(left, 208.0F, 296.0F, 1.0F, StudioStyle.darkEdge());
		ui.text(JelloText.t("studio.path.shape", "SHAPE"), left, 222.0F, 11.0F, StudioStyle.darkFaint(), Ui.Weight.BOLD);
		float y = 260.0F;
		y = this.shape(ui, left, y, JelloText.t("studio.path.radius", "Radius"), Math.round(this.radius) + " m", this.radius, 4.0, 80.0, v -> this.radius = Math.round(v));
		y = this.shape(ui, left, y, JelloText.t("studio.path.height", "Height"), signed(this.height) + " m", this.height, -10.0, 40.0, v -> this.height = Math.round(v));
		y = this.shape(ui, left, y, JelloText.t("studio.path.wobble", "Wobble"), "±" + String.format(Locale.ROOT, "%.1f m", this.wobble), this.wobble, 0.0, 6.0,
				v -> this.wobble = v);
		y = this.shape(ui, left, y, JelloText.t("studio.path.sweep", "Sweep"), Math.round(this.sweep) + "°", this.sweep, 30.0, 720.0,
				v -> this.sweep = Math.round(v / 15.0) * 15.0);
		y = this.shape(ui, left, y, JelloText.t("studio.path.length", "Length"), String.format(Locale.ROOT, "%.0f s", this.length), this.length, 2.0, 30.0,
				v -> this.length = Math.round(v));
		ui.mid(JelloText.t("studio.path.direction", "Direction"), left, y + 4.0F, 12.0F, StudioStyle.darkMuted());
		ui.segmented("direction", left + 76.0F, y - 10.0F, new String[]{JelloText.t("studio.path.clockwise", "Clockwise"), JelloText.t("studio.path.counter", "Counter")}, this.clockwise ? 0 : 1, true,
				i -> this.clockwise = i == 0);
		y += 34.0F;
		ui.rect(left, y, 296.0F, 1.0F, StudioStyle.darkEdge());
		ui.text(JelloText.t("studio.path.dutchRoll", "DUTCH ROLL"), left, y + 14.0F, 11.0F, StudioStyle.darkFaint(), Ui.Weight.BOLD);
		ui.right(JelloText.t("studio.path.startEnd", "start → end"), left + 296.0F, y + 21.0F, 11.0F, StudioStyle.darkFaint(), Ui.Weight.LIGHT);
		this.shape(ui, left, y + 48.0F, JelloText.t("studio.path.roll", "Roll"), (this.preset.equals("dutch") ? Math.round(-this.roll) : 0) + "→" + Math.round(this.roll) + "°",
				this.roll, 0.0, 45.0, v -> this.roll = Math.round(v));
		boolean previewing = this.previewFrom >= 0.0;
		ui.button("path-preview", previewing ? JelloText.t("studio.path.stop", "Stop") : JelloText.t("studio.path.preview", "Preview"), left, 570.0F, 124.0F, 36.0F, Ui.Button.DARK, () -> {
			if (previewing) {
				this.stopPreview();
				return;
			}
			double start = d.time();
			List<StudioProject.CameraKey> keys = this.draft(start);
			if (keys.size() < 2) {
				this.editor.say(JelloText.t("studio.path.thereIsNoRoomFor", "There is no room for the move here"));
				return;
			}
			this.armed = true;
			this.previewFrom = start;
			this.previewTo = keys.get(keys.size() - 1).t;
			d.draft(keys);
			d.setFreeView(false);
			d.setPlaying(true);
		});
		ui.button("path-apply", JelloText.t("studio.path.applyToTimeline", "Apply to timeline"), left + 132.0F, 570.0F, 164.0F, 36.0F, Ui.Button.PRIMARY, this::apply);
	}

	private static String signed(double v) {
		long n = Math.round(v);
		return n > 0 ? "+" + n : String.valueOf(n);
	}

	/** Cycles the centre through: ahead of the camera, the player, each waypoint. */
	private void nextCenter() {
		List<Waypoint> points = this.editor.waypoints;
		int at = -1;
		for (int i = 0; i < points.size(); i++) {
			if (points.get(i).name().equals(this.centerName)) {
				at = i;
			}
		}
		if (this.centerName.equals("In front of the camera")) {
			this.centerOnPlayer();
		} else if (at + 1 < points.size()) {
			this.aimAt(points.get(at + 1));
		} else {
			this.centerAhead();
			this.angleFromCamera();
		}
	}

	private void inset(Ui ui, Director d, float dw, float dh) {
		if (!d.freeView() || this.editor.project.camera.isEmpty()) {
			return;
		}
		StudioRender.requestInset();
		float x = dw - 350.0F;
		float y = Math.max(636.0F, dh - 256.0F);
		float h = Math.min(186.0F, dh - y - 12.0F);
		ui.block("inset", x, y, 330.0F, h);
		ui.frame(StudioRender.insetView(), 480, 270, x, y, 330.0F, h);
		ui.box(x, y, 330.0F, h, 0.0F, 0, 1.0F, Ui.alpha(StudioStyle.onDark(), 0.25F));
		this.editor.tag(ui, JelloText.t("studio.path.cameraView", "Camera view"), x + 10.0F, y + 10.0F, StudioStyle.onDark());
		d.peek(true);
		CameraPath.Pose pose = d.pose();
		d.peek(false);
		if (pose != null) {
			this.editor.tag(ui, JelloText.t("studio.editor.roll", "Roll {0}°", Math.round(pose.roll())), x + 244.0F, y + h - 34.0F, StudioStyle.focus());
		}
	}

	private void bottom(Ui ui, Director d, float dw, float dh) {
		float x = 341.0F;
		float w = Math.max(400.0F, dw - 711.0F);
		float y = dh - 93.0F;
		ui.block("path-bottom", x, y, w, 71.0F);
		ui.box(x, y, w, 71.0F, 12.0F, Ui.alpha(StudioStyle.darkPanel(), 0.9F), 1.0F, StudioStyle.darkEdge());
		float mid = y + 33.0F;
		ui.circle(x + 34.0F, mid, 18.0F, Ui.accent());
		ui.icon(d.playing() ? Icons.PAUSE : Icons.PLAY, x + 27.0F, mid - 7.0F, 14.0F, StudioStyle.darkInkOnAccent());
		ui.click("path-play", x + 16.0F, mid - 18.0F, 36.0F, 36.0F, () -> d.setPlaying(!d.playing()));
		double duration = Math.max(0.1, this.editor.project.duration());
		ui.mid(seconds(d.time()), x + 62.0F, mid - 7.0F, 19.0F, StudioStyle.onDark());
		ui.mid(JelloText.t("studio.path.ofLength", "of {0}", seconds(duration)), x + 62.0F, mid + 14.0F, 11.0F, StudioStyle.darkFaint());
		float from = x + 150.0F;
		float to = x + w - 130.0F;
		ui.rect(from, mid - 1.5F, to - from, 3.0F, Ui.alpha(StudioStyle.onDark(), 0.2F));
		List<StudioProject.CameraKey> keys = this.editor.project.camera;
		for (int i = 0; i + 1 < keys.size(); i++) {
			if (d.time() >= keys.get(i).t && d.time() < keys.get(i + 1).t) {
				ui.rect(from + (float) (keys.get(i).t / duration) * (to - from), mid - 2.5F,
						(float) ((keys.get(i + 1).t - keys.get(i).t) / duration) * (to - from), 5.0F, Ui.accent());
			}
		}
		ui.drag("path-scrub", from - 8.0F, mid - 16.0F, to - from + 16.0F, 32.0F, new StudioScreen.Drag() {
			@Override
			public void move(float px, float py) {
				d.scrubbing(true);
				d.seek(Math.max(0.0F, Math.min(1.0F, (px - from) / (to - from))) * duration);
			}

			@Override
			public void release(float px, float py) {
				d.scrubbing(false);
			}
		});
		for (int i = 0; i < keys.size(); i++) {
			StudioProject.CameraKey key = keys.get(i);
			float kx = from + (float) (key.t / duration) * (to - from);
			boolean on = this.editor.selected == key;
			ui.circle(kx, mid, on ? 7.0F : 5.0F, on ? StudioStyle.onDark() : Ui.accent());
			ui.center("K" + (i + 1), kx, mid + 21.0F, 10.0F, on ? StudioStyle.onDark() : StudioStyle.darkFaint(), Ui.Weight.LIGHT);
			ui.click("path-k:" + i, kx - 8.0F, mid - 10.0F, 16.0F, 20.0F, () -> {
				this.editor.selected = key;
				d.seek(key.t);
			});
		}
		float now = from + (float) (d.time() / duration) * (to - from);
		ui.rect(now - 1.0F, mid - 12.0F, 2.0F, 24.0F, StudioStyle.onDark());
		float lx = x + w - 112.0F;
		ui.round(lx, mid - 14.0F, 96.0F, 28.0F, 14.0F, d.loop() ? Ui.alpha(Ui.accent(), 0.3F) : Ui.alpha(StudioStyle.onDark(), 0.08F));
		ui.icon(Icons.LOOP, lx + 10.0F, mid - 6.0F, 12.0F, StudioStyle.onDark());
		ui.mid(JelloText.t("studio.path.loopPath", "Loop path"), lx + 28.0F, mid, 12.0F, StudioStyle.onDark());
		ui.click("path-loop", lx, mid - 14.0F, 96.0F, 28.0F, d::toggleLoop);
	}

	private static String seconds(double t) {
		return String.format(Locale.ROOT, "%d:%04.1f", (int) t / 60, t % 60.0);
	}
}
