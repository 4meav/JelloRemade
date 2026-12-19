package com.mentalfrostbyte.jello.studio;

import com.mentalfrostbyte.jello.util.JelloFolder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Studio's folders, under the game folder: {@code jello/studio/}. The layout is shared with the launcher's Media tab
 * (see {@code docs/jello6/STUDIO.md}); the launcher only reads {@code media.json} and writes {@code open.json}.
 */
public final class StudioPaths {
	private StudioPaths() {
	}

	public static Path root() {
		return JelloFolder.home().resolve("studio");
	}

	public static Path replays() {
		return root().resolve("replays");
	}

	public static Path clips() {
		return root().resolve("clips");
	}

	public static Path projects() {
		return root().resolve("projects");
	}

	public static Path exports() {
		return root().resolve("exports");
	}

	public static Path thumbs() {
		return root().resolve("thumbs");
	}

	public static Path music() {
		return root().resolve("music");
	}

	public static Path planes() {
		return root().resolve("planes");
	}

	public static Path mediaIndex() {
		return root().resolve("media.json");
	}

	public static Path openRequest() {
		return root().resolve("open.json");
	}

	public static Path settings() {
		return root().resolve("settings.json");
	}

	/** Creates the folders; safe to call often. */
	public static void ensure() {
		for (Path dir : new Path[]{root(), replays(), clips(), projects(), exports(), thumbs(), music(), planes()}) {
			try {
				Files.createDirectories(dir);
			} catch (IOException ignored) {
				// The caller's own write then fails with a real error.
			}
		}
	}

	/** Writes atomically: a temporary file next to the target, then a rename over it. */
	public static void writeAtomically(Path file, byte[] data) throws IOException {
		Path parent = file.getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		Path tmp = file.resolveSibling(file.getFileName().toString() + ".tmp");
		Files.write(tmp, data);
		try {
			Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
		} catch (java.nio.file.AtomicMoveNotSupportedException e) {
			Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** A path shown to the user: relative to the game folder when it is inside it (never an absolute user path). */
	public static String display(Path path) {
		Path game = FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
		Path abs = path.toAbsolutePath().normalize();
		if (abs.startsWith(game)) {
			return game.relativize(abs).toString();
		}
		int n = abs.getNameCount();
		return n > 2 ? "...\\" + abs.getName(n - 2) + "\\" + abs.getName(n - 1) : abs.toString();
	}
}
