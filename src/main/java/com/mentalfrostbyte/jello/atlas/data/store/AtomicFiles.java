package com.mentalfrostbyte.jello.atlas.data.store;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Crash-safe file writes for the Atlas store: write {@code <file>.tmp}, force it to disk, then rename it over the file.
 * A reader sees the old file or the new one, never half of one. Pure Java.
 */
public final class AtomicFiles {
    public static final String TMP = ".tmp";
    private static final int LOCK_RETRIES = 3;
    private static final long LOCK_WAIT_MS = 650;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);

    /** How a finished temporary file replaces the target; swapped in tests. */
    interface Mover {
        void move(Path from, Path to, StandardCopyOption... options) throws IOException;
    }

    static Mover mover = (from, to, options) -> Files.move(from, to, options);

    private AtomicFiles() {
    }

    /** Writes {@code parts} as the whole new content of {@code target}, crash-safe. */
    public static void write(Path target, byte[]... parts) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temp = target.resolveSibling(target.getFileName() + TMP);
        try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            for (byte[] part : parts) {
                ByteBuffer buffer = ByteBuffer.wrap(part);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
            }
            channel.force(true);
        } catch (IOException e) {
            Files.deleteIfExists(temp);
            throw e;
        }
        replace(temp, target);
        syncDirectory(parent);
    }

    /** Moves {@code temp} over {@code target}: atomically where the file system can, retrying while Windows locks it. */
    static void replace(Path temp, Path target) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt <= LOCK_RETRIES; attempt++) {
            if (attempt > 0) {
                try {
                    Thread.sleep(LOCK_WAIT_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            try {
                try {
                    mover.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    mover.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
                }
                return;
            } catch (AccessDeniedException e) {
                last = e; // a virus scanner or indexer has the file open: wait and try again
            } catch (NoSuchFileException e) {
                throw e;
            } catch (FileSystemException e) {
                last = e;
            }
        }
        // the target keeps its old content; the finished temporary file is left for the next save to replace
        throw last != null ? last : new IOException("could not replace " + target.getFileName());
    }

    /** Best effort: makes the rename itself durable where the system allows opening a directory (not Windows). */
    private static void syncDirectory(Path dir) {
        if (dir == null || System.getProperty("os.name", "").startsWith("Windows")) {
            return;
        }
        try (FileChannel channel = FileChannel.open(dir, StandardOpenOption.READ)) {
            channel.force(true);
        } catch (IOException | UnsupportedOperationException ignored) {
            // not supported here; the file itself is already on disk
        }
    }

    /**
     * Moves a file that can't be read out of the way as {@code <name>.bad-<time>} (never deletes it), so the next save
     * doesn't overwrite it. Returns the new path, or null if it could not be moved.
     */
    public static Path setAside(Path file, long nowMs) {
        String stamp = STAMP.format(Instant.ofEpochMilli(nowMs));
        Path aside = file.resolveSibling(file.getFileName() + ".bad-" + stamp);
        for (int n = 1; Files.exists(aside); n++) {
            aside = file.resolveSibling(file.getFileName() + ".bad-" + stamp + "-" + n);
        }
        try {
            mover.move(file, aside);
            return aside;
        } catch (IOException e) {
            return null;
        }
    }

    /** Deletes {@code *.tmp} files left by a crash in {@code dir} that are older than {@code maxAgeMs}. */
    public static int cleanTemp(Path dir, long nowMs, long maxAgeMs) {
        int removed = 0;
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "*" + TMP)) {
            for (Path file : files) {
                try {
                    if (nowMs - Files.getLastModifiedTime(file).toMillis() > maxAgeMs && Files.deleteIfExists(file)) {
                        removed++;
                    }
                } catch (IOException ignored) {
                    // in use or gone: try again next time
                }
            }
        } catch (IOException ignored) {
            // the folder can't be listed: nothing to clean
        }
        return removed;
    }
}
