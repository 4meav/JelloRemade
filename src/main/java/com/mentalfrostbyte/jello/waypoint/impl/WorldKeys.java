package com.mentalfrostbyte.jello.waypoint.impl;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Helpers around the world key ({@code "local/<save folder>"} or {@code "server/<ip>"}, from
 * {@code WaypointsManager.getWorldKey()}).
 */
public final class WorldKeys {
    private static final Logger LOG = LogManager.getLogger("Jello");
    /** Save folders whose key has been settled this run. */
    private static final Map<Path, Boolean> SETTLED = new ConcurrentHashMap<>();

    private WorldKeys() {
    }

    /** A folder name for a key: anything but ASCII letters, digits, '.', '-' and '_' becomes '_' (Atlas maps, timeline). */
    public static String safe(String worldKey) {
        return worldKey.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    /**
     * The key of a singleplayer world: {@code "local/<save folder>"}, so two worlds with the same name keep apart.
     * Until beta 5 the key was the world's name; the first time a world whose folder differs from its name is opened,
     * its maps, waypoints and timeline move from the name's key to the folder's when no other save has that name and
     * nothing is kept under the folder's key yet. Otherwise they stay where they are.
     *
     * @param gameDir   the game folder ({@code sigma5/} lives in it)
     * @param saveDir   the world's save folder
     * @param levelName the world's name
     * @param nameOf    a save folder's world name, or null when it can't be read
     */
    public static String local(Path gameDir, Path saveDir, String levelName, Function<Path, @Nullable String> nameOf) {
        Path folderPath = saveDir.getFileName();
        String folder = folderPath == null ? levelName : folderPath.toString();
        String key = "local/" + folder;
        if (!folder.equals(levelName) && SETTLED.putIfAbsent(saveDir, Boolean.TRUE) == null) {
            synchronized (WorldKeys.class) {
                moveFromName(gameDir, saveDir, levelName, key, nameOf);
            }
        }
        return key;
    }

    /** What is kept under a world key: {from, to} pairs for moving it to another key. */
    static List<Path[]> places(Path gameDir, String from, String to) {
        Path root = gameDir.resolve("sigma5");
        List<Path[]> out = new ArrayList<>();
        out.add(new Path[] {root.resolve("atlas").resolve(safe(from)), root.resolve("atlas").resolve(safe(to))});
        out.add(new Path[] {root.resolve("waypoints").resolve(fileName(from) + ".json"),
                root.resolve("waypoints").resolve(fileName(to) + ".json")});
        out.add(new Path[] {root.resolve("timeline").resolve(safe(from)), root.resolve("timeline").resolve(safe(to))});
        return out;
    }

    private static void moveFromName(Path gameDir, Path saveDir, String levelName, String key,
                                     Function<Path, @Nullable String> nameOf) {
        String old = "local/" + levelName;
        List<Path[]> moves = new ArrayList<>();
        for (Path[] place : places(gameDir, old, key)) {
            if (!place[0].equals(place[1]) && Files.exists(place[0]) && !Files.exists(place[1])) {
                moves.add(place);
            }
        }
        if (moves.isEmpty()) {
            return;
        }
        Path saves = saveDir.getParent();
        if (saves == null) {
            return;
        }
        try (Stream<Path> list = Files.list(saves)) {
            for (Path other : list.toList()) {
                if (!other.equals(saveDir) && Files.isRegularFile(other.resolve("level.dat")) && levelName.equals(nameOf.apply(other))) {
                    LOG.info("Jello: two worlds are called \"{}\"; their maps and waypoints stay with the one in the folder of that name", levelName);
                    return;
                }
            }
        } catch (IOException e) {
            LOG.warn("Jello: could not list the saves folder; maps and waypoints stay under the world's name", e);
            return;
        }
        for (Path[] move : moves) {
            try {
                Files.createDirectories(move[1].getParent());
                try {
                    Files.move(move[0], move[1], StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(move[0], move[1]);
                }
            } catch (IOException e) {
                LOG.warn("Jello: could not move {} to the world's save-folder key", move[0].getFileName(), e);
            }
        }
        LOG.info("Jello: maps and waypoints of \"{}\" now follow its save folder", levelName);
    }

    /** A file-system-safe name: anything but letters, digits, '.', '-' and '_' becomes '_'. */
    public static String fileName(String worldKey) {
        StringBuilder out = new StringBuilder(worldKey.length());
        for (int i = 0; i < worldKey.length(); i++) {
            char c = worldKey.charAt(i);
            out.append(Character.isLetterOrDigit(c) || c == '.' || c == '-' || c == '_' ? c : '_');
        }
        return out.toString();
    }

    /** "server - play.example.net" / "local - My World", the Maps subtitle. */
    public static String contextName(String worldKey) {
        int slash = worldKey.indexOf('/');
        return slash < 0 ? worldKey : worldKey.substring(0, slash) + " - " + worldKey.substring(slash + 1);
    }

    /**
     * Where the old client may have written this world's {@code waypoints.json}, relative to {@code jello/maps}: the key
     * as-is (old {@code method29999}) and, because a {@code host:port} key is not a valid Windows directory, the key
     * with ':' replaced by '_'.
     */
    public static List<String> legacyDirectories(String worldKey) {
        Set<String> variants = new LinkedHashSet<>();
        variants.add(worldKey);
        variants.add(worldKey.replace(':', '_'));
        return List.copyOf(variants);
    }
}
