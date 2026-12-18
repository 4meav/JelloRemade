package com.mentalfrostbyte.jello.studio.export;

import com.mentalfrostbyte.jello.studio.StudioPrefs;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/** Finds the ffmpeg program: the path from Studio's settings, else the first one on PATH. Never downloaded. */
public final class Ffmpeg {
	private Ffmpeg() {
	}

	public static @Nullable Path find() {
		String set = StudioPrefs.get().ffmpegPath;
		try {
			if (set != null && !set.isBlank()) {
				Path path = Path.of(set.trim());
				if (Files.isDirectory(path)) {
					path = path.resolve(programName());
				}
				return Files.isRegularFile(path) ? path : null;
			}
			String search = System.getenv("PATH");
			// a Mac game started from the Dock gets no Homebrew folders in PATH, so look there too
			String homebrew = File.pathSeparator + "/opt/homebrew/bin" + File.pathSeparator + "/usr/local/bin";
			search = (search == null ? "" : search) + (System.getProperty("os.name", "").startsWith("Mac") ? homebrew : "");
			for (String entry : search.split(File.pathSeparator)) {
				if (entry.isBlank()) {
					continue;
				}
				Path path = Path.of(entry.replace("\"", "")).resolve(programName());
				if (Files.isRegularFile(path)) {
					return path;
				}
			}
		} catch (InvalidPathException | SecurityException ignored) {
			// Treated as not found.
		}
		return null;
	}

	private static String programName() {
		return System.getProperty("os.name", "").startsWith("Windows") ? "ffmpeg.exe" : "ffmpeg";
	}
}
