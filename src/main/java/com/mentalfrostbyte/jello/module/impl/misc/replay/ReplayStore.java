package com.mentalfrostbyte.jello.module.impl.misc.replay;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** The replay folder, for the viewer's list. */
public final class ReplayStore {
	private ReplayStore() {
	}

	/** One file; {@code header} is null when it cannot be read (the list still shows it so it can be deleted). */
	public record Info(Path file, ReplayFile.@Nullable Header header, long size, long modified, boolean recording) {
		public String name() {
			String name = this.file.getFileName().toString();
			return name.endsWith(ReplayFile.EXTENSION) ? name.substring(0, name.length() - ReplayFile.EXTENSION.length()) : name;
		}
	}

	/** Newest first. */
	public static List<Info> list() {
		List<Info> out = new ArrayList<>();
		Path dir = ReplayRecorder.directory();
		if (!Files.isDirectory(dir)) {
			return out;
		}
		Path active = ReplayRecorder.currentFile();
		try (Stream<Path> files = Files.list(dir)) {
			files.filter(f -> f.getFileName().toString().endsWith(ReplayFile.EXTENSION)).forEach(file -> {
				ReplayFile.Header header = null;
				try {
					header = ReplayFile.readHeader(file);
				} catch (IOException | RuntimeException ignored) {
					// Listed without details.
				}
				long size = 0L;
				long modified = 0L;
				try {
					size = Files.size(file);
					modified = Files.getLastModifiedTime(file).toMillis();
				} catch (IOException ignored) {
					// Raced with a delete.
				}
				out.add(new Info(file, header, size, modified, file.equals(active)));
			});
		} catch (IOException ignored) {
			// An unreadable folder lists as empty.
		}
		out.sort(Comparator.comparingLong(Info::modified).reversed());
		return out;
	}

	public static boolean delete(Path file) {
		if (file.equals(ReplayRecorder.currentFile())) {
			return false;
		}
		try {
			return Files.deleteIfExists(file);
		} catch (IOException e) {
			return false;
		}
	}
}
