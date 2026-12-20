package com.mentalfrostbyte.jello.welcome;

import com.mentalfrostbyte.jello.util.JelloFolder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.dev.DevRuns;
import com.mentalfrostbyte.jello.hud.HudLayoutStore;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/**
 * An older Jello setup left in another game folder, under either of the folder's names ({@link JelloFolder#in}). Jello
 * 5.1 kept it in the folder it ran in, usually {@code .minecraft}; the launcher gives every profile a game folder of its
 * own, so a fresh profile does not see it.
 *
 * <p>Only the files named here are read: {@code config.json} (modules, binds, friends, profile name),
 * {@code profiles/*.profile}, {@code hud.json} and {@code jello/maps/<world>/waypoints.json}. Account files are never
 * opened, and nothing in the old folder is written.
 */
final class SetupImport {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** What can come along, in the order of the board. */
    enum Item {
        MODULES("Modules and settings"),
        BINDS("Key binds"),
        HUD("HUD layout"),
        WAYPOINTS("Waypoints"),
        FRIENDS("Friends list");

        final String label;

        Item(String label) {
            this.label = label;
        }

        /** The name shown to players, in the current language. */
        String label() {
            return switch (this) {
                case MODULES -> JelloText.t("welcome.setup.item.modules", "Modules and settings");
                case BINDS -> JelloText.t("welcome.setup.item.binds", "Key binds");
                case HUD -> JelloText.t("welcome.setup.item.hud", "HUD layout");
                case WAYPOINTS -> JelloText.t("welcome.setup.item.waypoints", "Waypoints");
                case FRIENDS -> JelloText.t("welcome.setup.item.friends", "Friends list");
            };
        }
    }

    /** What a setup holds; {@code root} is its game folder. */
    record Found(Path root, String lastUsed, int modules, List<String> profiles, int binds, boolean clickGuiBind,
                 boolean hud, int waypoints, int worlds, int friends) {
        Set<Item> items() {
            Set<Item> items = EnumSet.noneOf(Item.class);
            if (this.modules > 0 || !this.profiles.isEmpty()) {
                items.add(Item.MODULES);
            }

            if (this.binds > 0) {
                items.add(Item.BINDS);
            }

            if (this.hud) {
                items.add(Item.HUD);
            }

            if (this.waypoints > 0) {
                items.add(Item.WAYPOINTS);
            }

            if (this.friends > 0) {
                items.add(Item.FRIENDS);
            }

            return items;
        }

        String describe(Item item) {
            return switch (item) {
                case MODULES -> this.profiles.isEmpty()
                        ? JelloText.t("welcome.setup.desc.modules", "{0} and their settings.", module(this.modules))
                        : JelloText.t("welcome.setup.desc.modulesProfiles", "{0} and their settings, across {1}: {2}.",
                        module(this.modules), profile(this.profiles.size()), String.join(", ", this.profiles));
                case BINDS -> this.clickGuiBind
                        ? JelloText.t("welcome.setup.desc.bindsGui", "{0}, including your ClickGUI key.", keyBind(this.binds))
                        : JelloText.t("welcome.setup.desc.binds", "{0}.", keyBind(this.binds));
                case HUD -> JelloText.t("welcome.setup.desc.hud", "Your HUD positions, sizes and text, exactly where you left them.");
                case WAYPOINTS -> JelloText.t("welcome.setup.desc.waypoints", "{0} from {1}. They show up on the Atlas map.",
                        waypoint(this.waypoints), world(this.worlds));
                case FRIENDS -> JelloText.t("welcome.setup.desc.friends",
                        "{0}, kept on this PC as a local list. Nobody is contacted.", name(this.friends));
            };
        }
    }

    private SetupImport() {
    }

    /**
     * The older setup to offer, or null. {@code -Djello.welcome.setupDir} names a folder to look in (the only way in an
     * automated run); else it is the default Minecraft folder, when the game is not running in it.
     */
    static @Nullable Found find() {
        String explicit = System.getProperty("jello.welcome.setupDir");
        Path root;
        if (explicit != null && !explicit.isBlank()) {
            root = Path.of(explicit.trim());
        } else if (DevRuns.automated()) {
            return null;
        } else {
            root = defaultMinecraftDir();
        }

        return root == null || isGameDir(root) ? null : scan(root);
    }

    /** What this game folder holds already (an update keeps it in place). */
    static @Nullable Found current() {
        return scan(FabricLoader.getInstance().getGameDir());
    }

    private static @Nullable Path defaultMinecraftDir() {
        String home = System.getProperty("user.home");
        String data = System.getenv("APPDATA");
        return switch (Util.getPlatform()) {
            case WINDOWS -> data == null ? null : Path.of(data, ".minecraft");
            case OSX -> Path.of(home, "Library", "Application Support", "minecraft");
            default -> Path.of(home, ".minecraft");
        };
    }

    private static boolean isGameDir(Path root) {
        try {
            return Files.isDirectory(root) && Files.isSameFile(root, FabricLoader.getInstance().getGameDir());
        } catch (IOException e) {
            return false;
        }
    }

    static @Nullable Found scan(Path root) {
        Path dir = JelloFolder.in(root);
        Path configFile = dir.resolve("config.json");
        JsonObject config = read(configFile);
        if (config == null) {
            return null;
        }

        List<String> profiles = new ArrayList<>();
        int modules = size(config.get("mods"));
        String active = string(config, "profile");
        Path profileDir = dir.resolve("profiles");
        if (Files.isDirectory(profileDir)) {
            try (Stream<Path> files = Files.list(profileDir)) {
                for (Path file : files.filter(f -> f.getFileName().toString().endsWith(".profile")).sorted().toList()) {
                    String name = file.getFileName().toString();
                    name = name.substring(0, name.length() - ".profile".length());
                    profiles.add(name);
                    if (name.equalsIgnoreCase(active)) {
                        JsonObject profile = read(file);
                        JsonElement mods = profile == null ? null : profile.get("modConfig");
                        if (mods != null && mods.isJsonObject()) {
                            modules = Math.max(modules, size(mods.getAsJsonObject().get("mods")));
                        }
                    }
                }
            } catch (IOException e) {
                LOGGER.warn("Welcome: could not list {}", profileDir, e);
            }
        }

        JsonElement binds = config.get("keybinds");
        int bindCount = size(binds);
        boolean clickGui = binds != null && binds.toString().contains("Click GUI");

        int[] waypoints = new int[2];
        for (Path file : waypointFiles(root)) {
            JsonObject parsed = read(file);
            int count = parsed == null ? 0 : size(parsed.get("waypoints"));
            waypoints[0] += count;
            waypoints[1] += count > 0 ? 1 : 0;
        }

        return new Found(root, lastUsed(configFile), modules, profiles, bindCount, clickGui,
                Files.isRegularFile(dir.resolve(HudLayoutStore.FILE)), waypoints[0], waypoints[1],
                size(config.get("friends")));
    }

    /**
     * Copies the chosen parts of {@code found} into this game folder and loads them. The old folder is only read. Returns
     * the parts that came over.
     */
    static Set<Item> apply(Found found, Set<Item> chosen) {
        Set<Item> done = EnumSet.noneOf(Item.class);
        Client client = Client.getInstance();
        Path from = JelloFolder.in(found.root());
        Path to = client.file.toPath();
        JsonObject old = read(from.resolve("config.json"));
        if (old == null || client.moduleManager == null) {
            return done;
        }

        // what is not chosen must be in the config as it is now, or the reload below would lose it
        client.saveClientData();
        JsonObject config = client.config;

        if (chosen.contains(Item.MODULES)) {
            try {
                Path source = from.resolve("profiles");
                if (Files.isDirectory(source)) {
                    Path target = Files.createDirectories(to.resolve("profiles"));
                    try (Stream<Path> files = Files.list(source)) {
                        for (Path file : files.filter(f -> f.getFileName().toString().endsWith(".profile")).toList()) {
                            Files.copy(file, target.resolve(file.getFileName().toString()),
                                    StandardCopyOption.REPLACE_EXISTING);
                        }
                    }
                }

                for (String key : new String[]{"profile", "mods"}) {
                    if (old.has(key)) {
                        config.add(key, old.get(key));
                    } else {
                        config.remove(key);
                    }
                }

                done.add(Item.MODULES);
            } catch (IOException e) {
                LOGGER.warn("Welcome: could not copy the old profiles", e);
            }
        }

        if (chosen.contains(Item.BINDS) && old.has("keybinds")) {
            config.add("keybinds", old.get("keybinds"));
            done.add(Item.BINDS);
        }

        if (chosen.contains(Item.FRIENDS)) {
            for (String key : new String[]{"friends", "enemies"}) {
                merge(config, old, key);
            }

            client.friendManager.loadFrom(config);
            done.add(Item.FRIENDS);
        }

        if (done.contains(Item.MODULES) || done.contains(Item.BINDS)) {
            client.moduleManager.loadProfileFromJSON(config, false);
        }

        if (chosen.contains(Item.HUD)) {
            try {
                Files.copy(from.resolve(HudLayoutStore.FILE), to.resolve(HudLayoutStore.FILE),
                        StandardCopyOption.REPLACE_EXISTING);
                HudLayoutStore.load();
                done.add(Item.HUD);
            } catch (IOException e) {
                LOGGER.warn("Welcome: could not copy the old HUD layout", e);
            }
        }

        if (chosen.contains(Item.WAYPOINTS)) {
            Path maps = found.root().resolve(JelloFolder.NAME).resolve("maps");
            Path target = JelloFolder.home().resolve("maps");
            boolean all = true;
            for (Path file : waypointFiles(found.root())) {
                Path copy = target.resolve(maps.relativize(file));
                try {
                    if (!Files.exists(copy)) {
                        Files.createDirectories(copy.getParent());
                        Files.copy(file, copy);
                    }
                } catch (IOException e) {
                    all = false;
                    LOGGER.warn("Welcome: could not copy waypoints", e);
                }
            }

            if (all) {
                done.add(Item.WAYPOINTS);
            }
        }

        client.saveClientData();
        return done;
    }

    /** {@code jello/maps/<local or server>/<world>/waypoints.json}, the old client's waypoint files. */
    private static List<Path> waypointFiles(Path root) {
        List<Path> found = new ArrayList<>();
        Path maps = root.resolve(JelloFolder.NAME).resolve("maps");
        if (!Files.isDirectory(maps)) {
            return found;
        }

        try {
            Files.walkFileTree(maps, EnumSet.noneOf(java.nio.file.FileVisitOption.class), 4, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    if (attributes.isRegularFile() && file.getFileName().toString().equals("waypoints.json")) {
                        found.add(file);
                    }

                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exc) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            LOGGER.warn("Welcome: could not read {}", maps, e);
        }

        return found;
    }

    private static void merge(JsonObject config, JsonObject old, String key) {
        JsonElement theirs = old.get(key);
        if (theirs == null || !theirs.isJsonArray()) {
            return;
        }

        JsonElement ours = config.get(key);
        JsonArray merged = ours != null && ours.isJsonArray() ? ours.getAsJsonArray().deepCopy() : new JsonArray();
        for (JsonElement name : theirs.getAsJsonArray()) {
            if (!merged.contains(name)) {
                merged.add(name);
            }
        }

        config.add(key, merged);
    }

    private static @Nullable JsonObject read(Path file) {
        if (!Files.isRegularFile(file)) {
            return null;
        }

        try {
            JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static int size(@Nullable JsonElement element) {
        if (element == null) {
            return 0;
        }

        if (element.isJsonArray()) {
            return element.getAsJsonArray().size();
        }

        return element.isJsonObject() ? element.getAsJsonObject().size() : 0;
    }

    private static String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
    }

    private static String lastUsed(Path file) {
        try {
            Instant at = Files.getLastModifiedTime(file).toInstant();
            return DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).format(at.atZone(ZoneId.systemDefault()));
        } catch (IOException e) {
            return "";
        }
    }

    static String module(int n) {
        return n == 1 ? JelloText.t("welcome.count.module.one", "{0} module", n)
                : JelloText.t("welcome.count.module.many", "{0} modules", n);
    }

    static String profile(int n) {
        return n == 1 ? JelloText.t("welcome.count.profile.one", "{0} profile", n)
                : JelloText.t("welcome.count.profile.many", "{0} profiles", n);
    }

    static String keyBind(int n) {
        return n == 1 ? JelloText.t("welcome.count.keyBind.one", "{0} key bind", n)
                : JelloText.t("welcome.count.keyBind.many", "{0} key binds", n);
    }

    static String waypoint(int n) {
        return n == 1 ? JelloText.t("welcome.count.waypoint.one", "{0} waypoint", n)
                : JelloText.t("welcome.count.waypoint.many", "{0} waypoints", n);
    }

    static String world(int n) {
        return n == 1 ? JelloText.t("welcome.count.world.one", "{0} world", n)
                : JelloText.t("welcome.count.world.many", "{0} worlds", n);
    }

    static String name(int n) {
        return n == 1 ? JelloText.t("welcome.count.name.one", "{0} name", n)
                : JelloText.t("welcome.count.name.many", "{0} names", n);
    }

    static String item(int n) {
        return n == 1 ? JelloText.t("welcome.count.item.one", "{0} item", n)
                : JelloText.t("welcome.count.item.many", "{0} items", n);
    }
}
