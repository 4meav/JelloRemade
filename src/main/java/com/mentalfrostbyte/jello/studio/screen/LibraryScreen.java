package com.mentalfrostbyte.jello.studio.screen;

import com.mentalfrostbyte.jello.gui.impl.jello.ai.AiLook;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.HubPage;
import com.mentalfrostbyte.jello.gui.impl.jello.hub.JelloHub;
import com.mentalfrostbyte.jello.i18n.JelloNumbers;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.studio.StudioEntry;
import com.mentalfrostbyte.jello.studio.StudioPaths;
import com.mentalfrostbyte.jello.studio.StudioPrefs;
import com.mentalfrostbyte.jello.studio.buffer.BufferHud;
import com.mentalfrostbyte.jello.studio.media.Library;
import com.mentalfrostbyte.jello.studio.ui.StudioStyle;
import com.mentalfrostbyte.jello.studio.ui.Icons;
import com.mentalfrostbyte.jello.studio.ui.Ui;
import com.mentalfrostbyte.jello.studio.ui.StudioScreen;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6MenuItem;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/** Board 2: the Studio library of saved replays, clips, projects, exported videos and music. */
public final class LibraryScreen extends StudioScreen {
	private enum Section {
		LIBRARY(Icons.TILES, null),
		REPLAYS(Icons.CLOCK, Library.Kind.REPLAY),
		CLIPS(Icons.SCISSORS, Library.Kind.CLIP),
		PROJECTS(Icons.FILM, Library.Kind.PROJECT),
		EXPORTS(Icons.IMPORT, Library.Kind.EXPORT),
		MUSIC(Icons.MUSIC, null);

		final Icons icon;
		final Library.@Nullable Kind kind;

		Section(Icons icon, Library.@Nullable Kind kind) {
			this.icon = icon;
			this.kind = kind;
		}

		String label() {
			return switch (this) {
				case LIBRARY -> JelloText.t("studio.library.sectionLibrary", "Library");
				case REPLAYS -> JelloText.t("studio.library.sectionReplays", "Replays");
				case CLIPS -> JelloText.t("studio.library.sectionClips", "Clips");
				case PROJECTS -> JelloText.t("studio.library.sectionProjects", "Projects");
				case EXPORTS -> JelloText.t("studio.library.sectionExports", "Exports");
				case MUSIC -> JelloText.t("studio.library.sectionMusic", "Music");
			};
		}
	}

	private static String[] ranges() {
		return new String[]{JelloText.t("studio.library.anyTime", "Any time"), JelloText.t("studio.library.today", "Today"),
				JelloText.t("studio.library.last7", "Last 7 days"), JelloText.t("studio.library.last30", "Last 30 days")};
	}

	private static final long[] RANGE_MS = {0L, 86_400_000L, 7L * 86_400_000L, 30L * 86_400_000L};
	private static String[] sorts() {
		return new String[]{JelloText.t("studio.library.sortNewest", "Newest"), JelloText.t("studio.library.sortOldest", "Oldest"),
				JelloText.t("studio.library.sortLongest", "Longest"), JelloText.t("studio.library.sortLargest", "Largest"), JelloText.t("studio.library.sortName", "Name")};
	}
	/** The soft budget the storage bar is measured against. */
	private static final long BUDGET = 10L * 1024L * 1024L * 1024L;
	private static final long OLD_MS = 30L * 86_400_000L;

	private record Card(Library.Item item, float x, float y, float w, float h) {
	}

	private Section section = Section.LIBRARY;
	private String query = "";
	private @Nullable String server;
	private int range;
	private @Nullable String tag;
	private int sort;
	private float scroll;
	private float contentHeight;

	private List<Library.Item> items = List.of();
	private List<Path> music = List.of();
	private boolean loading = true;
	private final Pictures pictures = new Pictures();
	private final List<Card> cards = new ArrayList<>();
	private final List<Library.Item> shown = new ArrayList<>();

	private Library.@Nullable Item renaming;
	private boolean editingTags;
	private String entry = "";
	private @Nullable String confirmText;
	private @Nullable Runnable confirmed;
	private boolean confirming;
	private boolean picking;
	private float pickerScroll;
	private @Nullable String note;
	private long noteUntil;

	public LibraryScreen(@Nullable Screen parent) {
		super("Jello Studio", 1440.0F, 900.0F, parent);
		this.refresh();
	}

	/** Opens on one kind's section (Spotlight's "Studio \u203a Replays"). */
	public LibraryScreen showing(Library.Kind kind) {
		for (Section candidate : Section.values()) {
			if (candidate.kind == kind) {
				this.section = candidate;
			}
		}
		return this;
	}

	private void refresh() {
		CompletableFuture.supplyAsync(() -> {
			List<Library.Item> found = Library.scan();
			List<Path> songs = songs();
			return Map.entry(found, songs);
		}).whenComplete((result, problem) -> Minecraft.getInstance().execute(() -> {
			this.loading = false;
			if (result != null) {
				this.items = result.getKey();
				this.music = result.getValue();
			} else {
				Client.logger.warn("Studio: cannot read the library", problem);
			}
		}));
	}

	static List<Path> songs() {
		Path dir = StudioPaths.music();
		if (!Files.isDirectory(dir)) {
			return List.of();
		}
		try (Stream<Path> files = Files.list(dir)) {
			return files.filter(f -> isAudio(f.getFileName().toString())).sorted().toList();
		} catch (IOException e) {
			return List.of();
		}
	}

	static boolean isAudio(String name) {
		String n = name.toLowerCase(Locale.ROOT);
		return n.endsWith(".mp3") || n.endsWith(".ogg") || n.endsWith(".wav") || n.endsWith(".flac") || n.endsWith(".m4a");
	}

	@Override
	public void added() {
		super.added();
		this.refresh();
	}

	@Override
	public void removed() {
		this.pictures.release();
	}

	@Override
	public HubPage hubPage() {
		return HubPage.VIDEOS;
	}

	@Override
	public boolean hubModal() {
		return this.dialogOpen();
	}

	@Override
	protected void draw(Ui ui) {
		if (this.inHub()) {
			this.drawPage(ui);
			return;
		}
		Backdrop.draw(ui, this.dw, this.dh);
		float cardX = 60.0F;
		float cardY = 128.0F;
		float cardW = this.dw - 120.0F;
		float cardH = this.dh - 160.0F;

		ui.text("Jello Studio", cardX, 36.0F, 40.0F, StudioStyle.onDark(), Ui.Weight.BOLD);
		ui.text(JelloText.t("studio.library.makeSomethingFromTheLast", "Make something from the last session. Replays stay on this computer."), cardX, 92.0F, 15.0F, Ui.alpha(StudioStyle.onDark(), 0.82F));
		ui.right(JelloText.t("studio.library.escToClose", "Esc to close"), cardX + cardW, 101.0F, 15.0F, Ui.alpha(StudioStyle.onDark(), 0.75F), Ui.Weight.LIGHT);

		ui.shadow(cardX, cardY, cardW, cardH, 14.0F, "glass");
		ui.round(cardX, cardY, cardW, cardH, 14.0F, StudioStyle.surface());
		this.sidebar(ui, cardX, cardY, cardH);

		float x0 = cardX + 250.0F;
		float x1 = cardX + cardW - 30.0F;
		this.header(ui, x0, x1, cardY);
		float top = cardY + 138.0F;
		float bottom = cardY + cardH - 72.0F;
		this.cards.clear();
		if (this.section == Section.MUSIC) {
			this.musicList(ui, x0, x1, cardY + 100.0F, bottom);
		} else {
			this.filters(ui, x0, x1, cardY + 98.0F);
			this.grid(ui, x0, x1, top, bottom);
		}
		this.footer(ui, x0, x1, cardY + cardH - 64.0F);
		this.overlays(ui);
	}

	// ---- the Jello Hub's page (board S6) ----

	/** Kinds, sort and filters over the pictures by day, and what is being saved along the bottom. */
	private void drawPage(Ui ui) {
		JelloHub.Pane pane = JelloHub.pane(this.s);
		float x0 = pane.x() + 6.0F;
		float x1 = pane.x() + pane.w() - 6.0F;
		float y = pane.y();

		Section[] sections = Section.values();
		float[] widths = new float[sections.length];
		float total = 6.0F;
		for (int i = 0; i < sections.length; i++) {
			widths[i] = ui.width(this.pageLabel(sections[i]), 15.0F, Ui.Weight.MEDIUM) + 28.0F;
			total += widths[i];
		}
		ui.round(x0, y, total, 36.0F, 18.0F, AiLook.field());
		float at = x0 + 3.0F;
		for (int i = 0; i < sections.length; i++) {
			Section each = sections[i];
			boolean on = this.section == each;
			Object id = "kind:" + i;
			if (on) {
				ui.shadow(at, y + 3.0F, widths[i], 30.0F, 15.0F, "knob");
				ui.round(at, y + 3.0F, widths[i], 30.0F, 15.0F, StudioStyle.surface());
			}
			ui.center(this.pageLabel(each), at + widths[i] / 2.0F, y + 18.0F, 15.0F, on || ui.hovered(id) ? AiLook.ink() : AiLook.muted(),
					on ? Ui.Weight.MEDIUM : Ui.Weight.LIGHT);
			ui.click(id, at, y, widths[i], 36.0F, () -> {
				this.section = each;
				this.scroll = 0.0F;
			});
			at += widths[i];
		}
		at += 18.0F;

		boolean songs = this.section == Section.MUSIC;
		if (!songs) {
			String sort = this.sort == 0 ? JelloText.t("studio.library.newestFirst", "Newest first") : sorts()[this.sort];
			at += this.textButton(ui, "sort", sort, at, y, () -> this.sort = (this.sort + 1) % sorts().length) + 18.0F;
			boolean filtered = this.server != null || this.range != 0 || this.tag != null;
			String filter = !filtered ? JelloText.t("studio.library.filter", "Filter")
					: this.tag != null ? "#" + this.tag : this.server != null ? ui.fit(this.server, 15.0F, Ui.Weight.LIGHT, 130.0F) : ranges()[this.range];
			float menuX = at;
			this.textButton(ui, "filter", filter, at, y, () -> Ui.menu(this, menuX, y + 38.0F, this.filterRows()));
		}

		String make = JelloText.t("jellohub.newVideo", "New video");
		float makeW = ui.width(make, 14.0F, Ui.Weight.MEDIUM) + 50.0F;
		this.iconButton(ui, "new", Icons.PLUS, make, x1 - makeW, y, makeW, true, () -> {
			this.picking = true;
			this.pickerScroll = 0.0F;
		});
		String bring = JelloText.t("studio.library.import", "Import");
		float bringW = ui.width(bring, 14.0F, Ui.Weight.MEDIUM) + 50.0F;
		float bringX = x1 - makeW - 10.0F - bringW;
		this.iconButton(ui, "import", Icons.FOLDER, bring, bringX, y, bringW, false, this::openImport);
		if (!songs) {
			ui.search("search", bringX - 210.0F, y, 200.0F, 36.0F, this.query, JelloText.t("studio.library.searchClipsAndTags", "Search clips and tags"), false, value -> {
				this.query = value;
				this.scroll = 0.0F;
			});
		}

		float bottom = pane.y() + pane.h() - 72.0F;
		this.cards.clear();
		if (songs) {
			this.musicList(ui, x0, x1, y + 58.0F, bottom);
		} else {
			this.days(ui, x0, x1, y + 52.0F, bottom);
		}
		this.pageFooter(ui, x0, x1, pane.y() + pane.h() - 56.0F);
		this.overlays(ui);
	}

	private String pageLabel(Section each) {
		return each == Section.LIBRARY ? JelloText.t("jellohub.everything", "Everything")
				: each == Section.MUSIC ? JelloText.t("jellohub.songs", "Songs") : each.label();
	}

	private float textButton(Ui ui, Object id, String label, float x, float y, Runnable action) {
		float w = ui.width(label, 15.0F, Ui.Weight.LIGHT) + 18.0F;
		int ink = ui.hovered(id) ? AiLook.ink() : AiLook.muted();
		ui.mid(label, x, y + 18.0F, 15.0F, ink);
		ui.icon(Icons.DOWN, x + w - 12.0F, y + 12.5F, 11.0F, ink);
		ui.click(id, x - 6.0F, y, w + 10.0F, 36.0F, action);
		return w;
	}

	/** One time range, one server and one tag at most; picking what is on turns it off. */
	private List<Ui6MenuItem> filterRows() {
		List<Ui6MenuItem> rows = new ArrayList<>();
		for (int i = 0; i < ranges().length; i++) {
			int each = i;
			rows.add(this.row((this.range == i ? "\u2713 " : "") + ranges()[i], () -> {
				this.range = each;
				this.scroll = 0.0F;
			}));
		}
		for (String each : this.servers().stream().limit(6).toList()) {
			boolean on = each.equals(this.server);
			rows.add(this.row((on ? "\u2713 " : "") + each, () -> {
				this.server = on ? null : each;
				this.scroll = 0.0F;
			}));
		}
		for (String each : this.topTags()) {
			boolean on = each.equals(this.tag);
			rows.add(this.row((on ? "\u2713 " : "") + "#" + each, () -> {
				this.tag = on ? null : each;
				this.scroll = 0.0F;
			}));
		}
		return rows;
	}

	/** The pictures, four across; sorted by time they stand under their day. */
	private void days(Ui ui, float x0, float x1, float top, float bottom) {
		this.filter();
		if (this.shown.isEmpty()) {
			this.emptyText(ui, x0, x1, top, bottom);
			return;
		}
		int columns = Math.max(2, Math.round((x1 - x0) / 370.0F));
		float w = (x1 - x0 - (columns - 1) * 16.0F) / columns;
		float thumb = w * 9.0F / 16.0F;
		boolean byDay = this.sort <= 1;
		boolean tags = this.shown.stream().anyMatch(item -> !item.tags.isEmpty());
		float row = thumb + (tags ? 92.0F : 66.0F);
		ui.scroll("grid", x0, top, x1 - x0, bottom - top, d -> this.scroll -= d * 60.0F);
		ui.clip(x0 - 4.0F, top, x1 - x0 + 8.0F, bottom - top, () -> {
			float y = top - this.scroll;
			String day = null;
			int column = 0;
			for (Library.Item item : this.shown) {
				String own = byDay ? this.day(item.createdAt) : "";
				if (!own.equals(day)) {
					if (day != null) {
						y += row;
					}
					if (byDay) {
						ui.text(own.toUpperCase(Locale.ROOT), x0, y + 6.0F, 12.5F, AiLook.faint());
						y += 30.0F;
					}
					day = own;
					column = 0;
				} else if (column == columns) {
					column = 0;
					y += row;
				}
				float x = x0 + column * (w + 16.0F);
				if (y + row >= top && y <= bottom) {
					this.card(ui, item, x, y, w, thumb, false);
					this.cards.add(new Card(item, x, Math.max(y, top), w, Math.min(y + row, bottom) - Math.max(y, top)));
				}
				column++;
			}
			this.contentHeight = y + row + this.scroll - top;
		});
		this.scroll = Math.max(0.0F, Math.min(Math.max(0.0F, this.contentHeight - (bottom - top)), this.scroll));
	}

	private String day(long at) {
		LocalDate day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate();
		return day.equals(LocalDate.now().minusDays(1)) ? JelloText.t("studio.library.yesterday", "Yesterday") : date(at);
	}

	private void pageFooter(Ui ui, float x0, float x1, float y) {
		ui.round(x0, y, x1 - x0, 52.0F, 14.0F, AiLook.tile());
		float cy = y + 26.0F;
		float right = x1 - 18.0F;
		String used = JelloText.t("studio.library.ofBudget", "{0} of 10 GB", BufferHud.megabytes(Library.totalBytes(this.items)));
		ui.right(used, right, cy, 15.0F, AiLook.muted(), Ui.Weight.LIGHT);
		right -= ui.width(used, 15.0F, Ui.Weight.LIGHT) + 24.0F;
		String clean = JelloText.t("jellohub.cleanUp", "Clean up");
		float cw = ui.width(clean, 15.0F, Ui.Weight.LIGHT);
		ui.mid(clean, right - cw, cy, 15.0F, ui.hovered("clean") ? AiLook.ink() : AiLook.accent());
		ui.click("clean", right - cw - 8.0F, y + 8.0F, cw + 16.0F, 36.0F, this::askCleanUp);
		right -= cw + 24.0F;
		String settings = JelloText.t("studio.library.replaySettings", "Replay settings");
		float sw = ui.width(settings, 15.0F, Ui.Weight.LIGHT);
		ui.mid(settings, right - sw, cy, 15.0F, ui.hovered("settings") ? AiLook.ink() : AiLook.accent());
		ui.click("settings", right - sw - 8.0F, y + 8.0F, sw + 16.0F, 36.0F, StudioEntry::openSettings);

		StudioPrefs prefs = StudioPrefs.get();
		float at = x0 + 18.0F;
		if (this.note != null && System.currentTimeMillis() < this.noteUntil) {
			ui.mid(this.note, at, cy, 15.0F, AiLook.ink(), Ui.Weight.MEDIUM);
			return;
		}
		ui.circle(at + 5.0F, cy, 5.0F, prefs.buffer ? Ui.accent() : AiLook.track());
		at += 22.0F;
		if (!prefs.buffer) {
			ui.mid(JelloText.t("studio.library.replayBufferOff", "Replay buffer off"), at, cy, 15.0F, AiLook.ink(), Ui.Weight.MEDIUM);
			return;
		}
		at += ui.mid(JelloText.t("jellohub.savingLast", "Saving the last {0}", BufferHud.seconds(prefs.bufferSeconds)), at, cy, 15.0F, AiLook.ink(), Ui.Weight.MEDIUM) + 14.0F;
		at += ui.mid(JelloText.t("studio.library.press", "Press"), at, cy, 15.0F, AiLook.muted()) + 10.0F;
		at += ui.keycap(at, y + 12.0F, StudioEntry.saveKeyName()) + 10.0F;
		ui.mid(JelloText.t("jellohub.toKeepIt", "to keep it"), at, cy, 15.0F, AiLook.muted());
	}

	private void openImport() {
		StudioPaths.ensure();
		Blaze3D.openPath(this.section == Section.MUSIC ? StudioPaths.music() : StudioPaths.replays());
		this.say(JelloText.t("studio.library.dropSreplayOrMusicFiles", "Drop .sreplay or music files into this folder, or onto this window"));
	}

	private void emptyText(Ui ui, float x0, float x1, float top, float bottom) {
		String text = this.loading ? JelloText.t("studio.library.readingTheLibrary", "Reading the library") : this.items.isEmpty()
				? JelloText.t("studio.library.nothingYet", "Nothing here yet. Press {0} in game to keep the last minute.", StudioEntry.saveKeyName())
				: JelloText.t("studio.library.nothingMatchesTheseFilters", "Nothing matches these filters.");
		ui.center(text, (x0 + x1) / 2.0F, (top + bottom) / 2.0F, 15.0F, StudioStyle.muted(), Ui.Weight.LIGHT);
	}

	// ---- sidebar and header ----

	private void sidebar(Ui ui, float x, float y, float h) {
		ui.clip(x, y, 220.0F, h, () -> ui.round(x, y, 240.0F, h, 14.0F, StudioStyle.panel()));
		float at = y + 22.0F;
		for (Section each : Section.values()) {
			boolean on = each == this.section;
			Object id = "section:" + each;
			if (on) {
				ui.rect(x, at, 220.0F, 44.0F, Ui.accent());
			} else if (ui.hovered(id)) {
				ui.rect(x, at, 220.0F, 44.0F, StudioStyle.track());
			}
			int ink = on ? StudioStyle.onAccent() : StudioStyle.ink();
			ui.icon(each.icon, x + 24.0F, at + 14.0F, 17.0F, ink);
			ui.mid(each.label(), x + 54.0F, at + 22.0F, 17.0F, ink);
			ui.right(String.valueOf(this.count(each)), x + 196.0F, at + 22.0F, 13.0F, on ? StudioStyle.onAccent() : StudioStyle.faint(), Ui.Weight.LIGHT);
			ui.click(id, x, at, 220.0F, 44.0F, () -> {
				this.section = each;
				this.scroll = 0.0F;
			});
			at += 44.0F;
		}

		long used = Library.totalBytes(this.items);
		float base = y + h - 92.0F;
		ui.text(JelloText.t("studio.library.storage", "Storage"), x + 24.0F, base, 13.0F, StudioStyle.ink());
		ui.right(JelloText.t("studio.library.ofBudget", "{0} of 10 GB", BufferHud.megabytes(used)), x + 196.0F, base + 8.0F, 13.0F, StudioStyle.muted(), Ui.Weight.LIGHT);
		ui.round(x + 24.0F, base + 22.0F, 172.0F, 6.0F, 3.0F, StudioStyle.track());
		ui.round(x + 24.0F, base + 22.0F, Math.max(6.0F, 172.0F * Math.min(1.0F, used / (float) BUDGET)), 6.0F, 3.0F, Ui.accent());
		ui.text(JelloText.t("studio.library.cleanUpOldReplaysAnd", "Clean up old replays and"), x + 24.0F, base + 38.0F, 12.0F, ui.hovered("clean") ? StudioStyle.link() : StudioStyle.muted());
		ui.text(JelloText.t("studio.library.exportsInOneClick", "exports in one click."), x + 24.0F, base + 55.0F, 12.0F, ui.hovered("clean") ? StudioStyle.link() : StudioStyle.muted());
		ui.click("clean", x + 24.0F, base + 36.0F, 172.0F, 36.0F, this::askCleanUp);
	}

	private int count(Section each) {
		if (each == Section.MUSIC) {
			return this.music.size();
		}
		if (each.kind == null) {
			return this.items.size();
		}
		int n = 0;
		for (Library.Item item : this.items) {
			if (item.kind == each.kind) {
				n++;
			}
		}
		return n;
	}

	private void header(Ui ui, float x0, float x1, float cardY) {
		ui.text(this.section.label(), x0, cardY + 24.0F, 30.0F, StudioStyle.ink());
		String sub = this.section == Section.MUSIC ? JelloText.t("studio.library.songsYouCanPutUnder", "Songs you can put under a video. Drop audio files onto this window to add them.")
				: JelloText.t("studio.library.replaysAndClipsYouSaved", "Replays and clips you saved, projects you are editing, and the videos you exported.");
		ui.text(sub, x0, cardY + 66.0F, 14.0F, StudioStyle.muted());

		float newX = x1 - 136.0F;
		this.iconButton(ui, "new", Icons.PLUS, JelloText.t("studio.library.newProject", "New project"), newX, cardY + 45.0F, 136.0F, true, () -> {
			this.picking = true;
			this.pickerScroll = 0.0F;
		});
		float importX = newX - 109.0F;
		this.iconButton(ui, "import", Icons.FOLDER, JelloText.t("studio.library.import", "Import"), importX, cardY + 45.0F, 99.0F, false, this::openImport);
		if (this.section != Section.MUSIC) {
			float searchX = importX - 210.0F;
			ui.search("search", searchX, cardY + 45.0F, 200.0F, 36.0F, this.query, JelloText.t("studio.library.searchClipsAndTags", "Search clips and tags"), false, value -> {
				this.query = value;
				this.scroll = 0.0F;
			});
		}
	}

	private void iconButton(Ui ui, Object id, Icons icon, String label, float x, float y, float w, boolean primary, Runnable action) {
		boolean hover = ui.hovered(id);
		if (primary) {
			ui.shadow(x, y, w, 36.0F, 18.0F, "accent");
			ui.round(x, y, w, 36.0F, 18.0F, Ui.mix(Ui.accent(), StudioStyle.darkBack(), this.inHub() ? hover ? 0.08F : 0.0F : hover ? 0.12F : 0.28F));
		} else {
			ui.box(x, y, w, 36.0F, 18.0F, hover ? StudioStyle.panel() : StudioStyle.surface(), 1.0F, StudioStyle.track());
		}
		int ink = primary ? StudioStyle.onAccent() : StudioStyle.ink();
		float total = 14.0F + 8.0F + ui.width(label, 14.0F, Ui.Weight.MEDIUM);
		float at = x + (w - total) / 2.0F;
		ui.icon(icon, at, y + 11.0F, 14.0F, ink);
		ui.mid(label, at + 22.0F, y + 18.0F, 14.0F, ink, Ui.Weight.MEDIUM);
		ui.click(id, x, y, w, 36.0F, action);
	}

	private void filters(Ui ui, float x0, float x1, float y) {
		String[] labels = new String[5];
		Section[] sections = {Section.LIBRARY, Section.REPLAYS, Section.CLIPS, Section.PROJECTS, Section.EXPORTS};
		float total = 4.0F;
		float[] widths = new float[sections.length];
		for (int i = 0; i < sections.length; i++) {
			labels[i] = (i == 0 ? JelloText.t("studio.library.all", "All") : sections[i].label()) + " " + this.count(sections[i]);
			widths[i] = ui.width(labels[i], 13.0F, Ui.Weight.MEDIUM) + 24.0F;
			total += widths[i];
		}
		ui.round(x0, y, total, 32.0F, 16.0F, StudioStyle.panel());
		float at = x0 + 2.0F;
		for (int i = 0; i < sections.length; i++) {
			boolean on = this.section == sections[i];
			Object id = "kind:" + i;
			if (on) {
				ui.shadow(at, y + 2.0F, widths[i], 28.0F, 14.0F, "knob");
				ui.round(at, y + 2.0F, widths[i], 28.0F, 14.0F, StudioStyle.surface());
			}
			ui.center(labels[i], at + widths[i] / 2.0F, y + 16.0F, 13.0F, on || ui.hovered(id) ? StudioStyle.ink() : StudioStyle.muted(),
					on ? Ui.Weight.MEDIUM : Ui.Weight.LIGHT);
			Section target = sections[i];
			ui.click(id, at, y, widths[i], 32.0F, () -> {
				this.section = target;
				this.scroll = 0.0F;
			});
			at += widths[i];
		}

		at += 12.0F;
		List<String> servers = this.servers();
		at += this.dropdown(ui, "server", at, y, JelloText.t("studio.library.serverFilter", "Server  {0}", this.server == null ? JelloText.t("studio.library.all", "All") : ui.fit(this.server, 13.0F, Ui.Weight.LIGHT, 110.0F)), () -> {
			int next = this.server == null ? 0 : servers.indexOf(this.server) + 1;
			this.server = next >= servers.size() ? null : servers.get(next);
			this.scroll = 0.0F;
		}) + 10.0F;
		at += this.dropdown(ui, "range", at, y, ranges()[this.range], () -> {
			this.range = (this.range + 1) % ranges().length;
			this.scroll = 0.0F;
		}) + 24.0F;

		float sortWidth = ui.width(sorts()[this.sort], 13.0F, Ui.Weight.LIGHT) + 22.0F;
		float limit = x1 - sortWidth - 16.0F;
		for (String each : this.topTags()) {
			String label = "#" + each;
			float w = ui.width(label, 13.0F, Ui.Weight.LIGHT) + 22.0F;
			if (at + w > limit) {
				break;
			}
			boolean on = each.equals(this.tag);
			Object id = "tag:" + each;
			ui.round(at, y + 2.0F, w, 28.0F, 14.0F, on ? Ui.accent() : ui.hovered(id) ? StudioStyle.track() : StudioStyle.panel());
			ui.center(label, at + w / 2.0F, y + 16.0F, 13.0F, on ? StudioStyle.onAccent() : StudioStyle.ink(), on ? Ui.Weight.MEDIUM : Ui.Weight.LIGHT);
			ui.click(id, at, y + 2.0F, w, 28.0F, () -> {
				this.tag = on ? null : each;
				this.scroll = 0.0F;
			});
			at += w + 10.0F;
		}
		ui.mid(sorts()[this.sort], x1 - sortWidth, y + 16.0F, 13.0F, ui.hovered("sort") ? StudioStyle.ink() : StudioStyle.muted());
		ui.icon(Icons.DOWN, x1 - 12.0F, y + 11.0F, 11.0F, StudioStyle.muted());
		ui.click("sort", x1 - sortWidth, y, sortWidth, 32.0F, () -> this.sort = (this.sort + 1) % sorts().length);
	}

	private float dropdown(Ui ui, Object id, float x, float y, String label, Runnable action) {
		float w = ui.width(label, 13.0F, Ui.Weight.LIGHT) + 42.0F;
		ui.box(x, y, w, 32.0F, 16.0F, ui.hovered(id) ? StudioStyle.panel() : StudioStyle.surface(), 1.0F, StudioStyle.track());
		ui.mid(label, x + 14.0F, y + 16.0F, 13.0F, StudioStyle.ink());
		ui.icon(Icons.DOWN, x + w - 22.0F, y + 11.0F, 11.0F, StudioStyle.muted());
		ui.click(id, x, y, w, 32.0F, action);
		return w;
	}

	private List<String> servers() {
		List<String> out = new ArrayList<>();
		for (Library.Item item : this.items) {
			if (!item.server.isEmpty() && !out.contains(item.server)) {
				out.add(item.server);
			}
		}
		return out;
	}

	private List<String> topTags() {
		Map<String, Integer> counts = new LinkedHashMap<>();
		for (Library.Item item : this.items) {
			for (String each : item.tags) {
				counts.merge(each, 1, Integer::sum);
			}
		}
		List<String> out = new ArrayList<>(counts.keySet());
		out.sort(Comparator.comparingInt((String t) -> counts.get(t)).reversed());
		if (this.tag != null) {
			out.remove(this.tag);
			out.add(0, this.tag);
		}
		return out.subList(0, Math.min(4, out.size()));
	}

	// ---- grid ----

	private void filter() {
		this.shown.clear();
		long now = System.currentTimeMillis();
		String needle = this.query.trim().toLowerCase(Locale.ROOT).replace("#", "");
		for (Library.Item item : this.items) {
			if (this.section.kind != null && item.kind != this.section.kind) {
				continue;
			}
			if (this.server != null && !this.server.equals(item.server)) {
				continue;
			}
			if (this.range > 0 && now - item.createdAt > RANGE_MS[this.range]) {
				continue;
			}
			if (this.tag != null && !item.tags.contains(this.tag)) {
				continue;
			}
			if (!needle.isEmpty() && !(item.title + " " + item.server + " " + String.join(" ", item.tags))
					.toLowerCase(Locale.ROOT).contains(needle)) {
				continue;
			}
			this.shown.add(item);
		}
		Comparator<Library.Item> order = switch (this.sort) {
			case 1 -> Comparator.comparingLong(i -> i.createdAt);
			case 2 -> Comparator.comparingInt((Library.Item i) -> i.durationMs).reversed();
			case 3 -> Comparator.comparingLong((Library.Item i) -> i.size).reversed();
			case 4 -> Comparator.comparing(i -> i.title, String.CASE_INSENSITIVE_ORDER);
			default -> Comparator.comparingLong((Library.Item i) -> i.createdAt).reversed();
		};
		this.shown.sort(order);
	}

	private void grid(Ui ui, float x0, float x1, float top, float bottom) {
		this.filter();
		if (this.shown.isEmpty()) {
			this.emptyText(ui, x0, x1, top, bottom);
			return;
		}
		int columns = Math.max(2, (int) ((x1 - x0 + 16.0F) / 264.0F));
		float w = (x1 - x0 - (columns - 1) * 16.0F) / columns;
		float thumb = w * 140.0F / 248.0F;
		float row = thumb + 93.0F;
		int rows = (this.shown.size() + columns - 1) / columns;
		this.contentHeight = rows * row;
		float max = Math.max(0.0F, this.contentHeight - (bottom - top) + 8.0F);
		this.scroll = Math.max(0.0F, Math.min(max, this.scroll));
		ui.scroll("grid", x0, top, x1 - x0, bottom - top, d -> this.scroll -= d * 60.0F);
		Library.Item latest = null;
		for (Library.Item item : this.items) {
			if (item.kind == Library.Kind.PROJECT) {
				latest = item;
				break;
			}
		}
		Library.Item highlighted = latest;
		ui.clip(x0 - 4.0F, top - 4.0F, x1 - x0 + 8.0F, bottom - top + 4.0F, () -> {
			for (int i = 0; i < this.shown.size(); i++) {
				float x = x0 + (i % columns) * (w + 16.0F);
				float y = top + (i / columns) * row - this.scroll;
				if (y + row < top || y > bottom) {
					continue;
				}
				Library.Item item = this.shown.get(i);
				this.card(ui, item, x, y, w, thumb, item == highlighted);
				this.cards.add(new Card(item, x, Math.max(y, top), w, Math.min(y + thumb + 86.0F, bottom) - Math.max(y, top)));
			}
		});
		if (max > 0.0F && this.scroll < max - 1.0F) {
			// The fade over the last visible row.
			for (int i = 0; i < 6; i++) {
				ui.rect(x0 - 4.0F, bottom - 30.0F + i * 5.0F, x1 - x0 + 8.0F, 5.0F, Ui.alpha(StudioStyle.surface(), (i + 1) / 6.5F));
			}
		}
	}

	private Path posterOf(Library.Item item) {
		if (item.kind == Library.Kind.PROJECT && item.project != null && !item.project.clips.isEmpty()) {
			Path own = item.poster();
			return Files.isRegularFile(own) ? own : Library.posterFor(item.project.clips.get(0).replay);
		}
		return item.poster();
	}

	private void card(Ui ui, Library.Item item, float x, float y, float w, float h, boolean highlighted) {
		Object id = "card:" + item.id;
		Object openId = id + ":open";
		Object folderId = id + ":folder";
		boolean hover = ui.hovered(id) || ui.hovered(openId) || ui.hovered(folderId);
		ui.click(id, x, y, w, h + 86.0F, () -> this.open(item));

		Ui6Texture picture = this.pictures.get(this.posterOf(item));
		List<Ui6Texture> strip = hover && item.kind != Library.Kind.PROJECT ? this.pictures.strip(Library.stripFor(item.id)) : List.of();
		float along = Math.max(0.0F, Math.min(0.999F, (ui.pointerX() - x) / w));
		if (!strip.isEmpty()) {
			ui.image(strip.get((int) (along * strip.size())), x, y, w, h, 10.0F);
		} else if (picture != null) {
			ui.image(picture, x, y, w, h, 10.0F);
		} else {
			ui.round(x, y, w, h, 10.0F, StudioStyle.darkField());
			ui.icon(item.kind == Library.Kind.EXPORT ? Icons.VIDEO : Icons.FILM, x + w / 2.0F - 14.0F, y + h / 2.0F - 14.0F, 28.0F, Ui.alpha(StudioStyle.tagInk(), 0.4F));
		}
		if (hover) {
			ui.round(x, y, w, h, 10.0F, StudioStyle.shade(0.3F));
		}

		String kind = switch (item.kind) {
			case REPLAY -> JelloText.t("studio.library.replay", "Replay");
			case CLIP -> JelloText.t("studio.library.clip", "Clip");
			case PROJECT -> JelloText.t("studio.library.project", "Project");
			case EXPORT -> JelloText.t("studio.library.export", "Export");
		};
		Icons icon = switch (item.kind) {
			case REPLAY -> Icons.CLOCK;
			case CLIP -> Icons.SCISSORS;
			case PROJECT -> Icons.FILM;
			case EXPORT -> Icons.IMPORT;
		};
		float kw = ui.width(kind, 11.0F, Ui.Weight.MEDIUM) + 32.0F;
		ui.round(x + 8.0F, y + 8.0F, kw, 22.0F, 11.0F, StudioStyle.tag(0.7F));
		ui.icon(icon, x + 16.0F, y + 13.5F, 11.0F, StudioStyle.tagInk());
		ui.mid(kind, x + 32.0F, y + 19.0F, 11.0F, StudioStyle.tagInk(), Ui.Weight.MEDIUM);

		long age = System.currentTimeMillis() - item.createdAt;
		if (item.recording) {
			this.rightBadge(ui, JelloText.t("studio.library.recording", "Recording"), x + w - 8.0F, y + 9.0F, StudioStyle.danger());
		} else if (hover) {
			ui.round(x + w - 36.0F, y + 8.0F, 28.0F, 28.0F, 14.0F, ui.hovered(folderId) ? Ui.accent() : StudioStyle.tag(0.7F));
			ui.icon(Icons.FOLDER, x + w - 29.0F, y + 15.0F, 14.0F, StudioStyle.tagInk());
			ui.click(folderId, x + w - 36.0F, y + 8.0F, 28.0F, 28.0F, () -> Blaze3D.openPath(item.file.getParent()));
		} else if (age < 3_600_000L && item.kind != Library.Kind.PROJECT) {
			this.rightBadge(ui, JelloText.t("studio.library.newAgo", "New · {0} min ago", Math.max(1, age / 60_000L)), x + w - 8.0F, y + 9.0F, Ui.accent());
		} else if (item.favourite) {
			ui.icon(Icons.HEART_FULL, x + w - 26.0F, y + 11.0F, 15.0F, StudioStyle.tagInk());
		}

		if (item.durationMs > 0) {
			String time = hover && !strip.isEmpty()
					? clock((int) (along * item.durationMs)) + " / " + clock(item.durationMs) : clock(item.durationMs);
			float tw = ui.width(time, 11.0F, Ui.Weight.MEDIUM) + 14.0F;
			ui.round(x + w - 8.0F - tw, y + h - 28.0F, tw, 20.0F, 6.0F, StudioStyle.tag(0.7F));
			ui.center(time, x + w - 8.0F - tw / 2.0F, y + h - 18.0F, 11.0F, StudioStyle.tagInk(), Ui.Weight.MEDIUM);
		}
		if (hover) {
			ui.circle(x + w / 2.0F, y + h / 2.0F, 22.0F, Ui.alpha(StudioStyle.surface(), 0.92F));
			ui.icon(Icons.PLAY, x + w / 2.0F - 8.0F, y + h / 2.0F - 9.0F, 18.0F, StudioStyle.ink());
			String action = item.kind == Library.Kind.EXPORT ? JelloText.t("studio.library.playVideo", "Play video") : JelloText.t("studio.library.openInStudio", "Open in Studio");
			float aw = ui.width(action, 12.0F, Ui.Weight.MEDIUM) + 40.0F;
			ui.round(x + 8.0F, y + h - 34.0F, aw, 26.0F, 13.0F, Ui.accent());
			ui.icon(Icons.FILM, x + 18.0F, y + h - 27.5F, 12.0F, StudioStyle.darkInkOnAccent());
			ui.mid(action, x + 35.0F, y + h - 21.0F, 12.0F, StudioStyle.darkInkOnAccent(), Ui.Weight.MEDIUM);
			ui.click(openId, x + 8.0F, y + h - 34.0F, aw, 26.0F, () -> this.open(item));
			if (!strip.isEmpty()) {
				ui.rect(x + 10.0F, y + h - 3.0F, (w - 20.0F) * along, 3.0F, Ui.accent());
			}
		} else if (item.hasMusic()) {
			ui.round(x + 8.0F, y + h - 30.0F, 24.0F, 22.0F, 11.0F, StudioStyle.tag(0.7F));
			ui.icon(Icons.MUSIC, x + 14.0F, y + h - 25.0F, 12.0F, StudioStyle.tagInk());
		}
		if (highlighted) {
			ui.box(x - 1.0F, y - 1.0F, w + 2.0F, h + 2.0F, 11.0F, 0, 2.5F, Ui.accent());
		}

		ui.text(ui.fit(item.title, 15.0F, Ui.Weight.MEDIUM, w), x, y + h + 10.0F, 15.0F, StudioStyle.ink(), Ui.Weight.MEDIUM);
		ui.text(ui.fit(subtitle(item), 12.0F, Ui.Weight.LIGHT, w), x, y + h + 31.0F, 12.0F, item.broken ? StudioStyle.danger() : StudioStyle.muted());
		float at = x;
		for (String each : item.tags) {
			String label = "#" + each;
			float tw = ui.width(label, 11.0F, Ui.Weight.LIGHT) + 16.0F;
			if (at + tw > x + w) {
				break;
			}
			ui.round(at, y + h + 54.0F, tw, 20.0F, 10.0F, StudioStyle.panel());
			ui.center(label, at + tw / 2.0F, y + h + 64.0F, 11.0F, StudioStyle.muted(), Ui.Weight.LIGHT);
			at += tw + 6.0F;
		}
	}

	private void rightBadge(Ui ui, String label, float right, float y, int fill) {
		float w = ui.width(label, 11.0F, Ui.Weight.MEDIUM) + 16.0F;
		ui.round(right - w, y, w, 20.0F, 10.0F, fill);
		ui.center(label, right - w / 2.0F, y + 10.0F, 11.0F, StudioStyle.darkInkOnAccent(), Ui.Weight.MEDIUM);
	}

	static String clock(int ms) {
		int s = Math.round(ms / 1000.0F);
		return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
	}

	private static String date(long at) {
		LocalDate day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate();
		return day.equals(LocalDate.now()) ? JelloText.t("studio.library.today", "Today") : JelloNumbers.dayMonth(day);
	}

	private static String subtitle(Library.Item item) {
		if (item.broken) {
			return JelloText.t("studio.library.thisFileCannotBeRead", "This file cannot be read");
		}
		if (item.kind == Library.Kind.EXPORT) {
			StringBuilder out = new StringBuilder();
			String name = item.file.getFileName().toString();
			out.append(Files.isDirectory(item.file) ? JelloText.t("studio.library.pngFrames", "PNG frames") : name.substring(name.lastIndexOf('.') + 1).toUpperCase(Locale.ROOT));
			if (item.height > 0) {
				out.append(" · ").append(item.height >= 2160 ? "4K" : item.height + "p").append(" · ").append(item.fps).append(" fps");
			}
			return out.append(" · ").append(date(item.createdAt)).append(" · ").append(BufferHud.megabytes(item.size)).toString();
		}
		return (item.server.isEmpty() ? JelloText.t("studio.library.replay", "Replay") : item.server) + " · " + date(item.createdAt);
	}

	private void open(Library.Item item) {
		if (item.broken) {
			this.say(JelloText.t("studio.library.thisFileCannotBeRead", "This file cannot be read"));
		} else if (item.recording) {
			this.say(JelloText.t("studio.library.stillBeingRecorded", "Still being recorded"));
		} else {
			StudioEntry.openItem(item);
		}
	}

	// ---- music ----

	private void musicList(Ui ui, float x0, float x1, float top, float bottom) {
		if (this.music.isEmpty()) {
			ui.center(JelloText.t("studio.library.noSongsYetPressImport", "No songs yet. Press Import, or drop audio files onto this window."), (x0 + x1) / 2.0F, (top + bottom) / 2.0F,
					15.0F, StudioStyle.muted(), Ui.Weight.LIGHT);
			return;
		}
		float max = Math.max(0.0F, this.music.size() * 52.0F - (bottom - top));
		this.scroll = Math.max(0.0F, Math.min(max, this.scroll));
		ui.scroll("songs", x0, top, x1 - x0, bottom - top, d -> this.scroll -= d * 52.0F);
		ui.clip(x0, top, x1 - x0, bottom - top, () -> {
			float y = top - this.scroll;
			for (Path song : this.music) {
				String name = song.getFileName().toString();
				ui.round(x0, y + 8.0F, 36.0F, 36.0F, 8.0F, StudioStyle.panel());
				ui.icon(Icons.MUSIC, x0 + 10.0F, y + 18.0F, 16.0F, Ui.accent());
				ui.mid(name.substring(0, name.lastIndexOf('.')), x0 + 50.0F, y + 26.0F, 15.0F, StudioStyle.ink(), Ui.Weight.MEDIUM);
				long size = 0L;
				try {
					size = Files.size(song);
				} catch (IOException ignored) {
					// Shown as 0.
				}
				ui.right(BufferHud.megabytes(size), x1 - 50.0F, y + 26.0F, 13.0F, StudioStyle.muted(), Ui.Weight.LIGHT);
				Object id = "delete:" + name;
				ui.icon(Icons.TRASH, x1 - 30.0F, y + 18.0F, 16.0F, ui.hovered(id) ? StudioStyle.danger() : StudioStyle.faint());
				ui.click(id, x1 - 36.0F, y + 12.0F, 28.0F, 28.0F, () -> this.confirm(JelloText.t("studio.library.deleteSong", "Delete the song “{0}”?", name), () -> {
					try {
						Files.deleteIfExists(song);
					} catch (IOException e) {
						this.say(JelloText.t("studio.library.couldNotDeleteIt", "Could not delete it"));
					}
					this.refresh();
				}));
				ui.rect(x0, y + 51.0F, x1 - x0, 1.0F, StudioStyle.field());
				y += 52.0F;
			}
		});
	}

	// ---- footer ----

	private void footer(Ui ui, float x0, float x1, float y) {
		ui.round(x0, y, x1 - x0, 44.0F, 12.0F, StudioStyle.panel());
		StudioPrefs prefs = StudioPrefs.get();
		float cy = y + 22.0F;
		if (this.note != null && System.currentTimeMillis() < this.noteUntil) {
			ui.mid(this.note, x0 + 16.0F, cy, 13.0F, StudioStyle.ink(), Ui.Weight.MEDIUM);
			return;
		}
		ui.circle(x0 + 20.0F, cy, 4.5F, prefs.buffer ? Ui.accent() : StudioStyle.track());
		float at = x0 + 33.0F;
		at += ui.mid(prefs.buffer ? JelloText.t("studio.library.bufferOn", "Replay buffer on · {0}", BufferHud.seconds(prefs.bufferSeconds)) : JelloText.t("studio.library.replayBufferOff", "Replay buffer off"),
				at, cy, 13.0F, StudioStyle.ink(), Ui.Weight.MEDIUM) + 14.0F;
		if (prefs.buffer) {
			at += ui.mid(JelloText.t("studio.library.press", "Press"), at, cy, 13.0F, StudioStyle.muted()) + 12.0F;
			at += ui.keycap(at, y + 8.0F, StudioEntry.saveKeyName()) + 12.0F;
			ui.mid(JelloText.t("studio.library.saveLast", "in game to save the last {0}", prefs.bufferSeconds == 60 ? JelloText.t("studio.library.minute", "minute") : BufferHud.seconds(prefs.bufferSeconds)),
					at, cy, 13.0F, StudioStyle.muted());
		}
		float w = ui.width(JelloText.t("studio.library.replaySettings", "Replay settings"), 13.0F, Ui.Weight.MEDIUM);
		ui.mid(JelloText.t("studio.library.replaySettings", "Replay settings"), x1 - w - 34.0F, cy, 13.0F, ui.hovered("settings") ? StudioStyle.ink() : StudioStyle.link(), Ui.Weight.MEDIUM);
		ui.icon(Icons.FORWARD, x1 - 28.0F, cy - 6.0F, 12.0F, StudioStyle.link());
		ui.click("settings", x1 - w - 40.0F, y + 8.0F, w + 34.0F, 28.0F, StudioEntry::openSettings);
	}

	private void say(String text) {
		this.note = text;
		this.noteUntil = System.currentTimeMillis() + 4000L;
	}

	// ---- menu and dialogs ----

	@Override
	protected boolean otherButton(MouseButtonEvent event, float x, float y) {
		if (event.button() != InputConstants.MOUSE_BUTTON_RIGHT || this.dialogOpen()) {
			return true;
		}
		for (Card card : this.cards) {
			if (x >= card.x() && y >= card.y() && x < card.x() + card.w() && y < card.y() + card.h()) {
				this.openMenu(card.item(), x, y);
				break;
			}
		}
		return true;
	}

	private void openMenu(Library.Item item, float x, float y) {
		List<Ui6MenuItem> rows = new ArrayList<>();
		rows.add(this.row(item.kind == Library.Kind.EXPORT ? JelloText.t("studio.library.playVideo", "Play video") : JelloText.t("studio.library.openInStudio", "Open in Studio"), () -> this.open(item)));
		rows.add(this.row(JelloText.t("studio.library.rename", "Rename"), () -> this.edit(item, false)));
		rows.add(this.row(JelloText.t("studio.library.editTags", "Edit tags"), () -> this.edit(item, true)));
		rows.add(this.row(item.favourite ? JelloText.t("studio.library.removeFromFavourites", "Remove from favourites") : JelloText.t("studio.library.addToFavourites", "Add to favourites"), () -> {
			Library.setFavourite(item, !item.favourite);
			this.refresh();
		}));
		rows.add(this.row(JelloText.t("studio.library.showInFolder", "Show in folder"), () -> Blaze3D.openPath(item.file.getParent())));
		if (!item.recording) {
			rows.add(this.row(JelloText.t("studio.library.delete", "Delete"), () -> this.confirm(JelloText.t("studio.library.deleteItem", "Delete “{0}”? This cannot be undone.", item.title), () -> {
				try {
					this.pictures.forget(item.poster());
					Library.delete(item);
				} catch (IOException e) {
					this.say(JelloText.t("studio.library.deleteFailedWhy", "Could not delete it: {0}", e.getClass().getSimpleName()));
				}
				this.refresh();
			})).asDanger());
		}
		Ui.menu(this, x, y, rows);
	}

	/** A menu row whose action waits until the frame is out: it may release pictures that frame still draws. */
	private Ui6MenuItem row(String label, Runnable action) {
		return Ui6MenuItem.of(label, () -> Ui.afterFrame(this, action));
	}

	private void edit(Library.Item item, boolean tags) {
		this.renaming = item;
		this.editingTags = tags;
		this.entry = tags ? String.join(" ", item.tags) : item.title;
		this.focusField("entry", this.entry, true, value -> this.entry = value);
	}

	private void commitEdit() {
		Library.Item item = this.renaming;
		this.renaming = null;
		this.blur();
		if (item == null) {
			return;
		}
		if (this.editingTags) {
			List<String> tags = new ArrayList<>();
			for (String part : this.entry.toLowerCase(Locale.ROOT).split("[\\s,#]+")) {
				if (!part.isEmpty() && !tags.contains(part) && tags.size() < 8) {
					tags.add(part);
				}
			}
			Library.setTags(item, tags);
		} else if (!this.entry.isBlank()) {
			Library.setTitle(item, this.entry.trim());
		}
		this.refresh();
	}

	private void confirm(String text, Runnable action) {
		this.confirmText = text;
		this.confirmed = action;
		this.confirming = true;
	}

	private void askCleanUp() {
		List<Library.Item> old = new ArrayList<>();
		long now = System.currentTimeMillis();
		for (Library.Item item : this.items) {
			boolean replayOrExport = item.kind == Library.Kind.REPLAY || item.kind == Library.Kind.EXPORT;
			if (replayOrExport && !item.favourite && !item.recording && now - item.createdAt > OLD_MS && !this.usedByProject(item)) {
				old.add(item);
			}
		}
		if (old.isEmpty()) {
			this.say(JelloText.t("studio.library.nothingOlderThan30Days", "Nothing older than 30 days to clean up"));
			return;
		}
		this.confirm(JelloText.t("studio.library.cleanConfirm", "Delete {0} replays and exports older than 30 days ({1})? Favourites and replays used by a project stay. This cannot be undone.", old.size(), BufferHud.megabytes(Library.totalBytes(old))), () -> {
			int failed = 0;
			for (Library.Item item : old) {
				try {
					Library.delete(item);
				} catch (IOException e) {
					failed++;
				}
			}
			this.say(failed == 0 ? JelloText.t("studio.library.cleanedUp", "Cleaned up") : JelloText.t("studio.library.someNotDeleted", "{0} could not be deleted", failed));
			this.refresh();
		});
	}

	private boolean usedByProject(Library.Item item) {
		for (Library.Item other : this.items) {
			if (other.project != null) {
				for (var clip : other.project.clips) {
					if (Library.resolve(clip.replay).normalize().equals(item.file.toAbsolutePath().normalize())
							|| clip.replay.equals(item.id)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private boolean dialogOpen() {
		return this.renaming != null || this.confirming || this.picking;
	}

	private void closeDialogs() {
		this.blur();
		this.renaming = null;
		this.confirming = false;
		this.confirmed = null;
		this.picking = false;
	}

	/** All three are drawn every frame, so the one that closes can animate out. */
	private void overlays(Ui ui) {
		ui.dialog("rename", this.renaming != null, 440.0F, 170.0F, this::closeDialogs, (x, y) -> {
			ui.text(this.editingTags ? JelloText.t("studio.library.tags", "Tags") : JelloText.t("studio.library.rename", "Rename"), x + 24.0F, y + 20.0F, 20.0F, StudioStyle.ink());
			ui.field("entry", x + 24.0F, y + 60.0F, 392.0F, 36.0F, this.entry, this.editingTags ? JelloText.t("studio.library.pvpBuildFunny", "pvp build funny") : JelloText.t("studio.library.name", "Name"),
					false, true, value -> this.entry = value);
			ui.button("save", JelloText.t("studio.library.save", "Save"), x + 324.0F, y + 116.0F, 92.0F, 34.0F, Ui.Button.PRIMARY, this::commitEdit);
			ui.button("cancel", JelloText.t("studio.library.cancel", "Cancel"), x + 224.0F, y + 116.0F, 92.0F, 34.0F, Ui.Button.OUTLINE, this::closeDialogs);
		});
		ui.dialog("confirm", this.confirming, 460.0F, 180.0F, this::closeDialogs, (x, y) -> {
			ui.text(JelloText.t("studio.library.areYouSure", "Are you sure?"), x + 24.0F, y + 20.0F, 20.0F, StudioStyle.ink());
			ui.paragraph(this.confirmText == null ? "" : this.confirmText, x + 24.0F, y + 58.0F, 412.0F, 14.0F, 20.0F, StudioStyle.ink());
			ui.button("yes", JelloText.t("studio.library.delete", "Delete"), x + 344.0F, y + 128.0F, 92.0F, 34.0F, Ui.Button.PRIMARY, () -> {
				Runnable action = this.confirmed;
				this.closeDialogs();
				if (action != null) {
					action.run();
				}
			});
			ui.button("no", JelloText.t("studio.library.keep", "Keep"), x + 244.0F, y + 128.0F, 92.0F, 34.0F, Ui.Button.OUTLINE, this::closeDialogs);
		});
		ui.dialog("picker", this.picking, 520.0F, 460.0F, this::closeDialogs, (x, y) -> this.picker(ui, x, y));
	}

	private void picker(Ui ui, float left, float above) {
		List<Library.Item> replays = new ArrayList<>();
		for (Library.Item item : this.items) {
			if ((item.kind == Library.Kind.REPLAY || item.kind == Library.Kind.CLIP) && !item.broken && !item.recording) {
				replays.add(item);
			}
		}
		ui.text(JelloText.t("studio.library.startAProjectFromA", "Start a project from a replay"), left + 24.0F, above + 20.0F, 20.0F, StudioStyle.ink());
		float x = left + 24.0F;
		float top = above + 62.0F;
		if (replays.isEmpty()) {
			ui.paragraph(JelloText.t("studio.library.noReplays", "There are no replays yet. Press {0} in game to keep the last minute.", StudioEntry.saveKeyName()),
					x, top + 20.0F, 470.0F, 14.0F, 20.0F, StudioStyle.muted());
		}
		float max = Math.max(0.0F, replays.size() * 46.0F - 330.0F);
		this.pickerScroll = Math.max(0.0F, Math.min(max, this.pickerScroll));
		ui.scroll("picker", x, top, 472.0F, 330.0F, d -> this.pickerScroll -= d * 46.0F);
		ui.clip(x, top, 472.0F, 330.0F, () -> {
			for (int i = 0; i < replays.size(); i++) {
				Library.Item item = replays.get(i);
				float y = top + i * 46.0F - this.pickerScroll;
				if (y + 46.0F < top || y > top + 330.0F) {
					continue;
				}
				Object id = "pick:" + item.id;
				if (ui.hovered(id)) {
					ui.round(x, y, 472.0F, 44.0F, 8.0F, StudioStyle.panel());
				}
				ui.image(this.pictures.get(item.poster()), x + 6.0F, y + 6.0F, 56.0F, 32.0F, 5.0F);
				ui.mid(ui.fit(item.title, 14.0F, Ui.Weight.MEDIUM, 300.0F), x + 74.0F, y + 15.0F, 14.0F, StudioStyle.ink(), Ui.Weight.MEDIUM);
				ui.mid(subtitle(item), x + 74.0F, y + 32.0F, 12.0F, StudioStyle.muted());
				ui.right(clock(item.durationMs), x + 460.0F, y + 22.0F, 13.0F, StudioStyle.muted(), Ui.Weight.LIGHT);
				ui.click(id, x, y, 472.0F, 44.0F, () -> {
					this.picking = false;
					StudioEntry.editReplay(item.file);
				});
			}
		});
		ui.button("pick-cancel", JelloText.t("studio.library.cancel", "Cancel"), left + 404.0F, above + 408.0F, 92.0F, 34.0F, Ui.Button.OUTLINE, this::closeDialogs);
	}

	// ---- import ----

	@Override
	public void onFilesDrop(List<Path> files) {
		int added = 0;
		StudioPaths.ensure();
		for (Path file : files) {
			String name = file.getFileName().toString();
			Path target = name.toLowerCase(Locale.ROOT).endsWith(".sreplay") ? StudioPaths.replays().resolve(name)
					: isAudio(name) ? StudioPaths.music().resolve(name) : null;
			if (target == null || !Files.isRegularFile(file)) {
				continue;
			}
			try {
				Files.copy(file, target, StandardCopyOption.COPY_ATTRIBUTES);
				added++;
			} catch (java.nio.file.FileAlreadyExistsException e) {
				this.say(JelloText.t("studio.library.alreadyThere", "“{0}” is already there", name));
			} catch (IOException e) {
				this.say(JelloText.t("studio.library.importFailed", "Could not import “{0}”", name));
			}
		}
		if (added > 0) {
			this.say(added == 1 ? JelloText.t("studio.library.importedOneFile", "Imported one file") : JelloText.t("studio.library.importedMany", "Imported {0} files", added));
			this.refresh();
		}
	}
}
