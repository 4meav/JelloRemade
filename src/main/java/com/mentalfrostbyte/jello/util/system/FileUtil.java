package com.mentalfrostbyte.jello.util.system;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * JSON file IO for {@code sigma5/} (config.json, alts.json, waypoints.json, profiles).
 * <p>Changes vs upstream:
 * <ul>
 *   <li>{@link #save} writes atomically (temp file in the same folder, then {@code ATOMIC_MOVE}), so a crash
 *       mid-write no longer truncates config.json.</li>
 *   <li>{@link #readFile} returns an empty object for a non-object or unparsable file instead of throwing.</li>
 *   <li>{@link #getFileFromDialog} was AWT {@code FileDialog} (headless on 26.x) for the dropped cookie login.</li>
 * </ul>
 */
public class FileUtil {
	private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/FileUtil");
	private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().create();

	/** Set by {@link #readFile} when the file did not exist yet (KeyManager uses it to add the default ClickGUI bind). */
	public static boolean freshConfig = false;

	public static void save(JsonObject json, File file) throws IOException {
		writeAtomically(file.toPath(), PRETTY.toJson(json));
	}

	public static JsonObject readFile(File file) throws IOException {
		Path path = file.toPath();
		if (!Files.exists(path)) {
			LOGGER.info("Config {} does not exist, creating it", file);
			freshConfig = true;
			if (path.getParent() != null) {
				Files.createDirectories(path.getParent());
			}
			Files.createFile(path);
			return new JsonObject();
		}

		String content = Files.readString(path, StandardCharsets.UTF_8);
		if (content.isBlank()) {
			LOGGER.warn("Empty config file {}", file);
			return new JsonObject();
		}

		try {
			JsonElement element = JsonParser.parseString(content);
			if (element.isJsonObject()) {
				return element.getAsJsonObject();
			}
			LOGGER.warn("Config {} is not a JSON object; no preferences will be loaded", file);
		} catch (JsonParseException e) {
			LOGGER.warn("Error when reading json from {}. Continuing, but no preferences will be loaded.", file, e);
		}
		return new JsonObject();
	}

	/** Writes {@code content} to a sibling temp file, then moves it over {@code target} atomically where supported. */
	public static void writeAtomically(Path target, String content) throws IOException {
		Path parent = target.toAbsolutePath().getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		Path temp = Files.createTempFile(parent, target.getFileName().toString(), ".tmp");
		try {
			Files.writeString(temp, content, StandardCharsets.UTF_8);
			try {
				Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}

	/**
	 * Upstream opened an AWT file dialog to pick a cookies .txt for the (dropped) cookie login.
	 * TODO(D): re-implement on SDL3's {@code SDL_ShowOpenFileDialog} only if a caller still needs it.
	 */
	public static File getFileFromDialog() {
		throw new UnsupportedOperationException("TODO(D)");
	}
}
