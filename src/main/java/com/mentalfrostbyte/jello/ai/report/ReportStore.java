package com.mentalfrostbyte.jello.ai.report;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.mentalfrostbyte.jello.ai.api.JobRecord;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.util.system.FileUtil;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reports on disk: {@code jello/ai/reports/<world>/<report>/report.json} with its pictures beside it. {@code <world>} is a
 * hash of the world's key, so no file name holds a server's address. All of it is file work: never on the game thread.
 *
 * <p>Files are written whole and then swapped in, so a crash leaves the last good one. A running job's report is written
 * now and then with the run of the game that writes it ({@link #owner}); one whose game is gone was cut off, and
 * {@link #load} says so. What can't be read is left out, and goes when it is the oldest.
 */
final class ReportStore {

    /** All worlds together. */
    static final long MAX_BYTES = 64L * 1024 * 1024;
    static final int MAX_PICTURES = 6;
    private static final int MAX_FILE = 4 * 1024 * 1024;

    static final String FILE = "report.json";
    private static final String AWAY = "away.json";
    private static final Pattern ID = Pattern.compile("\\d{8}-\\d{6}-[0-9a-f]{4}");
    private static final Pattern WORLD = Pattern.compile("[0-9a-f]{24}");
    private static final Pattern PICTURE = Pattern.compile("(\\d{1,15})-([a-z_]+?)(-people)?\\.jpg");
    private static final Logger LOGGER = LogManager.getLogger("Jello AI");

    private final Path root;
    /** Reports kept for each world. */
    private final IntSupplier maxReports;
    private final long maxBytes;
    private final String owner;
    private final Predicate<String> running;

    ReportStore(Path root, IntSupplier maxReports) {
        this(root, maxReports, MAX_BYTES, owner(ProcessHandle.current()), ReportStore::alive);
    }

    ReportStore(Path root, int maxReports, long maxBytes, String owner, Predicate<String> running) {
        this(root, () -> maxReports, maxBytes, owner, running);
    }

    /** @param running whether the run of the game that wrote a report ({@code owner}) still goes */
    ReportStore(Path root, IntSupplier maxReports, long maxBytes, String owner, Predicate<String> running) {
        this.root = root;
        this.maxReports = maxReports;
        this.maxBytes = maxBytes;
        this.owner = owner;
        this.running = running;
    }

    /** A process id is used again later, so its start goes with it. */
    private static String owner(ProcessHandle p) {
        return p.pid() + "/" + p.info().startInstant().map(Instant::toEpochMilli).orElse(0L);
    }

    private static boolean alive(String owner) {
        try {
            return ProcessHandle.of(Long.parseLong(owner.substring(0, owner.indexOf('/')))).filter(ProcessHandle::isAlive)
                    .map(ReportStore::owner).filter(owner::equals).isPresent();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The folder name for a world's key. */
    static String world(String key) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A new report's id: its folder sorts by when it began. */
    static String newId(long startedAtMs) {
        return DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT).withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(startedAtMs))
                + String.format(Locale.ROOT, "-%04x", ThreadLocalRandom.current().nextInt(0x10000));
    }

    private Path folder(String world, String id) {
        if (!WORLD.matcher(world).matches() || !ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Not a report");
        }
        return this.root.resolve(world).resolve(id);
    }

    void save(String world, JobReport report) throws IOException {
        Path file = this.folder(world, report.id()).resolve(FILE);
        boolean fresh = !Files.exists(file);
        FileUtil.writeAtomically(file, ReportJson.write(report, this.owner));
        if (fresh || !report.running()) {
            this.prune(world, report.id());
        }
    }

    /** A world's reports, newest first. */
    List<JobReport> load(String world) {
        List<JobReport> out = new ArrayList<>();
        for (Path folder : this.reports(world)) {
            JobReport report = this.read(folder);
            if (report != null) {
                out.add(report);
            }
        }
        out.sort(Comparator.comparing(JobReport::id).reversed());
        return out;
    }

    private @Nullable JobReport read(Path folder) {
        Path file = folder.resolve(FILE);
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > MAX_FILE) {
                return null;
            }
            ReportJson.Saved saved = ReportJson.read(Files.readString(file, StandardCharsets.UTF_8));
            JobReport report = saved.report(folder.getFileName().toString());
            if (report.running() && !this.owner.equals(saved.owner()) && (saved.owner() == null || !this.running.test(saved.owner()))) {
                report = cutOff(report);
                FileUtil.writeAtomically(file, ReportJson.write(report, this.owner));
            }
            return report.withPictures(pictures(folder));
        } catch (IOException | JsonParseException e) {
            LOGGER.warn("Left out a report that can't be read ({})", e.getClass().getSimpleName());
            return null;
        }
    }

    /** A job whose game went away in the middle of it. */
    static JobReport cutOff(JobReport r) {
        JobRecord j = r.record();
        return r.with(new JobRecord(j.id(), j.spec(), JobRecord.Outcome.STOPPED, JelloText.t("ai.report.gameClosed", "The game was closed while it ran"),
                j.engine(), j.startedAtMs(), j.endedAtMs(), j.dimension(), j.walked(), j.loot(), j.mining(), j.route(), j.origin()),
                JobReport.End.GAME_CLOSED);
    }

    static List<JobReport.Picture> pictures(Path folder) {
        List<JobReport.Picture> out = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.jpg")) {
            for (Path file : files) {
                Matcher m = PICTURE.matcher(file.getFileName().toString());
                if (m.matches()) {
                    try {
                        out.add(new JobReport.Picture(Long.parseLong(m.group(1)),
                                JobReport.Picture.Moment.valueOf(m.group(2).toUpperCase(Locale.ROOT)), m.group(3) != null, file));
                    } catch (IllegalArgumentException ignored) {
                        // Not one of ours.
                    }
                }
            }
        } catch (IOException | java.nio.file.DirectoryIteratorException e) {
            return List.of();
        }
        out.sort(Comparator.comparingLong(JobReport.Picture::atMs));
        return out;
    }

    List<JobReport.Picture> pictures(String world, String id) {
        return pictures(this.folder(world, id));
    }

    /** A report's newest picture, or null. {@code people} false: none that may show another player. */
    @Nullable Path lastPicture(String world, String id, boolean people) {
        Path out = null;
        for (JobReport.Picture p : this.pictures(world, id)) {
            out = people || !p.people() ? p.file() : out;
        }
        return out;
    }

    /** Puts a picture with its report; null when the report is gone or has enough of them. */
    JobReport.@Nullable Picture addPicture(String world, String id, long atMs, JobReport.Picture.Moment moment, boolean people, byte[] jpeg)
            throws IOException {
        Path folder = this.folder(world, id);
        if (!Files.isRegularFile(folder.resolve(FILE)) || pictures(folder).size() >= MAX_PICTURES) {
            return null;
        }
        Path file = folder.resolve(atMs + "-" + moment.name().toLowerCase(Locale.ROOT) + (people ? "-people" : "") + ".jpg");
        Path temp = Files.createTempFile(folder, "picture", ".tmp");
        try {
            Files.write(temp, jpeg);
            Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
        return new JobReport.Picture(atMs, moment, people, file);
    }

    void delete(String world, String id) throws IOException {
        deleteTree(this.folder(world, id));
    }

    /** Every report of a world but {@code keep}, readable or not. */
    void deleteAll(String world, @Nullable String keep) throws IOException {
        for (Path folder : this.reports(world)) {
            if (!folder.getFileName().toString().equals(keep)) {
                deleteTree(folder);
            }
        }
    }

    private List<Path> reports(String world) {
        List<Path> out = new ArrayList<>();
        if (WORLD.matcher(world).matches()) {
            this.list(this.root.resolve(world), ID, out);
        }
        return out;
    }

    private void list(Path folder, Pattern name, List<Path> out) {
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                if (name.matcher(file.getFileName().toString()).matches() && Files.isDirectory(file)) {
                    out.add(file);
                }
            }
        } catch (IOException | java.nio.file.DirectoryIteratorException e) {
            LOGGER.warn("Could not list the reports ({})", e.getClass().getSimpleName());
        }
    }

    /** Takes the oldest reports away: over the count in this world, then over the size in all of them. */
    private void prune(String world, String keep) {
        List<Path> here = this.reports(world);
        here.sort(Comparator.comparing(p -> p.getFileName().toString()));
        for (int i = 0; i < here.size() - this.maxReports.getAsInt(); i++) {
            this.drop(here.get(i), keep);
        }
        List<Path> worlds = new ArrayList<>();
        this.list(this.root, WORLD, worlds);
        List<Path> all = new ArrayList<>();
        worlds.forEach(w -> this.list(w, ID, all));
        all.sort(Comparator.comparing(p -> p.getFileName().toString()));
        long bytes = 0;
        List<Long> sizes = new ArrayList<>();
        for (Path p : all) {
            long size = size(p);
            sizes.add(size);
            bytes += size;
        }
        for (int i = 0; i < all.size() && bytes > this.maxBytes; i++) {
            if (this.drop(all.get(i), keep)) {
                bytes -= sizes.get(i);
            }
        }
    }

    private boolean drop(Path folder, String keep) {
        if (folder.getFileName().toString().equals(keep)) {
            return false;
        }
        try {
            deleteTree(folder);
            return true;
        } catch (IOException e) {
            LOGGER.warn("Could not delete an old report ({})", e.getClass().getSimpleName());
            return false;
        }
    }

    private static long size(Path folder) {
        long bytes = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                bytes += Files.size(file);
            }
        } catch (IOException | java.nio.file.DirectoryIteratorException e) {
            // Gone meanwhile.
        }
        return bytes;
    }

    private static void deleteTree(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        Files.walkFileTree(folder, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, @Nullable IOException e) throws IOException {
                if (e != null) {
                    throw e;
                }
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    // ---- when the player was away ----

    void saveAway(String world, AwayClock.Saved away) throws IOException {
        if (WORLD.matcher(world).matches()) {
            FileUtil.writeAtomically(this.root.resolve(world).resolve(AWAY), new Gson().toJson(away));
        }
    }

    AwayClock.@Nullable Saved loadAway(String world) {
        Path file = this.root.resolve(world).resolve(AWAY);
        try {
            return Files.isRegularFile(file) && Files.size(file) < 4096
                    ? new Gson().fromJson(Files.readString(file, StandardCharsets.UTF_8), AwayClock.Saved.class) : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
