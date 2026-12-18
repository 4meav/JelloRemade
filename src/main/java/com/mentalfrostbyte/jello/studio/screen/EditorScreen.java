package com.mentalfrostbyte.jello.studio.screen;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayPlayback;
import com.mentalfrostbyte.jello.studio.StudioPrefs;
import com.mentalfrostbyte.jello.studio.export.Exporter;
import com.mentalfrostbyte.jello.studio.export.Overlay;
import com.mentalfrostbyte.jello.studio.media.AudioTrack;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.model.CameraPath;
import com.mentalfrostbyte.jello.studio.model.StudioProject;
import com.mentalfrostbyte.jello.studio.play.Director;
import com.mentalfrostbyte.jello.studio.play.PlaneCapture;
import com.mentalfrostbyte.jello.studio.play.StudioRender;
import com.mentalfrostbyte.jello.studio.ui.StudioStyle;
import com.mentalfrostbyte.jello.studio.ui.Icons;
import com.mentalfrostbyte.jello.studio.ui.StudioScreen;
import com.mentalfrostbyte.jello.studio.ui.Ui;
import com.mentalfrostbyte.jello.ui6.Ui6Theme;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.impl.JsonWaypointStore;
import com.mentalfrostbyte.jello.waypoint.impl.WorldKeys;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Boards 3 to 5: the timeline editor, the camera path view and titles and UI planes, three layouts over one project
 * and one running replay.
 */
public final class EditorScreen extends StudioScreen {

	enum Mode {
		EDIT, PATH, PLANES
	}

	private enum Tab {
		MEDIA, TITLES, PLANES, PRESETS;

		String label() {
			return switch (this) {
				case MEDIA -> JelloText.t("studio.editor.media", "Media");
				case TITLES -> JelloText.t("studio.editor.titles", "Titles");
				case PLANES -> JelloText.t("studio.editor.planes", "Planes");
				case PRESETS -> JelloText.t("studio.editor.presets", "Presets");
			};
		}
	}

	/** The selected music track (the others select their own objects). */
	static final Object MUSIC = new Object();

	StudioProject project;
	Mode mode = Mode.EDIT;
	private Tab tab = Tab.MEDIA;
	@Nullable Object selected;
	boolean showPath = true;
	private boolean safeFrame;
	private boolean thirds;
	private boolean focusGuide = true;

	@Nullable Director director;
	private final Deque<String> undo = new ArrayDeque<>();
	private final Deque<String> redo = new ArrayDeque<>();
	private long changedAt;
	private long savedAt;
	private boolean dirty;
	private int version;
	/** False until the player agrees to leave the world they are in. */
	boolean leaveAgreed;
	private boolean closing;
	private boolean wantsExport;

	final Pictures pictures = new Pictures();
	List<Library.Item> replays = List.of();
	private List<Path> songs = List.of();
	List<Waypoint> waypoints = List.of();
	private String search = "";
	private float leftScroll;
	private @Nullable Ui6Texture overlay;
	private String overlayKey = "";
	private @Nullable String note;
	private long noteUntil;

	final EditorTimeline timeline = new EditorTimeline(this);
	final EditorInspector inspector = new EditorInspector(this);
	final PathView pathView = new PathView(this);

	public EditorScreen(StudioProject project, @Nullable Screen parent) {
		super("Jello Studio", 1760.0F, 1160.0F, parent);
		this.project = project;
		this.project.sortKeys();
		this.leaveAgreed = Minecraft.getInstance().level == null || ReplayPlayback.isActive();
		this.refresh();
	}

	private void refresh() {
		String server = this.project.server;
		CompletableFuture.runAsync(() -> {
			List<Library.Item> found = new ArrayList<>();
			for (Library.Item item : Library.scan()) {
				if ((item.kind == Library.Kind.REPLAY || item.kind == Library.Kind.CLIP) && !item.broken && !item.recording) {
					found.add(item);
				}
			}
			List<Path> music = LibraryScreen.songs();
			List<Waypoint> points = waypointsOf(server);
			Minecraft.getInstance().execute(() -> {
				this.replays = found;
				this.songs = music;
				this.waypoints = points;
			});
		}).exceptionally(problem -> {
			Client.logger.warn("Studio: cannot read the library", problem);
			return null;
		});
	}

	/** The Jello waypoints saved for the recorded server or world, read only. */
	private static List<Waypoint> waypointsOf(String server) {
		if (server.isEmpty()) {
			return List.of();
		}
		Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("sigma5").resolve("waypoints");
		for (String key : new String[]{"server/" + server.replace('_', ':'), "local/" + server}) {
			Path file = dir.resolve(WorldKeys.fileName(key) + ".json");
			if (Files.isRegularFile(file)) {
				Path legacy = Minecraft.getInstance().gameDirectory.toPath().resolve("jello").resolve("maps");
				return JsonWaypointStore.open(dir, legacy, key).all();
			}
		}
		return List.of();
	}

	// ---- history ----

	/** Remembers the project as it is, before a change or at the start of a drag. */
	void checkpoint() {
		String now = this.project.toJson();
		if (!now.equals(this.undo.peek())) {
			this.undo.push(now);
			if (this.undo.size() > 100) {
				this.undo.removeLast();
			}
			this.redo.clear();
		}
	}

	void changed() {
		this.dirty = true;
		this.version++;
		this.changedAt = System.currentTimeMillis();
	}

	void edit(Runnable change) {
		this.checkpoint();
		change.run();
		this.project.sortKeys();
		this.changed();
	}

	private void restore(Deque<String> from, Deque<String> to) {
		String now = this.project.toJson();
		String json = from.poll();
		while (json != null && json.equals(now)) {
			json = from.poll();
		}
		if (json == null) {
			return;
		}
		to.push(now);
		this.project = StudioProject.fromJson(json);
		if (this.director != null) {
			this.director.swap(this.project);
		}
		this.selected = null;
		this.changed();
	}

	private void save() {
		this.dirty = false;
		try {
			this.project.save();
			this.savedAt = System.currentTimeMillis();
		} catch (IOException e) {
			this.say(JelloText.t("studio.editor.couldNotSaveTheProject", "Could not save the project"));
			Client.logger.warn("Studio: cannot save the project", e);
		}
	}

	void say(String text) {
		this.note = text;
		this.noteUntil = System.currentTimeMillis() + 4000L;
	}

	// ---- lifecycle ----

	@Override
	public void added() {
		super.added();
		if (this.director != null) {
			this.director.show(this);
		}
	}

	@Override
	public void removed() {
		if (this.dirty) {
			this.save();
		}
	}

	@Override
	public void onClose() {
		this.closing = true;
		this.blur();
		if (this.dirty || this.savedAt == 0L) {
			this.save();
		}
		if (this.director != null) {
			this.director.close();
			this.director = null;
		}
		StudioRender.clearPreview();
		this.pictures.release();
		if (this.overlay != null) {
			this.overlay.release();
			this.overlay = null;
		}
		if (this.parent == null) {
			Minecraft.getInstance().gui.setScreen(new LibraryScreen(null));
		} else {
			super.onClose();
		}
	}

	// ---- playback helpers ----

	double time() {
		return this.director == null ? 0.0 : this.director.time();
	}

	void seek(double t) {
		if (this.director != null) {
			this.director.seek(t);
		}
	}

	/** {@code t} pulled onto a beat of the music when snapping is on and one is close. */
	double snap(double t) {
		StudioProject.Music music = this.project.music;
		if (!this.project.snapToBeat || music == null || music.file.isEmpty()) {
			return t;
		}
		double beat = AudioTrack.of(Library.resolve(music.file)).nearestBeat(t + music.offset) - music.offset;
		return Math.abs(beat - t) <= 0.18 ? Math.max(0.0, beat) : t;
	}

	/** The camera as it is on screen now, for a new or re-set camera key. */
	private CameraPath.Pose viewPose() {
		CameraPath.Pose pose = this.director == null ? null : this.director.pose();
		if (pose != null) {
			return pose;
		}
		var camera = Minecraft.getInstance().gameRenderer.mainCamera();
		var at = camera.position();
		return new CameraPath.Pose(at.x, at.y, at.z, camera.yRot(), camera.xRot(), 0.0F, 70.0F, false, 20.0, 2.0F);
	}

	void addCameraKey() {
		if (this.director == null || !this.director.ready()) {
			return;
		}
		CameraPath.Pose pose = this.viewPose();
		double t = this.snap(this.time());
		StudioProject.CameraKey key = new StudioProject.CameraKey();
		key.t = t;
		this.fill(key, pose);
		this.edit(() -> {
			this.project.camera.removeIf(k -> Math.abs(k.t - t) < 0.05);
			this.project.camera.add(key);
		});
		this.selected = key;
	}

	void fill(StudioProject.CameraKey key, CameraPath.Pose pose) {
		key.x = pose.x();
		key.y = pose.y();
		key.z = pose.z();
		key.yaw = pose.yaw();
		key.pitch = pose.pitch();
		key.roll = pose.roll();
		key.fov = pose.fov();
	}

	void setFromView(StudioProject.CameraKey key) {
		if (this.director == null || !this.director.freeView()) {
			this.say(JelloText.t("studio.editor.switchToFreeViewFly", "Switch to free view, fly to the shot, then set the key from it"));
			return;
		}
		CameraPath.Pose pose = this.viewPose();
		this.edit(() -> this.fill(key, pose));
	}

	void split() {
		double t = this.snap(this.time());
		this.checkpoint();
		if (this.project.splitAt(t)) {
			this.changed();
		} else {
			this.say(JelloText.t("studio.editor.moveThePlayheadFurtherInto", "Move the playhead further into a clip to cut there"));
		}
	}

	void delete(Object what) {
		this.edit(() -> {
			if (what == MUSIC) {
				this.project.music = null;
			} else if (what instanceof StudioProject.Clip clip) {
				if (this.project.clips.size() > 1) {
					this.project.clips.remove(clip);
				} else {
					this.say(JelloText.t("studio.editor.aProjectNeedsAtLeast", "A project needs at least one clip"));
				}
			} else {
				this.project.camera.remove(what);
				this.project.speed.remove(what);
				this.project.titles.remove(what);
				this.project.planes.remove(what);
				this.project.fx.remove(what);
			}
		});
		if (this.selected == what) {
			this.selected = null;
		}
	}

	void addTitle(String kind) {
		StudioProject.Title title = new StudioProject.Title();
		title.kind = kind;
		title.start = this.snap(this.time());
		title.end = Math.min(title.start + (kind.equals("beat") ? 1.5 : 4.0), this.project.duration());
		switch (kind) {
			case "beat" -> {
				title.text = "Free";
				title.x = 0.5;
				title.y = 0.5;
				title.size = 0.2;
				title.fade = 0.12;
			}
			case "lower" -> {
				title.text = this.project.server.isEmpty() ? "Jello" : this.project.server;
				title.sub = "Jello Studio";
				title.y = 0.82;
			}
			default -> title.text = this.project.name;
		}
		this.edit(() -> this.project.titles.add(title));
		this.selected = title;
	}

	void addFx(String type) {
		double t = this.snap(this.time());
		double duration = this.project.duration();
		StudioProject.Fx fx = switch (type) {
			case "fadein" -> new StudioProject.Fx(type, 0.0, Math.min(1.0, duration));
			case "fadeout" -> new StudioProject.Fx(type, Math.max(0.0, duration - 1.0), duration);
			case "flash" -> new StudioProject.Fx(type, t, Math.min(t + 0.4, duration));
			default -> new StudioProject.Fx(type, t, Math.min(t + 6.0, duration));
		};
		if (type.equals("dof")) {
			fx.a = 20.0;
			fx.b = 2.0;
		} else if (type.equals("roll")) {
			fx.b = 12.0;
		}
		this.edit(() -> this.project.fx.add(fx));
		this.selected = fx;
	}

	/** The shown name of a plane's screen; the project keeps the English label as data. */
	static String planeName(String label) {
		return switch (label) {
			case "Click GUI" -> JelloText.t("studio.editor.planeClickGui", "Click GUI");
			case "Atlas map" -> JelloText.t("studio.editor.planeAtlasMap", "Atlas map");
			case "Keybinds" -> JelloText.t("studio.editor.planeKeybinds", "Keybinds");
			case "Multiplayer" -> JelloText.t("studio.editor.planeMultiplayer", "Multiplayer");
			default -> label;
		};
	}

	private static final String[][] PLANES = {
			{"clickgui", "Click GUI"}, {"atlas", "Atlas map"}, {"keyboard", "Keybinds"}, {"multiplayer", "Multiplayer"}
	};

	private void addPlane(String screen, String label) {
		Path picture = com.mentalfrostbyte.jello.studio.StudioPaths.root().resolve(PlaneCapture.imageOf(screen));
		Runnable add = () -> {
			StudioProject.Plane plane = new StudioProject.Plane();
			plane.screen = screen;
			plane.label = label;
			plane.image = PlaneCapture.imageOf(screen);
			plane.start = this.snap(this.time());
			plane.end = Math.min(plane.start + 6.0, this.project.duration());
			this.edit(() -> this.project.planes.add(plane));
			this.selected = plane;
		};
		if (Files.isRegularFile(picture)) {
			add.run();
		} else {
			this.capturePlane(screen, add);
		}
	}

	void capturePlane(String screen, Runnable then) {
		if (this.director == null || !this.director.ready()) {
			this.say(JelloText.t("studio.editor.waitForTheReplayTo", "Wait for the replay to load first"));
			return;
		}
		PlaneCapture.capture(screen, this, path -> {
			this.pictures.forget(com.mentalfrostbyte.jello.studio.StudioPaths.root().resolve(path));
			this.version++;
			then.run();
		});
	}

	private void appendClip(Library.Item item) {
		StudioProject.Clip clip = new StudioProject.Clip();
		clip.name = "Clip " + (this.project.clips.size() + 1);
		clip.replay = item.id;
		clip.length = Math.max(1.0, item.durationMs / 1000.0);
		this.edit(() -> this.project.clips.add(clip));
		this.selected = clip;
	}

	private void setMusic(Path song) {
		String name = song.getFileName().toString();
		name = name.substring(0, Math.max(1, name.lastIndexOf('.')));
		int dash = name.indexOf(" - ");
		StudioProject.Music music = new StudioProject.Music();
		music.file = Library.idOf(song);
		music.artist = dash > 0 ? name.substring(0, dash) : "";
		music.title = dash > 0 ? name.substring(dash + 3) : name;
		music.visualizer = this.project.music != null && this.project.music.visualizer;
		this.edit(() -> this.project.music = music);
		this.selected = MUSIC;
		AudioTrack.of(song);
	}

	// ---- drawing ----

	@Override
	protected void draw(Ui ui) {
		if (this.closing) {
			return;
		}
		switch (this.mode) {
			case EDIT -> this.design(1760.0F, 1160.0F);
			case PATH -> this.design(1440.0F, 900.0F);
			case PLANES -> this.design(1600.0F, 950.0F);
		}
		ui.rect(0.0F, 0.0F, this.dw, this.dh, StudioStyle.darkBack());
		if (!this.leaveAgreed) {
			this.askToLeave(ui);
			return;
		}
		if (this.director == null) {
			Exporter running = Exporter.current();
			if (running != null && running.running()) {
				return;
			}
			this.director = Director.open(this.project, this);
		}
		if (this.wantsExport) {
			this.wantsExport = false;
			this.openExport();
			return;
		}
		double dt = this.frameSeconds();
		this.director.frame(dt);
		if (this.director.freeView() && !this.typing()) {
			this.director.fly(dt);
		}
		StudioRender.requestPreview();

		if (this.mode == Mode.PATH) {
			this.pathView.draw(ui, this.dw, this.dh);
		} else {
			boolean edit = this.mode == Mode.EDIT;
			float left = edit ? 280.0F : 260.0F;
			float right = this.dw - (edit ? 360.0F : 320.0F);
			float timelineTop = this.dh - (edit ? 428.0F : 262.0F);
			this.leftPanel(ui, left, timelineTop);
			this.center(ui, left, right, timelineTop);
			this.inspector.draw(ui, right, 52.0F, this.dw - right, timelineTop - 52.0F);
			this.timeline.draw(ui, timelineTop, this.dw, this.dh - timelineTop, !edit);
		}
		this.topBar(ui);
		if (this.note != null && System.currentTimeMillis() < this.noteUntil) {
			float w = ui.width(this.note, 14.0F, Ui.Weight.MEDIUM) + 36.0F;
			ui.round((this.dw - w) / 2.0F, 62.0F, w, 36.0F, 18.0F, Ui.alpha(StudioStyle.darkBack(), 0.95F));
			ui.center(this.note, this.dw / 2.0F, 80.0F, 14.0F, StudioStyle.darkInk(), Ui.Weight.MEDIUM);
		}
		if (this.dirty && System.currentTimeMillis() - this.changedAt > 1200L) {
			this.save();
		}
	}

	private void askToLeave(Ui ui) {
		Runnable stay = () -> {
			this.closing = true;
			Minecraft.getInstance().gui.setScreen(null);
		};
		ui.dialog("leave-world", true, 500.0F, 200.0F, stay, (x, y) -> {
			ui.text(JelloText.t("studio.editor.openingStudioLeavesThisWorld", "Opening Studio leaves this world"), x + 28.0F, y + 26.0F, 22.0F, StudioStyle.darkInk(), Ui.Weight.MEDIUM);
			ui.paragraph(JelloText.t("studio.editor.theEditorPlaysTheReplay", "The editor plays the replay in its own copy of the world, so you will be disconnected from the one you are in."),
					x + 28.0F, y + 66.0F, 444.0F, 14.0F, 21.0F, StudioStyle.darkMuted());
			ui.button("leave", JelloText.t("studio.editor.leaveAndEdit", "Leave and edit"), x + 322.0F, y + 144.0F, 150.0F, 36.0F, Ui.Button.PRIMARY, () -> this.leaveAgreed = true);
			ui.button("stay", JelloText.t("studio.editor.stay", "Stay"), x + 212.0F, y + 144.0F, 100.0F, 36.0F, Ui.Button.DARK, stay);
		});
	}

	private void topBar(Ui ui) {
		ui.block("top", 0.0F, 0.0F, this.dw, 52.0F);
		ui.rect(0.0F, 0.0F, this.dw, 51.0F, StudioStyle.darkPanel());
		ui.rect(0.0F, 51.0F, this.dw, 1.0F, StudioStyle.darkEdge());
		ui.mid("Jello", 16.0F, 26.0F, 22.0F, StudioStyle.onDark());
		ui.round(70.0F, 18.0F, 52.0F, 18.0F, 6.0F, Ui.accent());
		ui.center("Studio", 96.0F, 27.0F, 11.0F, StudioStyle.darkInkOnAccent(), Ui.Weight.BOLD);
		ui.rect(134.0F, 14.0F, 1.0F, 24.0F, StudioStyle.darkEdge());
		ui.bareField("name", 150.0F, 8.0F, 250.0F, 20.0F, this.project.name, JelloText.t("studio.editor.nameThisProject", "Name this project"), true, false, value -> {
			if (!value.isBlank() && !value.equals(this.project.name)) {
				this.edit(() -> this.project.name = value.trim());
			}
		});
		int seconds = (int) Math.round(this.project.duration());
		ui.text(ui.fit(JelloText.t("studio.editor.projectLine", "Project · {0}{1}{2}", LibraryScreen.clock(seconds * 1000),
						this.project.server.isEmpty() ? "" : " · " + this.project.server,
						this.dirty ? JelloText.t("studio.editor.savingTail", " · saving") : JelloText.t("studio.editor.savedTail", " · saved")), 11.0F, Ui.Weight.LIGHT, 280.0F),
				148.0F, 30.0F, 11.0F, StudioStyle.darkFaint());

		String[] tabs = {JelloText.t("studio.editor.edit", "Edit"), JelloText.t("studio.editor.cameraPath", "Camera path"), JelloText.t("studio.editor.titlesPlanes", "Titles & planes"), JelloText.t("studio.editor.export", "Export")};
		float total = 8.0F;
		float[] widths = new float[tabs.length];
		for (int i = 0; i < tabs.length; i++) {
			widths[i] = ui.width(tabs[i], 14.0F, Ui.Weight.MEDIUM) + 30.0F;
			total += widths[i];
		}
		float x = (this.dw - total) / 2.0F;
		ui.round(x, 7.0F, total, 38.0F, 9.0F, StudioStyle.darkField());
		float at = x + 4.0F;
		for (int i = 0; i < tabs.length; i++) {
			boolean on = i == this.mode.ordinal();
			Object id = "mode:" + i;
			if (on || ui.hovered(id)) {
				ui.round(at, 10.0F, widths[i], 32.0F, 7.0F, on ? StudioStyle.darkRaised() : StudioStyle.darkTrack());
			}
			ui.center(tabs[i], at + widths[i] / 2.0F, 26.0F, 14.0F, on ? StudioStyle.onDark() : StudioStyle.darkMuted(), on ? Ui.Weight.MEDIUM : Ui.Weight.LIGHT);
			int index = i;
			ui.click(id, at, 7.0F, widths[i], 38.0F, () -> {
				if (index == 3) {
					this.openExport();
				} else {
					this.setMode(Mode.values()[index]);
				}
			});
			at += widths[i];
		}

		float right = this.dw - 16.0F;
		ui.round(right - 112.0F, 9.0F, 112.0F, 34.0F, 17.0F, ui.hovered("export") ? Ui6Theme.accentHover() : Ui.accent());
		ui.icon(Icons.EXPORT, right - 90.0F, 19.0F, 14.0F, StudioStyle.darkInkOnAccent());
		ui.mid(JelloText.t("studio.editor.export", "Export"), right - 68.0F, 26.0F, 14.0F, StudioStyle.darkInkOnAccent(), Ui.Weight.BOLD);
		ui.click("export", right - 112.0F, 9.0F, 112.0F, 34.0F, this::openExport);
		boolean half = StudioRender.previewScale() < 0.75F;
		String label = half ? JelloText.t("studio.editor.previewHalfRes", "Preview · Half res") : JelloText.t("studio.editor.previewFullRes", "Preview · Full res");
		float lw = ui.width(label, 12.0F, Ui.Weight.LIGHT) + 28.0F;
		float lx = right - 124.0F - lw;
		ui.round(lx, 11.0F, lw, 30.0F, 15.0F, ui.hovered("res") ? StudioStyle.darkTrack() : StudioStyle.darkField());
		ui.center(label, lx + lw / 2.0F, 26.0F, 12.0F, StudioStyle.darkMuted(), Ui.Weight.LIGHT);
		ui.click("res", lx, 11.0F, lw, 30.0F, () -> StudioRender.previewScale(half ? 1.0F : 0.5F));
		this.iconButton(ui, "redo", Icons.REDO, lx - 42.0F, 11.0F, !this.redo.isEmpty(), () -> this.restore(this.redo, this.undo));
		this.iconButton(ui, "undo", Icons.UNDO, lx - 78.0F, 11.0F, !this.undo.isEmpty(), () -> this.restore(this.undo, this.redo));
	}

	void iconButton(Ui ui, Object id, Icons icon, float x, float y, boolean enabled, Runnable action) {
		if (enabled && ui.hovered(id)) {
			ui.round(x, y, 30.0F, 30.0F, 8.0F, StudioStyle.darkField());
		}
		ui.icon(icon, x + 7.0F, y + 7.0F, 16.0F, enabled ? StudioStyle.darkInk() : Ui.mix(StudioStyle.darkFaint(), StudioStyle.darkPanel(), 0.45F));
		if (enabled) {
			ui.click(id, x, y, 30.0F, 30.0F, action);
		}
	}

	void setMode(Mode next) {
		if (next == this.mode) {
			return;
		}
		this.blur();
		this.pathView.stopPreview();
		this.mode = next;
		if (this.director != null) {
			// The path is laid out looking from outside it.
			this.director.setFreeView(next == Mode.PATH);
		}
		if (next == Mode.PLANES) {
			this.tab = Tab.PLANES;
			if (!(this.selected instanceof StudioProject.Plane) && !this.project.planes.isEmpty()) {
				this.selected = this.project.planes.get(0);
			}
		} else if (next == Mode.EDIT && this.tab == Tab.PLANES) {
			this.tab = Tab.MEDIA;
		}
	}

	/** Opens the export dialog as soon as the editor is up (the Spotlight's JelloText.t("studio.editor.export", "Export")). */
	public void exportWhenReady() {
		this.wantsExport = true;
	}

	private void openExport() {
		if (this.director == null) {
			return;
		}
		this.director.setPlaying(false);
		this.director.setFreeView(false);
		this.save();
		Minecraft.getInstance().gui.setScreen(new ExportScreen(this));
	}

	// ---- left panel ----

	private void leftPanel(Ui ui, float width, float bottom) {
		ui.rect(0.0F, 52.0F, width, bottom - 52.0F, StudioStyle.darkPanel());
		ui.rect(width - 1.0F, 52.0F, 1.0F, bottom - 52.0F, StudioStyle.darkEdge());
		float x = 10.0F;
		for (Tab each : Tab.values()) {
			float w = ui.width(each.label(), 13.0F, Ui.Weight.MEDIUM) + 20.0F;
			boolean on = each == this.tab;
			if (on) {
				ui.round(x, 60.0F, w, 28.0F, 7.0F, StudioStyle.darkField());
			}
			ui.center(each.label(), x + w / 2.0F, 74.0F, 13.0F, on || ui.hovered("tab:" + each) ? StudioStyle.onDark() : StudioStyle.darkMuted(),
					on ? Ui.Weight.MEDIUM : Ui.Weight.LIGHT);
			ui.click("tab:" + each, x, 60.0F, w, 28.0F, () -> {
				this.tab = each;
				this.leftScroll = 0.0F;
			});
			x += w + 4.0F;
		}
		ui.rect(0.0F, 95.0F, width, 1.0F, StudioStyle.darkEdge());
		float top = 100.0F;
		ui.scroll("left", 0.0F, top, width, bottom - top, d -> this.leftScroll = Math.max(0.0F, this.leftScroll - d * 50.0F));
		ui.clip(0.0F, top, width, bottom - top, () -> {
			float y = top + 6.0F - this.leftScroll;
			float end = switch (this.tab) {
				case MEDIA -> this.mediaTab(ui, width, y);
				case TITLES -> this.titlesTab(ui, width, y);
				case PLANES -> this.titlesTab(ui, width, this.planesTab(ui, width, y));
				case PRESETS -> this.presetsTab(ui, width, y);
			};
			this.leftScroll = Math.min(this.leftScroll, Math.max(0.0F, end + this.leftScroll - bottom + 12.0F));
		});
	}

	private float heading(Ui ui, String label, String count, float width, float y) {
		ui.text(label, 14.0F, y + 6.0F, 11.0F, StudioStyle.darkFaint(), Ui.Weight.BOLD);
		ui.right(count, width - 14.0F, y + 13.0F, 11.0F, StudioStyle.darkFaint(), Ui.Weight.LIGHT);
		return y + 28.0F;
	}

	private float mediaTab(Ui ui, float width, float y) {
		ui.search("media-search", 14.0F, y, width - 28.0F, 30.0F, this.search, JelloText.t("studio.editor.searchClipsAndMusic", "Search clips and music"), true,
				value -> this.search = value);
		y += 40.0F;
		String needle = this.search.trim().toLowerCase(Locale.ROOT);
		List<Library.Item> clips = this.replays.stream()
				.filter(i -> needle.isEmpty() || i.title.toLowerCase(Locale.ROOT).contains(needle)).toList();
		y = this.heading(ui, JelloText.t("studio.editor.replays", "REPLAYS"), String.valueOf(clips.size()), width, y);
		for (Library.Item item : clips) {
			Object id = "media:" + item.id;
			if (ui.hovered(id)) {
				ui.round(8.0F, y, width - 16.0F, 50.0F, 8.0F, StudioStyle.darkField());
				ui.icon(Icons.PLUS, width - 30.0F, y + 18.0F, 14.0F, StudioStyle.darkInk());
			}
			ui.image(this.pictures.get(item.poster()), 14.0F, y + 5.0F, 72.0F, 40.0F, 6.0F);
			ui.mid(ui.fit(item.title, 13.0F, Ui.Weight.MEDIUM, width - 132.0F), 96.0F, y + 17.0F, 13.0F, StudioStyle.darkInk(), Ui.Weight.MEDIUM);
			ui.mid(JelloText.t("studio.editor.clickToAdd", "{0} · click to add", LibraryScreen.clock(item.durationMs)), 96.0F, y + 34.0F, 11.0F, StudioStyle.darkFaint());
			ui.click(id, 8.0F, y, width - 16.0F, 50.0F, () -> this.appendClip(item));
			y += 52.0F;
		}
		y = this.heading(ui, JelloText.t("studio.editor.music", "MUSIC"), String.valueOf(this.songs.size()), width, y + 8.0F);
		if (this.songs.isEmpty()) {
			y += ui.paragraph(JelloText.t("studio.editor.addSongsWithImportIn", "Add songs with Import in the library, or drop audio files onto it."), 14.0F, y, width - 28.0F,
					12.0F, 17.0F, StudioStyle.darkFaint()) + 6.0F;
		}
		for (Path song : this.songs) {
			String name = song.getFileName().toString();
			if (!needle.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(needle)) {
				continue;
			}
			Object id = "song:" + name;
			boolean used = this.project.music != null && Library.resolve(this.project.music.file).equals(song.toAbsolutePath().normalize());
			if (ui.hovered(id) || used) {
				ui.round(8.0F, y, width - 16.0F, 42.0F, 8.0F, StudioStyle.darkField());
			}
			ui.round(14.0F, y + 5.0F, 32.0F, 32.0F, 6.0F, StudioStyle.darkTrack());
			ui.icon(Icons.MUSIC, 22.0F, y + 13.0F, 16.0F, used ? Ui.accent() : StudioStyle.darkMuted());
			ui.mid(ui.fit(name.substring(0, Math.max(1, name.lastIndexOf('.'))), 13.0F, Ui.Weight.MEDIUM, width - 74.0F),
					56.0F, y + 21.0F, 13.0F, StudioStyle.darkInk(), Ui.Weight.MEDIUM);
			ui.click(id, 8.0F, y, width - 16.0F, 42.0F, () -> this.setMusic(song));
			y += 44.0F;
		}
		y = this.heading(ui, JelloText.t("studio.editor.waypointsFromAtlas", "WAYPOINTS · FROM ATLAS"), String.valueOf(this.waypoints.size()), width, y + 8.0F);
		if (this.waypoints.isEmpty()) {
			y += ui.paragraph(JelloText.t("studio.editor.noWaypointsSavedForThis", "No waypoints saved for this server."), 14.0F, y, width - 28.0F, 12.0F, 17.0F, StudioStyle.darkFaint()) + 6.0F;
		}
		for (Waypoint point : this.waypoints) {
			Object id = "way:" + point.id();
			if (ui.hovered(id)) {
				ui.round(8.0F, y, width - 16.0F, 28.0F, 6.0F, StudioStyle.darkField());
			}
			ui.circle(19.0F, y + 14.0F, 4.5F, 0xFF000000 | point.color());
			ui.mid(ui.fit(point.name(), 13.0F, Ui.Weight.LIGHT, width - 140.0F), 34.0F, y + 14.0F, 13.0F, StudioStyle.darkInk());
			ui.right(point.pos().getX() + ", " + point.pos().getZ(), width - 14.0F, y + 14.0F, 12.0F, StudioStyle.darkFaint(), Ui.Weight.LIGHT);
			ui.click(id, 8.0F, y, width - 16.0F, 28.0F, () -> {
				this.pathView.aimAt(point);
				this.setMode(Mode.PATH);
			});
			y += 30.0F;
		}
		return y;
	}

	private float titlesTab(Ui ui, float width, float y) {
		y = this.heading(ui, JelloText.t("studio.editor.titlesHeading", "TITLES"), "", width, y);
		String[][] kinds = {{"title", JelloText.t("studio.editor.title", "Title"), JelloText.t("studio.editor.bigWhiteTitle", "Big white title")}, {"beat", JelloText.t("studio.editor.beatWord", "Beat word"), JelloText.t("studio.editor.popsOnEveryBeat", "Pops on every beat")},
				{"lower", JelloText.t("studio.editor.lowerThird", "Lower third"), JelloText.t("studio.editor.nameAndDetail", "Name and detail")}};
		for (String[] kind : kinds) {
			Object id = "add-title:" + kind[0];
			if (ui.hovered(id)) {
				ui.round(8.0F, y, width - 16.0F, 44.0F, 8.0F, StudioStyle.darkField());
				ui.icon(Icons.PLUS, width - 30.0F, y + 15.0F, 14.0F, StudioStyle.darkInk());
			}
			ui.round(14.0F, y + 7.0F, 30.0F, 30.0F, 7.0F, StudioStyle.darkField());
			ui.icon(kind[0].equals("title") ? Icons.TYPE : kind[0].equals("beat") ? Icons.FLASH : Icons.LAYERS, 21.0F, y + 14.0F, 16.0F, StudioStyle.darkMuted());
			ui.mid(kind[1], 54.0F, y + 15.0F, 13.0F, StudioStyle.darkInk(), Ui.Weight.MEDIUM);
			ui.mid(kind[2], 54.0F, y + 31.0F, 11.0F, StudioStyle.darkFaint());
			ui.click(id, 8.0F, y, width - 16.0F, 44.0F, () -> this.addTitle(kind[0]));
			y += 46.0F;
		}
		return y + 8.0F;
	}

	private float planesTab(Ui ui, float width, float y) {
		y = this.heading(ui, JelloText.t("studio.editor.uiPlanesRealJelloScreens", "UI PLANES · REAL JELLO SCREENS"), String.valueOf(PLANES.length), width, y);
		float cell = (width - 36.0F) / 2.0F;
		for (int i = 0; i < PLANES.length; i++) {
			String[] plane = PLANES[i];
			float x = 14.0F + (i % 2) * (cell + 8.0F);
			float top = y + (i / 2) * (cell * 0.62F + 30.0F);
			Object id = "add-plane:" + plane[0];
			Path file = com.mentalfrostbyte.jello.studio.StudioPaths.root().resolve(PlaneCapture.imageOf(plane[0]));
			Ui6Texture picture = this.pictures.get(file);
			if (picture != null) {
				ui.image(picture, x, top, cell, cell * 0.62F, 7.0F);
			} else {
				ui.round(x, top, cell, cell * 0.62F, 7.0F, StudioStyle.darkField());
				ui.icon(Icons.LAYERS, x + cell / 2.0F - 11.0F, top + cell * 0.31F - 11.0F, 22.0F, StudioStyle.darkFaint());
			}
			boolean used = this.project.planes.stream().anyMatch(p -> p.screen.equals(plane[0]));
			if (ui.hovered(id) || used) {
				ui.box(x, top, cell, cell * 0.62F, 7.0F, 0, 2.0F, ui.hovered(id) ? StudioStyle.onDark() : Ui.accent());
			}
			ui.text(planeName(plane[1]), x, top + cell * 0.62F + 6.0F, 12.0F, StudioStyle.darkInk());
			ui.click(id, x, top, cell, cell * 0.62F + 24.0F, () -> this.addPlane(plane[0], plane[1]));
		}
		y += 2.0F * (cell * 0.62F + 30.0F) + 4.0F;
		y += ui.paragraph(JelloText.t("studio.editor.clickAScreenToFloat", "Click a screen to float it over the footage at the playhead."), 14.0F, y, width - 28.0F, 12.0F, 17.0F, StudioStyle.darkFaint());
		return y + 12.0F;
	}

	private float presetsTab(Ui ui, float width, float y) {
		y = this.heading(ui, JelloText.t("studio.editor.cameraMoves", "CAMERA MOVES"), "", width, y);
		for (String[] move : PathView.PRESETS) {
			Object id = "preset-tab:" + move[0];
			if (ui.hovered(id)) {
				ui.round(8.0F, y, width - 16.0F, 30.0F, 6.0F, StudioStyle.darkField());
			}
			ui.icon(Icons.RING, 16.0F, y + 9.0F, 12.0F, Ui.accent());
			ui.mid(PathView.presetLabel(move[0]), 36.0F, y + 15.0F, 13.0F, StudioStyle.darkInk());
			ui.right(PathView.presetHint(move[0]), width - 14.0F, y + 15.0F, 11.0F, StudioStyle.darkFaint(), Ui.Weight.LIGHT);
			ui.click(id, 8.0F, y, width - 16.0F, 30.0F, () -> {
				this.pathView.preset(move[0]);
				this.setMode(Mode.PATH);
			});
			y += 32.0F;
		}
		y = this.heading(ui, JelloText.t("studio.editor.effects", "EFFECTS"), "", width, y + 10.0F);
		String[][] effects = {{"fadein", JelloText.t("studio.editor.fadeIn", "Fade in")}, {"fadeout", JelloText.t("studio.editor.fadeOut", "Fade out")}, {"flash", JelloText.t("studio.editor.flash", "Flash")}, {"dof", JelloText.t("studio.editor.depthOfField", "Depth of field")},
				{"roll", JelloText.t("studio.editor.dutchRoll", "Dutch roll")}};
		for (String[] effect : effects) {
			Object id = "add-fx:" + effect[0];
			if (ui.hovered(id)) {
				ui.round(8.0F, y, width - 16.0F, 30.0F, 6.0F, StudioStyle.darkField());
			}
			ui.icon(Icons.FLASH, 16.0F, y + 9.0F, 12.0F, StudioStyle.focus());
			ui.mid(effect[1], 36.0F, y + 15.0F, 13.0F, StudioStyle.darkInk());
			ui.click(id, 8.0F, y, width - 16.0F, 30.0F, () -> this.addFx(effect[0]));
			y += 32.0F;
		}
		return y;
	}

	// ---- preview and transport ----

	private void center(Ui ui, float left, float right, float timelineTop) {
		Director d = this.director;
		if (d == null) {
			return;
		}
		boolean edit = this.mode == Mode.EDIT;
		float x = left + 14.0F;
		float free = d.freeView() ? 1.0F : 0.0F;
		ui.round(x, 60.0F, 232.0F, 30.0F, 9.0F, StudioStyle.darkPanel());
		this.viewTab(ui, "cam", Icons.EYE, JelloText.t("studio.editor.cameraView", "Camera view"), x + 3.0F, 120.0F, free < 0.5F, () -> d.setFreeView(false));
		this.viewTab(ui, "free", Icons.GRID, JelloText.t("studio.editor.freeView", "Free view"), x + 126.0F, 103.0F, free > 0.5F, () -> d.setFreeView(true));

		float at = right - 14.0F;
		String aspect = this.project.aspect;
		at = this.toggleText(ui, "aspect", aspect, at, true, () -> this.edit(() -> this.project.aspect =
				aspect.equals("16:9") ? "9:16" : aspect.equals("9:16") ? "1:1" : "16:9"));
		at = this.toggleText(ui, "focus-guide", JelloText.t("studio.editor.focus", "Focus"), at, this.focusGuide, () -> this.focusGuide = !this.focusGuide);
		at = this.toggleText(ui, "thirds", JelloText.t("studio.editor.thirds", "Thirds"), at, this.thirds, () -> this.thirds = !this.thirds);
		at = this.toggleText(ui, "safe", JelloText.t("studio.editor.safeFrame", "Safe frame"), at, this.safeFrame, () -> this.safeFrame = !this.safeFrame);
		this.toggleText(ui, "path", JelloText.t("studio.editor.path", "Path"), at, this.showPath, () -> this.showPath = !this.showPath);

		float transportY = timelineTop - (edit ? 24.0F : 24.0F);
		float areaTop = 96.0F;
		float areaW = right - left - 64.0F;
		float areaH = transportY - 30.0F - areaTop;
		double ratio = switch (this.project.aspect) {
			case "9:16" -> 9.0 / 16.0;
			case "1:1" -> 1.0;
			default -> 16.0 / 9.0;
		};
		float w = (float) Math.min(areaW, areaH * ratio);
		float h = (float) (w / ratio);
		float px = left + (right - left - w) / 2.0F;
		float py = areaTop + (areaH - h) / 2.0F;
		this.preview(ui, px, py, w, h);
		this.transport(ui, left, right, transportY);
	}

	private void viewTab(Ui ui, Object id, Icons icon, String label, float x, float w, boolean on, Runnable action) {
		if (on) {
			ui.round(x, 63.0F, w, 24.0F, 7.0F, StudioStyle.darkField());
		}
		int ink = on || ui.hovered(id) ? StudioStyle.onDark() : StudioStyle.darkMuted();
		ui.icon(icon, x + 10.0F, 69.0F, 12.0F, ink);
		ui.mid(label, x + 28.0F, 75.0F, 13.0F, ink, on ? Ui.Weight.MEDIUM : Ui.Weight.LIGHT);
		ui.click(id, x, 60.0F, w, 30.0F, action);
	}

	private float toggleText(Ui ui, Object id, String label, float right, boolean on, Runnable action) {
		float w = ui.width(label, 13.0F, Ui.Weight.LIGHT) + 22.0F;
		float x = right - w;
		if (ui.hovered(id)) {
			ui.round(x, 61.0F, w, 28.0F, 7.0F, StudioStyle.darkField());
		}
		ui.center(label, x + w / 2.0F, 75.0F, 13.0F, on ? StudioStyle.darkInk() : Ui.mix(StudioStyle.darkFaint(), StudioStyle.darkPanel(), 0.3F), on ? Ui.Weight.MEDIUM : Ui.Weight.LIGHT);
		ui.click(id, x, 61.0F, w, 28.0F, action);
		return x - 4.0F;
	}

	/** The frame as the video will have it: world, overlays, then the editor's guides on top. */
	private void preview(Ui ui, float x, float y, float w, float h) {
		Director d = this.director;
		if (d == null) {
			return;
		}
		double t = d.time();
		ui.frame(StudioRender.previewView(), StudioRender.previewWidth(), StudioRender.previewHeight(), x, y, w, h);
		if (!d.freeView()) {
			this.overlayLayer(ui, x, y, w, h, t);
		}
		if (d.error() != null) {
			ui.rect(x, y, w, h, StudioStyle.shade(0.75F));
			ui.center(ui.fit(d.error(), 16.0F, Ui.Weight.MEDIUM, w - 40.0F), x + w / 2.0F, y + h / 2.0F, 16.0F, StudioStyle.darkInk(), Ui.Weight.MEDIUM);
		} else if (d.loading()) {
			ui.rect(x, y, w, h, StudioStyle.shade(0.6F));
			ui.center(JelloText.t("studio.editor.loadingTheReplay", "Loading the replay…"), x + w / 2.0F, y + h / 2.0F, 16.0F, StudioStyle.darkInk(), Ui.Weight.MEDIUM);
		}

		ui.drag("view", x, y, w, h, this.viewDrag(x, y, w, h));
		ui.scroll("view", x, y, w, h, delta -> {
			if (d.freeView()) {
				d.freeFov(-delta * 3.0F);
			}
		});
		ui.clip(x, y, w, h, () -> {
			if (this.thirds) {
				for (int i = 1; i < 3; i++) {
					ui.rect(x + w * i / 3.0F, y, 1.0F, h, Ui.alpha(StudioStyle.onDark(), 0.25F));
					ui.rect(x, y + h * i / 3.0F, w, 1.0F, Ui.alpha(StudioStyle.onDark(), 0.25F));
				}
			}
			if (this.safeFrame) {
				ui.box(x + w * 0.05F, y + h * 0.05F, w * 0.9F, h * 0.9F, 0.0F, 0, 1.0F, Ui.alpha(StudioStyle.onDark(), 0.45F));
			}
			if (this.showPath && d.ready()) {
				this.pathView.drawPath(ui, x, y, w, h, false);
			}
			double[] lens = d.lens();
			if (this.focusGuide && lens != null) {
				float cx = x + w / 2.0F;
				float cy = y + h / 2.0F;
				ui.ring(cx, cy, 18.0F, 1.5F, StudioStyle.focus());
				ui.rect(cx - 26.0F, cy - 0.5F, 12.0F, 1.0F, StudioStyle.focus());
				ui.rect(cx + 14.0F, cy - 0.5F, 12.0F, 1.0F, StudioStyle.focus());
				this.tag(ui, JelloText.t("studio.editor.focusAt", "Focus · {0} m", Math.round(lens[0])), cx + 30.0F, cy - 12.0F, StudioStyle.focus());
			}
			if (this.selected instanceof StudioProject.Plane plane && !d.freeView() && t >= plane.start && t < plane.end) {
				this.planeOutline(ui, plane, x, y, w, h, t);
			}
		});

		CameraPath.Pose pose = d.pose();
		float tag = x + 14.0F;
		tag += this.tag(ui, d.freeView() ? JelloText.t("studio.editor.freeViewDragToLook", "Free view · drag to look, WASD to fly") : pose == null ? JelloText.t("studio.editor.theRecordingPlayerSEyes", "The recording player's eyes")
				: JelloText.t("studio.editor.camera1FromThePath", "Camera 1 · from the path"), tag, y + 14.0F, StudioStyle.darkInk()) + 8.0F;
		if (pose != null && !d.freeView()) {
			this.tag(ui, JelloText.t("studio.editor.pathOn", "Path on"), tag, y + 14.0F, StudioStyle.camera());
		}
		if (pose != null) {
			float at = x + w - 14.0F;
			at = this.tagRight(ui, JelloText.t("studio.editor.roll", "Roll {0}°", String.format(Locale.ROOT, "%.1f", pose.roll())), at, y + 14.0F) - 8.0F;
			this.tagRight(ui, JelloText.t("studio.editor.fovTag", "{0}° FOV", Math.round(pose.fov())), at, y + 14.0F);
		}
		StudioPrefs prefs = StudioPrefs.get();
		float size = this.tagRight(ui, JelloText.t("studio.editor.resFps", "{0} · {1} fps", prefs.resolution, prefs.fps), x + w - 14.0F, y + h - 38.0F);
		// The burned-in visualizer writes the song's name bottom left: the clock moves out of its way.
		if (this.project.music != null && this.project.music.visualizer) {
			this.tagRight(ui, timecode(t), size - 8.0F, y + h - 38.0F);
		} else {
			this.tag(ui, timecode(t), x + 14.0F, y + h - 38.0F, StudioStyle.darkInk());
		}
	}

	float tag(Ui ui, String label, float x, float y, int color) {
		float w = ui.width(label, 12.0F, Ui.Weight.MEDIUM) + 20.0F;
		ui.round(x, y, w, 24.0F, 12.0F, StudioStyle.tag(0.72F));
		ui.center(label, x + w / 2.0F, y + 12.0F, 12.0F, color, Ui.Weight.MEDIUM);
		return w;
	}

	private float tagRight(Ui ui, String label, float right, float y) {
		float w = ui.width(label, 12.0F, Ui.Weight.MEDIUM) + 20.0F;
		this.tag(ui, label, right - w, y, StudioStyle.darkInk());
		return right - w;
	}

	/** Drag to look around in free view; drag a selected plane to move it. */
	private StudioScreen.Drag viewDrag(float x, float y, float w, float h) {
		return new StudioScreen.Drag() {
			private float lastX;
			private float lastY;

			@Override
			public void press(float px, float py) {
				this.lastX = px;
				this.lastY = py;
				if (EditorScreen.this.selected instanceof StudioProject.Plane) {
					EditorScreen.this.checkpoint();
				}
			}

			@Override
			public void move(float px, float py) {
				float dx = px - this.lastX;
				float dy = py - this.lastY;
				this.lastX = px;
				this.lastY = py;
				Director d = EditorScreen.this.director;
				if (d == null) {
					return;
				}
				if (d.freeView()) {
					d.look(dx * 0.25F, dy * 0.25F);
				} else if (EditorScreen.this.selected instanceof StudioProject.Plane plane && (dx != 0.0F || dy != 0.0F)) {
					plane.offsetX = Math.max(-0.7, Math.min(0.7, plane.offsetX + dx / w));
					plane.offsetY = Math.max(-0.7, Math.min(0.7, plane.offsetY + dy / h));
					EditorScreen.this.changed();
				}
			}
		};
	}

	private void planeOutline(Ui ui, StudioProject.Plane plane, float x, float y, float w, float h, double t) {
		Ui6Texture picture = this.pictures.get(com.mentalfrostbyte.jello.studio.StudioPaths.root().resolve(plane.image));
		double aspect = picture == null ? 16.0 / 9.0 : picture.width() / (double) picture.height();
		double[] q = Overlay.corners(this.project, plane, t, Math.round(w), Math.round(h), aspect);
		if (q == null) {
			return;
		}
		for (int i = 0; i < 4; i++) {
			int j = (i + 1) % 4;
			ui.line(x + (float) q[i * 2], y + (float) q[i * 2 + 1], x + (float) q[j * 2], y + (float) q[j * 2 + 1], 2.0F, Ui.accent());
		}
		for (int i = 0; i < 4; i++) {
			ui.round(x + (float) q[i * 2] - 5.0F, y + (float) q[i * 2 + 1] - 5.0F, 10.0F, 10.0F, 2.0F, StudioStyle.onDark());
		}
	}

	/** Titles, planes and the visualizer, drawn by the same code as the export, redone only when they change. */
	private void overlayLayer(Ui ui, float x, float y, float w, float h, double t) {
		boolean visualizer = this.project.music != null && this.project.music.visualizer;
		if (!Overlay.anything(this.project, t, visualizer)) {
			return;
		}
		int width = Math.min(960, Math.round(w * ui.canvas.unit()));
		int height = Math.max(1, Math.round(width * h / w));
		// Quantised time: fades and beats move at 30 steps a second.
		StringBuilder key = new StringBuilder().append(this.version).append(':').append(width).append(':');
		for (StudioProject.Title title : this.project.titles) {
			if (t >= title.start && t < title.end) {
				key.append(Math.round(Overlay.fade(title.start, title.end, title.fade, t) * 30.0F))
						.append(title.kind.equals("beat") ? Math.round(t * 30.0) : 0).append(',');
			}
		}
		for (StudioProject.Plane plane : this.project.planes) {
			if (plane.visible && t >= plane.start && t < plane.end) {
				key.append(Math.round(Overlay.fade(plane.start, plane.end, plane.fade, t) * 30.0F))
						.append(plane.orbit ? Math.round(t * 30.0) : 0).append(';');
			}
		}
		for (StudioProject.Fx fx : this.project.fx) {
			if (t >= fx.start && t < fx.end) {
				key.append(fx.type).append(Math.round(t * 30.0)).append('|');
			}
		}
		if (visualizer) {
			key.append('v').append(Math.round(t * 20.0));
		}
		if (this.overlay == null || !key.toString().equals(this.overlayKey)) {
			int[] pixels = new int[width * height];
			Overlay.draw(pixels, width, height, this.project, t, visualizer);
			BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
			image.setRGB(0, 0, width, height, pixels, 0, width);
			if (this.overlay != null) {
				this.overlay.release();
			}
			this.overlay = Ui6Texture.of("studio overlay", image);
			this.overlayKey = key.toString();
		}
		ui.image(this.overlay, x, y, w, h, 0.0F, Ui6Canvas.Fit.STRETCH, 0xFFFFFFFF);
	}

	static String timecode(double t) {
		int frames = (int) Math.round(t * 60.0);
		return String.format(Locale.ROOT, "%02d:%02d:%02d", frames / 3600, frames / 60 % 60, frames % 60);
	}

	private void transport(Ui ui, float left, float right, float y) {
		Director d = this.director;
		if (d == null) {
			return;
		}
		float x = left + 38.0F;
		this.iconButton(ui, "to-start", Icons.TO_START, x, y - 15.0F, true, () -> this.seek(0.0));
		this.iconButton(ui, "back", Icons.BACK, x + 40.0F, y - 15.0F, true, () -> this.seek(this.time() - 1.0 / 60.0));
		ui.circle(x + 102.0F, y, 21.0F, ui.hovered("play") ? Ui6Theme.accentHover() : Ui.accent());
		ui.icon(d.playing() ? Icons.PAUSE : Icons.PLAY, x + 94.0F, y - 8.0F, 16.0F, StudioStyle.darkInkOnAccent());
		ui.click("play", x + 81.0F, y - 21.0F, 42.0F, 42.0F, () -> d.setPlaying(!d.playing()));
		this.iconButton(ui, "forward", Icons.FORWARD, x + 134.0F, y - 15.0F, true, () -> this.seek(this.time() + 1.0 / 60.0));
		this.iconButton(ui, "to-end", Icons.TO_END, x + 174.0F, y - 15.0F, true, () -> this.seek(this.project.duration()));
		this.iconButton(ui, "loop", Icons.LOOP, x + 214.0F, y - 15.0F, true, d::toggleLoop);
		if (d.loop()) {
			ui.circle(x + 229.0F, y + 18.0F, 2.5F, Ui.accent());
		}
		ui.mid(timecode(d.time()), x + 258.0F, y, 26.0F, StudioStyle.onDark());
		ui.mid("/ " + timecode(this.project.duration()), x + 258.0F + ui.width("00:00:00", 26.0F, Ui.Weight.LIGHT) + 16.0F, y + 2.0F,
				13.0F, StudioStyle.darkFaint());

		float at = right - 20.0F;
		String speed = JelloText.t("studio.editor.speedTag", "Speed {0}×", String.format(Locale.ROOT, "%.1f", this.project.speedAt(d.time())));
		float sw = ui.width(speed, 13.0F, Ui.Weight.LIGHT) + 26.0F;
		ui.round(at - sw, y - 15.0F, sw, 30.0F, 15.0F, StudioStyle.darkField());
		ui.center(speed, at - sw / 2.0F, y, 13.0F, StudioStyle.darkMuted(), Ui.Weight.LIGHT);
		at -= sw + 12.0F;
		boolean snap = this.project.snapToBeat;
		float bw = ui.width(JelloText.t("studio.editor.snapToBeat", "Snap to beat"), 13.0F, Ui.Weight.MEDIUM) + 28.0F;
		ui.box(at - bw, y - 15.0F, bw, 30.0F, 15.0F, snap ? Ui.alpha(StudioStyle.camera(), 0.14F) : StudioStyle.darkField(), 1.0F,
				snap ? Ui.alpha(StudioStyle.camera(), 0.55F) : StudioStyle.darkEdge());
		ui.center(JelloText.t("studio.editor.snapToBeat", "Snap to beat"), at - bw / 2.0F, y, 13.0F, snap ? StudioStyle.camera() : StudioStyle.darkFaint(), Ui.Weight.MEDIUM);
		ui.click("snap", at - bw, y - 15.0F, bw, 30.0F, () -> this.edit(() -> this.project.snapToBeat = !snap));
	}

	// ---- input ----

	@Override
	protected boolean otherButton(MouseButtonEvent event, float x, float y) {
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && this.mode != Mode.PATH) {
			this.timeline.rightClick(x, y);
		}
		return true;
	}

	@Override
	protected boolean dark() {
		return true;
	}

	@Override
	protected boolean onKey(KeyEvent event) {
		Director d = this.director;
		if (d == null) {
			return false;
		}
		int key = event.key();
		boolean control = com.mentalfrostbyte.jello.util.client.Shortcuts.down(); // Command on a Mac
		boolean shift = InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
		if (control && key == InputConstants.KEY_Z) {
			this.restore(this.undo, this.redo);
		} else if (control && key == InputConstants.KEY_Y) {
			this.restore(this.redo, this.undo);
		} else if (key == InputConstants.KEY_F) {
			d.setFreeView(!d.freeView());
		} else if (d.freeView() && (key == InputConstants.KEY_W || key == InputConstants.KEY_A || key == InputConstants.KEY_S
				|| key == InputConstants.KEY_D || key == InputConstants.KEY_SPACE)) {
			// Flying; polled every frame.
			return true;
		} else if (key == InputConstants.KEY_SPACE) {
			d.setPlaying(!d.playing());
		} else if (key == InputConstants.KEY_LEFT) {
			this.seek(this.time() - (shift ? 1.0 : 1.0 / 60.0));
		} else if (key == InputConstants.KEY_RIGHT) {
			this.seek(this.time() + (shift ? 1.0 : 1.0 / 60.0));
		} else if (key == InputConstants.KEY_HOME) {
			this.seek(0.0);
		} else if (key == InputConstants.KEY_END) {
			this.seek(this.project.duration());
		} else if (key == InputConstants.KEY_K) {
			this.addCameraKey();
		} else if (key == InputConstants.KEY_C) {
			this.split();
		} else if ((key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) && this.selected != null) {
			this.delete(this.selected);
		} else {
			return false;
		}
		return true;
	}

	/** Index of a camera key, for its name. */
	int keyNumber(StudioProject.CameraKey key) {
		return this.project.camera.indexOf(key) + 1;
	}

	@Override
	public void onFilesDrop(List<Path> files) {
		new LibraryScreen(null).onFilesDrop(files);
		this.refresh();
	}
}
