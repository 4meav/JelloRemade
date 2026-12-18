package com.mentalfrostbyte.jello.studio.screen;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.studio.StudioPrefs;
import com.mentalfrostbyte.jello.studio.buffer.BufferHud;
import com.mentalfrostbyte.jello.studio.export.Exporter;
import com.mentalfrostbyte.jello.studio.export.Ffmpeg;
import com.mentalfrostbyte.jello.studio.media.AudioTrack;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.model.StudioProject;
import com.mentalfrostbyte.jello.studio.play.Director;
import com.mentalfrostbyte.jello.studio.play.StudioRender;
import com.mentalfrostbyte.jello.studio.ui.StudioStyle;
import com.mentalfrostbyte.jello.studio.ui.Icons;
import com.mentalfrostbyte.jello.studio.ui.StudioScreen;
import com.mentalfrostbyte.jello.studio.ui.Ui;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mojang.blaze3d.Blaze3D;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Board 6: the export settings, then the render's progress, then the finished video. */
final class ExportScreen extends StudioScreen {
	private static final String[][] FORMATS = {
			{"mp4-h264-high", "MP4 · H.264 · High"}, {"mp4-h264-small", "MP4 · H.264 · Small"}, {"mp4-h265", "MP4 · H.265"},
			{"webm-vp9", "WebM · VP9"}, {"png", "PNG frames"}
	};
	/** Megapixels drawn and encoded per second, updated by every export for the next estimate. */
	private static double speed = 30.0;

	private final EditorScreen editor;
	private final StudioPrefs prefs = StudioPrefs.get();
	private String name;
	private boolean formatMenu;
	private boolean editingFolder;
	private boolean editingFfmpeg;
	/** The export this screen started or is watching. */
	private @Nullable Exporter export;
	private @Nullable Ui6Texture picture;
	private @Nullable BufferedImage pictureOf;
	private final Ui6Texture[] filled = new Ui6Texture[8];
	private boolean shared;
	private @Nullable String problem;

	ExportScreen(EditorScreen editor) {
		super("Jello Studio export", 1440.0F, 900.0F, editor);
		this.editor = editor;
		this.name = slug(editor.project.name);
		Exporter running = Exporter.current();
		if (running != null && running.running()) {
			this.export = running;
		}
	}

	private static String slug(String text) {
		String out = text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "-").replaceAll("^-+|-+$", "");
		return out.isEmpty() ? "jello-video" : out;
	}

	@Override
	public void added() {
		super.added();
		if (this.editor.director != null) {
			this.editor.director.show(this);
		}
	}

	@Override
	public void removed() {
		if (this.picture != null) {
			this.picture.release();
			this.picture = null;
			this.pictureOf = null;
		}
		for (int i = 0; i < this.filled.length; i++) {
			if (this.filled[i] != null) {
				this.filled[i].release();
				this.filled[i] = null;
			}
		}
		this.prefs.save();
	}

	@Override
	public void onClose() {
		// Leaving while it renders would pull the replay out from under it.
		if (this.export != null && this.export.running()) {
			this.problem = JelloText.t("studio.export.cancelTheExportFirst", "Cancel the export first");
			return;
		}
		super.onClose();
	}

	// ---- settings ----

	private int width() {
		return switch (this.prefs.resolution) {
			case "4K" -> 3840;
			case "1440p" -> 2560;
			default -> 1920;
		};
	}

	private int height() {
		return switch (this.prefs.resolution) {
			case "4K" -> 2160;
			case "1440p" -> 1440;
			default -> 1080;
		};
	}

	/** Frame size in the project's shape, at the chosen resolution. */
	private int[] size() {
		int w = this.width();
		int h = this.height();
		return switch (this.editor.project.aspect) {
			case "9:16" -> new int[]{h, w};
			case "1:1" -> new int[]{h, h};
			default -> new int[]{w, h};
		};
	}

	private boolean pictures() {
		return this.prefs.format.equals("png") || Ffmpeg.find() == null;
	}

	private String extension() {
		return this.prefs.format.equals("webm-vp9") ? ".webm" : ".mp4";
	}

	private String fileName() {
		String tag = this.prefs.resolution.toLowerCase(Locale.ROOT) + this.prefs.fps;
		return this.name + "-" + tag + (this.pictures() ? "-frames" : this.extension());
	}

	private String formatName() {
		for (String[] format : FORMATS) {
			if (format[0].equals(this.prefs.format)) {
				return format[1];
			}
		}
		return FORMATS[0][1];
	}

	/** Bytes the video is likely to take. */
	private long estimateBytes(double seconds) {
		int[] size = this.size();
		double megapixels = size[0] * (double) size[1] / 1.0E6;
		if (this.pictures()) {
			return (long) (megapixels * 1.4E6 * seconds * this.prefs.fps);
		}
		double megabits = megapixels * 7.5 * (this.prefs.fps == 30 ? 0.65 : 1.0) * switch (this.prefs.format) {
			case "mp4-h264-small" -> 0.4;
			case "mp4-h265", "webm-vp9" -> 0.6;
			default -> 1.0;
		};
		return (long) (megabits * 1.0E6 / 8.0 * seconds);
	}

	void start() {
		Director director = this.editor.director;
		if (director == null || !director.ready()) {
			this.problem = JelloText.t("studio.export.waitForTheReplayTo", "Wait for the replay to load");
			return;
		}
		this.problem = null;
		int[] size = this.size();
		Path folder;
		try {
			folder = this.prefs.exportFolder();
			Files.createDirectories(folder);
		} catch (IOException | InvalidPathException e) {
			this.problem = JelloText.t("studio.export.cannotUseThatOutputFolder", "Cannot use that output folder");
			return;
		}
		String file = this.fileName();
		if (this.pictures()) {
			// The exporter turns "name.mp4" into the folder "name-frames".
			file = file.substring(0, file.length() - "-frames".length()) + ".mp4";
		}
		Path target = free(folder, file);
		boolean music = this.editor.project.music != null && this.prefs.includeMusic;
		this.export = Exporter.start(director, new Exporter.Settings(size[0], size[1], this.prefs.fps, this.prefs.format, music,
				this.editor.project.music != null && this.editor.project.music.visualizer, this.prefs.beatSync, target));
		this.shared = false;
		this.prefs.save();
	}

	/** The name, or the name with a number when something is already there. */
	private static Path free(Path folder, String file) {
		int dot = file.lastIndexOf('.');
		String stem = file.substring(0, dot);
		String extension = file.substring(dot);
		Path target = folder.resolve(file);
		for (int i = 2; Files.exists(target) || Files.exists(folder.resolve(target.getFileName().toString()
				.replace(extension, "-frames"))); i++) {
			target = folder.resolve(stem + "-" + i + extension);
		}
		return target;
	}

	// ---- drawing ----

	@Override
	protected void draw(Ui ui) {
		if (this.editor.director != null) {
			this.editor.director.frame(this.frameSeconds());
		}
		Backdrop.draw(ui, this.dw, this.dh);
		float ox = (this.dw - 1440.0F) / 2.0F;
		float oy = (this.dh - 900.0F) / 2.0F;
		ui.text(JelloText.t("studio.export.export", "Export"), ox + 60.0F, oy + 36.0F, 40.0F, StudioStyle.onDark(), Ui.Weight.BOLD);
		Exporter e = this.export;
		String sub = e == null ? (this.pictures() ? JelloText.t("studio.export.numberedPicturesYouCanTurn", "Numbered pictures you can turn into any video.")
				: JelloText.t("studio.export.makeAnMp4YouCan", "Make an MP4 you can share anywhere."))
				: JelloText.t("studio.export.subLine", "{0} · {1} · {2} fps", this.editor.project.name, this.prefs.resolution, this.prefs.fps);
		ui.text(sub, ox + 60.0F, oy + 92.0F, 15.0F, Ui.alpha(StudioStyle.onDark(), 0.8F));
		ui.right(e != null && e.running() ? JelloText.t("studio.export.escDoesNotStopIt", "Esc does not stop it") : JelloText.t("studio.export.escToClose", "Esc to close"), ox + 1380.0F, oy + 101.0F, 15.0F, Ui.alpha(StudioStyle.onDark(), 0.8F),
				Ui.Weight.LIGHT);

		if (e == null || e.phase() == Exporter.Phase.CANCELLED) {
			this.settings(ui, ox, oy);
		} else if (e.running()) {
			this.progress(ui, ox, oy, e);
		} else if (e.phase() == Exporter.Phase.DONE) {
			this.done(ui, ox, oy, e);
		} else {
			this.failed(ui, ox, oy, e);
		}
		if (this.problem != null) {
			ui.center(this.problem, this.dw / 2.0F, oy + 872.0F, 14.0F, Ui.mix(StudioStyle.danger(), StudioStyle.onDark(), 0.65F), Ui.Weight.MEDIUM);
		}
	}

	private void card(Ui ui, float x, float y, float w, float h) {
		ui.shadow(x, y, w, h, 14.0F, "glass");
		ui.round(x, y, w, h, 14.0F, StudioStyle.surface());
	}

	private void settings(Ui ui, float ox, float oy) {
		StudioProject project = this.editor.project;
		float x = ox + 150.0F;
		float y = oy + 128.0F;
		this.card(ui, x, y, 1140.0F, 716.0F);
		ui.round(x, y, 420.0F, 640.0F, 14.0F, StudioStyle.panel());
		ui.rect(x + 406.0F, y, 14.0F, 640.0F, StudioStyle.panel());
		ui.rect(x, y + 626.0F, 420.0F, 14.0F, StudioStyle.panel());

		// Left: what is about to be rendered.
		float lx = x + 26.0F;
		double seconds = project.duration();
		int frames = (int) Math.round(seconds * this.prefs.fps);
		ui.text(ui.fit(project.name, 20.0F, Ui.Weight.MEDIUM, 368.0F), lx, y + 26.0F, 20.0F, StudioStyle.ink(), Ui.Weight.MEDIUM);
		ui.text(JelloText.t("studio.export.projectInfo", "Project · {0} · {1} frames at {2} fps", LibraryScreen.clock((int) (seconds * 1000.0)), String.format(Locale.ROOT, "%,d", frames), this.prefs.fps), lx, y + 54.0F, 13.0F, StudioStyle.muted());
		StudioRender.requestPreview();
		ui.frame(StudioRender.previewView(), StudioRender.previewWidth(), StudioRender.previewHeight(), lx, y + 85.0F, 368.0F, 207.0F);
		float bx = lx + 8.0F;
		bx += ui.badge(bx, y + 94.0F, this.prefs.resolution, StudioStyle.tag(0.8F), StudioStyle.tagInk()) + 6.0F;
		bx += ui.badge(bx, y + 94.0F, JelloText.t("studio.export.fpsBadge", "{0} fps", this.prefs.fps), StudioStyle.tag(0.8F), StudioStyle.tagInk()) + 6.0F;
		ui.badge(bx, y + 94.0F, this.pictures() ? "PNG" : this.prefs.format.startsWith("webm") ? "WebM" : "MP4", StudioStyle.tag(0.8F), StudioStyle.tagInk());
		if (project.music != null && project.music.visualizer) {
			float w = ui.width(JelloText.t("studio.export.spectrumBurnedIn", "Spectrum burned in"), 11.0F, Ui.Weight.MEDIUM) + 14.0F;
			ui.badge(lx + 360.0F - w, y + 94.0F, JelloText.t("studio.export.spectrumBurnedIn", "Spectrum burned in"), StudioStyle.tag(0.8F), StudioStyle.tagInk());
		}

		List<Double> moves = this.prefs.beatSync ? Exporter.nudgeCuts(StudioProject.fromJson(project.toJson())) : List.of();
		float row = y + 312.0F;
		int cuts = Math.max(0, project.clips.size() - 1);
		row = this.summary(ui, lx, row, Icons.FILM, JelloText.t("studio.export.pair", "{0}, {1}", count(project.clips.size(), "clip"), count(cuts, "cut")),
				moves.isEmpty() ? JelloText.t("studio.export.cutWhereYouPutThem", "Cut where you put them") : JelloText.t("studio.export.willMove", "{0} will move onto a beat", count(moves.size(), "cut")));
		row = project.music == null
				? this.summary(ui, lx, row, Icons.MUSIC, JelloText.t("studio.export.noMusic", "No music"), JelloText.t("studio.export.theVideoHasNoSound", "The video has no sound"))
				: this.summary(ui, lx, row, Icons.MUSIC, project.music.title.isEmpty() ? JelloText.t("studio.export.music", "Music") : project.music.title,
				project.music.artist.isEmpty() ? JelloText.t("studio.export.addedToTheVideo", "Added to the video") : project.music.artist);
		StringBuilder planes = new StringBuilder();
		for (StudioProject.Plane plane : project.planes) {
			planes.append(planes.isEmpty() ? "" : ", ").append(EditorScreen.planeName(plane.label));
		}
		row = this.summary(ui, lx, row, Icons.LAYERS, JelloText.t("studio.export.pair", "{0}, {1}", count(project.titles.size(), "title"), count(project.planes.size(), "UI plane")),
				planes.isEmpty() ? JelloText.t("studio.export.nothingOverTheFootage", "Nothing over the footage") : planes.toString());
		StringBuilder looks = new StringBuilder(project.camera.isEmpty() ? JelloText.t("studio.export.throughThePlayerSEyes", "Through the player's eyes") : JelloText.t("studio.export.pathCamera", "Path camera"));
		for (StudioProject.Fx fx : project.fx) {
			if (fx.type.equals("dof") || fx.type.equals("roll")) {
				looks.append(fx.type.equals("dof") ? JelloText.t("studio.export.lookDof", ", depth of field") : JelloText.t("studio.export.lookRoll", ", dutch roll"));
			}
		}
		row = this.summary(ui, lx, row, Icons.VIDEO, JelloText.t("studio.export.pair", "{0}, {1}", count(project.camera.size(), "camera key"), count(project.speed.size(), "speed key")), looks.toString());
		if (project.music != null && !project.music.file.isEmpty() && cuts > 0) {
			this.beatStrip(ui, lx, row + 6.0F, moves);
		}

		// Right: the choices.
		float rx = x + 454.0F;
		float right = x + 1106.0F;
		ui.text(JelloText.t("studio.export.exportVideo", "Export video"), rx, y + 26.0F, 30.0F, StudioStyle.ink());
		ui.text(JelloText.t("studio.export.renderedInsideTheGameFrom", "Rendered inside the game from the replay data, so any resolution is sharp."), rx, y + 66.0F, 14.0F, StudioStyle.muted());
		ui.text(JelloText.t("studio.export.output", "OUTPUT"), rx, y + 96.0F, 12.0F, StudioStyle.faint(), Ui.Weight.BOLD);
		float at = y + 138.0F;
		ui.mid(JelloText.t("studio.export.resolution", "Resolution"), rx, at, 16.0F, StudioStyle.ink());
		String[] resolutions = {"1080p", "1440p", "4K"};
		int chosen = this.prefs.resolution.equals("4K") ? 2 : this.prefs.resolution.equals("1440p") ? 1 : 0;
		ui.segmented("resolution", right - ui.segmentedWidth(resolutions), at - 14.0F, resolutions, chosen, false,
				i -> this.prefs.resolution = resolutions[i]);
		line(ui, rx, at + 25.0F);
		at += 50.0F;
		this.label(ui, rx, at, JelloText.t("studio.export.frameRate", "Frame rate"), JelloText.t("studio.export.replaysRunAt20Ticks", "Replays run at 20 ticks a second, Studio interpolates between them"));
		ui.segmented("fps", right - ui.segmentedWidth(new String[]{"30", "60"}), at - 14.0F, new String[]{"30", "60"},
				this.prefs.fps == 30 ? 0 : 1, false, i -> this.prefs.fps = i == 0 ? 30 : 60);
		line(ui, rx, at + 25.0F);
		at += 55.0F;
		ui.mid(JelloText.t("studio.export.format", "Format"), rx, at, 16.0F, StudioStyle.ink());
		String format = this.formatName();
		float fw = ui.width(format, 13.0F, Ui.Weight.LIGHT) + 40.0F;
		ui.round(right - fw, at - 14.0F, fw, 28.0F, 14.0F, ui.hovered("format") ? StudioStyle.track() : StudioStyle.panel());
		ui.mid(format, right - fw + 14.0F, at, 13.0F, StudioStyle.ink());
		ui.icon(Icons.DOWN, right - 22.0F, at - 5.0F, 10.0F, StudioStyle.muted());
		ui.click("format", right - fw, at - 14.0F, fw, 28.0F, () -> this.formatMenu = !this.formatMenu);
		float formatY = at;
		line(ui, rx, at + 25.0F);

		ui.text(JelloText.t("studio.export.musicAndLook", "MUSIC AND LOOK"), rx, at + 36.0F, 12.0F, StudioStyle.faint(), Ui.Weight.BOLD);
		at += 80.0F;
		boolean hasMusic = project.music != null;
		this.label(ui, rx, at, JelloText.t("studio.export.includeMusic", "Include music"), hasMusic ? JelloText.t("studio.export.trimmed", "Trimmed to {0} with a 1.5 s fade out", LibraryScreen.clock((int) (seconds * 1000.0))) : JelloText.t("studio.export.addASongToThe", "Add a song to the timeline first"));
		ui.toggle("music", right - 38.0F, at - 11.0F, hasMusic && this.prefs.includeMusic,
				() -> this.prefs.includeMusic = !this.prefs.includeMusic);
		line(ui, rx, at + 26.0F);
		at += 52.0F;
		this.label(ui, rx, at, JelloText.t("studio.export.burnInTheVisualizer", "Burn in the visualizer"), JelloText.t("studio.export.jelloSpectrumAlongTheBottom", "Jello spectrum along the bottom, with the song's name"));
		// The project's own switch, as on the editor's Visualizer track, so the export shows what the preview shows.
		StudioProject.Music song = this.editor.project.music;
		ui.toggle("visualizer", right - 38.0F, at - 11.0F, hasMusic && song.visualizer, () -> {
			if (hasMusic) {
				this.editor.edit(() -> song.visualizer = !song.visualizer);
			}
		});
		line(ui, rx, at + 26.0F);
		at += 52.0F;
		this.label(ui, rx, at, JelloText.t("studio.export.beatSyncCuts", "Beat-sync cuts"), JelloText.t("studio.export.nudges", "Nudges cuts onto the nearest beat, never more than {0} s", Exporter.BEAT_SNAP));
		ui.toggle("beats", right - 38.0F, at - 11.0F, hasMusic && this.prefs.beatSync, () -> this.prefs.beatSync = !this.prefs.beatSync);
		line(ui, rx, at + 26.0F);

		ui.text(JelloText.t("studio.export.save", "SAVE"), rx, at + 36.0F, 12.0F, StudioStyle.faint(), Ui.Weight.BOLD);
		at += 76.0F;
		ui.mid(JelloText.t("studio.export.outputFolder", "Output folder"), rx, at, 16.0F, StudioStyle.ink());
		if (this.editingFolder) {
			ui.field("folder", rx + 130.0F, at - 15.0F, right - rx - 200.0F, 30.0F, this.folderShown(), JelloText.t("studio.export.folder", "Folder"), false, false, v -> {
				this.prefs.exportDir = v.trim();
				this.prefs.save();
			});
		} else {
			ui.right(ui.fit(shorten(this.folderShown()), 13.0F, Ui.Weight.LIGHT, 420.0F), right - 70.0F, at, 13.0F, StudioStyle.muted(),
					Ui.Weight.LIGHT);
		}
		ui.button("folder-change", this.editingFolder ? JelloText.t("studio.export.done", "Done") : JelloText.t("studio.export.change", "Change"), right - 56.0F, at - 14.0F, 56.0F, 28.0F, Ui.Button.LINK,
				() -> this.editingFolder = !this.editingFolder);
		line(ui, rx, at + 20.0F);
		at += 42.0F;
		ui.mid(JelloText.t("studio.export.fileName", "File name"), rx, at, 16.0F, StudioStyle.ink());
		ui.right(ui.fit(this.fileName(), 13.0F, Ui.Weight.LIGHT, 420.0F), right, at, 13.0F, StudioStyle.muted(), Ui.Weight.LIGHT);
		line(ui, rx, at + 20.0F);

		// Footer.
		float foot = y + 640.0F;
		ui.rect(x, foot, 1140.0F, 1.0F, StudioStyle.field());
		boolean missing = Ffmpeg.find() == null;
		if (missing) {
			ui.text(JelloText.t("studio.export.ffmpegWasNotFoundSo", "ffmpeg was not found, so this exports numbered PNG pictures without sound."), x + 26.0F, foot + 18.0F, 14.0F, StudioStyle.warning(),
					Ui.Weight.MEDIUM);
			if (this.editingFfmpeg) {
				ui.field("ffmpeg", x + 26.0F, foot + 40.0F, 420.0F, 28.0F, this.prefs.ffmpegPath, JelloText.t("studio.export.pathToFfmpeg", "Path to ffmpeg"), false, false, v -> {
					this.prefs.ffmpegPath = v.trim();
					this.prefs.save();
					this.editingFfmpeg = false;
				});
			} else {
				ui.button("ffmpeg-set", JelloText.t("studio.export.setTheFfmpegPath", "Set the ffmpeg path"), x + 18.0F, foot + 40.0F, 150.0F, 28.0F, Ui.Button.LINK,
						() -> this.editingFfmpeg = true);
			}
		} else {
			double render = frames * (double) this.size()[0] * this.size()[1] / 1.0E6 / speed;
			ui.text(JelloText.t("studio.export.aboutSize", "About {0} · roughly {1} to render", BufferHud.megabytes(this.estimateBytes(seconds)), duration(render)),
					x + 26.0F, foot + 18.0F, 15.0F, StudioStyle.ink(), Ui.Weight.MEDIUM);
			ui.text(JelloText.t("studio.export.theGameShowsTheRender", "The game shows the render while it works, so it cannot be played meanwhile."), x + 26.0F, foot + 42.0F, 12.0F,
					StudioStyle.muted());
		}
		ui.button("cancel", JelloText.t("studio.export.cancel", "Cancel"), x + 773.0F, foot + 17.0F, 91.0F, 44.0F, Ui.Button.OUTLINE, this::onClose);
		Director d = this.editor.director;
		String go = d != null && d.ready() ? JelloText.t("studio.export.goButton", "Export {0} · {1} fps", this.prefs.resolution, this.prefs.fps) : JelloText.t("studio.export.loadingTheReplay", "Loading the replay…");
		ui.button("go", go, x + 876.0F, foot + 17.0F, 230.0F, 44.0F, Ui.Button.PRIMARY, this::start);

		if (this.formatMenu) {
			ui.block("format-away", 0.0F, 0.0F, this.dw, this.dh);
			ui.click("format-away", 0.0F, 0.0F, this.dw, this.dh, () -> this.formatMenu = false);
			float menuY = formatY + 18.0F;
			ui.shadow(right - 220.0F, menuY, 220.0F, FORMATS.length * 32.0F + 12.0F, 10.0F, "popover");
			ui.box(right - 220.0F, menuY, 220.0F, FORMATS.length * 32.0F + 12.0F, 10.0F, StudioStyle.surface(), 1.0F, StudioStyle.track());
			for (int i = 0; i < FORMATS.length; i++) {
				String[] option = FORMATS[i];
				float optionY = menuY + 6.0F + i * 32.0F;
				Object id = "format:" + option[0];
				if (ui.hovered(id)) {
					ui.round(right - 214.0F, optionY, 208.0F, 32.0F, 6.0F, StudioStyle.panel());
				}
				ui.mid(option[1], right - 200.0F, optionY + 16.0F, 13.0F, option[0].equals(this.prefs.format) ? StudioStyle.link() : StudioStyle.ink(),
						option[0].equals(this.prefs.format) ? Ui.Weight.MEDIUM : Ui.Weight.LIGHT);
				ui.click(id, right - 214.0F, optionY, 208.0F, 32.0F, () -> {
					this.prefs.format = option[0];
					this.formatMenu = false;
				});
			}
		}
	}

	private String folderShown() {
		try {
			return this.prefs.exportFolder().toString();
		} catch (InvalidPathException e) {
			return this.prefs.exportDir;
		}
	}

	/** The last two folders are enough to recognise it, and keep user names off screen. */
	private static String shorten(String folder) {
		Path path = Path.of(folder);
		int n = path.getNameCount();
		return n <= 2 ? folder : "…" + java.io.File.separator + path.subpath(n - 2, n);
	}

	private static String count(int n, String noun) {
		boolean one = n == 1;
		return switch (noun) {
			case "clip" -> one ? JelloText.t("studio.export.count.clip.one", "{0} clip", n) : JelloText.t("studio.export.count.clip.many", "{0} clips", n);
			case "cut" -> one ? JelloText.t("studio.export.count.cut.one", "{0} cut", n) : JelloText.t("studio.export.count.cut.many", "{0} cuts", n);
			case "title" -> one ? JelloText.t("studio.export.count.title.one", "{0} title", n) : JelloText.t("studio.export.count.title.many", "{0} titles", n);
			case "UI plane" -> one ? JelloText.t("studio.export.count.plane.one", "{0} UI plane", n) : JelloText.t("studio.export.count.plane.many", "{0} UI planes", n);
			case "camera key" -> one ? JelloText.t("studio.export.count.camera.one", "{0} camera key", n) : JelloText.t("studio.export.count.camera.many", "{0} camera keys", n);
			case "speed key" -> one ? JelloText.t("studio.export.count.speed.one", "{0} speed key", n) : JelloText.t("studio.export.count.speed.many", "{0} speed keys", n);
			default -> n + " " + noun + (one ? "" : "s");
		};
	}

	private static void line(Ui ui, float x, float y) {
		ui.rect(x, y, 652.0F, 1.0F, StudioStyle.field());
	}

	private void label(Ui ui, float x, float cy, String title, String detail) {
		ui.mid(title, x, cy - 9.0F, 16.0F, StudioStyle.ink());
		ui.mid(detail, x, cy + 11.0F, 12.0F, StudioStyle.muted());
	}

	private float summary(Ui ui, float x, float y, Icons icon, String title, String detail) {
		ui.round(x, y + 3.0F, 30.0F, 30.0F, 8.0F, StudioStyle.surface());
		ui.icon(icon, x + 8.0F, y + 11.0F, 14.0F, StudioStyle.link());
		ui.text(ui.fit(title, 14.0F, Ui.Weight.LIGHT, 326.0F), x + 42.0F, y + 1.0F, 14.0F, StudioStyle.ink());
		ui.text(ui.fit(detail, 12.0F, Ui.Weight.LIGHT, 326.0F), x + 42.0F, y + 20.0F, 12.0F, StudioStyle.muted());
		return y + 42.0F;
	}

	private void beatStrip(Ui ui, float x, float y, List<Double> moves) {
		StudioProject project = this.editor.project;
		ui.text(JelloText.t("studio.export.cutsLandOnTheBeat", "Cuts land on the beat"), x, y, 12.0F, StudioStyle.muted());
		if (!moves.isEmpty()) {
			StringBuilder moved = new StringBuilder(JelloText.t("studio.export.moved", "moved "));
			for (int i = 0; i < Math.min(3, moves.size()); i++) {
				moved.append(i == 0 ? "" : ", ").append(String.format(Locale.ROOT, "%.2f s", Math.abs(moves.get(i))));
			}
			ui.right(moved.toString(), x + 368.0F, y + 8.0F, 12.0F, StudioStyle.muted(), Ui.Weight.LIGHT);
		}
		ui.round(x, y + 19.0F, 368.0F, 44.0F, 8.0F, StudioStyle.surface());
		double duration = Math.max(0.1, project.duration());
		AudioTrack track = AudioTrack.of(Library.resolve(project.music.file));
		for (double beat : track.beats()) {
			double t = beat - project.music.offset;
			if (t >= 0.0 && t <= duration) {
				ui.rect(x + 6.0F + (float) (t / duration) * 356.0F, y + 31.0F, 1.0F, 20.0F, Ui.alpha(StudioStyle.camera(), 0.4F));
			}
		}
		double cut = 0.0;
		for (int i = 0; i + 1 < project.clips.size(); i++) {
			cut += project.clips.get(i).length;
			float cx = x + 6.0F + (float) (cut / duration) * 356.0F;
			ui.rect(cx - 1.0F, y + 25.0F, 2.0F, 36.0F, StudioStyle.link());
			ui.circle(cx, y + 26.0F, 4.0F, StudioStyle.link());
		}
	}

	private void progress(Ui ui, float ox, float oy, Exporter e) {
		float x = ox + 305.0F;
		float y = oy + 132.0F;
		this.card(ui, x, y, 830.0F, 690.0F);
		float lx = x + 30.0F;
		ui.text(e.phase() == Exporter.Phase.PREPARING ? JelloText.t("studio.export.preparing", "Preparing") : e.phase() == Exporter.Phase.FINISHING ? JelloText.t("studio.export.finishing", "Finishing")
				: JelloText.t("studio.export.rendering", "Rendering"), lx, y + 26.0F, 30.0F, StudioStyle.ink());
		ui.text(ui.fit(JelloText.t("studio.export.progressLine", "{0} · {1} · {2} fps · {3}", this.editor.project.name, this.prefs.resolution, this.prefs.fps,
				e.writingPictures() ? "PNG" : JelloText.t("studio.export.videoWord", "video")), 14.0F, Ui.Weight.LIGHT, 500.0F), lx, y + 68.0F, 14.0F, StudioStyle.muted());
		float done = e.frames() == 0 ? 0.0F : e.framesDone() / (float) e.frames();
		ui.right((int) Math.floor(done * 100.0F) + "%", x + 800.0F, y + 61.0F, 46.0F, StudioStyle.link(), Ui.Weight.LIGHT);

		this.latest(e);
		ui.image(this.picture, lx, y + 98.0F, 560.0F, 315.0F, 10.0F);
		double at = e.framesDone() / (double) e.settings().fps();
		ui.badge(lx + 10.0F, y + 108.0F, JelloText.t("studio.export.renderingBadge", "● {0} · rendering", String.format(Locale.ROOT, "%d:%04.1f", (int) at / 60, at % 60.0)),
				StudioStyle.tag(0.85F), StudioStyle.tagInk());
		double elapsed = e.elapsedSeconds();
		double rate = elapsed > 0.5 ? e.framesDone() / elapsed : 0.0;
		if (rate > 0.5 && e.framesDone() > e.settings().fps()) {
			speed = rate * e.settings().width() * e.settings().height() / 1.0E6;
		}
		String[][] stats = {
				{JelloText.t("studio.export.frame", "Frame"), String.format(Locale.ROOT, "%,d / %,d", e.framesDone(), e.frames())},
				{JelloText.t("studio.export.elapsed", "Elapsed"), duration(elapsed)},
				{JelloText.t("studio.export.left", "Left"), rate > 0.5 ? JelloText.t("studio.export.aboutLeft", "about {0}", duration((e.frames() - e.framesDone()) / rate)) : "—"},
				{JelloText.t("studio.export.speed", "Speed"), rate > 0.5 ? JelloText.t("studio.export.fpsRate", "{0} fps", String.format(Locale.ROOT, "%.1f", rate)) : "—"},
				{JelloText.t("studio.export.length", "Length"), LibraryScreen.clock((int) (e.frames() * 1000.0 / e.settings().fps()))}
		};
		float sy = y + 128.0F;
		for (String[] stat : stats) {
			ui.text(stat[0], lx + 580.0F, sy, 12.0F, StudioStyle.faint());
			ui.text(stat[1], lx + 580.0F, sy + 18.0F, 19.0F, StudioStyle.ink());
			sy += 54.0F;
		}
		ui.progress(lx, y + 429.0F, 770.0F, 8.0F, (float) done);
		ui.text(JelloText.t("studio.export.framesWrittenSoFar", "Frames written so far"), lx, y + 453.0F, 12.0F, StudioStyle.muted());
		ui.right(JelloText.t("studio.export.ofSeconds", "{0} of {1} s", String.format(Locale.ROOT, "%.1f", at), String.format(Locale.ROOT, "%.1f", e.frames() / (double) e.settings().fps())), x + 800.0F, y + 461.0F, 12.0F,
				StudioStyle.muted(), Ui.Weight.LIGHT);
		for (int i = 0; i < 8; i++) {
			float cx = lx + i * 97.0F;
			if (this.filled[i] != null) {
				ui.image(this.filled[i], cx, y + 474.0F, 91.0F, 58.0F, 6.0F);
			} else {
				ui.round(cx, y + 474.0F, 91.0F, 58.0F, 6.0F, StudioStyle.track());
			}
		}

		boolean loading = e.phase() == Exporter.Phase.PREPARING && e.framesDone() == 0;
		boolean finishing = e.phase() == Exporter.Phase.FINISHING;
		boolean music = e.settings().music() && !e.writingPictures();
		List<String> steps = new ArrayList<>(List.of(JelloText.t("studio.export.loadReplay", "Load replay"), JelloText.t("studio.export.renderCameraPlanesDof", "Render camera, planes, DoF"), JelloText.t("studio.export.encodeVideo", "Encode video")));
		if (music) {
			steps.add(JelloText.t("studio.export.mixMusic", "Mix music"));
		}
		steps.add(JelloText.t("studio.export.finishFile", "Finish file"));
		// Encoding and mixing happen while frames are rendered; the file is only finished at the end.
		float stepX = lx;
		for (int i = 0; i < steps.size(); i++) {
			boolean ticked = i == 0 ? !loading : finishing && i < steps.size() - 1;
			boolean now = i == 0 ? loading : finishing ? i == steps.size() - 1 : !loading && i < steps.size() - 1;
			float cy = y + 564.0F;
			if (ticked) {
				ui.circle(stepX + 10.0F, cy, 10.0F, StudioStyle.link());
				ui.icon(Icons.CHECK, stepX + 4.0F, cy - 6.0F, 12.0F, StudioStyle.onAccent());
			} else {
				ui.ring(stepX + 10.0F, cy, 9.0F, 1.5F, now ? StudioStyle.link() : StudioStyle.track());
				if (now) {
					ui.circle(stepX + 10.0F, cy, 4.0F, StudioStyle.link());
				}
			}
			ui.mid(steps.get(i), stepX + 28.0F, cy, 13.0F, ticked || now ? StudioStyle.ink() : StudioStyle.muted());
			stepX += ui.width(steps.get(i), 13.0F) + 62.0F;
		}
		ui.text(JelloText.t("studio.export.theGameIsDrawingYour", "The game is drawing your video. Keep this window open;"), lx, y + 634.0F, 13.0F, StudioStyle.muted());
		ui.text(JelloText.t("studio.export.youAreToldHereWhen", "you are told here when the file is ready."), lx, y + 652.0F, 13.0F, StudioStyle.muted());
		ui.button("stop", JelloText.t("studio.export.cancelExport", "Cancel export"), x + 660.0F, y + 628.0F, 140.0F, 40.0F, Ui.Button.OUTLINE, () -> {
			e.cancel();
			this.problem = null;
		});
	}

	/** Uploads the newest preview frame, and keeps one for each eighth of the video. */
	private void latest(Exporter e) {
		BufferedImage frame = e.preview();
		if (frame == null || frame == this.pictureOf) {
			return;
		}
		if (this.picture != null) {
			this.picture.release();
		}
		this.picture = Ui6Texture.of("studio export", frame);
		this.pictureOf = frame;
		double position = e.framesDone() * 8.0 / Math.max(1, e.frames());
		int slot = Math.min(7, (int) position);
		// From the middle of each eighth: the video's ends are often faded to black.
		if (position - slot >= 0.5 && this.filled[slot] == null) {
			this.filled[slot] = Ui6Texture.of("studio export " + slot, frame);
		}
	}

	private void done(Ui ui, float ox, float oy, Exporter e) {
		this.latest(e);
		float x = ox + 490.0F;
		float y = oy + 132.0F;
		this.card(ui, x, y, 460.0F, 690.0F);
		float lx = x + 28.0F;
		ui.circle(lx + 15.0F, y + 48.0F, 15.0F, StudioStyle.success());
		ui.icon(Icons.CHECK, lx + 7.0F, y + 40.0F, 16.0F, StudioStyle.onAccent());
		ui.text(JelloText.t("studio.export.ready", "Ready"), lx + 40.0F, y + 27.0F, 24.0F, StudioStyle.ink());
		ui.text(JelloText.t("studio.export.renderedIn", "Rendered in {0}", duration(e.elapsedSeconds())), lx + 40.0F, y + 58.0F, 12.0F, StudioStyle.muted());
		Path out = e.output();
		int ms = (int) (e.frames() * 1000.0 / e.settings().fps());
		ui.image(this.picture, lx, y + 84.0F, 404.0F, 227.0F, 10.0F);
		ui.circle(lx + 202.0F, y + 197.0F, 24.0F, Ui.alpha(StudioStyle.surface(), 0.95F));
		ui.icon(Icons.PLAY, lx + 195.0F, y + 189.0F, 16.0F, StudioStyle.ink());
		ui.badge(lx + 358.0F, y + 282.0F, LibraryScreen.clock(ms), StudioStyle.tag(0.85F), StudioStyle.tagInk());
		ui.click("watch", lx, y + 84.0F, 404.0F, 227.0F, () -> Blaze3D.openPath(out));
		ui.text(ui.fit(this.editor.project.name, 18.0F, Ui.Weight.MEDIUM, 404.0F), lx, y + 324.0F, 18.0F, StudioStyle.ink(), Ui.Weight.MEDIUM);
		String container = e.writingPictures() ? JelloText.t("studio.export.pngFrames", "PNG frames") : e.settings().format().startsWith("webm") ? "WebM" : "MP4";
		ui.text(JelloText.t("studio.export.doneLine", "{0} · {1} · {2} fps · {3} · {4}", container, this.prefs.resolution, e.settings().fps(), LibraryScreen.clock(ms), BufferHud.megabytes(e.outputBytes())), lx, y + 350.0F, 13.0F, StudioStyle.muted());
		ui.round(lx, y + 379.0F, 404.0F, 34.0F, 17.0F, StudioStyle.panel());
		ui.icon(Icons.FOLDER, lx + 13.0F, y + 390.0F, 12.0F, StudioStyle.muted());
		ui.mid(ui.fit(shorten(out.toAbsolutePath().toString()), 12.0F, Ui.Weight.LIGHT, 360.0F), lx + 34.0F, y + 396.0F, 12.0F, StudioStyle.muted());

		StudioProject.Music music = this.editor.project.music;
		String look = e.settings().visualizer() ? JelloText.t("studio.export.spectrumBurned", "Spectrum burned in") : JelloText.t("studio.export.noVisualizer", "No visualizer");
		String[][] rows = {
				{JelloText.t("studio.export.video", "Video"), JelloText.t("studio.export.videoLine", "{0} · {1} · {2} fps", container, this.prefs.resolution, e.settings().fps())},
				{JelloText.t("studio.export.audio", "Audio"), e.settings().music() && !e.writingPictures() && music != null
						? (music.title.isEmpty() ? JelloText.t("studio.export.music", "Music") : music.title) : JelloText.t("studio.export.noSound", "No sound")},
				{JelloText.t("studio.export.look", "Look"), look}
		};
		float row = y + 424.0F;
		for (String[] pair : rows) {
			ui.rect(lx, row, 404.0F, 1.0F, StudioStyle.field());
			ui.mid(pair[0], lx, row + 16.0F, 13.0F, StudioStyle.muted());
			ui.right(ui.fit(pair[1], 13.0F, Ui.Weight.LIGHT, 320.0F), lx + 404.0F, row + 16.0F, 13.0F, StudioStyle.ink(), Ui.Weight.LIGHT);
			row += 30.0F;
		}
		ui.button("share", this.shared ? JelloText.t("studio.export.sharedToMedia", "Shared to Media") : JelloText.t("studio.export.shareToMedia", "Share to Media"), lx, y + 532.0F, 404.0F, 46.0F, Ui.Button.PRIMARY, () -> {
			Library.setShared(Library.idOf(out), true);
			Library.scan();
			this.shared = true;
		});
		ui.button("show", JelloText.t("studio.export.showInFolder", "Show in folder"), lx, y + 588.0F, 197.0F, 40.0F, Ui.Button.OUTLINE,
				() -> Blaze3D.openPath(out.toAbsolutePath().getParent()));
		ui.button("play", JelloText.t("studio.export.play", "Play"), lx + 207.0F, y + 588.0F, 197.0F, 40.0F, Ui.Button.OUTLINE, () -> Blaze3D.openPath(out));
		ui.center(JelloText.t("studio.export.shareToMediaPutsIt", "Share to Media puts it in the launcher's Media tab."), x + 230.0F, y + 648.0F, 12.0F, StudioStyle.muted(), Ui.Weight.LIGHT);
		ui.button("again", JelloText.t("studio.export.exportAgain", "Export again"), lx + 122.0F, y + 658.0F, 160.0F, 26.0F, Ui.Button.LINK, () -> this.export = null);
	}

	private void failed(Ui ui, float ox, float oy, Exporter e) {
		float x = ox + 440.0F;
		float y = oy + 300.0F;
		this.card(ui, x, y, 560.0F, 220.0F);
		ui.text(JelloText.t("studio.export.theExportFailed", "The export failed"), x + 30.0F, y + 28.0F, 24.0F, StudioStyle.ink());
		ui.paragraph(e.error() == null ? JelloText.t("studio.export.noMore", "No more is known.") : e.error(), x + 30.0F, y + 74.0F, 500.0F, 14.0F, 21.0F, StudioStyle.muted());
		ui.button("back", JelloText.t("studio.export.backToTheSettings", "Back to the settings"), x + 340.0F, y + 158.0F, 190.0F, 40.0F, Ui.Button.PRIMARY, () -> this.export = null);
	}

	private static String duration(double seconds) {
		long s = Math.max(0L, Math.round(seconds));
		return s < 60 ? s + " s" : s / 60 + " min " + s % 60 + " s";
	}

}
