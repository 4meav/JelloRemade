package com.mentalfrostbyte.jello.studio.media;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.util.JelloFolder;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayFile;
import com.mentalfrostbyte.jello.module.impl.misc.replay.ReplayRecorder;
import com.mentalfrostbyte.jello.studio.StudioPaths;
import com.mentalfrostbyte.jello.studio.StudioPrefs;
import com.mentalfrostbyte.jello.studio.model.StudioProject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Everything Studio shows: replays (both Studio's own folder and the Replay module's recordings), instant-replay clips,
 * projects and exported videos. Titles, tags and favourites live in {@code library.json}; a scan also rewrites
 * {@code media.json}, the launcher's read-only index.
 */
public final class Library {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public enum Kind {
		REPLAY, CLIP, PROJECT, EXPORT
	}

	public static final class Item {
		public Kind kind;
		/** Stable key: the file relative to {@code jello/studio} with forward slashes. */
		public String id;
		public Path file;
		public String title = "";
		public String server = "";
		public long createdAt;
		public long size;
		public int durationMs;
		public int width;
		public int height;
		public int fps;
		public List<String> tags = new ArrayList<>();
		public boolean favourite;
		public boolean shared;
		public boolean recording;
		public String projectId;
		public StudioProject project;
		/** True when the replay file cannot be read. */
		public boolean broken;

		public Path poster() {
			return Library.posterFor(this.id);
		}

		public boolean hasMusic() {
			return this.project != null && this.project.music != null;
		}
	}

	private static final class Meta {
		String title;
		List<String> tags;
		boolean favourite;
		boolean shared;
		String server;
		int durationMs;
		int width;
		int height;
		int fps;
		String project;
	}

	private static Map<String, Meta> meta;

	private Library() {
	}

	private static Path metaFile() {
		return StudioPaths.root().resolve("library.json");
	}

	private static synchronized Map<String, Meta> meta() {
		if (meta == null) {
			meta = new HashMap<>();
			try {
				if (Files.isRegularFile(metaFile())) {
					JsonObject root = JsonParser.parseString(Files.readString(metaFile(), StandardCharsets.UTF_8)).getAsJsonObject();
					for (var e : root.entrySet()) {
						meta.put(current(e.getKey()), GSON.fromJson(e.getValue(), Meta.class));
					}
				}
			} catch (IOException | RuntimeException ignored) {
				// Tags and titles start empty.
			}
		}
		return meta;
	}

	private static synchronized void saveMeta() {
		try {
			StudioPaths.writeAtomically(metaFile(), GSON.toJson(meta()).getBytes(StandardCharsets.UTF_8));
		} catch (IOException ignored) {
			// Tried again at the next change.
		}
	}

	private static synchronized Meta metaOf(String id) {
		return meta().computeIfAbsent(id, k -> new Meta());
	}

	public static synchronized void setTitle(Item item, String title) {
		item.title = title;
		if (item.project != null && item.kind == Kind.PROJECT) {
			item.project.name = title;
			save(item.project);
			return;
		}
		metaOf(item.id).title = title;
		saveMeta();
	}

	public static synchronized void setTags(Item item, List<String> tags) {
		item.tags = new ArrayList<>(tags);
		if (item.project != null && item.kind == Kind.PROJECT) {
			item.project.tags = new ArrayList<>(tags);
			save(item.project);
			return;
		}
		metaOf(item.id).tags = new ArrayList<>(tags);
		saveMeta();
	}

	public static synchronized void setFavourite(Item item, boolean value) {
		item.favourite = value;
		if (item.project != null && item.kind == Kind.PROJECT) {
			item.project.favourite = value;
			save(item.project);
			return;
		}
		metaOf(item.id).favourite = value;
		saveMeta();
	}

	private static void save(StudioProject project) {
		try {
			project.save();
		} catch (IOException ignored) {
			// Kept on screen; written at the next change.
		}
	}

	/** A row of small frames saved with a clip, for previewing it under the pointer. */
	public static Path stripFor(String id) {
		Path poster = posterFor(id);
		return poster.resolveSibling(poster.getFileName().toString().replace(".png", "-strip.png"));
	}

	public static synchronized void setShared(String id, boolean shared) {
		metaOf(id).shared = shared;
		saveMeta();
	}

	/** Remembers where a saved instant replay came from, so lists need not read the whole file. */
	public static synchronized void describe(String id, String server, int durationMs) {
		Meta m = metaOf(id);
		m.server = server;
		m.durationMs = durationMs;
		saveMeta();
	}

	/** Remembers what is known about a fresh export (size, rate, project) and its title. */
	public static synchronized void describeExport(String id, String title, String server, int durationMs, int width,
												  int height, int fps, String projectId, List<String> tags) {
		Meta m = metaOf(id);
		m.title = title;
		m.server = server;
		m.durationMs = durationMs;
		m.width = width;
		m.height = height;
		m.fps = fps;
		m.project = projectId;
		m.tags = new ArrayList<>(tags);
		saveMeta();
	}

	/** The id of a file: relative to {@code jello/studio}, forward slashes; absolute when it is elsewhere. */
	public static String idOf(Path file) {
		Path root = StudioPaths.root().toAbsolutePath().normalize();
		Path abs = file.toAbsolutePath().normalize();
		try {
			Path rel = root.relativize(abs);
			return rel.toString().replace('\\', '/');
		} catch (IllegalArgumentException differentRoot) {
			return abs.toString().replace('\\', '/');
		}
	}

	/** The file an id (or a project's clip path) points at. */
	public static Path resolve(String id) {
		Path p = Path.of(id);
		return p.isAbsolute() ? p : StudioPaths.root().resolve(p).normalize();
	}

	/** An id saved while Jello's folder had its old name: the old recorder's files are in {@code jello/replays} now. */
	public static String current(String id) {
		String old = "../../" + JelloFolder.OLD_NAME + "/";
		return id.startsWith(old) && JelloFolder.dir().equals(JelloFolder.home()) ? "../" + id.substring(old.length()) : id;
	}

	public static Path posterFor(String id) {
		try {
			byte[] hash = MessageDigest.getInstance("SHA-1").digest(id.getBytes(StandardCharsets.UTF_8));
			return StudioPaths.thumbs().resolve(HexFormat.of().formatHex(hash, 0, 8) + ".png");
		} catch (NoSuchAlgorithmException e) {
			return StudioPaths.thumbs().resolve(id.replaceAll("[^A-Za-z0-9]", "_") + ".png");
		}
	}

	/** All items, newest first. Disk work: call from a screen's refresh, not every frame. */
	public static List<Item> scan() {
		StudioPaths.ensure();
		List<Item> out = new ArrayList<>();
		Path active = ReplayRecorder.currentFile();
		scanReplays(out, StudioPaths.replays(), Kind.REPLAY, active);
		scanReplays(out, ReplayRecorder.directory(), Kind.REPLAY, active);
		scanReplays(out, StudioPaths.clips(), Kind.CLIP, active);
		for (StudioProject project : StudioProject.list()) {
			Item item = new Item();
			item.kind = Kind.PROJECT;
			item.file = project.file();
			item.id = idOf(item.file);
			item.title = project.name;
			item.server = project.server;
			item.createdAt = project.modifiedAt;
			item.durationMs = (int) Math.round(project.duration() * 1000.0);
			item.tags = new ArrayList<>(project.tags);
			item.favourite = project.favourite;
			item.projectId = project.id;
			item.project = project;
			try {
				item.size = Files.size(item.file);
			} catch (IOException ignored) {
				// Shown as 0.
			}
			out.add(item);
		}
		scanExports(out, StudioPrefs.get().exportFolder());
		if (!StudioPrefs.get().exportDir.isEmpty()) {
			scanExports(out, StudioPaths.exports());
		}
		out.sort(Comparator.comparingLong((Item i) -> i.createdAt).reversed());
		writeMediaIndex(out);
		return out;
	}

	private static void scanReplays(List<Item> out, Path dir, Kind kind, Path active) {
		if (!Files.isDirectory(dir)) {
			return;
		}
		try (Stream<Path> files = Files.list(dir)) {
			files.filter(f -> f.getFileName().toString().endsWith(ReplayFile.EXTENSION)).forEach(f -> {
				Item item = new Item();
				item.kind = kind;
				item.file = f;
				item.id = idOf(f);
				item.recording = f.equals(active);
				try {
					item.size = Files.size(f);
					item.createdAt = Files.getLastModifiedTime(f).toMillis();
				} catch (IOException ignored) {
					return;
				}
				String name = f.getFileName().toString();
				item.title = name.substring(0, name.length() - ReplayFile.EXTENSION.length());
				try {
					ReplayFile.Header header = ReplayFile.readHeader(f);
					item.server = header.server();
					item.durationMs = header.durationMs();
					if (header.startMillis() > 0) {
						item.createdAt = header.startMillis() + Math.max(0, header.durationMs());
					}
					item.title = header.server() + " - " + header.playerName();
				} catch (IOException | RuntimeException e) {
					item.broken = true;
				}
				apply(item);
				out.add(item);
			});
		} catch (IOException ignored) {
			// Listed as empty.
		}
	}

	private static void scanExports(List<Item> out, Path dir) {
		if (!Files.isDirectory(dir)) {
			return;
		}
		try (Stream<Path> files = Files.list(dir)) {
			files.forEach(f -> {
				String name = f.getFileName().toString().toLowerCase(Locale.ROOT);
				boolean video = name.endsWith(".mp4") || name.endsWith(".mov") || name.endsWith(".webm") || name.endsWith(".mkv");
				boolean frames = Files.isDirectory(f) && name.endsWith("-frames");
				if (!video && !frames) {
					return;
				}
				Item item = new Item();
				item.kind = Kind.EXPORT;
				item.file = f;
				item.id = idOf(f);
				try {
					item.size = video ? Files.size(f) : folderSize(f);
					item.createdAt = Files.getLastModifiedTime(f).toMillis();
				} catch (IOException ignored) {
					return;
				}
				item.title = f.getFileName().toString().replaceAll("\\.[a-z0-9]+$", "");
				apply(item);
				out.add(item);
			});
		} catch (IOException ignored) {
			// Listed as empty.
		}
	}

	private static long folderSize(Path dir) throws IOException {
		try (Stream<Path> files = Files.list(dir)) {
			return files.mapToLong(p -> {
				try {
					return Files.size(p);
				} catch (IOException e) {
					return 0L;
				}
			}).sum();
		}
	}

	private static void apply(Item item) {
		Meta m = meta().get(item.id);
		if (m == null) {
			return;
		}
		if (m.title != null && !m.title.isEmpty()) {
			item.title = m.title;
		}
		if (m.tags != null) {
			item.tags = new ArrayList<>(m.tags);
		}
		item.favourite = m.favourite;
		item.shared = m.shared;
		if (m.server != null && item.server.isEmpty()) {
			item.server = m.server;
		}
		if (item.durationMs <= 0) {
			item.durationMs = m.durationMs;
		}
		item.width = m.width;
		item.height = m.height;
		item.fps = m.fps;
		item.projectId = m.project;
	}

	public static void delete(Item item) throws IOException {
		if (item.recording) {
			throw new IOException("Still recording");
		}
		if (Files.isDirectory(item.file)) {
			try (Stream<Path> files = Files.walk(item.file)) {
				for (Path p : files.sorted(Comparator.reverseOrder()).toList()) {
					Files.delete(p);
				}
			}
		} else {
			Files.deleteIfExists(item.file);
		}
		Files.deleteIfExists(item.poster());
		Files.deleteIfExists(stripFor(item.id));
		synchronized (Library.class) {
			meta().remove(item.id);
			saveMeta();
		}
		scan();
	}

	/** Total bytes of the items (the sidebar's storage bar). */
	public static long totalBytes(List<Item> items) {
		long sum = 0;
		for (Item item : items) {
			sum += item.size;
		}
		return sum;
	}

	private static void writeMediaIndex(List<Item> items) {
		JsonObject root = new JsonObject();
		root.addProperty("schema", "jello-media/1");
		root.addProperty("updated", System.currentTimeMillis());
		JsonArray array = new JsonArray();
		for (Item item : items) {
			if (item.broken || item.recording) {
				continue;
			}
			JsonObject o = new JsonObject();
			o.addProperty("id", item.id);
			o.addProperty("kind", item.kind.name().toLowerCase(Locale.ROOT));
			o.addProperty("title", item.title);
			o.addProperty("file", item.id);
			Path poster = item.poster();
			o.addProperty("poster", Files.isRegularFile(poster) ? idOf(poster) : null);
			o.addProperty("createdAt", item.createdAt);
			o.addProperty("durationMs", item.durationMs);
			o.addProperty("sizeBytes", item.size);
			o.addProperty("width", item.width > 0 ? item.width : null);
			o.addProperty("height", item.height > 0 ? item.height : null);
			o.addProperty("fps", item.fps > 0 ? item.fps : null);
			o.addProperty("server", item.server);
			JsonArray tags = new JsonArray();
			item.tags.forEach(tags::add);
			o.add("tags", tags);
			o.addProperty("favourite", item.favourite);
			o.addProperty("shared", item.shared);
			o.addProperty("project", item.projectId);
			array.add(o);
		}
		root.add("items", array);
		try {
			StudioPaths.writeAtomically(StudioPaths.mediaIndex(), GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
		} catch (IOException ignored) {
			// The launcher keeps the last good index.
		}
	}
}
