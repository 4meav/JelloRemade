package com.mentalfrostbyte.jello.screenshots;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The screenshots folder ({@code <gameDir>/screenshots}) plus what Jello remembers about each shot, kept in
 * {@code sigma5/screenshots.json}: favourites, the world or server it was taken in, and uploads (link, delete token,
 * host). Files are never written here except that store; the folder is only listed. Render thread only, except
 * {@link #rememberWorld}, which may come from the screenshot writer.
 */
public final class ShotLibrary {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final DateTimeFormatter NAME_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss", Locale.ROOT);

    /** One image in the screenshots folder. {@code time} is from its name when vanilla named it, else its mtime. */
    public record Shot(Path file, String name, long time, long modified) {
        public LocalDate day() {
            return Instant.ofEpochMilli(this.time).atZone(ZoneId.systemDefault()).toLocalDate();
        }

        /** Cache key: changes when the file does. */
        public String key() {
            return this.file + "@" + this.modified;
        }
    }

    /** An upload: where it is, and the token that takes it down again. */
    public record Upload(String host, String url, String deleteToken, long at) {
    }

    private static final Set<String> favourites = new LinkedHashSet<>();
    private static final Map<String, String> worlds = new LinkedHashMap<>();
    private static final Map<String, Upload> uploads = new LinkedHashMap<>();
    private static boolean loaded;
    /** The user agreed once to uploads going to the image host (asked before the first upload ever). */
    private static boolean uploadsConfirmed;
    private static List<Shot> shots = List.of();

    private ShotLibrary() {
    }

    public static Path folder() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots");
    }

    public static Path store() {
        return FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("screenshots.json");
    }

    /** Lists the folder again (newest first). Cheap enough to call every couple of seconds while the manager is open. */
    public static List<Shot> refresh() {
        load();
        List<Shot> found = new ArrayList<>();
        Path dir = folder();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> files = Files.list(dir)) {
                files.forEach(file -> {
                    String name = file.getFileName().toString();
                    String lower = name.toLowerCase(Locale.ROOT);
                    if (!(lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")) || !Files.isRegularFile(file)) {
                        return;
                    }
                    long modified;
                    try {
                        modified = Files.getLastModifiedTime(file).toMillis();
                    } catch (IOException e) {
                        return;
                    }
                    found.add(new Shot(file, name, timeOf(name, modified), modified));
                });
            } catch (IOException e) {
                Client.logger.warn("Could not list {}", dir, e);
            }
        }
        found.sort(Comparator.comparingLong(Shot::time).reversed().thenComparing(Shot::name, Comparator.reverseOrder()));
        shots = List.copyOf(found);
        return shots;
    }

    public static List<Shot> shots() {
        return shots;
    }

    public static @Nullable Shot newest() {
        List<Shot> all = refresh();
        return all.isEmpty() ? null : all.get(0);
    }

    public static @Nullable Shot find(String name) {
        for (Shot shot : shots) {
            if (shot.name().equals(name)) {
                return shot;
            }
        }
        return null;
    }

    /** Vanilla names shots {@code yyyy-MM-dd_HH.mm.ss[_n].png}; anything else goes by its file time. */
    static long timeOf(String name, long modified) {
        if (name.length() >= 19) {
            try {
                return LocalDateTime.parse(name.substring(0, 19), NAME_TIME).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            } catch (RuntimeException ignored) {
                // not a vanilla name
            }
        }
        return modified;
    }

    // ---- remembered state ----

    public static boolean favourite(String name) {
        load();
        return favourites.contains(name);
    }

    public static void setFavourite(String name, boolean favourite) {
        load();
        if (favourite ? favourites.add(name) : favourites.remove(name)) {
            save();
        }
    }

    public static @Nullable String world(String name) {
        load();
        synchronized (worlds) {
            return worlds.get(name);
        }
    }

    /** Called when F2 saved {@code name}; any thread. */
    public static void rememberWorld(String name, @Nullable String world) {
        if (world == null || world.isBlank()) {
            return;
        }
        Minecraft.getInstance().execute(() -> {
            load();
            synchronized (worlds) {
                worlds.put(name, world);
            }
            save();
        });
    }

    public static @Nullable Upload upload(String name) {
        load();
        return uploads.get(name);
    }

    public static void setUpload(String name, @Nullable Upload upload) {
        load();
        if (upload == null) {
            uploads.remove(name);
        } else {
            uploads.put(name, upload);
        }
        save();
    }

    public static boolean uploadsConfirmed() {
        load();
        return uploadsConfirmed;
    }

    public static void setUploadsConfirmed(boolean confirmed) {
        load();
        if (uploadsConfirmed != confirmed) {
            uploadsConfirmed = confirmed;
            save();
        }
    }

    // ---- file ----

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path file = store();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            uploadsConfirmed = root.has("uploadsConfirmed") && root.get("uploadsConfirmed").getAsBoolean();
            if (root.get("favourites") instanceof JsonArray list) {
                for (JsonElement e : list) {
                    favourites.add(e.getAsString());
                }
            }
            if (root.get("worlds") instanceof JsonObject map) {
                for (Map.Entry<String, JsonElement> e : map.entrySet()) {
                    worlds.put(e.getKey(), e.getValue().getAsString());
                }
            }
            if (root.get("uploads") instanceof JsonObject map) {
                for (Map.Entry<String, JsonElement> e : map.entrySet()) {
                    JsonObject u = e.getValue().getAsJsonObject();
                    uploads.put(e.getKey(), new Upload(u.get("host").getAsString(), u.get("url").getAsString(),
                            u.has("deleteToken") ? u.get("deleteToken").getAsString() : "", u.has("at") ? u.get("at").getAsLong() : 0L));
                }
            }
        } catch (IOException | RuntimeException e) {
            Client.logger.warn("Could not read {}", file, e);
        }
    }

    private static void save() {
        JsonObject root = new JsonObject();
        root.addProperty("uploadsConfirmed", uploadsConfirmed);
        JsonArray favs = new JsonArray();
        favourites.forEach(favs::add);
        root.add("favourites", favs);
        JsonObject w = new JsonObject();
        synchronized (worlds) {
            worlds.forEach(w::addProperty);
        }
        root.add("worlds", w);
        JsonObject ups = new JsonObject();
        uploads.forEach((name, u) -> {
            JsonObject o = new JsonObject();
            o.addProperty("host", u.host());
            o.addProperty("url", u.url());
            o.addProperty("deleteToken", u.deleteToken());
            o.addProperty("at", u.at());
            ups.add(name, o);
        });
        root.add("uploads", ups);
        Path file = store();
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, GSON.toJson(root), StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Client.logger.warn("Could not save {}", file, e);
        }
    }
}
