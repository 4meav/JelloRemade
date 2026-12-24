package com.mentalfrostbyte.jello.plugin.store;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Takes a plugin's jar away or puts its new version in place, for a jar the game has open. Windows doesn't let anyone
 * delete or replace such a file, and a mod can't get in before Fabric opens its jars, so this runs in a small Java
 * process of its own ({@link #main}): it waits for the game to close, does what was asked and ends.
 *
 * <p>It runs without Jello or any library: this one class, the JDK, no nested classes.
 *
 * <p>A change is {@link #FIELDS} words: what to do ({@link #REMOVE} or {@link #UPDATE}), the jar to take away and its
 * SHA-256, then for an update the new jar's waiting copy, the name it gets and its SHA-256 ("" for a removal). All are
 * plain names in the mods folder.
 */
final class StoreSwap {
    static final String REMOVE = "remove";
    static final String UPDATE = "update";
    static final int FIELDS = 6;
    /** The waiting copies' names start with this. Fabric and the launcher leave files with a dot in front alone. */
    static final String PREFIX = ".jello-store-";
    /** What {@link #main} reads in its working folder: the game's process id, the mods folder, then one change a line. */
    static final String TASKS = "tasks.txt";
    private static final long GAME_CLOSES_MINUTES = 10;
    private static final long TRY_FOR_NANOS = TimeUnit.SECONDS.toNanos(20);

    private StoreSwap() {
    }

    public static void main(String[] args) throws Exception {
        // Read from a file, not from the arguments: those lose letters the system's old code page doesn't have.
        Path tasks = Path.of(TASKS);
        List<String> lines = Files.readAllLines(tasks, StandardCharsets.UTF_8);
        Path mods = Path.of(lines.get(1));
        List<String[]> changes = new ArrayList<>();
        for (String line : lines.subList(2, lines.size())) {
            changes.add(line.split("\t", -1));
        }
        Files.deleteIfExists(tasks);
        // This class is loaded: its copy on the disk can go.
        for (Path own = Path.of(StoreSwap.class.getName().replace('.', '/') + ".class"); own != null; own = own.getParent()) {
            Files.deleteIfExists(own);
        }

        Optional<ProcessHandle> game = ProcessHandle.of(Long.parseLong(lines.get(0)));
        if (game.isPresent()) {
            game.get().onExit().get(GAME_CLOSES_MINUTES, TimeUnit.MINUTES);
        }
        // Another program (a virus scanner, a second game that shares the folder) may hold a jar a little longer.
        long until = System.nanoTime() + TRY_FOR_NANOS;
        while (true) {
            for (int i = changes.size() - 1; i >= 0; i--) {
                if (apply(mods, changes.get(i))) {
                    changes.remove(i);
                }
            }
            if (changes.isEmpty() || System.nanoTime() > until) {
                return;
            }
            Thread.sleep(250);
        }
    }

    /**
     * Makes one change in {@code mods}. True when it is made (now or before). False leaves everything as it was: the jar
     * is still in use, it is no longer the file the store put there, or the new name is taken.
     */
    static boolean apply(Path mods, String[] change) {
        try {
            if (change.length != FIELDS) {
                return false;
            }
            Path old = inside(mods, change[1]);
            boolean there = Files.exists(old);
            if (change[0].equals(REMOVE)) {
                if (there && !sha256(old).equals(change[2])) {
                    return false;
                }
                Files.deleteIfExists(old);
                return true;
            }
            if (!change[0].equals(UPDATE)) {
                return false;
            }
            Path staged = inside(mods, change[3]);
            Path target = inside(mods, change[4]);
            if (!Files.exists(staged)) {
                return Files.exists(target) && sha256(target).equals(change[5]);
            }
            if (!sha256(staged).equals(change[5]) || there && !sha256(old).equals(change[2])) {
                return false;
            }
            Path aside = inside(mods, PREFIX + change[1] + ".old");
            if (there) {
                Files.move(old, aside, StandardCopyOption.REPLACE_EXISTING);
            }
            try {
                // Without REPLACE_EXISTING: a file that is already there stays.
                Files.move(staged, target);
            } catch (IOException e) {
                if (there) {
                    Files.move(aside, old);
                }
                throw e;
            }
            if (there) {
                try {
                    Files.deleteIfExists(aside);
                } catch (IOException e) {
                    // The store tidies it away later.
                }
            }
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** {@code name} in {@code folder}, never outside it. */
    static Path inside(Path folder, String name) throws IOException {
        Path base = folder.toAbsolutePath().normalize();
        Path file = base.resolve(name).normalize();
        if (name.isEmpty() || !base.equals(file.getParent()) || !file.getFileName().toString().equals(name)) {
            throw new IOException("not a file name");
        }
        return file;
    }

    static String sha256(Path file) throws IOException {
        return sha256(Files.readAllBytes(file));
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
