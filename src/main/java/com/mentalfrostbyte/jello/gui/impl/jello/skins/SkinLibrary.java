package com.mentalfrostbyte.jello.gui.impl.jello.skins;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.config.ConfigIO;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxScreens;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * The skin library behind the Skins screen (lane C2): PNG files in {@code sigma5/skins}, listed in
 * {@code sigma5/skins/library.json} with a name, the arm model and, once known, the skin's texture hash on Minecraft's
 * servers (how the screen tells which skin the account wears).
 * <p>
 * Render thread only, except {@link #decode} and {@link #looksSlim}; files are written on the IO pool.
 */
public final class SkinLibrary {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String INDEX = "library.json";
    /** Larger files are refused before decoding (a 64x64 skin is a few KB). */
    public static final int MAX_BYTES = 1 << 20;
    public static final int MAX_NAME = 24;

    /** One saved skin. */
    public static final class Skin {
        public final String id;
        public String name;
        public boolean slim;
        public final long added;
        /** "file", "player" or "account". */
        public final String source;
        /** The texture hash Minecraft's servers gave this skin, if it has been worn or came from an account. */
        public @Nullable String hash;

        Skin(String id, String name, boolean slim, long added, String source, @Nullable String hash) {
            this.id = id;
            this.name = name;
            this.slim = slim;
            this.added = added;
            this.source = source;
            this.hash = hash;
        }

        public Path file() {
            return dir().resolve(this.id + ".png");
        }
    }

    /** A file that is not a usable skin; the message is shown to the player as it is. */
    public static final class SkinException extends Exception {
        public SkinException(String message) {
            super(message);
        }
    }

    private static final List<Skin> SKINS = new ArrayList<>();
    /** Texture hashes of account skins already saved once, so a deleted one is not saved again. */
    private static final Set<String> IMPORTED = new HashSet<>();
    private static boolean loaded;
    private static boolean installed;

    private SkinLibrary() {
    }

    /** Adds the Spotlight command; called once at startup (from {@code AccountManager}). */
    public static void install() {
        if (installed) {
            return;
        }
        installed = true;
        PaletteIndex.registerAction(() -> PaletteIndex.action("open:skins", JelloText.t("screens.skins.title", "Skins"), JelloText.t("screens.skins.paletteSub", "Your skin library: switch skins in one click"), UxIcons.FRIEND,
                () -> UxScreens.open(SkinsScreen::new)));
    }

    public static List<Skin> skins() {
        load();
        return Collections.unmodifiableList(SKINS);
    }

    public static @Nullable Skin byId(@Nullable String id) {
        for (Skin skin : skins()) {
            if (skin.id.equals(id)) {
                return skin;
            }
        }
        return null;
    }

    public static @Nullable Skin byHash(@Nullable String hash) {
        if (hash == null) {
            return null;
        }
        for (Skin skin : skins()) {
            if (hash.equals(skin.hash)) {
                return skin;
            }
        }
        return null;
    }

    public static boolean wasImported(String hash) {
        load();
        return IMPORTED.contains(hash);
    }

    /**
     * Saves {@code png} (already checked with {@link #decode}) as a new skin at the end of the library. {@code hash}
     * marks an account skin, which is then never saved automatically again.
     */
    public static Skin add(byte[] png, String name, boolean slim, String source, @Nullable String hash) throws IOException {
        load();
        String id = Long.toString(System.currentTimeMillis(), 36) + UUID.randomUUID().toString().substring(0, 6);
        Skin skin = new Skin(id, cleanName(name), slim, System.currentTimeMillis(), source, hash);
        Files.createDirectories(dir());
        Files.write(skin.file(), png);
        SKINS.add(skin);
        if (hash != null && "account".equals(source)) {
            IMPORTED.add(hash);
        }
        save();
        return skin;
    }

    public static void rename(Skin skin, String name) {
        String clean = cleanName(name);
        if (!clean.isEmpty() && !clean.equals(skin.name)) {
            skin.name = clean;
            save();
        }
    }

    public static void setSlim(Skin skin, boolean slim) {
        if (skin.slim != slim) {
            skin.slim = slim;
            save();
        }
    }

    public static void setHash(Skin skin, @Nullable String hash) {
        if (hash != null) {
            // One skin per texture: a hash moves to the skin that was just worn.
            for (Skin other : SKINS) {
                if (other != skin && hash.equals(other.hash)) {
                    other.hash = null;
                }
            }
        }
        skin.hash = hash;
        save();
    }

    public static void delete(Skin skin) {
        if (SKINS.remove(skin)) {
            Path file = skin.file();
            Util.ioPool().execute(() -> {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException e) {
                    LOGGER.warn("Could not delete {}", file, e);
                }
            });
            save();
        }
    }

    public static byte[] read(Skin skin) throws IOException {
        return Files.readAllBytes(skin.file());
    }

    /** The name as saved: trimmed, at most {@link #MAX_NAME} characters, no control characters. */
    public static String cleanName(String name) {
        String clean = name == null ? "" : name.replaceAll("\\p{Cntrl}", "").strip();
        return clean.length() > MAX_NAME ? clean.substring(0, MAX_NAME).strip() : clean;
    }

    public static Path dir() {
        return FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("skins");
    }

    // =====================================================================================================
    // Images
    // =====================================================================================================

    /**
     * Checks {@code png} is a skin and returns it as the game draws it: 64x64 ARGB, a 64x32 (pre-1.8) skin given its
     * left arm and leg, the base layer opaque. Any thread.
     */
    public static BufferedImage decode(byte[] png) throws SkinException {
        if (png.length > MAX_BYTES) {
            throw new SkinException(JelloText.t("screens.skins.err.tooBig", "That file is too big to be a skin."));
        }
        if (png.length < 8 || (png[0] & 0xFF) != 0x89 || png[1] != 'P' || png[2] != 'N' || png[3] != 'G') {
            throw new SkinException(JelloText.t("screens.skins.err.notPng", "That isn't a PNG image."));
        }
        BufferedImage source;
        try {
            source = ImageIO.read(new ByteArrayInputStream(png));
        } catch (IOException | RuntimeException e) {
            source = null;
        }
        if (source == null) {
            throw new SkinException(JelloText.t("screens.skins.err.pngRead", "That PNG couldn't be read."));
        }
        int w = source.getWidth();
        int h = source.getHeight();
        if (w != 64 || h != 64 && h != 32) {
            throw new SkinException(JelloText.t("screens.skins.err.size", "Skins are 64x64 or 64x32 pixels; that image is {0}x{1}.", w, h));
        }
        BufferedImage skin = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < 64; x++) {
                skin.setRGB(x, y, source.getRGB(x, y));
            }
        }
        boolean legacy = h == 32;
        if (legacy) {
            // As the game converts an old skin: the right leg and arm, mirrored, become the left ones.
            copy(skin, 4, 16, 16, 32, 4, 4);
            copy(skin, 8, 16, 16, 32, 4, 4);
            copy(skin, 0, 20, 24, 32, 4, 12);
            copy(skin, 4, 20, 16, 32, 4, 12);
            copy(skin, 8, 20, 8, 32, 4, 12);
            copy(skin, 12, 20, 16, 32, 4, 12);
            copy(skin, 44, 16, -8, 32, 4, 4);
            copy(skin, 48, 16, -8, 32, 4, 4);
            copy(skin, 40, 20, 0, 32, 4, 12);
            copy(skin, 44, 20, -8, 32, 4, 12);
            copy(skin, 48, 20, -16, 32, 4, 12);
            copy(skin, 52, 20, -8, 32, 4, 12);
        }
        opaque(skin, 0, 0, 32, 16);
        if (legacy) {
            clearIfSolid(skin, 32, 0, 64, 32);
        }
        opaque(skin, 0, 16, 64, 32);
        opaque(skin, 16, 48, 48, 64);
        return skin;
    }

    /**
     * Whether a 64x64 skin is drawn for slim arms: its right arm's outer column (x 54 to 55, y 20 to 31) is empty while
     * the arm itself is drawn. A guess for new skins; the screen's switch changes it.
     */
    public static boolean looksSlim(byte[] png) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            if (image == null || image.getWidth() != 64 || image.getHeight() != 64) {
                return false;
            }
            for (int y = 20; y < 32; y++) {
                for (int x = 54; x < 56; x++) {
                    if ((image.getRGB(x, y) >>> 24) != 0) {
                        return false;
                    }
                }
            }
            return (image.getRGB(46, 24) >>> 24) != 0;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** Copies a {@code w} x {@code h} block at (x, y) to (x + dx, y + dy), mirrored left to right. */
    private static void copy(BufferedImage image, int x, int y, int dx, int dy, int w, int h) {
        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                image.setRGB(x + dx + (w - 1 - i), y + dy + j, image.getRGB(x + i, y + j));
            }
        }
    }

    private static void opaque(BufferedImage image, int x0, int y0, int x1, int y1) {
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                image.setRGB(x, y, image.getRGB(x, y) | 0xFF000000);
            }
        }
    }

    /** An old skin's hat area, if it has no see-through pixel at all, was never meant as a hat: it is cleared. */
    private static void clearIfSolid(BufferedImage image, int x0, int y0, int x1, int y1) {
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                if ((image.getRGB(x, y) >>> 24) < 128) {
                    return;
                }
            }
        }
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                image.setRGB(x, y, image.getRGB(x, y) & 0x00FFFFFF);
            }
        }
    }

    // =====================================================================================================
    // Storage
    // =====================================================================================================

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path index = dir().resolve(INDEX);
        if (!Files.isRegularFile(index)) {
            return;
        }
        try {
            JsonObject json = ConfigIO.read(index);
            if (json == null) {
                return;
            }
            JsonElement skins = json.get("skins");
            if (skins != null && skins.isJsonArray()) {
                for (JsonElement element : skins.getAsJsonArray()) {
                    if (!element.isJsonObject()) {
                        continue;
                    }
                    JsonObject entry = element.getAsJsonObject();
                    String id = string(entry, "id");
                    // Ids name files: only what add() makes is accepted, never a path.
                    if (id == null || !id.matches("[a-z0-9-]{1,40}")) {
                        continue;
                    }
                    String name = string(entry, "name");
                    String model = string(entry, "model");
                    String source = string(entry, "source");
                    Skin skin = new Skin(id, cleanName(name == null ? id : name), "slim".equals(model),
                            entry.has("added") ? entry.get("added").getAsLong() : 0L, source == null ? "file" : source, string(entry, "hash"));
                    if (Files.isRegularFile(skin.file())) {
                        SKINS.add(skin);
                    }
                }
            }
            JsonElement imported = json.get("imported");
            if (imported != null && imported.isJsonArray()) {
                for (JsonElement element : imported.getAsJsonArray()) {
                    IMPORTED.add(element.getAsString());
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not read {}", index, e);
        }
    }

    private static @Nullable String string(JsonObject json, String key) {
        JsonElement element = json.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
    }

    private static void save() {
        JsonArray skins = new JsonArray();
        for (Skin skin : SKINS) {
            JsonObject entry = new JsonObject();
            entry.addProperty("id", skin.id);
            entry.addProperty("name", skin.name);
            entry.addProperty("model", skin.slim ? "slim" : "classic");
            entry.addProperty("added", skin.added);
            entry.addProperty("source", skin.source);
            if (skin.hash != null) {
                entry.addProperty("hash", skin.hash);
            }
            skins.add(entry);
        }
        JsonArray imported = new JsonArray();
        IMPORTED.stream().sorted().forEach(imported::add);
        JsonObject json = new JsonObject();
        json.addProperty("version", 1);
        json.add("skins", skins);
        json.add("imported", imported);
        Path index = dir().resolve(INDEX);
        Util.ioPool().execute(() -> write(index, json));
    }

    private static synchronized void write(Path index, JsonObject json) {
        try {
            ConfigIO.write(index, json);
        } catch (IOException e) {
            LOGGER.warn("Could not write {}", index, e);
        }
    }

    /** "Name.png" without its extension, for a skin added from a file. */
    public static String nameOf(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot > 0 && name.substring(dot).toLowerCase(Locale.ROOT).equals(".png")) {
            name = name.substring(0, dot);
        }
        return cleanName(name.replace('_', ' '));
    }
}
