package com.mentalfrostbyte.jello.util;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Jello's data folder in the game folder, {@code jello/}: configs, profiles, waypoints, the Atlas, everything Jello
 * keeps. All code finds it through {@link #dir()}.
 *
 * <p>Until Jello 6 beta 5 most of it was in {@code sigma5/}, while maps, Studio, proxies and plugin data were already in
 * {@code jello/}. The first {@link #dir()} of a start moves the old folder ({@link #settle(Path)}), so nothing reads it
 * before. The launcher does the same for its profiles ({@code jello_core::folder}); whichever runs first moves it.
 */
public final class JelloFolder {
    /** The folder's name in the game folder. */
    public static final String NAME = "jello";
    /** The old name, for the move and for importing an old setup. */
    public static final String OLD_NAME = "sigma5";
    /** Moved last, so a {@code jello/} with it has everything, and an old folder that turns up again is left alone. */
    static final String MARKER = "config.json";

    private static final Logger LOGGER = LoggerFactory.getLogger("Jello/Folder");
    private static volatile Path dir;

    private JelloFolder() {
    }

    /** {@code <game folder>/jello}; the old folder for this start when moving it failed. */
    public static Path dir() {
        Path found = dir;
        if (found == null) {
            synchronized (JelloFolder.class) {
                found = dir;
                if (found == null) {
                    found = settle(FabricLoader.getInstance().getGameDir());
                    dir = found;
                }
            }
        }
        return found;
    }

    /**
     * {@code <game folder>/jello}, always: for what was never in the old folder (maps, Studio, proxies, plugin data),
     * so a start with a failed move still finds it.
     */
    public static Path home() {
        dir();
        return FabricLoader.getInstance().getGameDir().resolve(NAME);
    }

    /** Jello's folder in another game folder, under either name. Only looks: nothing is moved. */
    public static Path in(Path gameDir) {
        Path now = gameDir.resolve(NAME);
        return Files.isRegularFile(now.resolve(MARKER)) ? now : gameDir.resolve(OLD_NAME);
    }

    /**
     * Moves {@code gameDir}'s old folder to {@code jello/} and returns the folder to use for this start. Renames only,
     * never copies.
     * <ul>
     *     <li>No {@code jello/}: the old folder is renamed.</li>
     *     <li>{@code jello/} has {@code config.json}: it is used, and the old folder is left untouched.</li>
     *     <li>{@code jello/} without it has only what Jello 6 always kept there: the old folder's files are renamed
     *     into it. A file both have stays where it is.</li>
     *     <li>A rename fails (a file in use): what moved goes back, and this start uses the old folder. The next start
     *     tries again.</li>
     * </ul>
     */
    static Path settle(Path gameDir) {
        Path old = gameDir.resolve(OLD_NAME);
        Path now = gameDir.resolve(NAME);
        if (!Files.isDirectory(old) || Files.exists(now.resolve(MARKER))) {
            return now;
        }

        List<Path[]> moved = new ArrayList<>();
        try {
            move(old, now, moved);
        } catch (IOException e) {
            for (Path[] pair : moved.reversed()) {
                try {
                    Files.move(pair[1], pair[0], StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException ignored) {
                    // Stays in jello/, where the next start's move expects it.
                }
            }
            LOGGER.warn("Could not move {}/ to {}/ in the game folder, using the old one this time: {}", OLD_NAME, NAME, e.toString());
            return old;
        }
        removeEmpty(old);
        LOGGER.info("Moved {}/ to {}/ in the game folder", OLD_NAME, NAME);
        return now;
    }

    /** A merge leaves folders with nothing in them behind; one with a file left stays. */
    private static void removeEmpty(Path folder) {
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (Stream<Path> list = Files.list(folder)) {
            list.toList().forEach(JelloFolder::removeEmpty);
        } catch (IOException e) {
            return;
        }
        try {
            Files.delete(folder);
        } catch (IOException ignored) {
            // Still has something in it.
        }
    }

    /** Renames {@code from} to {@code to}, or its entries into {@code to} when both are folders. */
    private static void move(Path from, Path to, List<Path[]> moved) throws IOException {
        if (!Files.exists(to)) {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
            moved.add(new Path[]{from, to});
            return;
        }
        if (!Files.isDirectory(from) || !Files.isDirectory(to)) {
            return;
        }

        List<Path> entries;
        try (Stream<Path> list = Files.list(from)) {
            entries = list.sorted(Comparator.comparing((Path p) -> p.getFileName().toString().equals(MARKER))).toList();
        }
        for (Path entry : entries) {
            move(entry, to.resolve(entry.getFileName().toString()), moved);
        }
    }
}
