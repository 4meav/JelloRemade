package com.mentalfrostbyte.jello.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Reads and writes Sigma's JSON files ({@code sigma5/config.json} and friends). Writes are atomic: the JSON goes to a
 * temporary file in the same directory, which then replaces the target, so a crash mid-write never leaves a truncated
 * config.
 */
public final class ConfigIO {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private ConfigIO() {
    }

    /**
     * Reads a JSON object. Returns null if the file does not exist. A file that is not a JSON object is moved aside to
     * {@code <name>.corrupt-<millis>} (so it is not overwritten) and null is returned.
     */
    public static JsonObject read(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return null;
        }

        String text = Files.readString(file, StandardCharsets.UTF_8);
        if (text.isBlank()) {
            return null;
        }

        try {
            JsonElement element = JsonParser.parseString(text);
            if (element.isJsonObject()) {
                return element.getAsJsonObject();
            }
        } catch (JsonParseException exception) {
            Client.logger.warn("{} is not valid JSON", file, exception);
        }

        Path backup = file.resolveSibling(file.getFileName() + ".corrupt-" + System.currentTimeMillis());
        Files.move(file, backup, StandardCopyOption.REPLACE_EXISTING);
        Client.logger.warn("Moved unreadable {} to {}", file, backup);
        return null;
    }

    /**
     * Writes {@code json} (pretty-printed, UTF-8) atomically, creating parent directories as needed.
     */
    public static void write(Path file, JsonObject json) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        Path temp = Files.createTempFile(parent, file.getFileName().toString(), ".tmp");
        try {
            Files.writeString(temp, GSON.toJson(json), StandardCharsets.UTF_8);
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
