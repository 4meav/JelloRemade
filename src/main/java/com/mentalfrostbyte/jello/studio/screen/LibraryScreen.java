package com.mentalfrostbyte.jello.studio.screen;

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
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/** Board 2: the Studio library of saved replays, clips, projects, exported videos and music. */
public final class LibraryScreen extends StudioScreen {
	private enum Section {
		LIBRARY("Library", Icons.TILES, null),
		REPLAYS("Replays", Icons.CLOCK, Library.Kind.REPLAY),
		CLIPS("Clips", Icons.SCISSORS, Library.Kind.CLIP),
		PROJECTS("Projects", Icons.FILM, Library.Kind.PROJECT),
		EXPORTS("Exports", Icons.IMPORT, Library.Kind.EXPORT),
		MUSIC("Music", Icons.MUSIC, null);

		final String label;
		final Icons icon;
		final Library.@Nullable Kind kind;

		Section(String label, Icons icon, Library.@Nullable Kind kind) {
			this.label = label;
			this.icon = icon;
			this.kind = kind;
		}
	}

	private static final String[] RANGES = {"Any time", "Today", "Last 7 days", "Last 30 days"};
	private static final long[] RANGE_MS = {0L, 86_400_000L, 7L * 86_400_000L, 30L * 86_400_000L};
	private static final String[] SORTS = {"Newest", "Oldest", "Longest", "Largest", "Name"};
	/** The soft budget the storage bar is measured against. */
	private static final long BUDGET = 10L * 1024L * 1024L * 1024L;
	private static final long OLD_MS = 30L * 86_400_000L;

	private record Card(Library.Item item, float x, float y, float w, float h) {
	}

	private record MenuRow(String label, Runnable action) {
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

	private @Nullable List<MenuRow> menu;
	private float menuX;
	private float menuY;
	private Library.@Nullable Item renaming;
	private boolean editingTags;
	private String entry = "";
	private @Nullable String confirmText;
	private @Nullable Runnable confirmed;
	private boolean picking;
	private float pickerScroll;
	private @Nullable String note;
	private long noteUntil;

	public LibraryScreen(@Nullable Screen parent) {
		super("Jello Studio", 1440.0F, 900.0F, parent);
		this.refresh();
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
	protected void draw(Ui ui) {
		Backdrop.draw(ui, this.dw, this.dh);
		float cardX = 60.0F;
		float cardY = 128.0F;
		float cardW = this.dw - 120.0F;
		float cardH = this.dh - 160.0F;

		ui.text("Jello Studio", cardX, 36.0F, 40.0F, StudioStyle.onDark(), Ui.Weight.BOLD);
		ui.text("Make something from the last session. Replays stay on this computer.", cardX, 92.0F, 15.0F, Ui.alpha(StudioStyle.onDark(), 0.82F));
		ui.right("Esc to close", cardX + cardW, 101.0F, 15.0F, Ui.alpha(StudioStyle.onDark(), 0.75F), Ui.Weight.LIGHT);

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
			ui.mid(each.label, x + 54.0F, at + 22.0F, 17.0F, ink);
			ui.right(String.valueOf(this.count(each)), x + 196.0F, at + 22.0F, 13.0F, on ? StudioStyle.onAccent() : StudioStyle.faint(), Ui.Weight.LIGHT);
			ui.click(id, x, at, 220.0F, 44.0F, () -> {
				this.section = each;
				this.scroll = 0.0F;
				this.menu = null;
			});
			at += 44.0F;
		}

		long used = Library.totalBytes(this.items);
		float base = y + h - 92.0F;
		ui.text("Storage", x + 24.0F, base, 13.0F, StudioStyle.ink());
		ui.right(BufferHud.megabytes(used) + " of 10 GB", x + 196.0F, base + 8.0F, 13.0F, StudioStyle.muted(), Ui.Weight.LIGHT);
		ui.round(x + 24.0F, base + 22.0F, 172.0F, 6.0F, 3.0F, StudioStyle.track());
		ui.round(x + 24.0F, base + 22.0F, Math.max(6.0F, 172.0F * Math.min(1.0F, used / (float) BUDGET)), 6.0F, 3.0F, Ui.accent());
		ui.text("Clean up old replays and", x + 24.0F, base + 38.0F, 12.0F, ui.hovered("clean") ? StudioStyle.link() : StudioStyle.muted());
		ui.text("exports in one click.", x + 24.0F, base + 55.0F, 12.0F, ui.hovered("clean") ? StudioStyle.link() : StudioStyle.muted());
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
		ui.text(this.section.label, x0, cardY + 24.0F, 30.0F, StudioStyle.ink());
		String sub = this.section == Section.MUSIC ? "Songs you can put under a video. Drop audio files onto this window to add them."
				: "Replays and clips you saved, projects you are editing, and the videos you exported.";
		ui.text(sub, x0, cardY + 66.0F, 14.0F, StudioStyle.muted());

		float newX = x1 - 136.0F;
		this.iconButton(ui, "new", Icons.PLUS, "New project", newX, cardY + 45.0F, 136.0F, true, () -> {
			this.picking = true;
			this.pickerScroll = 0.0F;
		});
		float importX = newX - 109.0F;
		this.iconButton(ui, "import", Icons.FOLDER, "Import", importX, cardY + 45.0F, 99.0F, false, () -> {
			StudioPaths.ensure();
			Blaze3D.openPath(this.section == Section.MUSIC ? StudioPaths.music() : StudioPaths.replays());
			this.say("Drop .sreplay or music files into this folder, or onto this window");
		});
		if (this.section != Section.MUSIC) {
			float searchX = importX - 210.0F;
			ui.round(searchX, cardY + 45.0F, 200.0F, 36.0F, 18.0F, StudioStyle.panel());
			ui.icon(Icons.SEARCH, searchX + 14.0F, cardY + 56.0F, 14.0F, StudioStyle.muted());
			ui.bareField("search", searchX + 26.0F, cardY + 45.0F, 170.0F, 36.0F, this.query, "Search clips and tags", false,
					true, value -> {
						this.query = value;
						this.scroll = 0.0F;
					});
		}
	}

	private void iconButton(Ui ui, Object id, Icons icon, String label, float x, float y, float w, boolean primary, Runnable action) {
		boolean hover = ui.hovered(id);
		if (primary) {
			ui.shadow(x, y, w, 36.0F, 18.0F, "accent");
			ui.round(x, y, w, 36.0F, 18.0F, Ui.mix(Ui.accent(), StudioStyle.darkBack(), hover ? 0.12F : 0.28F));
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
			labels[i] = (i == 0 ? "All" : sections[i].label) + " " + this.count(sections[i]);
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
		at += this.dropdown(ui, "server", at, y, "Server  " + (this.server == null ? "All" : ui.fit(this.server, 13.0F, Ui.Weight.LIGHT, 110.0F)), () -> {
			int next = this.server == null ? 0 : servers.indexOf(this.server) + 1;
			this.server = next >= servers.size() ? null : servers.get(next);
			this.scroll = 0.0F;
		}) + 10.0F;
		at += this.dropdown(ui, "range", at, y, RANGES[this.range], () -> {
			this.range = (this.range + 1) % RANGES.length;
			this.scroll = 0.0F;
		}) + 24.0F;

		float sortWidth = ui.width(SORTS[this.sort], 13.0F, Ui.Weight.LIGHT) + 22.0F;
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
		ui.mid(SORTS[this.sort], x1 - sortWidth, y + 16.0F, 13.0F, ui.hovered("sort") ? StudioStyle.ink() : StudioStyle.muted());
		ui.icon(Icons.DOWN, x1 - 12.0F, y + 11.0F, 11.0F, StudioStyle.muted());
		ui.click("sort", x1 - sortWidth, y, sortWidth, 32.0F, () -> this.sort = (this.sort + 1) % SORTS.length);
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
			String text = this.loading ? "Reading the library" : this.items.isEmpty()
					? "Nothing here yet. Press " + StudioEntry.saveKeyName() + " in game to keep the last minute."
					: "Nothing matches these filters.";
			ui.center(text, (x0 + x1) / 2.0F, (top + bottom) / 2.0F, 15.0F, StudioStyle.muted(), Ui.Weight.LIGHT);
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
			case REPLAY -> "Replay";
			case CLIP -> "Clip";
			case PROJECT -> "Project";
			case EXPORT -> "Export";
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
			this.rightBadge(ui, "Recording", x + w - 8.0F, y + 9.0F, StudioStyle.danger());
		} else if (hover) {
			ui.round(x + w - 36.0F, y + 8.0F, 28.0F, 28.0F, 14.0F, ui.hovered(folderId) ? Ui.accent() : StudioStyle.tag(0.7F));
			ui.icon(Icons.FOLDER, x + w - 29.0F, y + 15.0F, 14.0F, StudioStyle.tagInk());
			ui.click(folderId, x + w - 36.0F, y + 8.0F, 28.0F, 28.0F, () -> Blaze3D.openPath(item.file.getParent()));
		} else if (age < 3_600_000L && item.kind != Library.Kind.PROJECT) {
			this.rightBadge(ui, "New · " + Math.max(1, age / 60_000L) + " min ago", x + w - 8.0F, y + 9.0F, Ui.accent());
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
			String action = item.kind == Library.Kind.EXPORT ? "Play video" : "Open in Studio";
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
		Date date = new Date(at);
		SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.ROOT);
		if (day.format(date).equals(day.format(new Date()))) {
			return "Today";
		}
		return new SimpleDateFormat("MMM d", Locale.ENGLISH).format(date);
	}

	private static String subtitle(Library.Item item) {
		if (item.broken) {
			return "This file cannot be read";
		}
		if (item.kind == Library.Kind.EXPORT) {
			StringBuilder out = new StringBuilder();
			String name = item.file.getFileName().toString();
			out.append(Files.isDirectory(item.file) ? "PNG frames" : name.substring(name.lastIndexOf('.') + 1).toUpperCase(Locale.ROOT));
			if (item.height > 0) {
				out.append(" · ").append(item.height >= 2160 ? "4K" : item.height + "p").append(" · ").append(item.fps).append(" fps");
			}
			return out.append(" · ").append(date(item.createdAt)).append(" · ").append(BufferHud.megabytes(item.size)).toString();
		}
		return (item.server.isEmpty() ? "Replay" : item.server) + " · " + date(item.createdAt);
	}

	private void open(Library.Item item) {
		if (item.broken) {
			this.say("This file cannot be read");
		} else if (item.recording) {
			this.say("Still being recorded");
		} else {
			StudioEntry.openItem(item);
		}
	}

	// ---- music ----

	private void musicList(Ui ui, float x0, float x1, float top, float bottom) {
		if (this.music.isEmpty()) {
			ui.center("No songs yet. Press Import, or drop audio files onto this window.", (x0 + x1) / 2.0F, (top + bottom) / 2.0F,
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
				ui.click(id, x1 - 36.0F, y + 12.0F, 28.0F, 28.0F, () -> this.confirm("Delete the song “" + name + "”?", () -> {
					try {
						Files.deleteIfExists(song);
					} catch (IOException e) {
						this.say("Could not delete it");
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
		at += ui.mid(prefs.buffer ? "Replay buffer on · " + BufferHud.seconds(prefs.bufferSeconds) : "Replay buffer off",
				at, cy, 13.0F, StudioStyle.ink(), Ui.Weight.MEDIUM) + 14.0F;
		if (prefs.buffer) {
			at += ui.mid("Press", at, cy, 13.0F, StudioStyle.muted()) + 12.0F;
			at += ui.keycap(at, y + 8.0F, StudioEntry.saveKeyName()) + 12.0F;
			ui.mid("in game to save the last " + (prefs.bufferSeconds == 60 ? "minute" : BufferHud.seconds(prefs.bufferSeconds)),
					at, cy, 13.0F, StudioStyle.muted());
		}
		float w = ui.width("Replay settings", 13.0F, Ui.Weight.MEDIUM);
		ui.mid("Replay settings", x1 - w - 34.0F, cy, 13.0F, ui.hovered("settings") ? StudioStyle.ink() : StudioStyle.link(), Ui.Weight.MEDIUM);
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
				return true;
			}
		}
		this.menu = null;
		return true;
	}

	private void openMenu(Library.Item item, float x, float y) {
		List<MenuRow> rows = new ArrayList<>();
		rows.add(new MenuRow(item.kind == Library.Kind.EXPORT ? "Play video" : "Open in Studio", () -> this.open(item)));
		rows.add(new MenuRow("Rename", () -> this.edit(item, false)));
		rows.add(new MenuRow("Edit tags", () -> this.edit(item, true)));
		rows.add(new MenuRow(item.favourite ? "Remove from favourites" : "Add to favourites", () -> {
			Library.setFavourite(item, !item.favourite);
			this.refresh();
		}));
		rows.add(new MenuRow("Show in folder", () -> Blaze3D.openPath(item.file.getParent())));
		if (!item.recording) {
			rows.add(new MenuRow("Delete", () -> this.confirm("Delete “" + item.title + "”? This cannot be undone.", () -> {
				try {
					this.pictures.forget(item.poster());
					Library.delete(item);
				} catch (IOException e) {
					this.say("Could not delete it: " + e.getClass().getSimpleName());
				}
				this.refresh();
			})));
		}
		this.menu = rows;
		this.menuX = x;
		this.menuY = y;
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
			this.say("Nothing older than 30 days to clean up");
			return;
		}
		this.confirm("Delete " + old.size() + " replays and exports older than 30 days (" + BufferHud.megabytes(Library.totalBytes(old))
				+ ")? Favourites and replays used by a project stay. This cannot be undone.", () -> {
			int failed = 0;
			for (Library.Item item : old) {
				try {
					Library.delete(item);
				} catch (IOException e) {
					failed++;
				}
			}
			this.say(failed == 0 ? "Cleaned up" : failed + " could not be deleted");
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
		return this.renaming != null || this.confirmText != null || this.picking;
	}

	private void overlays(Ui ui) {
		List<MenuRow> rows = this.menu;
		if (rows != null) {
			ui.click("menu-away", 0.0F, 0.0F, this.dw, this.dh, () -> this.menu = null);
			float h = rows.size() * 32.0F + 12.0F;
			float x = Math.min(this.menuX, this.dw - 212.0F);
			float y = Math.min(this.menuY, this.dh - h - 12.0F);
			ui.shadow(x, y, 200.0F, h, 10.0F, "popover");
			ui.box(x, y, 200.0F, h, 10.0F, StudioStyle.surface(), 1.0F, StudioStyle.track());
			for (int i = 0; i < rows.size(); i++) {
				MenuRow row = rows.get(i);
				float at = y + 6.0F + i * 32.0F;
				Object id = "menu:" + i;
				if (ui.hovered(id)) {
					ui.round(x + 6.0F, at, 188.0F, 32.0F, 6.0F, StudioStyle.panel());
				}
				ui.mid(row.label(), x + 16.0F, at + 16.0F, 13.0F, "Delete".equals(row.label()) ? StudioStyle.danger() : StudioStyle.ink());
				ui.click(id, x + 6.0F, at, 188.0F, 32.0F, () -> {
					this.menu = null;
					row.action().run();
				});
			}
		}
		if (this.renaming != null) {
			float[] box = this.dialog(ui, 440.0F, 170.0F, this.editingTags ? "Tags" : "Rename");
			ui.field("entry", box[0] + 24.0F, box[1] + 60.0F, 392.0F, 36.0F, this.entry, this.editingTags ? "pvp build funny" : "Name",
					false, true, value -> this.entry = value);
			ui.button("save", "Save", box[0] + 324.0F, box[1] + 116.0F, 92.0F, 34.0F, Ui.Button.PRIMARY, this::commitEdit);
			ui.button("cancel", "Cancel", box[0] + 224.0F, box[1] + 116.0F, 92.0F, 34.0F, Ui.Button.OUTLINE, () -> {
				this.renaming = null;
				this.blur();
			});
		}
		if (this.confirmText != null) {
			float[] box = this.dialog(ui, 460.0F, 180.0F, "Are you sure?");
			ui.paragraph(this.confirmText, box[0] + 24.0F, box[1] + 58.0F, 412.0F, 14.0F, 20.0F, StudioStyle.ink());
			ui.button("yes", "Delete", box[0] + 344.0F, box[1] + 128.0F, 92.0F, 34.0F, Ui.Button.PRIMARY, () -> {
				Runnable action = this.confirmed;
				this.confirmText = null;
				this.confirmed = null;
				if (action != null) {
					action.run();
				}
			});
			ui.button("no", "Keep", box[0] + 244.0F, box[1] + 128.0F, 92.0F, 34.0F, Ui.Button.OUTLINE, () -> {
				this.confirmText = null;
				this.confirmed = null;
			});
		}
		if (this.picking) {
			this.picker(ui);
		}
	}

	private float[] dialog(Ui ui, float w, float h, String title) {
		ui.rect(0.0F, 0.0F, this.dw, this.dh, StudioStyle.shade(0.4F));
		ui.block("dialog-back", 0.0F, 0.0F, this.dw, this.dh);
		float x = (this.dw - w) / 2.0F;
		float y = (this.dh - h) / 2.0F;
		ui.shadow(x, y, w, h, 14.0F, "popover");
		ui.round(x, y, w, h, 14.0F, StudioStyle.surface());
		ui.text(title, x + 24.0F, y + 20.0F, 20.0F, StudioStyle.ink());
		return new float[]{x, y};
	}

	private void picker(Ui ui) {
		List<Library.Item> replays = new ArrayList<>();
		for (Library.Item item : this.items) {
			if ((item.kind == Library.Kind.REPLAY || item.kind == Library.Kind.CLIP) && !item.broken && !item.recording) {
				replays.add(item);
			}
		}
		float[] box = this.dialog(ui, 520.0F, 460.0F, "Start a project from a replay");
		float x = box[0] + 24.0F;
		float top = box[1] + 62.0F;
		if (replays.isEmpty()) {
			ui.paragraph("There are no replays yet. Press " + StudioEntry.saveKeyName() + " in game to keep the last minute.",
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
		ui.button("pick-cancel", "Cancel", box[0] + 404.0F, box[1] + 408.0F, 92.0F, 34.0F, Ui.Button.OUTLINE, () -> this.picking = false);
	}

	@Override
	protected boolean onKey(KeyEvent event) {
		if (event.isEscape() && (this.menu != null || this.dialogOpen())) {
			this.menu = null;
			this.renaming = null;
			this.confirmText = null;
			this.picking = false;
			return true;
		}
		return false;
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
				this.say("“" + name + "” is already there");
			} catch (IOException e) {
				this.say("Could not import “" + name + "”");
			}
		}
		if (added > 0) {
			this.say(added == 1 ? "Imported one file" : "Imported " + added + " files");
			this.refresh();
		}
	}
}
